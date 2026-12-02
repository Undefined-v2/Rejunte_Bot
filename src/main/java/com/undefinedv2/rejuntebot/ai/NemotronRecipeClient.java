package com.undefinedv2.rejuntebot.ai;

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
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.undefinedv2.rejuntebot.media.MediaAttachment;
import com.undefinedv2.rejuntebot.recipe.ConversationTurn;
import com.undefinedv2.rejuntebot.recipe.RecipeAIClient;
import com.undefinedv2.rejuntebot.recipe.RecipeRequest;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestion;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestionParser;

/**
 * Pide recetas a Nemotron Omni por la API de NVIDIA ({@code POST /chat/completions}). El modelo
 * recibe texto, imágenes, video y audio en el mismo mensaje, así que los archivos van como data
 * URIs en base64 dentro del contenido del usuario.
 */
@Component
public class NemotronRecipeClient implements RecipeAIClient {

	private static final Logger log = LoggerFactory.getLogger(NemotronRecipeClient.class);

	private final RestClient restClient;

	private final NvidiaProperties properties;

	private final RecipeSuggestionParser parser;

	public NemotronRecipeClient(RestClient nvidiaRestClient, NvidiaProperties properties,
			RecipeSuggestionParser parser) {
		this.restClient = nvidiaRestClient;
		this.properties = properties;
		this.parser = parser;
	}

	@Override
	public RecipeSuggestion suggest(RecipeRequest request) {
		if (!properties.hasApiKey()) {
			throw new AiNotConfiguredException("Falta configurar NVIDIA_API_KEY.");
		}

		ChatCompletionResponse response;
		try {
			response = restClient.post()
				.uri("/chat/completions")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.body(buildBody(request))
				.retrieve()
				.body(ChatCompletionResponse.class);
		}
		catch (RestClientResponseException ex) {
			log.warn("NVIDIA respondió {}: {}", ex.getStatusCode(), ex.getResponseBodyAsString());
			throw new AiProviderException("El servicio de IA respondió con error " + ex.getStatusCode().value() + ".",
					ex);
		}
		catch (ResourceAccessException ex) {
			throw new AiProviderException("No se pudo conectar con el servicio de IA.", ex);
		}

		if (response == null || response.choices() == null || response.choices().isEmpty()) {
			throw new AiProviderException("El servicio de IA no devolvió ninguna respuesta.");
		}
		Choice choice = response.choices().getFirst();
		if ("length".equals(choice.finishReason())) {
			throw new AiProviderException("La respuesta de la IA quedó cortada (subí nvidia.max-tokens).");
		}
		String content = choice.message() == null ? null : choice.message().content();
		return parser.parse(content);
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
		body.put("stream", false);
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

	@JsonIgnoreProperties(ignoreUnknown = true)
	record ChatCompletionResponse(List<Choice> choices) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Choice(ResponseMessage message, @JsonProperty("finish_reason") String finishReason) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record ResponseMessage(String content) {
	}

}
