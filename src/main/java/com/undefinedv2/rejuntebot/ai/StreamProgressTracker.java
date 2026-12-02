package com.undefinedv2.rejuntebot.ai;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.undefinedv2.rejuntebot.recipe.ChatProgress;
import com.undefinedv2.rejuntebot.recipe.ProgressListener;

/**
 * Mira el texto que va llegando del modelo y avisa cuando pasa de etapa. El JSON tiene un orden
 * fijo ({@code kind}, {@code ingredients}, {@code uncertainIngredients} y después {@code recipes}
 * con un {@code name} por receta), así que alcanza con buscar esas claves en lo acumulado.
 */
final class StreamProgressTracker {

	/** La clave {@code "recipes":}; sin los dos puntos coincidiría con el valor de {@code "kind"}. */
	private static final Pattern RECIPES_KEY = Pattern.compile("\"recipes\"\\s*:");

	/** Señales de que no vienen Recetas: sin Ingredientes, con dudosos, o una Consulta o Guía. */
	private static final Pattern NO_RECIPES_COMING = Pattern.compile("\"ingredients\"\\s*:\\s*\\[\\s*]"
			+ "|\"uncertainIngredients\"\\s*:\\s*\\[\\s*\"" + "|\"kind\"\\s*:\\s*\"(question|guide)\"");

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
		int searchFrom = Math.max(0, content.length() - 32);
		content.append(delta);

		if (recipesStart < 0) {
			Matcher key = RECIPES_KEY.matcher(content);
			if (!key.find(searchFrom)) {
				return;
			}
			recipesStart = key.start();
			if (!NO_RECIPES_COMING.matcher(content.substring(0, recipesStart)).find()) {
				listener.onProgress(new ChatProgress(ChatProgress.INGREDIENTS,
						"Ya tengo los ingredientes. Ahora armo las recetas…"));
			}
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
