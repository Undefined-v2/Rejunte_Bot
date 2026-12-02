package com.undefinedv2.rejuntebot.recipe;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Una Receta.
 *
 * @param usedIngredients los Ingredientes (y Básicos de despensa) que usa, con cantidades
 * @param missingIngredients los Faltantes
 * @param healthyAlternative si es la Alternativa saludable de una Receta que el usuario pidió
 * explícitamente
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Recipe(String name, String description, Integer timeMinutes, String difficulty, Integer servings,
		List<String> usedIngredients, List<String> missingIngredients, List<String> steps,
		Boolean healthyAlternative) {

	public Recipe {
		usedIngredients = usedIngredients == null ? List.of() : List.copyOf(usedIngredients);
		missingIngredients = missingIngredients == null ? List.of() : List.copyOf(missingIngredients);
		steps = steps == null ? List.of() : List.copyOf(steps);
		healthyAlternative = Boolean.TRUE.equals(healthyAlternative);
	}

	public Recipe withMissingIngredients(List<String> newMissing) {
		return new Recipe(name, description, timeMinutes, difficulty, servings, usedIngredients, newMissing, steps,
				healthyAlternative);
	}

	public Recipe withHealthyAlternative(boolean value) {
		return new Recipe(name, description, timeMinutes, difficulty, servings, usedIngredients, missingIngredients,
				steps, value);
	}

}
