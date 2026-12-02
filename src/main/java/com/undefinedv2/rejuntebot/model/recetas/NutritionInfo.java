package com.undefinedv2.rejuntebot.model.recetas;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Información nutricional aproximada por porción de una Receta, e indicación sobre TACC (trigo,
 * avena, cebada y centeno).
 *
 * @param calories calorías aproximadas por porción (kcal)
 * @param carbsGrams gramos aproximados de carbohidratos por porción
 * @param proteinGrams gramos aproximados de proteína por porción
 * @param glutenFree {@code true} si la Receta es sin TACC, {@code false} si contiene TACC, o
 * {@code null} si no se pudo determinar
 * @param taccNote comentario corto en español sobre si la Receta es con o sin TACC
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NutritionInfo(Integer calories, Integer carbsGrams, Integer proteinGrams, Boolean glutenFree,
		String taccNote) {

	public NutritionInfo {
		calories = nonNegative(calories);
		carbsGrams = nonNegative(carbsGrams);
		proteinGrams = nonNegative(proteinGrams);
		taccNote = normalizeNote(taccNote, glutenFree);
	}

	@JsonIgnore
	public boolean isEmpty() {
		return calories == null && carbsGrams == null && proteinGrams == null && glutenFree == null && taccNote == null;
	}

	private static Integer nonNegative(Integer value) {
		return value != null && value >= 0 ? value : null;
	}

	private static String normalizeNote(String note, Boolean glutenFree) {
		if (note != null && !note.isBlank()) {
			return note.strip();
		}
		if (glutenFree == null) {
			return null;
		}
		return glutenFree ? "Sin TACC" : "Con TACC";
	}

}
