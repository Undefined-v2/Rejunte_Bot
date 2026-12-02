package com.undefinedv2.rejuntebot.chat;

import java.util.List;
import java.util.UUID;

import com.undefinedv2.rejuntebot.recipe.Recipe;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestion;

public record ChatResponse(UUID conversationId, String message, List<String> detectedIngredients,
		List<Recipe> recipes) {

	static ChatResponse of(UUID conversationId, RecipeSuggestion suggestion) {
		return new ChatResponse(conversationId, suggestion.message(), suggestion.detectedIngredients(),
				suggestion.recipes());
	}

}
