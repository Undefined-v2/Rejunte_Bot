package com.undefinedv2.rejuntebot.controller.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.exception.chat.InvalidChatRequestException;
import com.undefinedv2.rejuntebot.exception.limite.RateLimitExceededException;
import com.undefinedv2.rejuntebot.exception.media.UnsupportedMediaException;

/** Errores en formato Problem Details (RFC 9457), con un {@code detail} que se puede mostrar al usuario. */
@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/**
	 * El mismo error que devolvería un endpoint común, para mandarlo como evento cuando la
	 * respuesta es un stream y ya no se puede cambiar el código HTTP.
	 */
	public ProblemDetail problemFor(Throwable ex) {
		return switch (ex) {
			case InvalidChatRequestException e -> invalidRequest(e);
			case UnsupportedMediaException e -> unsupportedMedia(e);
			case AiNotConfiguredException e -> notConfigured(e);
			case AiBusyException e -> aiBusy(e);
			case AiProviderException e -> aiFailed(e);
			default -> {
				log.error("Error inesperado respondiendo el chat", ex);
				yield ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
						"Ocurrió un error inesperado. Probá de nuevo.");
			}
		};
	}

	@ExceptionHandler(InvalidChatRequestException.class)
	ProblemDetail invalidRequest(InvalidChatRequestException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(UnsupportedMediaException.class)
	ProblemDetail unsupportedMedia(UnsupportedMediaException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getMessage());
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ProblemDetail tooLarge(MaxUploadSizeExceededException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE,
				"Los archivos superan el tamaño máximo permitido.");
	}

	@ExceptionHandler(RateLimitExceededException.class)
	ResponseEntity<ProblemDetail> tooManyMessages(RateLimitExceededException ex) {
		log.warn("Límite de uso superado: {}", ex.getMessage());
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
			.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()))
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage()));
	}

	@ExceptionHandler(AiNotConfiguredException.class)
	ProblemDetail notConfigured(AiNotConfiguredException ex) {
		log.error(ex.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
				"El servicio de recetas no está configurado.");
	}

	@ExceptionHandler(AiBusyException.class)
	ProblemDetail aiBusy(AiBusyException ex) {
		log.warn("La IA está saturada: {}", ex.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
				"La IA está recibiendo muchos pedidos. Esperá un minuto y probá de nuevo.");
	}

	@ExceptionHandler(AiProviderException.class)
	ProblemDetail aiFailed(AiProviderException ex) {
		log.warn("Falló la IA: {}", ex.getMessage(), ex.getCause());
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
				"No pudimos generar recetas en este momento. Probá de nuevo en un rato.");
	}

}
