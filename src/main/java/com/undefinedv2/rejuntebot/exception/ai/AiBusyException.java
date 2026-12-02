package com.undefinedv2.rejuntebot.exception.ai;

/** La IA rechazó el pedido por exceso de uso (429) y no alcanzó con reintentar. Se responde 503 al cliente. */
public class AiBusyException extends AiProviderException {

	public AiBusyException(String message) {
		super(message);
	}

}
