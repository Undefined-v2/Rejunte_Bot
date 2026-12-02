package com.undefinedv2.rejuntebot.ai;

import com.undefinedv2.rejuntebot.recipe.ChatProgress;
import com.undefinedv2.rejuntebot.recipe.ProgressListener;

/**
 * Mira el texto que va llegando del modelo y avisa cuando pasa de etapa. El JSON tiene un orden
 * fijo (primero {@code detectedIngredients}, después {@code recipes} con un {@code name} por
 * receta), así que alcanza con buscar esas claves en lo acumulado.
 */
final class StreamProgressTracker {

	private final ProgressListener listener;

	private final StringBuilder content = new StringBuilder();

	private boolean thinkingNotified;

	private int recipesStart = -1;

	private int recipesNotified;

	StreamProgressTracker(ProgressListener listener) {
		this.listener = listener;
	}

	void onReasoning() {
		if (!thinkingNotified && recipesStart < 0) {
			thinkingNotified = true;
			listener.onProgress(new ChatProgress(ChatProgress.THINKING, "Pensando qué podés cocinar…"));
		}
	}

	void onContent(String delta) {
		int searchFrom = Math.max(0, content.length() - 16);
		content.append(delta);

		if (recipesStart < 0) {
			int index = content.indexOf("\"recipes\"", searchFrom);
			if (index < 0) {
				return;
			}
			recipesStart = index;
			listener.onProgress(new ChatProgress(ChatProgress.INGREDIENTS,
					"Ya tengo los ingredientes. Ahora armo las recetas…"));
		}

		int names = countNames();
		while (recipesNotified < names) {
			recipesNotified++;
			listener.onProgress(new ChatProgress(ChatProgress.RECIPE, "Escribiendo la receta " + recipesNotified + "…"));
		}
	}

	String content() {
		return content.toString();
	}

	private int countNames() {
		int count = 0;
		int index = content.indexOf("\"name\"", recipesStart);
		while (index >= 0) {
			count++;
			index = content.indexOf("\"name\"", index + 1);
		}
		return count;
	}

}
