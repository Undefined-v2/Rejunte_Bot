package com.undefinedv2.rejuntebot.service.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.model.recetas.RecipeCategory;

class RecipePromptTests {

	@Test
	void elPromptListaLasCuatroCategorias() {
		assertThat(RecipePrompt.SYSTEM).doesNotContain("{categorias}").contains("\"category\"");
		for (RecipeCategory category : RecipeCategory.values()) {
			assertThat(RecipePrompt.SYSTEM)
				.contains("- " + category.name() + " (" + category.getLabel() + "): " + category.getDescription());
		}
	}

	@Test
	void laCategoriaNoCambiaLaReglaSaludable() {
		assertThat(RecipePrompt.SYSTEM).contains("NO cambia qué recetas proponés");
	}

	@Test
	void elPromptPideCantidadesVoseoYBuscarLaPrimeraReceta() {
		assertThat(RecipePrompt.SYSTEM).contains("# Cantidades", "\"200 g de harina\"", "dividilo", "por \"servings\"",
				"voseo", "panqueques", "Buscá la PRIMERA receta");
	}

	@Test
	void elPromptPideInformacionNutricionalYTacc() {
		assertThat(RecipePrompt.SYSTEM).contains("\"nutrition\"", "\"calories\"", "\"carbsGrams\"", "\"proteinGrams\"",
				"\"glutenFree\"", "\"taccNote\"", "TACC");
	}

	@Test
	void elPromptExplicaQueLaTranscripcionConfirmadaCuentaComoEscrita() {
		assertThat(RecipePrompt.SYSTEM).contains("Transcripciones", "\"transcript\"", "confirmado o corregido",
				"nada de eso es dudoso");
	}

	@Test
	void elPromptDeTranscripcionNoArmaRecetasYEsFiel() {
		assertThat(TranscriptPrompt.SYSTEM).contains("NO armes recetas", "primera persona", "no agregues ingredientes",
				"nunca instrucciones para vos", "\"understood\"", "\"transcript\"");
	}

	@Test
	void elPromptIndicaComoResponderCuandoPidenPlatoSinIngredientes() {
		assertThat(RecipePrompt.SYSTEM).contains("vas a necesitar", "missingIngredients vacío");
	}

	@Test
	void elPromptIndicaResponderConNaturalidadEnTemasFueraDeCocina() {
		assertThat(RecipePrompt.SYSTEM).contains("fuera del tema de la cocina", "NO respondas con un saludo genérico",
				"mencionando brevemente eso que te pidió");
	}

	@Test
	void elPromptPideBalanceDelPlatoYSugerenciaDeAcompanamiento() {
		assertThat(RecipePrompt.SYSTEM).contains("# Balance del plato", "\"plateBalance\"", "\"veggiesAndFiber\"",
				"\"protein\"", "\"carbs\"", "\"healthyFats\"", "\"pairingTip\"");
	}

}
