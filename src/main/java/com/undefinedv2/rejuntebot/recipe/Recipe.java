package com.undefinedv2.rejuntebot.recipe;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Recipe(String name, String description, Integer timeMinutes, String difficulty, Integer servings,
		List<String> usedIngredients, List<String> missingIngredients, List<String> steps) {

	public Recipe {
		usedIngredients = usedIngredients == null ? List.of() : List.copyOf(usedIngredients);
		missingIngredients = missingIngredients == null ? List.of() : List.copyOf(missingIngredients);
		steps = steps == null ? List.of() : List.copyOf(steps);
	}

}
