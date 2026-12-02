package com.undefinedv2.rejuntebot.service.limite;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.config.limite.LimitsProperties;
import com.undefinedv2.rejuntebot.exception.limite.RateLimitExceededException;

/**
 * Límites en memoria: el backend corre en una sola instancia. Los contadores se pierden al reiniciar.
 * Con más instancias se puede cambiar por una implementación con Redis.
 */
@Component
class InMemoryRateLimiter implements RateLimiter {

	static final Duration VENTANA = Duration.ofHours(1);

	static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

	private final LimitsProperties limits;

	private final Clock clock;

	private final Map<String, Ventana> ventanas = new HashMap<>();

	private LocalDate dia;

	private int mensajesDelDia;

	InMemoryRateLimiter(LimitsProperties limits, Clock clock) {
		this.limits = limits;
		this.clock = clock;
	}

	// synchronized: los dos contadores se revisan y se suman juntos
	@Override
	public synchronized void registrar(String ip) {
		if (!limits.enabled()) {
			return;
		}
		Instant ahora = clock.instant();
		LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
		if (!hoy.equals(dia)) {
			dia = hoy;
			mensajesDelDia = 0;
		}
		ventanas.values().removeIf(v -> !v.fin.isAfter(ahora));

		if (mensajesDelDia >= limits.dailyGlobal()) {
			Instant medianoche = hoy.plusDays(1).atStartOfDay(ZONA).toInstant();
			throw new RateLimitExceededException("La demo llegó al límite de hoy. Volvé mañana.",
					Duration.between(ahora, medianoche));
		}
		Ventana ventana = ventanas.get(ip);
		int mensajes = ventana == null ? 0 : ventana.mensajes;
		Instant fin = ventana == null ? ahora.plus(VENTANA) : ventana.fin;
		if (mensajes >= limits.perIpPerHour()) {
			throw new RateLimitExceededException("Mandaste muchos mensajes seguidos. Probá de nuevo en un rato.",
					Duration.between(ahora, fin));
		}
		ventanas.put(ip, new Ventana(mensajes + 1, fin));
		mensajesDelDia++;
	}

	synchronized int ventanasAbiertas() {
		return ventanas.size();
	}

	private record Ventana(int mensajes, Instant fin) {
	}

}
