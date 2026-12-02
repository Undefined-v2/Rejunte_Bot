package com.undefinedv2.rejuntebot.chat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.undefinedv2.rejuntebot.media.MediaAttachment;
import com.undefinedv2.rejuntebot.media.MediaInspector;
import com.undefinedv2.rejuntebot.media.MediaKind;
import com.undefinedv2.rejuntebot.recipe.ConversationTurn;
import com.undefinedv2.rejuntebot.recipe.IngredientGrounding;
import com.undefinedv2.rejuntebot.recipe.ProgressListener;
import com.undefinedv2.rejuntebot.recipe.RecipeAIClient;
import com.undefinedv2.rejuntebot.recipe.RecipeRequest;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestion;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
@EnableConfigurationProperties(ChatProperties.class)
public class ChatService {

	private final RecipeAIClient aiClient;

	private final MediaInspector mediaInspector;

	private final ConversationStore conversationStore;

	private final ChatProperties properties;

	private final JsonMapper jsonMapper;

	private final IngredientGrounding grounding;

	public ChatService(RecipeAIClient aiClient, MediaInspector mediaInspector, ConversationStore conversationStore,
			ChatProperties properties, JsonMapper jsonMapper, IngredientGrounding grounding) {
		this.aiClient = aiClient;
		this.mediaInspector = mediaInspector;
		this.conversationStore = conversationStore;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.grounding = grounding;
	}

	public ChatResponse send(String conversationId, String text, List<MultipartFile> files) {
		return answer(prepare(conversationId, text, files), ProgressListener.NONE);
	}

	/**
	 * Valida el mensaje y lee los archivos. Se llama en el hilo del request: después de que termina
	 * el request, Spring borra los archivos subidos.
	 */
	public PreparedMessage prepare(String conversationId, String text, List<MultipartFile> files) {
		UUID id = resolveConversationId(conversationId);
		String cleanText = text == null ? "" : text.strip();
		List<MultipartFile> uploads = files == null ? List.of()
				: files.stream().filter(f -> f != null && !f.isEmpty()).toList();

		if (cleanText.isEmpty() && uploads.isEmpty()) {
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
		return new PreparedMessage(id, cleanText, List.copyOf(media));
	}

	/** Le pide las recetas a la IA y guarda el intercambio en el historial. */
	public ChatResponse answer(PreparedMessage message, ProgressListener listener) {
		List<ConversationTurn> history = conversationStore.history(message.conversationId());
		RecipeSuggestion suggestion = aiClient.suggest(new RecipeRequest(message.text(), message.media(), history),
				listener);
		if (message.media().isEmpty()) {
			suggestion = grounding.apply(knownText(message.text(), history), suggestion);
		}

		conversationStore.append(message.conversationId(),
				new ConversationTurn(ConversationTurn.Role.USER, describeUserTurn(message.text(), message.media())),
				new ConversationTurn(ConversationTurn.Role.ASSISTANT, jsonMapper.writeValueAsString(suggestion)));
		return ChatResponse.of(message.conversationId(), suggestion);
	}

	/**
	 * Texto contra el que se controlan los ingredientes: lo que escribió el usuario en toda la
	 * conversación y los ingredientes ya detectados en respuestas anteriores (que pueden venir de
	 * fotos o audios). No incluye las recetas ni los mensajes de la IA, para que un ingrediente que
	 * la IA sugirió no cuente como si el usuario lo tuviera.
	 */
	private String knownText(String text, List<ConversationTurn> history) {
		StringBuilder known = new StringBuilder(text);
		for (ConversationTurn turn : history) {
			if (turn.role() == ConversationTurn.Role.USER) {
				known.append('\n').append(turn.content());
			}
			else {
				try {
					RecipeSuggestion previous = jsonMapper.readValue(turn.content(), RecipeSuggestion.class);
					previous.detectedIngredients().forEach(i -> known.append('\n').append(i));
				}
				catch (JacksonException ignored) {
					// Turno viejo con otro formato: no aporta ingredientes.
				}
			}
		}
		return known.toString();
	}

	public record PreparedMessage(UUID conversationId, String text, List<MediaAttachment> media) {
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
	 * (detectedIngredients).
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
