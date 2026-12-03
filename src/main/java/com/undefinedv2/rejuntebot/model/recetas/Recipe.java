package com.undefinedv2.rejuntebot.model.recetas;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Una Receta.
 *
 * @param usedIngredients los Ingredientes (y Básicos de despensa) que usa, con cantidades
 * @param missingIngredients los Faltantes
 * @param healthyAlternative si es la Alternativa saludable de una Receta que el usuario pidió
 * explícitamente
 * @param category la Categoría que la describe. Solo etiqueta: no cambia qué Recetas se proponen. Si
 * el modelo no la manda o manda una que no existe, se deduce del tiempo ({@link #fallbackCategory})
 * @param nutrition información nutricional aproximada por porción y detalle sobre TACC; puede ser
 * {@code null} si el modelo no la informó
 * @param plateBalance balance del plato (pilares nutricionales cubiertos y sugerencia breve de
 * acompañamiento); puede ser {@code null} si el modelo no lo informó
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Recipe(String name, String description, Integer timeMinutes, String difficulty, Integer servings,
		List<String> usedIngredients, List<String> missingIngredients, List<String> steps,
		Boolean healthyAlternative, RecipeCategory category, NutritionInfo nutrition, PlateBalance plateBalance) {

	public Recipe {
		usedIngredients = usedIngredients == null ? List.of() : List.copyOf(usedIngredients);
		missingIngredients = missingIngredients == null ? List.of() : List.copyOf(missingIngredients);
		steps = steps == null ? List.of() : List.copyOf(steps);
		healthyAlternative = Boolean.TRUE.equals(healthyAlternative);
		category = category == null ? fallbackCategory(timeMinutes) : category;
		nutrition = nutrition != null && nutrition.isEmpty() ? null : nutrition;
		plateBalance = plateBalance != null && plateBalance.isEmpty() ? null : plateBalance;
	}

	/** Texto de la Categoría para mostrar, así el frontend no tiene que traducirla. */
	@JsonProperty("categoryLabel")
	public String categoryLabel() {
		return category.getLabel();
	}

	/**
	 * La Categoría cuando el modelo no manda una válida: Rápida si tarda 20 minutos o menos, si no
	 * Saludable (por defecto las Recetas son la opción nutritiva).
	 */
	static RecipeCategory fallbackCategory(Integer timeMinutes) {
		return timeMinutes != null && timeMinutes <= 20 ? RecipeCategory.QUICK : RecipeCategory.HEALTHY;
	}

	public Recipe withMissingIngredients(List<String> newMissing) {
		return new Recipe(name, description, timeMinutes, difficulty, servings, usedIngredients, newMissing, steps,
				healthyAlternative, category, nutrition, plateBalance);
	}

	public Recipe withIngredients(List<String> newUsed, List<String> newMissing) {
		return new Recipe(name, description, timeMinutes, difficulty, servings, newUsed, newMissing, steps,
				healthyAlternative, category, nutrition, plateBalance);
	}

	public Recipe withHealthyAlternative(boolean value) {
		return new Recipe(name, description, timeMinutes, difficulty, servings, usedIngredients, missingIngredients,
				steps, value, category, nutrition, plateBalance);
	}

}
