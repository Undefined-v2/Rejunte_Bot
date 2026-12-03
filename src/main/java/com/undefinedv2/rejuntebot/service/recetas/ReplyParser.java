package com.undefinedv2.rejuntebot.service.recetas;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

	private static final Logger log = LoggerFactory.getLogger(ReplyParser.class);

	/** Un número o una palabra de cantidad: "2 huevos", "media taza", "una pizca", "sal a gusto". */
	private static final Pattern QUANTITY = Pattern.compile("\\d|½|¼|\\b(una?|medio|media|pizca|a gusto)\\b",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	/** Una cantidad con números al principio: "4 ", "200 g de ", "1 cucharadita de ", "1/2 taza de ". */
	private static final Pattern LEADING_QUANTITY = Pattern.compile(
			"^(\\d+([.,/]\\d+)?|½|¼)(\\s+|(?=(g|gr|grs|kg|ml|cc|l)\\b))"
					+ "((g|gr|grs|gramos?|kg|kilos?|ml|cc|l|litros?|cucharadas?|cucharaditas?"
					+ "|tazas?|pizcas?|unidad(es)?|paquetes?|latas?|dientes?|chorritos?|planchas?|fetas?)\\b\\.?\\s*)?"
					+ "(de\\s+)?",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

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
			if (!hasQuantities(recipe)) {
				// No se rechaza (la receta sirve igual), pero conviene saber cuánto pasa.
				log.warn("La IA devolvió la receta \"{}\" sin cantidades: {}", recipe.name(), recipe.usedIngredients());
			}
		}
		String message = output.message() == null ? "" : output.message().strip();
		List<String> ingredients = withoutQuantities(output.ingredients());
		List<String> uncertain = withoutQuantities(output.uncertainIngredients());
		// Si el modelo manda algo que no es texto, se ignora: no vale la pena perder la respuesta por eso.
		String webSearchQuery = output.webSearchQuery() instanceof String query ? query : null;

		if (!uncertain.isEmpty()) {
			// Mientras haya dudosos no se proponen Recetas. Si el modelo igual las armó, su mensaje
			// habla de ellas: se reemplaza por la pregunta.
			if (!recipes.isEmpty() || message.isEmpty()) {
				message = questionMessage(uncertain);
			}
			return new Parsed(new Reply(ingredients, uncertain, List.of(), message), false);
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
		return new Parsed(new Reply(ingredients, List.of(), recipes, message, webSearchQuery), alternativeMissing);
	}

	/**
	 * Los Ingredientes son lo que el usuario tiene, sin cantidades: el modelo a veces copia las de la
	 * receta ("4 huevos", "200 g de harina") y el usuario nunca dijo cuánto tiene. Se saca solo una
	 * cantidad con números; "medio limón" queda igual, porque puede ser lo que escribió el usuario.
	 */
	static List<String> withoutQuantities(List<String> names) {
		if (names == null) {
			return List.of();
		}
		return names.stream().filter(Objects::nonNull).map(name -> {
			String stripped = LEADING_QUANTITY.matcher(name.strip()).replaceFirst("").strip();
			return stripped.isEmpty() ? name.strip() : stripped;
		}).toList();
	}

	/** Si al menos la mitad de los ingredientes de la receta dicen cuánto llevan. */
	static boolean hasQuantities(Recipe recipe) {
		List<String> items = new ArrayList<>(recipe.usedIngredients());
		items.addAll(recipe.missingIngredients());
		if (items.isEmpty()) {
			return true;
		}
		long withQuantity = items.stream().filter(item -> QUANTITY.matcher(item).find()).count();
		return withQuantity * 2 >= items.size();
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

	public static String extractJsonObject(String content) {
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
