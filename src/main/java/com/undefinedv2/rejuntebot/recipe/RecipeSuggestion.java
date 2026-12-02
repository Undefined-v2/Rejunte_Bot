package com.undefinedv2.rejuntebot.recipe;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Lo que devuelve la IA: ingredientes detectados, recetas y un mensaje para el usuario. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RecipeSuggestion(List<String> detectedIngredients, List<Recipe> recipes, String message) {

	public RecipeSuggestion {
		detectedIngredients = detectedIngredients == null ? List.of() : List.copyOf(detectedIngredients);
		recipes = recipes == null ? List.of() : List.copyOf(recipes);
		message = message == null ? "" : message;
	}

}
