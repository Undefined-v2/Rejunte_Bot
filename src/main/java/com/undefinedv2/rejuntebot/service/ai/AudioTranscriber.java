package com.undefinedv2.rejuntebot.service.ai;

import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

/** Arma la Transcripción: lo que se entendió de los audios de un mensaje, sin armar Recetas. */
public interface AudioTranscriber {

	/**
	 * Le pide a la IA lo que entendió de los audios del mensaje (y del texto que los acompaña),
	 * avisando el progreso a {@code listener}.
	 */
	Transcript transcribe(RecipeRequest request, ProgressListener listener);

}
