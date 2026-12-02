package com.undefinedv2.rejuntebot.service.tracker;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;

class ProgressListenerTests {

	private static final ChatProgress INGREDIENTS = new ChatProgress(ChatProgress.INGREDIENTS, "Ya tengo los ingredientes");

	private static final ChatProgress RECIPE_1 = new ChatProgress(ChatProgress.RECIPE, "Escribiendo la receta 1…");

	private static final ChatProgress RECIPE_2 = new ChatProgress(ChatProgress.RECIPE, "Escribiendo la receta 2…");

	private static final ChatProgress WAITING = new ChatProgress(ChatProgress.WAITING, "La IA está ocupada…");

	@Test
	void unaSegundaPasadaDeLaIaSoloMandaLosAvisosNuevos() {
		List<ChatProgress> shown = new ArrayList<>();
		ProgressListener listener = ProgressListener.withoutRepeats(shown::add);

		// Primera pasada: una receta. Segunda pasada (para sumar la alternativa saludable): dos.
		List.of(INGREDIENTS, RECIPE_1, INGREDIENTS, RECIPE_1, RECIPE_2).forEach(listener::onProgress);

		assertThat(shown).containsExactly(INGREDIENTS, RECIPE_1, RECIPE_2);
	}

	@Test
	void despuesDeUnaEsperaSeVuelveAMostrarElAvance() {
		List<ChatProgress> shown = new ArrayList<>();
		ProgressListener listener = ProgressListener.withoutRepeats(shown::add);

		List.of(INGREDIENTS, WAITING, WAITING, INGREDIENTS, RECIPE_1).forEach(listener::onProgress);

		assertThat(shown).containsExactly(INGREDIENTS, WAITING, WAITING, INGREDIENTS, RECIPE_1);
	}

}
