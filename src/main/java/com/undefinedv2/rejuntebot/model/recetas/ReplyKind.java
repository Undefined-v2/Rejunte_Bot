package com.undefinedv2.rejuntebot.model.recetas;

import com.fasterxml.jackson.annotation.JsonValue;

/** Los tres tipos de respuesta del glosario: con Recetas, Consulta o Guía. */
public enum ReplyKind {

	/** Trae una o más Recetas. */
	RECIPES("recipes"),

	/** Consulta: pide confirmar Ingredientes dudosos antes de armar Recetas. */
	QUESTION("question"),

	/** Guía: no hay ningún Ingrediente y explica cómo pasarlos. */
	GUIDE("guide");

	private final String value;

	ReplyKind(String value) {
		this.value = value;
	}

	@JsonValue
	public String value() {
		return value;
	}

}
