package com.undefinedv2.rejuntebot.recipe;

public interface RecipeAIClient {

	/**
	 * Le pide recetas a la IA y devuelve la respuesta ya validada, avisando el progreso a
	 * {@code listener} mientras tanto.
	 */
	RecipeSuggestion suggest(RecipeRequest request, ProgressListener listener);

	default RecipeSuggestion suggest(RecipeRequest request) {
		return suggest(request, ProgressListener.NONE);
	}

}
