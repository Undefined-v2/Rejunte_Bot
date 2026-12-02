package com.undefinedv2.rejuntebot.exception.limite;

import java.time.Duration;

/** Se superó un límite de uso. El mensaje se puede mostrar al usuario. */
public class RateLimitExceededException extends RuntimeException {

	private final Duration retryAfter;

	public RateLimitExceededException(String message, Duration retryAfter) {
		super(message);
		this.retryAfter = retryAfter;
	}

	/** Segundos hasta poder volver a probar, redondeados para arriba. */
	public long retryAfterSeconds() {
		return Math.max(1, retryAfter.plusMillis(999).toSeconds());
	}

}
