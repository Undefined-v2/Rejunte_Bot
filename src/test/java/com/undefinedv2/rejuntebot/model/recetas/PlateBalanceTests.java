package com.undefinedv2.rejuntebot.model.recetas;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class PlateBalanceTests {

	@Test
	void normalizaPairingTipYDetectaObjetoVacio() {
		PlateBalance conEspacios = new PlateBalance(true, true, false, true, "  Sumale arroz integral  ");
		assertThat(conEspacios.pairingTip()).isEqualTo("Sumale arroz integral");
		assertThat(conEspacios.isEmpty()).isFalse();

		PlateBalance tipEnBlanco = new PlateBalance(true, true, true, true, "   ");
		assertThat(tipEnBlanco.pairingTip()).isNull();
		assertThat(tipEnBlanco.isEmpty()).isFalse();

		PlateBalance vacio = new PlateBalance(null, null, null, null, "  ");
		assertThat(vacio.isEmpty()).isTrue();
	}

	@Test
	void recipeColapsaBalanceVacioANullYLoPreservaEnTransformaciones() {
		Recipe conVacio = new Recipe("Tortilla", null, 20, "fácil", 2, List.of("2 huevos"), List.of(),
				List.of("Batí"), false, RecipeCategory.HEALTHY, null,
				new PlateBalance(null, null, null, null, null));
		assertThat(conVacio.plateBalance()).isNull();

		PlateBalance balance = new PlateBalance(false, true, true, false,
				"Sumale un tomate cortado con aceite de oliva.");
		Recipe receta = new Recipe("Tortilla", null, 20, "fácil", 2, List.of("2 huevos"), List.of("1 cebolla"),
				List.of("Batí"), false, RecipeCategory.HEALTHY, null, balance);

		assertThat(receta.withMissingIngredients(List.of()).plateBalance()).isEqualTo(balance);
		assertThat(receta.withIngredients(List.of("2 huevos"), List.of()).plateBalance()).isEqualTo(balance);
		assertThat(receta.withHealthyAlternative(true).plateBalance()).isEqualTo(balance);
	}

	@Test
	void descartaPairingTipCuandoCubreLosCuatroPilares() {
		PlateBalance completo = new PlateBalance(true, true, true, true, "¡Plato súper completo!");
		assertThat(completo.pairingTip()).isNull();
	}

}
