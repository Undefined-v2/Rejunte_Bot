package com.undefinedv2.rejuntebot.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.undefinedv2.rejuntebot.exception.InvalidPayloadException;
import com.undefinedv2.rejuntebot.exception.InvalidSignatureException;
import com.undefinedv2.rejuntebot.exception.WebhookVerificationException;

/** Traduce las excepciones de la capa de servicio a códigos HTTP. */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(WebhookVerificationException.class)
	public ResponseEntity<Void> handleVerification(WebhookVerificationException ex) {
		log.warn(ex.getMessage());
		return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
	}

	@ExceptionHandler(InvalidSignatureException.class)
	public ResponseEntity<Void> handleSignature(InvalidSignatureException ex) {
		log.warn(ex.getMessage());
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
	}

	@ExceptionHandler(InvalidPayloadException.class)
	public ResponseEntity<Void> handlePayload(InvalidPayloadException ex) {
		log.warn(ex.getMessage());
		return ResponseEntity.badRequest().build();
	}

}
