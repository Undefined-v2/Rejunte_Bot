package com.undefinedv2.rejuntebot.service.limite;

import com.undefinedv2.rejuntebot.exception.limite.RateLimitExceededException;

/** Cuenta los mensajes de los usuarios y corta cuando superan los límites. */
public interface RateLimiter {

	/**
	 * Cuenta un mensaje de esa IP. Los mensajes rechazados no se cuentan.
	 * @throws RateLimitExceededException si se superó un límite
	 */
	void registrar(String ip);

}
