package com.undefinedv2.rejuntebot.service.ai;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import com.undefinedv2.rejuntebot.config.ai.GeminiProperties;
import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transcribe los audios con Gemini, por su API compatible con OpenAI ({@code POST /chat/completions}).
 * Los audios van como partes {@code input_audio} en base64 y la respuesta se pide como JSON con un
 * esquema ({@code response_format}), sin streaming: es una o dos oraciones.
 *
 * <p>
 * Si la API responde 429, se espera y se reintenta hasta {@code gemini.max-retries} veces. Cualquier
 * otra falla es una {@link AiProviderException}, para que {@link FallbackAudioTranscriber} pase a
 * Nemotron.
 */
@Component
public class GeminiAudioTranscriber {

	private static final Logger log = LoggerFactory.getLogger(GeminiAudioTranscriber.class);

	/** El esquema de la respuesta: el mismo JSON que pide {@link TranscriptPrompt#SYSTEM}. */
	private static final Map<String, Object> RESPONSE_FORMAT = Map.of("type", "json_schema", "json_schema",
			Map.of("name", "transcript", "strict", true, "schema",
					Map.of("type", "object", "properties",
							Map.of("understood", Map.of("type", "boolean"), "transcript", Map.of("type", "string")),
							"required", List.of("understood", "transcript"), "additionalProperties", false)));

	private final RestClient restClient;

	private final GeminiProperties properties;

	private final JsonMapper jsonMapper;

	public GeminiAudioTranscriber(RestClient geminiRestClient, GeminiProperties properties, JsonMapper jsonMapper) {
		this.restClient = geminiRestClient;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	public boolean isConfigured() {
		return properties.hasApiKey();
	}

	public Transcript transcribe(RecipeRequest request, ProgressListener listener) {
		if (!isConfigured()) {
			throw new AiNotConfiguredException("Falta configurar GEMINI_API_KEY.");
		}
		listener.onProgress(new ChatProgress(ChatProgress.ANALYZING, "Escuchando tu audio…"));
		Map<String, Object> body = buildBody(request);
		for (int attempt = 0;; attempt++) {
			try {
				return TranscriptPrompt.parse(jsonMapper, callOnce(body));
			}
			catch (TooManyRequestsException ex) {
				Duration wait = ex.retryAfter != null ? ex.retryAfter : properties.retryWait();
				if (attempt >= properties.maxRetries()) {
					throw new AiBusyException("Gemini respondió 429 y no se pudo reintentar.");
				}
				log.warn("Gemini respondió 429; se reintenta en {}", wait);
				pause(wait);
			}
		}
	}

	Map<String, Object> buildBody(RecipeRequest request) {
		List<Map<String, Object>> parts = new ArrayList<>();
		parts.add(Map.of("type", "text", "text", TranscriptPrompt.userText(request.text())));
		for (MediaAttachment media : request.media()) {
			if (media.kind() == MediaKind.AUDIO) {
				parts.add(Map.of("type", "input_audio", "input_audio",
						Map.of("data", media.toBase64(), "format", audioFormat(media.mimeType()))));
			}
		}

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", properties.model());
		body.put("messages", List.of(Map.of("role", "system", "content", TranscriptPrompt.SYSTEM),
				Map.of("role", "user", "content", parts)));
		body.put("max_tokens", properties.maxTokens());
		body.put("temperature", 0.0);
		body.put("response_format", RESPONSE_FORMAT);
		if (properties.reasoningEffort() != null && !properties.reasoningEffort().isBlank()) {
			body.put("reasoning_effort", properties.reasoningEffort().strip());
		}
		return body;
	}

	/** El {@code format} de {@code input_audio}: "wav", "mp3" o "flac" según el tipo del archivo. */
	static String audioFormat(String mimeType) {
		String subtype = mimeType.substring(mimeType.indexOf('/') + 1).toLowerCase(Locale.ROOT);
		return switch (subtype) {
			case "mpeg", "mp3" -> "mp3";
			case "wav", "x-wav", "wave", "vnd.wave" -> "wav";
			case "flac", "x-flac" -> "flac";
			default -> subtype;
		};
	}

	private String callOnce(Map<String, Object> body) {
		CompletionResponse response;
		try {
			response = restClient.post()
				.uri("/chat/completions")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange((req, res) -> {
					if (res.getStatusCode().isError()) {
						int status = res.getStatusCode().value();
						String error = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
						if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
							log.warn("Gemini respondió 429: {}", error);
							throw new TooManyRequestsException(
									retryAfter(res.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)));
						}
						if (status == 400 || status == 401 || status == 403 || status == 404) {
							// Casi siempre es configuración: clave inválida o modelo que no existe.
							log.error("Gemini respondió {} (revisá GEMINI_API_KEY y GEMINI_MODEL): {}", status, error);
						}
						else {
							log.warn("Gemini respondió {}: {}", status, error);
						}
						throw new AiProviderException("Gemini respondió con error " + status + ".");
					}
					return jsonMapper.readValue(res.getBody(), CompletionResponse.class);
				});
		}
		catch (ResourceAccessException ex) {
			throw new AiProviderException("No se pudo conectar con Gemini.", ex);
		}
		catch (JacksonException ex) {
			throw new AiProviderException("Gemini mandó una respuesta inválida.", ex);
		}

		if (response == null || response.choices() == null || response.choices().isEmpty()) {
			throw new AiProviderException("Gemini no devolvió ninguna respuesta.");
		}
		Choice choice = response.choices().getFirst();
		if ("length".equals(choice.finishReason())) {
			throw new AiProviderException("La respuesta de Gemini quedó cortada (subí gemini.max-tokens).");
		}
		String content = choice.message() == null ? null : choice.message().content();
		log.debug("Transcripción de Gemini: {}", content);
		return content;
	}

	private static void pause(Duration wait) {
		try {
			Thread.sleep(wait);
		}
		catch (InterruptedException ex) {
			// El cliente cerró la conexión: no tiene sentido reintentar.
			Thread.currentThread().interrupt();
			throw new AiProviderException("Se canceló el pedido a Gemini.", ex);
		}
	}

	/** Los segundos del header {@code Retry-After}, o {@code null} si no vino o no es un número. */
	private static Duration retryAfter(String header) {
		if (header == null || !header.strip().matches("\\d{1,9}")) {
			return null;
		}
		return Duration.ofSeconds(Long.parseLong(header.strip()));
	}

	/** La API respondió 429. No sale de esta clase: se reintenta o termina en {@link AiBusyException}. */
	private static final class TooManyRequestsException extends RuntimeException {

		private final transient Duration retryAfter;

		TooManyRequestsException(Duration retryAfter) {
			this.retryAfter = retryAfter;
		}

	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record CompletionResponse(List<Choice> choices) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Choice(Message message, @JsonProperty("finish_reason") String finishReason) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Message(String content) {
	}

}
