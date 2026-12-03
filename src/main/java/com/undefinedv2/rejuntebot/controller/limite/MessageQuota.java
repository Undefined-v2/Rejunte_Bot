package com.undefinedv2.rejuntebot.controller.limite;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.exception.limite.RateLimitExceededException;
import com.undefinedv2.rejuntebot.service.chat.ChatService.PreparedMessage;
import com.undefinedv2.rejuntebot.service.limite.RateLimiter;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Cuenta los mensajes del chat contra los límites. Lo llama el controller en el hilo del request,
 * después de validar el mensaje y antes de abrir el stream o llamar a la IA, así que el 429 sale
 * como respuesta HTTP (con los headers de CORS y por {@code ApiExceptionHandler}).
 *
 * <p>
 * La respuesta a una Transcripción (confirmarla o corregirla) no cuenta: es la segunda mitad del
 * mismo audio, que ya contó. Solo hay una por audio, porque después ya no queda pendiente.
 */
@Component
public class MessageQuota {

	private final RateLimiter rateLimiter;

	MessageQuota(RateLimiter rateLimiter) {
		this.rateLimiter = rateLimiter;
	}

	/** @throws RateLimitExceededException si se superó un límite */
	public void count(HttpServletRequest request, PreparedMessage message) {
		if (!message.answersTranscript()) {
			rateLimiter.registrar(ipDe(request));
		}
	}

	/** La IP real: detrás del proxy del hosting viene primera en X-Forwarded-For. */
	private static String ipDe(HttpServletRequest request) {
		String forwarded = request.getHeader("X-Forwarded-For");
		String primera = forwarded == null ? "" : forwarded.split(",", 2)[0].strip();
		return primera.isEmpty() ? request.getRemoteAddr() : primera;
	}

}
