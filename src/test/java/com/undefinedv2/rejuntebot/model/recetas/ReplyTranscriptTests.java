package com.undefinedv2.rejuntebot.model.recetas;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

class ReplyTranscriptTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Test
	void unaTranscripcionNoLlevaNadaMas() {
		Reply reply = new Reply(null, List.of("huevos"), List.of("queso"), List.of(), "¿Es así?", "receta tortilla",
				"  Tengo huevos.  ");

		assertThat(reply.kind()).isEqualTo(ReplyKind.TRANSCRIPT);
		assertThat(reply.transcript()).isEqualTo("Tengo huevos.");
		assertThat(reply.ingredients()).isEmpty();
		assertThat(reply.uncertainIngredients()).isEmpty();
		assertThat(reply.webSearchQuery()).isNull();
	}

	@Test
	void sinTranscripcionElTipoSaleComoSiempre() {
		assertThat(Reply.transcript("   ", "msg").kind()).isEqualTo(ReplyKind.GUIDE);
		assertThat(Reply.guide("hola").transcript()).isNull();
		assertThat(new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Queso?").kind())
			.isEqualTo(ReplyKind.QUESTION);
	}

	@Test
	void laTranscripcionSobreviveAlHistorial() {
		Reply reply = Reply.transcript("Tengo papas.", "Entendí esto: «Tengo papas.» ¿Es así?");

		String json = JSON.writeValueAsString(reply);
		Reply back = JSON.readValue(json, Reply.class);

		assertThat(json).contains("\"kind\":\"transcript\"", "\"transcript\":\"Tengo papas.\"");
		assertThat(back).isEqualTo(reply);
		assertThat(back.withMessage("otro").transcript()).isEqualTo("Tengo papas.");
	}

}
