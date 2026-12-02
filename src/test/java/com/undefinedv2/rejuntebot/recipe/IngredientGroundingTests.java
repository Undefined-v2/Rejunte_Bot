package com.undefinedv2.rejuntebot.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class IngredientGroundingTests {

	private final IngredientGrounding grounding = new IngredientGrounding();

	private static RecipeSuggestion suggestion(List<String> detected) {
		return new RecipeSuggestion(detected,
				List.of(new Recipe("Tortilla", null, 20, "fácil", 2, List.of(), List.of(), List.of("Batir", "Cocinar"))),
				"¡Te armé una tortilla!");
	}

	@Test
	void ingredientesInventadosSeReemplazanPorUnaGuia() {
		RecipeSuggestion result = grounding.apply("Algo rápido con lo que hay en la heladera",
				suggestion(List.of("huevo", "leche", "queso", "tomate")));

		assertThat(result.detectedIngredients()).isEmpty();
		assertThat(result.recipes()).isEmpty();
		assertThat(result.message()).isEqualTo(IngredientGrounding.GUIDANCE_MESSAGE);
	}

	@Test
	void palabrasQueNoSonIngredientesNoCuentan() {
		RecipeSuggestion modelGuidance = new RecipeSuggestion(List.of("hambre"), List.of(),
				"Contame qué tenés y te armo algo sano.");

		RecipeSuggestion result = grounding.apply("tengo hambre, armame algo sano", modelGuidance);

		assertThat(result.detectedIngredients()).isEmpty();
		// Si el modelo ya había respondido con una guía, se respeta su mensaje.
		assertThat(result.message()).isEqualTo("Contame qué tenés y te armo algo sano.");
	}

	@Test
	void aceptaPluralesTildesYDescriptores() {
		RecipeSuggestion result = grounding.apply("tengo Huevos, un limón, NUECES y espinaca",
				suggestion(List.of("huevo", "limones", "nuez", "espinaca fresca", "champiñón")));

		assertThat(result.detectedIngredients()).containsExactly("huevo", "limones", "nuez", "espinaca fresca");
		assertThat(result.recipes()).hasSize(1);
		assertThat(result.message()).isEqualTo("¡Te armé una tortilla!");
	}

	@Test
	void usaLoQueYaSeSabiaDeLaConversacion() {
		// La foto de antes detectó zapallo; ahora el usuario solo dice "algo sin horno".
		RecipeSuggestion result = grounding.apply("algo sin horno\nzapallo\narroz", suggestion(List.of("zapallo")));

		assertThat(result.detectedIngredients()).containsExactly("zapallo");
		assertThat(result.recipes()).hasSize(1);
	}

}
