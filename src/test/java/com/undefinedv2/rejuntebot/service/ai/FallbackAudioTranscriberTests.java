package com.undefinedv2.rejuntebot.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

class FallbackAudioTranscriberTests {

	private static final RecipeRequest REQUEST = new RecipeRequest("", List.of(), List.of());

	private final GeminiAudioTranscriber gemini = mock(GeminiAudioTranscriber.class);

	private final RecipeAIClient nemotron = mock(RecipeAIClient.class);

	private final FallbackAudioTranscriber transcriber = new FallbackAudioTranscriber(gemini, nemotron);

	@AfterEach
	void limpiarInterrupcion() {
		Thread.interrupted();
	}

	@Test
	void sinClaveDeGeminiTranscribeNemotron() {
		when(gemini.isConfigured()).thenReturn(false);
		when(nemotron.transcribe(any(), any())).thenReturn(new Transcript("Tengo papas", true));

		assertThat(transcriber.transcribe(REQUEST, ProgressListener.NONE).text()).isEqualTo("Tengo papas");
		verify(gemini, never()).transcribe(any(), any());
	}

	@Test
	void conClaveTranscribeGemini() {
		when(gemini.isConfigured()).thenReturn(true);
		when(gemini.transcribe(any(), any())).thenReturn(new Transcript("Tengo arroz", true));

		assertThat(transcriber.transcribe(REQUEST, ProgressListener.NONE).text()).isEqualTo("Tengo arroz");
		verify(nemotron, never()).transcribe(any(), any());
	}

	@Test
	void siGeminiFallaTranscribeNemotron() {
		when(gemini.isConfigured()).thenReturn(true);
		when(gemini.transcribe(any(), any())).thenThrow(new AiProviderException("Gemini respondió con error 500."),
				new AiBusyException("Gemini respondió 429 y no se pudo reintentar."));
		when(nemotron.transcribe(any(), any())).thenReturn(new Transcript("Tengo papas", true));

		assertThat(transcriber.transcribe(REQUEST, ProgressListener.NONE).text()).isEqualTo("Tengo papas");
		assertThat(transcriber.transcribe(REQUEST, ProgressListener.NONE).text()).isEqualTo("Tengo papas");
	}

	@Test
	void siSeCanceloNoPasaANemotron() {
		when(gemini.isConfigured()).thenReturn(true);
		when(gemini.transcribe(any(), any())).thenAnswer(invocation -> {
			Thread.currentThread().interrupt();
			throw new AiProviderException("Se canceló el pedido a Gemini.");
		});

		assertThatThrownBy(() -> transcriber.transcribe(REQUEST, ProgressListener.NONE))
			.isInstanceOf(AiProviderException.class);
		verify(nemotron, never()).transcribe(any(), any());
	}

	@Test
	void siElClienteSeFueNoPasaANemotron() {
		IllegalStateException gone = new IllegalStateException("cliente desconectado");
		when(gemini.isConfigured()).thenReturn(true);
		when(gemini.transcribe(any(), any())).thenThrow(gone);

		assertThatThrownBy(() -> transcriber.transcribe(REQUEST, ProgressListener.NONE)).isSameAs(gone);
		verify(nemotron, never()).transcribe(any(), any());
	}

}
