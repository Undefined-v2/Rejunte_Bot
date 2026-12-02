package com.undefinedv2.rejuntebot.exception;

/** El POST del webhook no trae una firma X-Hub-Signature-256 válida. */
public class InvalidSignatureException extends RuntimeException {

	public InvalidSignatureException() {
		super("Firma X-Hub-Signature-256 inválida o ausente");
	}

}
