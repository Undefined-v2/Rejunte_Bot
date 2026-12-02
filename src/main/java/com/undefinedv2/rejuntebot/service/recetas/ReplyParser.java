package com.undefinedv2.rejuntebot.service.recetas;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Convierte el texto que devuelve el modelo en un {@link Reply} y corrige lo que el modelo suele
 * hacer mal sin depender del prompt. Tolera lo que los modelos agregan alrededor del JSON: bloques
 * de razonamiento ({@code </think>}), cercos de Markdown o texto antes y después.
 */
@Component
public class ReplyParser {

	private final JsonMapper jsonMapper;

	public ReplyParser(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	public Reply parse(String content) {
		return parseDetailed(content).reply();
	}

	/**
	 * Como {@link #parse}, pero informa además si el modelo dijo que el usuario hizo un pedido
	 * explícito y no agregó la Alternativa saludable, para que se le pueda pedir de nuevo.
	 */
	public Parsed parseDetailed(String content) {
		if (content == null || content.isBlank()) {
			throw new AiProviderException("La IA devolvió una respuesta vacía.");
		}
		ModelOutput output;
		try {
			output = jsonMapper.readValue(extractJsonObject(content), ModelOutput.class);
		}
		catch (JacksonException ex) {
			throw new AiProviderException("La IA devolvió un JSON inválido.", ex);
		}
		List<Recipe> recipes = output.recipes() == null ? List.of() : output.recipes();
		for (Recipe recipe : recipes) {
			if (recipe.name() == null || recipe.name().isBlank() || recipe.steps().isEmpty()) {
				throw new AiProviderException("La IA devolvió una receta sin nombre o sin pasos.");
			}
		}
		String message = output.message() == null ? "" : output.message().strip();
		List<String> uncertain = output.uncertainIngredients() == null ? List.of() : output.uncertainIngredients();
		// Si el modelo manda algo que no es texto, se ignora: no vale la pena perder la respuesta por eso.
		String webSearchQuery = output.webSearchQuery() instanceof String query ? query : null;

		if (!uncertain.isEmpty()) {
			// Mientras haya dudosos no se proponen Recetas. Si el modelo igual las armó, su mensaje
			// habla de ellas: se reemplaza por la pregunta.
			if (!recipes.isEmpty() || message.isEmpty()) {
				message = questionMessage(uncertain);
			}
			return new Parsed(new Reply(output.ingredients(), uncertain, List.of(), message), false);
		}
		if (recipes.isEmpty() && message.isEmpty()) {
			throw new AiProviderException("La IA no devolvió recetas ni un mensaje.");
		}
		// Sin pedido explícito no hay Alternativa saludable: todas las Recetas son la opción nutritiva.
		if (Boolean.FALSE.equals(output.explicitRequest())) {
			recipes = recipes.stream().map(r -> r.withHealthyAlternative(false)).toList();
		}
		recipes = onlyValidAlternatives(recipes);
		boolean alternativeMissing = Boolean.TRUE.equals(output.explicitRequest()) && !recipes.isEmpty()
				&& recipes.stream().noneMatch(Recipe::healthyAlternative);
		return new Parsed(new Reply(output.ingredients(), List.of(), recipes, message, webSearchQuery), alternativeMissing);
	}

	/**
	 * @param alternativeMissing el usuario pidió algo explícito y el modelo no agregó la Alternativa
	 * saludable
	 */
	public record Parsed(Reply reply, boolean alternativeMissing) {
	}

	/**
	 * Una Alternativa saludable solo existe después de la Receta que el usuario pidió: si el modelo
	 * marca una sin que antes haya una receta común, se desmarca.
	 */
	static List<Recipe> onlyValidAlternatives(List<Recipe> recipes) {
		List<Recipe> result = new ArrayList<>();
		boolean requestedSeen = false;
		for (Recipe recipe : recipes) {
			if (recipe.healthyAlternative() && !requestedSeen) {
				recipe = recipe.withHealthyAlternative(false);
			}
			requestedSeen |= !recipe.healthyAlternative();
			result.add(recipe);
		}
		return result;
	}

	static String questionMessage(List<String> uncertain) {
		String items = uncertain.size() == 1 ? uncertain.getFirst()
				: String.join(", ", uncertain.subList(0, uncertain.size() - 1)) + " y " + uncertain.getLast();
		return "Antes de armarte las recetas, confirmame una cosa: ¿lo que se ve es " + items
				+ "? Decime sí o no, o contame qué es.";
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

	/** Lo que escribe el modelo. El {@code kind} que manda se ignora: {@link Reply} lo deduce. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record ModelOutput(Boolean explicitRequest, List<String> ingredients, List<String> uncertainIngredients,
			List<Recipe> recipes, String message, Object webSearchQuery) {
	}

}
