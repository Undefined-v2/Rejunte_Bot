package com.undefinedv2.rejuntebot.recipe;

/**
 * Recibe los avisos de progreso. Si tira una excepción (por ejemplo, porque el usuario cerró la
 * conexión), se corta el pedido a la IA y la excepción sale de {@link RecipeAIClient#suggest}.
 */
@FunctionalInterface
public interface ProgressListener {

	ProgressListener NONE = progress -> {
	};

	void onProgress(ChatProgress progress);

}
