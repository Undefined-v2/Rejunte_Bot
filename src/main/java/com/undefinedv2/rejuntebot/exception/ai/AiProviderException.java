package com.undefinedv2.rejuntebot.exception.ai;

/** La IA falló o devolvió algo que no se pudo usar. Se responde 502 al cliente. */
public class AiProviderException extends RuntimeException {

	public AiProviderException(String message) {
		super(message);
	}

	public AiProviderException(String message, Throwable cause) {
		super(message, cause);
	}

}
