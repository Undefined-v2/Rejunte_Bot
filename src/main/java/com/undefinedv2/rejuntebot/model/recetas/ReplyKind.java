package com.undefinedv2.rejuntebot.model.recetas;

import com.fasterxml.jackson.annotation.JsonValue;

/** Los cuatro tipos de respuesta del glosario: con Recetas, Consulta, Guía o Transcripción. */
public enum ReplyKind {

	/** Trae una o más Recetas. */
	RECIPES("recipes"),

	/** Consulta: pide confirmar Ingredientes dudosos antes de armar Recetas. */
	QUESTION("question"),

	/** Guía: no hay ningún Ingrediente y explica cómo pasarlos. */
	GUIDE("guide"),

	/** Transcripción: muestra lo que se entendió de un audio para que el usuario lo confirme o corrija. */
	TRANSCRIPT("transcript");

	private final String value;

	ReplyKind(String value) {
		this.value = value;
	}

	@JsonValue
	public String value() {
		return value;
	}

}
