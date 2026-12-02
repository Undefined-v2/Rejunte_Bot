package com.undefinedv2.rejuntebot.recipe;

public interface RecipeAIClient {

	/** Le pide recetas a la IA y devuelve la respuesta ya validada. */
	RecipeSuggestion suggest(RecipeRequest request);

}
