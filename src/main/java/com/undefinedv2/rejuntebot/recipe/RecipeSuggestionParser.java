package com.undefinedv2.rejuntebot.recipe;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.ai.AiProviderException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Convierte el texto que devuelve el modelo en un {@link RecipeSuggestion}. Tolera lo que los
 * modelos suelen agregar alrededor del JSON: bloques de razonamiento ({@code </think>}), cercos
 * de Markdown o texto antes y después.
 */
@Component
public class RecipeSuggestionParser {

	private final JsonMapper jsonMapper;

	public RecipeSuggestionParser(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	public RecipeSuggestion parse(String content) {
		if (content == null || content.isBlank()) {
			throw new AiProviderException("La IA devolvió una respuesta vacía.");
		}
		String json = extractJsonObject(content);
		RecipeSuggestion suggestion;
		try {
			suggestion = jsonMapper.readValue(json, RecipeSuggestion.class);
		}
		catch (JacksonException ex) {
			throw new AiProviderException("La IA devolvió un JSON inválido.", ex);
		}
		for (Recipe recipe : suggestion.recipes()) {
			if (recipe.name() == null || recipe.name().isBlank() || recipe.steps().isEmpty()) {
				throw new AiProviderException("La IA devolvió una receta sin nombre o sin pasos.");
			}
		}
		if (suggestion.recipes().isEmpty() && suggestion.message().isBlank()) {
			throw new AiProviderException("La IA no devolvió recetas ni un mensaje.");
		}
		return suggestion;
	}

	static String extractJsonObject(String content) {
		String text = content;
		int thinkEnd = text.lastIndexOf("</think>");
		if (thinkEnd >= 0) {
			text = text.substring(thinkEnd + "</think>".length());
		}
		int start = text.indexOf('{');
		int end = text.lastIndexOf('}');
		if (start < 0 || end <= start) {
			throw new AiProviderException("La IA no devolvió un objeto JSON.");
		}
		return text.substring(start, end + 1);
	}

}
