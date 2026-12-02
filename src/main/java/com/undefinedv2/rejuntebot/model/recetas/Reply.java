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
 * con Recetas es {@code recipes} y sin Recetas es una Guía.
 *
 * @param ingredients los Ingredientes que el usuario tiene según la Conversación
 * @param uncertainIngredients los Ingredientes dudosos que hay que confirmar
 * @param webSearchQuery la consulta para buscar recetas reales en la web, armada por el modelo con
 * lo que entendió del pedido (texto, fotos, videos o audios); puede ser {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Reply(@JsonProperty(access = JsonProperty.Access.READ_ONLY) ReplyKind kind, List<String> ingredients,
		List<String> uncertainIngredients, List<Recipe> recipes, String message, String webSearchQuery) {

	public Reply {
		ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
		uncertainIngredients = uncertainIngredients == null ? List.of() : List.copyOf(uncertainIngredients);
		recipes = recipes == null || !uncertainIngredients.isEmpty() ? List.of() : List.copyOf(recipes);
		message = message == null ? "" : message;
		webSearchQuery = webSearchQuery == null || webSearchQuery.isBlank() ? null : webSearchQuery.strip();
		kind = !uncertainIngredients.isEmpty() ? ReplyKind.QUESTION
				: recipes.isEmpty() ? ReplyKind.GUIDE : ReplyKind.RECIPES;
	}

	public Reply(List<String> ingredients, List<String> uncertainIngredients, List<Recipe> recipes, String message) {
		this(null, ingredients, uncertainIngredients, recipes, message, null);
	}

	public Reply(List<String> ingredients, List<String> uncertainIngredients, List<Recipe> recipes, String message,
			String webSearchQuery) {
		this(null, ingredients, uncertainIngredients, recipes, message, webSearchQuery);
	}

	public static Reply guide(String message) {
		return new Reply(List.of(), List.of(), List.of(), message);
	}

	public Reply withIngredients(List<String> newIngredients) {
		return new Reply(newIngredients, uncertainIngredients, recipes, message, webSearchQuery);
	}

	public Reply withUncertainIngredients(List<String> newUncertain) {
		return new Reply(ingredients, newUncertain, recipes, message, webSearchQuery);
	}

	public Reply withRecipes(List<Recipe> newRecipes) {
		return new Reply(ingredients, uncertainIngredients, newRecipes, message, webSearchQuery);
	}

	public Reply withMessage(String newMessage) {
		return new Reply(ingredients, uncertainIngredients, recipes, newMessage, webSearchQuery);
	}

}
