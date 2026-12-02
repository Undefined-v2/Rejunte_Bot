package com.undefinedv2.rejuntebot.recipe;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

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
		return withoutPantryBasics(suggestion);
	}

	/**
	 * Damos por hecho que el usuario tiene sal, pimienta, aceite y agua, pero el modelo a veces los
	 * pone igual como faltantes. Se sacan acá, sin depender del prompt.
	 */
	static RecipeSuggestion withoutPantryBasics(RecipeSuggestion suggestion) {
		List<Recipe> recipes = suggestion.recipes()
			.stream()
			.map(r -> new Recipe(r.name(), r.description(), r.timeMinutes(), r.difficulty(), r.servings(),
					r.usedIngredients(),
					r.missingIngredients().stream().filter(item -> !isPantryBasic(item)).toList(), r.steps()))
			.toList();
		return new RecipeSuggestion(suggestion.detectedIngredients(), recipes, suggestion.message());
	}

	private static final Pattern PANTRY_BASIC = Pattern
		.compile("^(una? )?((pizca|chorrito|chorro|poco|cucharada|cucharadita)s? de )?"
				+ "(sal|pimienta|agua|aceite( de (oliva|girasol))?)( (y|o) (sal|pimienta))?( a gusto)?$");

	static boolean isPantryBasic(String item) {
		String normalized = Normalizer.normalize(item.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.replaceAll("\\s+", " ");
		return PANTRY_BASIC.matcher(normalized).matches();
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
