package com.undefinedv2.rejuntebot.service.tracker;

import java.util.HashSet;
import java.util.Set;

import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.service.ai.RecipeAIClient;

/**
 * Recibe los avisos de progreso. Si tira una excepción (por ejemplo, porque el usuario cerró la
 * conexión), se corta el pedido a la IA y la excepción sale de {@link RecipeAIClient#suggest}.
 */
@FunctionalInterface
public interface ProgressListener {

	ProgressListener NONE = progress -> {
	};

	void onProgress(ChatProgress progress);

	/**
	 * El mismo listener, pero sin avisos repetidos. Cuando se le vuelve a pedir la respuesta a la IA
	 * (para sumar la Alternativa saludable o para que responda sin preguntas), la segunda pasada
	 * avisa de nuevo "Ya tengo los ingredientes" y "Escribiendo la receta 1": esos se descartan y
	 * solo pasan los nuevos (por ejemplo, "Escribiendo la receta 2").
	 *
	 * <p>
	 * Después de un aviso de espera ({@link ChatProgress#WAITING}) se vuelve a mostrar el avance,
	 * para que la pantalla no quede en "la IA está ocupada".
	 */
	static ProgressListener withoutRepeats(ProgressListener delegate) {
		Set<ChatProgress> sent = new HashSet<>();
		return progress -> {
			if (ChatProgress.WAITING.equals(progress.stage())) {
				sent.clear();
			}
			else if (!sent.add(progress)) {
				return;
			}
			delegate.onProgress(progress);
		};
	}

}
