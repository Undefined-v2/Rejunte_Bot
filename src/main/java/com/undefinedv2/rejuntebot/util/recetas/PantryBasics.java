package com.undefinedv2.rejuntebot.util.recetas;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;

/**
 * Básicos de despensa: sal, pimienta, aceite y agua. Se dan por hechos, así que no pueden ser
 * Faltantes, pero el modelo a veces los pone igual. Se sacan acá, sin depender del prompt.
 *
 * <p>
 * La excepción es cuando el usuario habló de ese básico en la Conversación (por ejemplo, "no tengo
 * aceite"): ahí puede faltar de verdad, y se respeta lo que diga el modelo.
 */
public final class PantryBasics {

	private static final Pattern PANTRY_BASIC = Pattern
		.compile("^((\\d+([.,/]\\d+)?|una?|media|medio|1/2) )?"
				+ "((pizca|chorrito|chorro|poco|cucharada|cucharadita|taza|vaso|ml|cc|litro)s? de )?"
				+ "(?<basic>sal|pimienta|agua|aceite)( de (oliva|girasol))?( (y|o) (sal|pimienta))?( a gusto)?$");

	private PantryBasics() {
	}

	/**
	 * @param userText todo lo que escribió el usuario en la Conversación
	 */
	public static Reply removeFromMissing(Reply reply, String userText) {
		String said = normalize(userText);
		List<Recipe> recipes = reply.recipes()
			.stream()
			.map(r -> r.withMissingIngredients(
					r.missingIngredients().stream().filter(item -> !isAssumedBasic(item, said)).toList()))
			.toList();
		return reply.withRecipes(recipes);
	}

	private static final Pattern BASIC_WORD = Pattern.compile("\\b(sal|pimienta|agua|aceite)\\b");

	/** Si el texto nombra un Básico de despensa ("2 cucharadas de aceite", "sal y pimienta"). */
	public static boolean mentionsBasic(String item) {
		return BASIC_WORD.matcher(normalize(item)).find();
	}

	private static boolean isAssumedBasic(String item, String said) {
		Matcher matcher = PANTRY_BASIC.matcher(normalize(item));
		if (!matcher.matches()) {
			return false;
		}
		String basic = matcher.group("basic");
		return !Pattern.compile("\\b" + basic + "\\b").matcher(said).find();
	}

	static String normalize(String text) {
		return Normalizer.normalize(text.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.replaceAll("\\s+", " ");
	}

}
