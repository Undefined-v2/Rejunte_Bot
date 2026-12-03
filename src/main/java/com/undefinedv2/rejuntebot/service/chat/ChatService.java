package com.undefinedv2.rejuntebot.service.chat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.undefinedv2.rejuntebot.config.chat.ChatProperties;
import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.dto.chat.ChatResponse;
import com.undefinedv2.rejuntebot.dto.chat.WebRecipe;
import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.exception.chat.InvalidChatRequestException;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.model.recetas.ReplyKind;
import com.undefinedv2.rejuntebot.service.ai.AudioTranscriber;
import com.undefinedv2.rejuntebot.service.ai.RecipeAIClient;
import com.undefinedv2.rejuntebot.service.busqueda.BuscadorRecetas;
import com.undefinedv2.rejuntebot.service.media.MediaInspector;
import com.undefinedv2.rejuntebot.service.recetas.ReplyPolicy;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
@EnableConfigurationProperties(ChatProperties.class)
public class ChatService {

	private static final Logger log = LoggerFactory.getLogger(ChatService.class);

	/** Cuántas recetas de la web se muestran como máximo. */
	public static final int MAX_WEB_RECIPES = 5;

	/** La respuesta cuando la IA no entendió el audio. */
	static final String AUDIO_NOT_UNDERSTOOD = "No te llegué a entender el audio. ¿Me lo mandás de nuevo o me "
			+ "escribís qué ingredientes tenés?";

	/** La respuesta cuando el usuario dice que la Transcripción está mal, sin decir qué era. */
	static final String TRANSCRIPT_REJECTED = "¡Perdón! Mandame el audio de nuevo o escribime qué tenés y qué "
			+ "querés cocinar.";

	private final RecipeAIClient aiClient;

	private final AudioTranscriber audioTranscriber;

	private final MediaInspector mediaInspector;

	private final ConversationStore conversationStore;

	private final ChatProperties properties;

	private final JsonMapper jsonMapper;

	private final ReplyPolicy replyPolicy;

	private final BuscadorRecetas buscadorRecetas;

	public ChatService(RecipeAIClient aiClient, AudioTranscriber audioTranscriber, MediaInspector mediaInspector, ConversationStore conversationStore,
			ChatProperties properties, JsonMapper jsonMapper, ReplyPolicy replyPolicy,
			BuscadorRecetas buscadorRecetas) {
		this.aiClient = aiClient;
		this.audioTranscriber = audioTranscriber;
		this.mediaInspector = mediaInspector;
		this.conversationStore = conversationStore;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.replyPolicy = replyPolicy;
		this.buscadorRecetas = buscadorRecetas;
	}

	/**
	 * Valida el mensaje y lee los archivos. Se llama en el hilo del request: después de que termina
	 * el request, Spring borra los archivos subidos.
	 *
	 * @param confirmTranscript {@code true} si el usuario confirma la Transcripción pendiente (con el
	 * texto vacío, tal cual; con texto, corregida)
	 */
	public PreparedMessage prepare(String conversationId, String text, List<MultipartFile> files,
			Boolean confirmTranscript) {
		UUID id = resolveConversationId(conversationId);
		String cleanText = text == null ? "" : text.strip();
		List<MultipartFile> uploads = files == null ? List.of()
				: files.stream().filter(f -> f != null && !f.isEmpty()).toList();
		boolean confirm = Boolean.TRUE.equals(confirmTranscript);
		boolean pending = uploads.isEmpty() && pendingTranscript(conversationStore.history(id)) != null;

		if (confirm) {
			if (!uploads.isEmpty()) {
				throw new InvalidChatRequestException("Para confirmar lo que entendí del audio no mandes archivos.");
			}
			if (!pending) {
				throw new InvalidChatRequestException("No hay ningún audio para confirmar. Mandalo de nuevo.");
			}
		}
		else if (cleanText.isEmpty() && uploads.isEmpty()) {
			throw new InvalidChatRequestException("Mandá un texto o al menos un archivo con tus ingredientes.");
		}
		if (cleanText.length() > properties.maxTextLength()) {
			throw new InvalidChatRequestException(
					"El texto no puede superar los " + properties.maxTextLength() + " caracteres.");
		}
		if (uploads.size() > properties.maxFiles()) {
			throw new InvalidChatRequestException("Podés mandar hasta " + properties.maxFiles() + " archivos por mensaje.");
		}

		List<MediaAttachment> media = new ArrayList<>();
		for (MultipartFile upload : uploads) {
			media.add(mediaInspector.inspect(upload));
		}
		return new PreparedMessage(id, cleanText, List.copyOf(media), confirm, pending);
	}

	/**
	 * Le pide la respuesta a la IA, le aplica las reglas del dominio y guarda el intercambio en el
	 * historial. Si la respuesta trae Recetas, suma recetas reales de la web, buscadas con la
	 * consulta que armó el modelo (o con los Ingredientes, si no armó ninguna); esas no se guardan en
	 * el historial.
	 *
	 * <p>
	 * Un mensaje con audios (sin fotos ni videos) primero devuelve una Transcripción: lo que la IA
	 * entendió, para que el usuario lo confirme o lo corrija. Su respuesta se toma como si la hubiera
	 * escrito, así que las Recetas salen por el camino de texto.
	 */
	public ChatResponse answer(PreparedMessage message, ProgressListener progressListener) {
		// Si se le pide la respuesta de nuevo a la IA, sus avisos no se repiten en la pantalla.
		ProgressListener listener = ProgressListener.withoutRepeats(progressListener);
		List<ConversationTurn> history = conversationStore.history(message.conversationId());
		if (needsTranscript(message)) {
			return transcribe(message, history, listener);
		}

		String text = message.text();
		String pending = message.media().isEmpty() ? pendingTranscript(history) : null;
		if (message.confirmTranscript()) {
			if (pending == null) {
				throw new InvalidChatRequestException("No hay ningún audio para confirmar. Mandalo de nuevo.");
			}
			text = text.isEmpty() ? pending : text;
		}
		else if (pending != null) {
			switch (TranscriptReply.classify(text)) {
				case CONFIRM -> text = pending;
				case REJECT -> {
					return store(message.conversationId(), text, Reply.guide(TRANSCRIPT_REJECTED), List.of());
				}
				case CORRECTION -> {
					// El pedido es lo que escribió.
				}
			}
		}

		RecipeRequest request = new RecipeRequest(text, message.media(), history);
		boolean hasMedia = !message.media().isEmpty();
		Reply reply = replyPolicy.apply(aiClient.suggest(request, listener), text, hasMedia, history);

		// Un mensaje solo de texto con Ingredientes tiene que terminar en Recetas: si el modelo
		// repregunta (por ejemplo, vuelve sobre una Consulta que el usuario ya respondió o ignoró, o
		// pregunta "¿tenés manteca?"), se le pide una vez más que responda sin preguntas, para no
		// quedar en un loop. Si igual no arma Recetas (por ejemplo, el mensaje no tenía que ver con
		// cocinar), queda como Guía.
		if (!hasMedia && reply.recipes().isEmpty() && !reply.ingredients().isEmpty()) {
			reply = replyPolicy.apply(aiClient.suggest(request.withoutQuestions(), listener), text, hasMedia,
					history);
		}

		return store(message.conversationId(), describeUserTurn(text, message.media()), reply,
				searchWebRecipes(reply, listener));
	}

	/** Solo audios (puede venir con texto): las fotos y los videos siguen el camino de siempre. */
	private boolean needsTranscript(PreparedMessage message) {
		return properties.confirmAudio() && !message.media().isEmpty()
				&& message.media().stream().allMatch(m -> m.kind() == MediaKind.AUDIO);
	}

	private ChatResponse transcribe(PreparedMessage message, List<ConversationTurn> history,
			ProgressListener listener) {
		Transcript transcript = audioTranscriber.transcribe(new RecipeRequest(message.text(), message.media(), history),
				listener);
		Reply reply = transcript.understood()
				? Reply.transcript(transcript.text(), transcriptMessage(transcript.text()))
				: Reply.guide(AUDIO_NOT_UNDERSTOOD);
		return store(message.conversationId(), describeUserTurn(message.text(), message.media()), reply, List.of());
	}

	static String transcriptMessage(String transcript) {
		return "Entendí esto: «" + transcript + "» ¿Es así? Si algo no está bien, corregime.";
	}

	/**
	 * La Transcripción que espera confirmación: la de la última respuesta de Rejunte, si fue una.
	 * Si el servidor se reinició o la Conversación se borró, no hay ninguna.
	 */
	private String pendingTranscript(List<ConversationTurn> history) {
		for (int i = history.size() - 1; i >= 0; i--) {
			ConversationTurn turn = history.get(i);
			if (turn.role() != ConversationTurn.Role.ASSISTANT) {
				continue;
			}
			try {
				return jsonMapper.readValue(turn.content(), Reply.class).transcript();
			}
			catch (JacksonException ex) {
				return null;
			}
		}
		return null;
	}

	/** Guarda el intercambio en el historial y arma la respuesta. */
	private ChatResponse store(UUID conversationId, String userTurn, Reply reply, List<WebRecipe> webRecipes) {
		conversationStore.append(conversationId, new ConversationTurn(ConversationTurn.Role.USER, userTurn),
				new ConversationTurn(ConversationTurn.Role.ASSISTANT, jsonMapper.writeValueAsString(reply)));
		return ChatResponse.of(conversationId, reply, webRecipes);
	}

	/**
	 * Busca recetas en la web, solo en una respuesta con Recetas. Si el buscador falla o no está
	 * configurado, devuelve una lista vacía: el chat nunca falla por la búsqueda.
	 */
	private List<WebRecipe> searchWebRecipes(Reply reply, ProgressListener listener) {
		boolean sinConsulta = reply.webSearchQuery() == null && reply.ingredients().isEmpty()
				&& reply.uncertainIngredients().isEmpty();
		if (reply.kind() != ReplyKind.RECIPES || sinConsulta) {
			return List.of();
		}
		// Fuera del try: si el cliente se fue, la excepción del listener tiene que cortar todo.
		listener.onProgress(new ChatProgress(ChatProgress.SEARCHING, "Buscando recetas en la web…"));
		try {
			return buscadorRecetas.buscar(reply.webSearchQuery(), reply.ingredients(), reply.uncertainIngredients())
				.stream()
				.limit(MAX_WEB_RECIPES)
				.map(r -> new WebRecipe(r.titulo(), r.url()))
				.toList();
		}
		catch (RuntimeException ex) {
			log.warn("No se pudieron buscar recetas en la web: {}", ex.getMessage());
			return List.of();
		}
	}

	/**
	 * @param confirmTranscript el usuario confirma la Transcripción pendiente (ya se validó que hay
	 * una)
	 * @param answersTranscript el mensaje responde a una Transcripción pendiente (la confirma, la
	 * corrige o la rechaza); no cuenta para los límites porque el audio ya contó
	 */
	public record PreparedMessage(UUID conversationId, String text, List<MediaAttachment> media,
			boolean confirmTranscript, boolean answersTranscript) {
	}

	public boolean reset(String conversationId) {
		return conversationStore.delete(parseConversationId(conversationId));
	}

	private static UUID resolveConversationId(String conversationId) {
		return conversationId == null || conversationId.isBlank() ? UUID.randomUUID()
				: parseConversationId(conversationId);
	}

	private static UUID parseConversationId(String conversationId) {
		try {
			return UUID.fromString(conversationId.strip());
		}
		catch (IllegalArgumentException ex) {
			throw new InvalidChatRequestException("conversationId tiene que ser un UUID.");
		}
	}

	/**
	 * Los archivos no se vuelven a mandar en los mensajes siguientes (sería caro); en el historial
	 * queda el texto y una nota de qué adjuntó. Lo que la IA vio en ellos queda en su respuesta
	 * (ingredients).
	 */
	private static String describeUserTurn(String text, List<MediaAttachment> media) {
		if (media.isEmpty()) {
			return text;
		}
		Map<MediaKind, Integer> counts = new EnumMap<>(MediaKind.class);
		media.forEach(m -> counts.merge(m.kind(), 1, Integer::sum));
		List<String> parts = new ArrayList<>();
		counts.forEach((kind, count) -> parts.add(count + " " + switch (kind) {
			case IMAGE -> count == 1 ? "imagen" : "imágenes";
			case VIDEO -> count == 1 ? "video" : "videos";
			case AUDIO -> count == 1 ? "audio" : "audios";
		}));
		String note = "[Adjuntó " + String.join(", ", parts) + "]";
		return text.isEmpty() ? note : text + "\n" + note;
	}

}
