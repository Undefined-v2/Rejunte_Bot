package com.undefinedv2.rejuntebot.service.recetas;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;

class IngredientGroundingTests {

	private final IngredientGrounding grounding = new IngredientGrounding();

	private static Reply suggestion(List<String> detected) {
		return new Reply(detected, List.of(),
				List.of(new Recipe("Tortilla", null, 20, "fácil", 2, List.of(), List.of(), List.of("Batir", "Cocinar"),
						false, null, null, null)),
				"¡Te armé una tortilla!");
	}

	@Test
	void ingredientesInventadosSeReemplazanPorUnaGuia() {
		Reply result = grounding.apply("Algo rápido con lo que hay en la heladera",
				suggestion(List.of("huevo", "leche", "queso", "tomate")));

		assertThat(result.ingredients()).isEmpty();
		assertThat(result.recipes()).isEmpty();
		assertThat(result.message()).isEqualTo(IngredientGrounding.GUIDANCE_MESSAGE);
	}

	@Test
	void palabrasQueNoSonIngredientesNoCuentan() {
		Reply modelGuidance = new Reply(List.of("hambre"), List.of(), List.of(),
				"Contame qué tenés y te armo algo sano.");

		Reply result = grounding.apply("tengo hambre, armame algo sano", modelGuidance);

		assertThat(result.ingredients()).isEmpty();
		// Si el modelo ya había respondido con una guía, se respeta su mensaje.
		assertThat(result.message()).isEqualTo("Contame qué tenés y te armo algo sano.");
	}

	@Test
	void aceptaPluralesTildesYDescriptores() {
		Reply result = grounding.apply("tengo Huevos, un limón, NUECES y espinaca",
				suggestion(List.of("huevo", "limones", "nuez", "espinaca fresca", "champiñón")));

		assertThat(result.ingredients()).containsExactly("huevo", "limones", "nuez", "espinaca fresca");
		assertThat(result.recipes()).hasSize(1);
		assertThat(result.message()).isEqualTo("¡Te armé una tortilla!");
	}

	@Test
	void usaLoQueYaSeSabiaDeLaConversacion() {
		// La foto de antes detectó zapallo; ahora el usuario solo dice "algo sin horno".
		Reply result = grounding.apply("algo sin horno\nzapallo\narroz", suggestion(List.of("zapallo")));

		assertThat(result.ingredients()).containsExactly("zapallo");
		assertThat(result.recipes()).hasSize(1);
	}

	@Test
	void pedidoExplicitoSinIngredientesConservaLasRecetas() {
		Reply result = grounding.apply("dame una receta para hacer pizza", suggestion(List.of()), true);

		assertThat(result.ingredients()).isEmpty();
		assertThat(result.recipes()).hasSize(1);
	}

}
