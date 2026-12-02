package com.undefinedv2.rejuntebot.recetas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.ingredientes.Confianza;
import com.undefinedv2.rejuntebot.ingredientes.Ingrediente;
import com.undefinedv2.rejuntebot.ingredientes.ListaIngredientes;

import tools.jackson.databind.json.JsonMapper;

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
	void laEntradaListaLosIngredientesDelJsonDeEjemplo() throws Exception {
		InputStream json = getClass().getResourceAsStream("/ingredientes/heladera.json");
		ListaIngredientes lista = JsonMapper.builder().build().readValue(json, ListaIngredientes.class);

		assertThat(prompt.entrada(lista)).isEqualTo("""
				Ingredientes que tengo:
				- papa (4 unidades)
				- huevo (6 unidades)
				- cebolla (1 unidad) [no seguro]""");
	}

	@Test
	void laEntradaOmiteLaCantidadSiNoViene() {
		ListaIngredientes lista = new ListaIngredientes(List.of(new Ingrediente("arroz", null, Confianza.SEGURO)));

		assertThat(prompt.entrada(lista)).endsWith("- arroz");
	}

	@Test
	void laEntradaRechazaUnaListaVacia() {
		assertThatThrownBy(() -> prompt.entrada(new ListaIngredientes(List.of())))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
