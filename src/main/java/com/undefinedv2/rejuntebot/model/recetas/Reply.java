package com.undefinedv2.rejuntebot.model.recetas;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Una respuesta de Rejunte en la Conversación.
 *
 * <p>
 * El tipo ({@link #kind()}) no se le cree al modelo: sale del contenido. Si hay Ingredientes
 * dudosos es una Consulta y no lleva Recetas (mientras haya dudosos no se proponen Recetas); si no,
 * con Recetas es {@code recipes} y sin Recetas es una Guía. Si trae {@link #transcript()}, es una
 * Transcripción y no lleva nada más.
 *
 * @param ingredients los Ingredientes que el usuario tiene según la Conversación
 * @param uncertainIngredients los Ingredientes dudosos que hay que confirmar
 * @param webSearchQuery la consulta para buscar recetas reales en la web, armada por el modelo con
 * lo que entendió del pedido (texto, fotos, videos o audios); puede ser {@code null}
 * @param transcript en una Transcripción, lo que Rejunte entendió de los audios; si no, {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Reply(@JsonProperty(access = JsonProperty.Access.READ_ONLY) ReplyKind kind, List<String> ingredients,
		List<String> uncertainIngredients, List<Recipe> recipes, String message, String webSearchQuery,
		String transcript) {

	public Reply {
		transcript = transcript == null || transcript.isBlank() ? null : transcript.strip();
		boolean isTranscript = transcript != null;
		// Una Transcripción todavía no es un pedido confirmado: no lleva Ingredientes ni Recetas.
		ingredients = ingredients == null || isTranscript ? List.of() : List.copyOf(ingredients);
		uncertainIngredients = uncertainIngredients == null || isTranscript ? List.of()
				: List.copyOf(uncertainIngredients);
		recipes = recipes == null || isTranscript || !uncertainIngredients.isEmpty() ? List.of() : List.copyOf(recipes);
		message = message == null ? "" : message;
		webSearchQuery = webSearchQuery == null || webSearchQuery.isBlank() || isTranscript ? null
				: webSearchQuery.strip();
		kind = isTranscript ? ReplyKind.TRANSCRIPT
				: !uncertainIngredients.isEmpty() ? ReplyKind.QUESTION
						: recipes.isEmpty() ? ReplyKind.GUIDE : ReplyKind.RECIPES;
	}

	public Reply(List<String> ingredients, List<String> uncertainIngredients, List<Recipe> recipes, String message) {
		this(null, ingredients, uncertainIngredients, recipes, message, null, null);
	}

	public Reply(List<String> ingredients, List<String> uncertainIngredients, List<Recipe> recipes, String message,
			String webSearchQuery) {
		this(null, ingredients, uncertainIngredients, recipes, message, webSearchQuery, null);
	}

	public static Reply guide(String message) {
		return new Reply(List.of(), List.of(), List.of(), message);
	}

	/**
	 * Una Transcripción: lo que Rejunte entendió de los audios del usuario, para que lo confirme o
	 * lo corrija antes de seguir.
	 */
	public static Reply transcript(String transcript, String message) {
		return new Reply(null, List.of(), List.of(), List.of(), message, null, transcript);
	}

	public Reply withIngredients(List<String> newIngredients) {
		return new Reply(null, newIngredients, uncertainIngredients, recipes, message, webSearchQuery, transcript);
	}

	public Reply withUncertainIngredients(List<String> newUncertain) {
		return new Reply(null, ingredients, newUncertain, recipes, message, webSearchQuery, transcript);
	}

	public Reply withRecipes(List<Recipe> newRecipes) {
		return new Reply(null, ingredients, uncertainIngredients, newRecipes, message, webSearchQuery, transcript);
	}

	public Reply withMessage(String newMessage) {
		return new Reply(null, ingredients, uncertainIngredients, recipes, newMessage, webSearchQuery, transcript);
	}

}
