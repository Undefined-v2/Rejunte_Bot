package com.undefinedv2.rejuntebot.exception;

/** El body del webhook no es un JSON válido para {@code WhatsAppWebhookPayload}. */
public class InvalidPayloadException extends RuntimeException {

	public InvalidPayloadException(String message, Throwable cause) {
		super(message, cause);
	}

}
