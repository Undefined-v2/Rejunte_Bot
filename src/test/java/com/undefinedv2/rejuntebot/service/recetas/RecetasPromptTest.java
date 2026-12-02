package com.undefinedv2.rejuntebot.service.recetas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.model.recetas.RecipeCategory;

class RecetasPromptTest {

	private final RecetasPrompt prompt = new RecetasPrompt();

	@Test
	void lasInstruccionesIncluyenLasCuatroCategorias() {
		String instrucciones = prompt.instrucciones();

		for (RecipeCategory categoria : RecipeCategory.values()) {
			assertThat(instrucciones).contains(categoria.name(), categoria.getLabel(), categoria.getDescription());
		}
	}

	@Test
	void lasInstruccionesIncluyenLosLimites() {
		assertThat(prompt.instrucciones()).contains("entre 2 y 3 recetas", "como máximo 2 ingredientes");
	}

	@Test
	void lasDescripcionesNoTienenFrasesPegadas() {
		for (RecipeCategory categoria : RecipeCategory.values()) {
			assertThat(categoria.getDescription()).doesNotContainPattern("\\.[A-ZÁÉÍÓÚa-záéíóú]");
		}
	}

	@Test
	void laEntradaListaLosIngredientesYMarcaLosDudosos() {
		assertThat(prompt.entrada(List.of("papa", "huevo"), List.of("cebolla"))).isEqualTo("""
				Ingredientes que tengo:
				- papa
				- huevo
				- cebolla [no seguro]""");
	}

	@Test
	void laEntradaIgnoraNombresVacios() {
		assertThat(prompt.entrada(List.of("arroz", " "), null)).isEqualTo("Ingredientes que tengo:\n- arroz");
	}

	@Test
	void laEntradaRechazaUnaListaVacia() {
		assertThatThrownBy(() -> prompt.entrada(List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
	}

}
