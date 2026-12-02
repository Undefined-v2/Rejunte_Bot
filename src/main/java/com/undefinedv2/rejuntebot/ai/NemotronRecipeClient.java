package com.undefinedv2.rejuntebot.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.undefinedv2.rejuntebot.media.MediaAttachment;
import com.undefinedv2.rejuntebot.media.MediaKind;
import com.undefinedv2.rejuntebot.recipe.ChatProgress;
import com.undefinedv2.rejuntebot.recipe.ConversationTurn;
import com.undefinedv2.rejuntebot.recipe.ProgressListener;
import com.undefinedv2.rejuntebot.recipe.RecipeAIClient;
import com.undefinedv2.rejuntebot.recipe.RecipeRequest;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestion;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestionParser;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pide recetas a Nemotron Omni por la API de NVIDIA ({@code POST /chat/completions}). El modelo
 * recibe texto, imágenes, video y audio en el mismo mensaje, así que los archivos van como data
 * URIs en base64 dentro del contenido del usuario.
 *
 * <p>
 * La respuesta se pide en streaming (Server-Sent Events) para poder avisar el progreso mientras
 * el modelo escribe; al final se valida el JSON completo.
 */
@Component
public class NemotronRecipeClient implements RecipeAIClient {

	private static final Logger log = LoggerFactory.getLogger(NemotronRecipeClient.class);

	private final RestClient restClient;

	private final NvidiaProperties properties;

	private final RecipeSuggestionParser parser;

	private final JsonMapper jsonMapper;

	public NemotronRecipeClient(RestClient nvidiaRestClient, NvidiaProperties properties,
			RecipeSuggestionParser parser, JsonMapper jsonMapper) {
		this.restClient = nvidiaRestClient;
		this.properties = properties;
		this.parser = parser;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public RecipeSuggestion suggest(RecipeRequest request, ProgressListener listener) {
		if (!properties.hasApiKey()) {
			throw new AiNotConfiguredException("Falta configurar NVIDIA_API_KEY.");
		}
		listener.onProgress(new ChatProgress(ChatProgress.ANALYZING, analyzingMessage(request.media())));

		StreamResult result;
		try {
			result = restClient.post()
				.uri("/chat/completions")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.TEXT_EVENT_STREAM)
				.body(buildBody(request))
				.exchange((req, res) -> {
					if (res.getStatusCode().isError()) {
						String error = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
						log.warn("NVIDIA respondió {}: {}", res.getStatusCode(), error);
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
		return parser.parse(result.content());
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
		List<Map<String, Object>> messages = new ArrayList<>();
		// La API no acepta lista de partes en system ni assistant: van como texto plano.
		messages.add(Map.of("role", "system", "content", RecipePrompt.SYSTEM));
		for (ConversationTurn turn : request.history()) {
			String role = turn.role() == ConversationTurn.Role.USER ? "user" : "assistant";
			messages.add(Map.of("role", role, "content", turn.content()));
		}
		messages.add(Map.of("role", "user", "content", userContent(request)));

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", properties.model());
		body.put("messages", messages);
		body.put("max_tokens", properties.maxTokens());
		body.put("temperature", properties.temperature());
		body.put("stream", true);
		body.put("chat_template_kwargs", Map.of("enable_thinking", properties.enableThinking()));
		return body;
	}

	private static List<Map<String, Object>> userContent(RecipeRequest request) {
		List<Map<String, Object>> parts = new ArrayList<>();
		String text = request.text() == null || request.text().isBlank() ? RecipePrompt.DEFAULT_USER_TEXT
				: request.text();
		parts.add(Map.of("type", "text", "text", text));
		for (MediaAttachment media : request.media()) {
			String type = switch (media.kind()) {
				case IMAGE -> "image_url";
				case VIDEO -> "video_url";
				case AUDIO -> "audio_url";
			};
			parts.add(Map.of("type", type, type, Map.of("url", media.toDataUri())));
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

	record StreamResult(String content, String finishReason) {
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
