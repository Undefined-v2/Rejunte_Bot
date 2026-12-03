package com.undefinedv2.rejuntebot.service.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.undefinedv2.rejuntebot.config.ai.NvidiaProperties;
import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.service.recetas.ReplyParser;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;
import com.undefinedv2.rejuntebot.service.tracker.StreamProgressTracker;
import com.undefinedv2.rejuntebot.util.recetas.ExplicitRequest;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pide recetas a Nemotron Omni por la API de NVIDIA ({@code POST /chat/completions}). El modelo
 * recibe texto, imágenes, video y audio en el mismo mensaje, así que los archivos van como data
 * URIs en base64 dentro del contenido del usuario.
 *
 * <p>
 * La respuesta se pide en streaming (Server-Sent Events) para poder avisar el progreso mientras
 * el modelo escribe; al final se valida el JSON completo. Si la API responde 429 (demasiados
 * pedidos), se espera y se reintenta.
 */
@Component
public class NemotronRecipeClient implements RecipeAIClient {

	private static final Logger log = LoggerFactory.getLogger(NemotronRecipeClient.class);

	private final RestClient restClient;

	private final NvidiaProperties properties;

	private final ReplyParser parser;

	private final JsonMapper jsonMapper;

	public NemotronRecipeClient(RestClient nvidiaRestClient, NvidiaProperties properties,
			ReplyParser parser, JsonMapper jsonMapper) {
		this.restClient = nvidiaRestClient;
		this.properties = properties;
		this.parser = parser;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public Reply suggest(RecipeRequest request, ProgressListener listener) {
		if (!properties.hasApiKey()) {
			throw new AiNotConfiguredException("Falta configurar NVIDIA_API_KEY.");
		}
		listener.onProgress(new ChatProgress(ChatProgress.ANALYZING, analyzingMessage(request.media())));

		ReplyParser.Parsed parsed = parser.parseDetailed(call(buildBody(request, null), listener));
		boolean couldBeExplicit = !request.media().isEmpty() || ExplicitRequest.hasMarkers(request.text());
		if (!parsed.alternativeMissing() || !couldBeExplicit) {
			return parsed.reply();
		}
		// El usuario pidió algo explícito y el modelo no sumó la Alternativa saludable: se le pide una
		// vez más. Si tampoco la agrega, queda la primera respuesta.
		log.debug("Falta la alternativa saludable; se pide de nuevo");
		ReplyParser.Parsed retry;
		try {
			retry = parser.parseDetailed(call(buildBody(request, RecipePrompt.ADD_HEALTHY_ALTERNATIVE), listener));
		}
		catch (AiBusyException ex) {
			log.warn("NVIDIA está saturada; queda la respuesta sin alternativa saludable");
			return parsed.reply();
		}
		return retry.alternativeMissing() ? parsed.reply() : retry.reply();
	}

	@Override
	public Transcript transcribe(RecipeRequest request, ProgressListener listener) {
		if (!properties.hasApiKey()) {
			throw new AiNotConfiguredException("Falta configurar NVIDIA_API_KEY.");
		}
		listener.onProgress(new ChatProgress(ChatProgress.ANALYZING, analyzingMessage(request.media())));
		return parseTranscript(call(buildTranscriptBody(request), listener));
	}

	/**
	 * Lee la Transcripción del modelo. Si el JSON no se puede leer, es un error de la IA; si no trae
	 * texto, es que no entendió el audio.
	 */
	Transcript parseTranscript(String content) {
		if (content == null || content.isBlank()) {
			throw new AiProviderException("La IA devolvió una respuesta vacía.");
		}
		TranscriptOutput output;
		try {
			output = jsonMapper.readValue(ReplyParser.extractJsonObject(content), TranscriptOutput.class);
		}
		catch (JacksonException ex) {
			throw new AiProviderException("La IA devolvió un JSON inválido.", ex);
		}
		String text = output.transcript() instanceof String s ? s : null;
		return new Transcript(text, !Boolean.FALSE.equals(output.understood()));
	}

	/** Hace el pedido y, si la API responde 429, espera y reintenta hasta {@code nvidia.max-retries} veces. */
	private String call(Map<String, Object> body, ProgressListener listener) {
		for (int attempt = 0;; attempt++) {
			try {
				return callOnce(body, listener);
			}
			catch (TooManyRequestsException ex) {
				Duration wait = ex.retryAfter != null ? ex.retryAfter
						: properties.retryWait().multipliedBy(1L << attempt);
				if (attempt >= properties.maxRetries() || wait.compareTo(properties.maxRetryWait()) > 0) {
					throw new AiBusyException("NVIDIA respondió 429 y no se pudo reintentar (intentos: " + (attempt + 1)
							+ ", espera: " + wait + ").");
				}
				log.warn("NVIDIA respondió 429; se reintenta en {}", wait);
				listener.onProgress(new ChatProgress(ChatProgress.WAITING, "La IA está ocupada, probamos de nuevo…"));
				pause(wait);
			}
		}
	}

	private static void pause(Duration wait) {
		try {
			Thread.sleep(wait);
		}
		catch (InterruptedException ex) {
			// El cliente cerró la conexión (ver ChatStreamer): no tiene sentido reintentar.
			Thread.currentThread().interrupt();
			throw new AiProviderException("Se canceló el pedido a la IA.", ex);
		}
	}

	private String callOnce(Map<String, Object> body, ProgressListener listener) {
		StreamResult result;
		try {
			result = restClient.post()
				.uri("/chat/completions")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.TEXT_EVENT_STREAM)
				.body(body)
				.exchange((req, res) -> {
					if (res.getStatusCode().isError()) {
						String error = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
						log.warn("NVIDIA respondió {}: {}", res.getStatusCode(), error);
						if (res.getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
							throw new TooManyRequestsException(
									retryAfter(res.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)));
						}
						throw new AiProviderException(
								"El servicio de IA respondió con error " + res.getStatusCode().value() + ".");
					}
					return readStream(res.getBody(), new StreamProgressTracker(listener));
				});
		}
		catch (ResourceAccessException ex) {
			throw new AiProviderException("No se pudo conectar con el servicio de IA.", ex);
		}

		if ("length".equals(result.finishReason())) {
			throw new AiProviderException("La respuesta de la IA quedó cortada (subí nvidia.max-tokens).");
		}
		log.debug("Respuesta del modelo: {}", result.content());
		return result.content();
	}

	/** Los segundos del header {@code Retry-After}, o {@code null} si no vino o no es un número. */
	private static Duration retryAfter(String header) {
		if (header == null || !header.strip().matches("\\d{1,9}")) {
			return null;
		}
		return Duration.ofSeconds(Long.parseLong(header.strip()));
	}

	private StreamResult readStream(InputStream body, StreamProgressTracker tracker) throws IOException {
		String finishReason = null;
		BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
		String line;
		while ((line = reader.readLine()) != null) {
			if (!line.startsWith("data:")) {
				continue;
			}
			String data = line.substring("data:".length()).strip();
			if (data.equals("[DONE]")) {
				break;
			}
			StreamChunk chunk;
			try {
				chunk = jsonMapper.readValue(data, StreamChunk.class);
			}
			catch (JacksonException ex) {
				throw new AiProviderException("El servicio de IA mandó un evento inválido.", ex);
			}
			if (chunk.error() != null) {
				log.warn("NVIDIA mandó un error en el stream: {}", data);
				throw new AiProviderException("El servicio de IA falló mientras respondía.");
			}
			if (chunk.choices() == null || chunk.choices().isEmpty()) {
				continue;
			}
			StreamChoice choice = chunk.choices().getFirst();
			Delta delta = choice.delta();
			if (delta != null) {
				if (hasText(delta.reasoning()) || hasText(delta.reasoningContent())) {
					tracker.onReasoning();
				}
				if (delta.content() != null && !delta.content().isEmpty()) {
					tracker.onContent(delta.content());
				}
			}
			if (choice.finishReason() != null) {
				finishReason = choice.finishReason();
			}
		}
		return new StreamResult(tracker.content(), finishReason);
	}

	Map<String, Object> buildBody(RecipeRequest request) {
		return buildBody(request, null);
	}

	/**
	 * @param extraInstruction indicación extra para este pedido; va en el turno del usuario porque la
	 * API no acepta mensajes system después del primero
	 */
	Map<String, Object> buildBody(RecipeRequest request, String extraInstruction) {
		List<Map<String, Object>> messages = new ArrayList<>();
		// La API no acepta lista de partes en system ni assistant: van como texto plano.
		messages.add(Map.of("role", "system", "content", RecipePrompt.SYSTEM));
		for (ConversationTurn turn : request.history()) {
			String role = turn.role() == ConversationTurn.Role.USER ? "user" : "assistant";
			messages.add(Map.of("role", role, "content", turn.content()));
		}
		messages.add(Map.of("role", "user", "content", userContent(request, extraInstruction)));

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", properties.model());
		body.put("messages", messages);
		body.put("max_tokens", properties.maxTokens());
		body.put("temperature", properties.temperature());
		body.put("stream", true);
		body.put("chat_template_kwargs", Map.of("enable_thinking", properties.enableThinking()));
		return body;
	}

	/**
	 * El pedido de Transcripción: sin historial (solo importa lo que dijo en este mensaje), con poca
	 * temperatura y sin razonamiento, porque la respuesta es corta.
	 */
	Map<String, Object> buildTranscriptBody(RecipeRequest request) {
		List<Map<String, Object>> parts = new ArrayList<>();
		String written = request.text() == null || request.text().isBlank()
				? "(El usuario no escribió nada: solo mandó audio.)"
				: "Texto que escribió el usuario junto con el audio: " + request.text();
		parts.add(Map.of("type", "text", "text", written));
		parts.addAll(mediaParts(request.media()));

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", properties.model());
		body.put("messages", List.of(Map.of("role", "system", "content", TranscriptPrompt.SYSTEM),
				Map.of("role", "user", "content", parts)));
		body.put("max_tokens", TranscriptPrompt.MAX_TOKENS);
		body.put("temperature", 0.0);
		body.put("stream", true);
		body.put("chat_template_kwargs", Map.of("enable_thinking", false));
		return body;
	}

	private static List<Map<String, Object>> userContent(RecipeRequest request, String extraInstruction) {
		List<Map<String, Object>> parts = new ArrayList<>();
		String text = request.text() == null || request.text().isBlank() ? RecipePrompt.DEFAULT_USER_TEXT
				: request.text();
		parts.add(Map.of("type", "text", "text", text));
		if (request.noQuestions()) {
			parts.add(Map.of("type", "text", "text", RecipePrompt.NO_QUESTIONS));
		}
		if (extraInstruction != null) {
			parts.add(Map.of("type", "text", "text", extraInstruction));
		}
		parts.addAll(mediaParts(request.media()));
		return parts;
	}

	private static List<Map<String, Object>> mediaParts(List<MediaAttachment> media) {
		List<Map<String, Object>> parts = new ArrayList<>();
		for (MediaAttachment attachment : media) {
			String type = switch (attachment.kind()) {
				case IMAGE -> "image_url";
				case VIDEO -> "video_url";
				case AUDIO -> "audio_url";
			};
			parts.add(Map.of("type", type, type, Map.of("url", attachment.toDataUri())));
		}
		return parts;
	}

	static String analyzingMessage(List<MediaAttachment> media) {
		boolean image = media.stream().anyMatch(m -> m.kind() == MediaKind.IMAGE);
		boolean video = media.stream().anyMatch(m -> m.kind() == MediaKind.VIDEO);
		boolean audio = media.stream().anyMatch(m -> m.kind() == MediaKind.AUDIO);
		if (video) {
			return "Mirando tu video…";
		}
		if (image && audio) {
			return "Mirando tus fotos y escuchando tu audio…";
		}
		if (image) {
			return media.size() == 1 ? "Mirando tu foto…" : "Mirando tus fotos…";
		}
		if (audio) {
			return "Escuchando tu audio…";
		}
		return "Leyendo tus ingredientes…";
	}

	private static boolean hasText(String s) {
		return s != null && !s.isEmpty();
	}

	/** La API respondió 429. No sale de esta clase: se reintenta o termina en {@link AiBusyException}. */
	private static final class TooManyRequestsException extends RuntimeException {

		private final transient Duration retryAfter;

		TooManyRequestsException(Duration retryAfter) {
			this.retryAfter = retryAfter;
		}

	}

	record StreamResult(String content, String finishReason) {
	}

	/** Lo que escribe el modelo en una Transcripción. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record TranscriptOutput(Boolean understood, Object transcript) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record StreamChunk(List<StreamChoice> choices, Object error) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record StreamChoice(Delta delta, @JsonProperty("finish_reason") String finishReason) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Delta(String content, String reasoning, @JsonProperty("reasoning_content") String reasoningContent) {
	}

}
