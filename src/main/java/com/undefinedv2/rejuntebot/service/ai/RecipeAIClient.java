package com.undefinedv2.rejuntebot.service.ai;

import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

public interface RecipeAIClient {

	/**
	 * Le pide recetas a la IA y devuelve la respuesta ya validada, avisando el progreso a
	 * {@code listener} mientras tanto.
	 */
	Reply suggest(RecipeRequest request, ProgressListener listener);

	default Reply suggest(RecipeRequest request) {
		return suggest(request, ProgressListener.NONE);
	}

}
