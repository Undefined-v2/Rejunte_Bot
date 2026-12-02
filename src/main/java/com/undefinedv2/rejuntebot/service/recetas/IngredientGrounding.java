package com.undefinedv2.rejuntebot.service.recetas;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.util.recetas.PantryBasics;

/**
 * Controla que los ingredientes detectados en un mensaje solo de texto los haya nombrado el
 * usuario. El modelo a veces los inventa (con "algo rápido con lo que hay en la heladera"
 * devuelve huevo, tomate, queso…) o toma como ingrediente palabras que no lo son ("hambre").
 *
 * <p>
 * Los ingredientes que no aparecen en lo que escribió el usuario (ni antes en la conversación) se
 * sacan. Si no queda ninguno, las recetas también están inventadas: se reemplaza la respuesta por
 * una guía para que mande sus ingredientes. Con imágenes, video o audio no se controla nada, porque
 * los ingredientes salen de ahí y no del texto.
 */
@Component
public class IngredientGrounding {

	static final String GUIDANCE_MESSAGE = "¡Dale, armemos algo rico y que te haga bien! Para eso necesito saber "
			+ "qué tenés. Escribime tus ingredientes, por ejemplo: \"huevos, tomate y espinaca\". "
			+ "También podés sacarle una foto a tu heladera o alacena, o mandarme un audio contándome.";

	/** Palabras que el modelo a veces devuelve como ingrediente y no lo son. */
	private static final Set<String> NOT_INGREDIENTS = Set.of("hambre", "algo", "comida", "receta", "recetas", "cena",
			"almuerzo", "desayuno", "merienda", "heladera", "alacena", "casa", "sano", "rapido", "liviano", "rico",
			"ingrediente", "ingredientes", "nada");

	/** Palabras que describen un ingrediente pero no lo identifican ("espinaca fresca"). */
	private static final Set<String> DESCRIPTORS = Set.of("de", "del", "con", "en", "sin", "y", "la", "el", "los",
			"las", "un", "una", "fresco", "fresca", "frescos", "frescas", "picado", "picada", "rallado", "rallada",
			"cocido", "cocida", "crudo", "cruda", "natural", "entero", "entera", "maduro", "madura", "grande",
			"chico", "chica", "lata", "polvo", "seco", "seca", "secos", "secas", "molido", "molida");

	/**
	 * Palabras frecuentes del texto del usuario que no son alimentos y que por la comparación por
	 * raíz podrían confundirse con uno ("que" con "queso", "pero" con "pera").
	 */
	private static final Set<String> COMMON_WORDS = Set.of("que", "con", "hay", "los", "las", "del", "una", "uno",
			"unos", "unas", "por", "para", "mas", "muy", "sin", "tengo", "tenes", "tiene", "quiero", "queres", "esto",
			"eso", "esta", "este", "estos", "estas", "como", "pero", "todo", "toda", "dale", "hola", "mis", "tus",
			"sus", "algo", "hoy", "ayer", "porque", "cual", "cuales", "cuando", "donde", "puedo", "podes", "hacer",
			"armame", "dame", "pasame", "gracias", "bien", "solo", "tambien", "otra", "otro", "poco", "mucho");

	/**
	 * @param knownText lo que escribió el usuario en este mensaje y en los anteriores, más los
	 * Ingredientes (y dudosos) que ya aparecían en respuestas anteriores (por ejemplo, de una foto)
	 */
	public Reply apply(String knownText, Reply suggestion) {
		return apply(knownText, suggestion, false);
	}

	/**
	 * Igual que {@link #apply(String, Reply)}, pero si el usuario pidió un plato concreto sin
	 * mencionar ingredientes ({@code explicitRequest}) y el modelo respondió con Recetas y sin
	 * inventar Ingredientes, conserva esas Recetas en vez de reemplazarlas por una Guía.
	 */
	public Reply apply(String knownText, Reply suggestion, boolean explicitRequest) {
		List<String> sourceWords = words(knownText).stream()
			.filter(w -> w.length() >= 3 && !COMMON_WORDS.contains(w))
			.toList();

		List<String> grounded = suggestion.ingredients()
			.stream()
			.filter(ingredient -> isGrounded(ingredient, sourceWords))
			.toList();

		if (grounded.isEmpty()) {
			if (explicitRequest && suggestion.ingredients().isEmpty() && !suggestion.recipes().isEmpty()) {
				return suggestion;
			}
			return Reply.guide(guidanceMessage(suggestion));
		}
		return suggestion.withIngredients(grounded);
	}

	/**
	 * Lo que una Receta dice que usa tiene que estar entre los Ingredientes (o ser un Básico de
	 * despensa). Cuando el usuario pide un plato que no puede hacer con lo que tiene ("roles de
	 * canela" con arroz y atún), el modelo a veces pone harina, huevo o leche como si los tuviera:
	 * esos pasan a Faltantes.
	 */
	public Reply moveUngroundedUsedToMissing(Reply reply) {
		List<String> have = words(String.join("\n", reply.ingredients())).stream()
			.filter(w -> w.length() >= 3 && !DESCRIPTORS.contains(w))
			.toList();
		List<Recipe> recipes = reply.recipes().stream().map(recipe -> {
			List<String> used = new ArrayList<>();
			List<String> missing = new ArrayList<>(recipe.missingIngredients());
			for (String item : recipe.usedIngredients()) {
				if (PantryBasics.mentionsBasic(item) || isGrounded(item, have)) {
					used.add(item);
				}
				else if (missing.stream().noneMatch(m -> m.equalsIgnoreCase(item))) {
					missing.add(item);
				}
			}
			return recipe.withIngredients(used, missing);
		}).toList();
		return reply.withRecipes(recipes);
	}

	/**
	 * Si el modelo ya devolvió una guía (sin recetas), se respeta su mensaje; si había armado
	 * recetas con ingredientes inventados, su mensaje habla de esas recetas y se usa el fijo.
	 */
	private static String guidanceMessage(Reply suggestion) {
		return suggestion.recipes().isEmpty() && !suggestion.message().isBlank() ? suggestion.message()
				: GUIDANCE_MESSAGE;
	}

	static boolean isGrounded(String ingredient, List<String> sourceWords) {
		List<String> keys = words(ingredient).stream()
			.filter(w -> w.length() >= 3 && !DESCRIPTORS.contains(w))
			.toList();
		if (keys.isEmpty() || keys.stream().allMatch(NOT_INGREDIENTS::contains)) {
			return false;
		}
		return keys.stream()
			.filter(k -> !NOT_INGREDIENTS.contains(k))
			.anyMatch(k -> sourceWords.stream().anyMatch(w -> sameRoot(k, w)));
	}

	/** Compara por raíz para aceptar plurales y diminutivos: huevo/huevos, limón/limones, nuez/nueces. */
	private static boolean sameRoot(String a, String b) {
		return b.startsWith(stem(a)) || a.startsWith(stem(b));
	}

	private static String stem(String word) {
		return word.substring(0, Math.min(word.length(), Math.max(3, word.length() - 2)));
	}

	private static List<String> words(String text) {
		String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "");
		return Arrays.stream(normalized.split("[^a-z]+")).filter(w -> !w.isEmpty()).toList();
	}

}
