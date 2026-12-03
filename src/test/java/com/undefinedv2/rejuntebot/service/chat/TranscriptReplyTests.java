package com.undefinedv2.rejuntebot.service.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TranscriptReplyTests {

	@ParameterizedTest
	@ValueSource(strings = { "sí", "Si", "Sí!", "siii", "dale", "Dale dale", "exacto", "Correcto.", "eso",
			"así es", "sí, eso", "Sí, armame algo", "dale, haceme las recetas", "ok", "tal cual", "  SÍ  " })
	void unaAfirmacionCortaConfirma(String text) {
		assertThat(TranscriptReply.classify(text)).isEqualTo(TranscriptReply.CONFIRM);
	}

	@ParameterizedTest
	@ValueSource(strings = { "no", "No.", "nooo", "no es eso", "para nada", "No, no" })
	void unNoSinContenidoRechaza(String text) {
		assertThat(TranscriptReply.classify(text)).isEqualTo(TranscriptReply.REJECT);
	}

	@ParameterizedTest
	@ValueSource(strings = { "no, dije arroz y fideos", "sí, pero también tengo queso", "tengo papas y cebolla",
			"si tengo huevos", "eso no, tengo zapallo", "" })
	void cualquierOtraCosaEsUnaCorreccion(String text) {
		assertThat(TranscriptReply.classify(text)).isEqualTo(TranscriptReply.CORRECTION);
	}

}
