package com.undefinedv2.rejuntebot.service.ai;

import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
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

	/**
	 * Le pide a la IA solo lo que entendió de los audios del mensaje (y del texto que los acompaña),
	 * sin armar Recetas, para que el usuario lo confirme antes de seguir. Es el respaldo de Gemini:
	 * ver {@link AudioTranscriber}.
	 */
	Transcript transcribe(RecipeRequest request, ProgressListener listener);

}
