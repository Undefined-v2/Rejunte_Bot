package com.undefinedv2.rejuntebot.exception;

/** La verificación GET del webhook falló (mode distinto de subscribe o token incorrecto). */
public class WebhookVerificationException extends RuntimeException {

	public WebhookVerificationException() {
		super("Verificación del webhook rechazada");
	}

}
