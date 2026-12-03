package com.undefinedv2.rejuntebot.service.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

/**
 * Elige quién transcribe los audios. Con {@code GEMINI_API_KEY}, Gemini, que los entiende mucho
 * mejor que Nemotron; si Gemini falla, transcribe Nemotron para que el usuario no vea un error. Sin
 * clave, transcribe Nemotron como antes.
 *
 * <p>
 * Si el pedido se canceló (el usuario cerró la conexión), no se pasa a Nemotron.
 */
@Component
class FallbackAudioTranscriber implements AudioTranscriber {

	private static final Logger log = LoggerFactory.getLogger(FallbackAudioTranscriber.class);

	private final GeminiAudioTranscriber gemini;

	private final RecipeAIClient nemotron;

	FallbackAudioTranscriber(GeminiAudioTranscriber gemini, RecipeAIClient nemotron) {
		this.gemini = gemini;
		this.nemotron = nemotron;
	}

	@Override
	public Transcript transcribe(RecipeRequest request, ProgressListener listener) {
		if (!gemini.isConfigured()) {
			return nemotron.transcribe(request, listener);
		}
		try {
			return gemini.transcribe(request, listener);
		}
		catch (AiProviderException ex) {
			if (Thread.currentThread().isInterrupted()) {
				throw ex;
			}
			log.warn("Gemini no pudo transcribir el audio; lo transcribe Nemotron: {}", ex.getMessage());
			return nemotron.transcribe(request, listener);
		}
	}

}
