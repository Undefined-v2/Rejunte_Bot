package com.undefinedv2.rejuntebot.limite;

import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Aplica los límites antes de que el controller haga algo. Es un interceptor y no un filtro para que
 * el 429 salga con los headers de CORS y pase por {@code ApiExceptionHandler}.
 */
class RateLimitInterceptor implements HandlerInterceptor {

	private final RateLimiter rateLimiter;

	RateLimitInterceptor(RateLimiter rateLimiter) {
		this.rateLimiter = rateLimiter;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		// Cuando termina un stream, Spring vuelve a pasar por acá (ASYNC): ese mensaje ya se contó.
		if (request.getDispatcherType() == DispatcherType.REQUEST
				&& HttpMethod.POST.matches(request.getMethod())) {
			rateLimiter.registrar(ipDe(request));
		}
		return true;
	}

	/** La IP real: detrás del proxy del hosting viene primera en X-Forwarded-For. */
	private static String ipDe(HttpServletRequest request) {
		String forwarded = request.getHeader("X-Forwarded-For");
		String primera = forwarded == null ? "" : forwarded.split(",", 2)[0].strip();
		return primera.isEmpty() ? request.getRemoteAddr() : primera;
	}

}
