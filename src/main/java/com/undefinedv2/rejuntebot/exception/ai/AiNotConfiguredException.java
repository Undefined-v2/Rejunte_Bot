package com.undefinedv2.rejuntebot.exception.ai;

/** Falta configurar la API key de la IA. Se responde 503 al cliente. */
public class AiNotConfiguredException extends RuntimeException {

	public AiNotConfiguredException(String message) {
		super(message);
	}

}
