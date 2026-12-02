package com.undefinedv2.rejuntebot.service.limite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.config.limite.LimitsProperties;
import com.undefinedv2.rejuntebot.exception.limite.RateLimitExceededException;

class InMemoryRateLimiterTests {

	// 22:30 en Argentina
	private final RelojManual reloj = new RelojManual(Instant.parse("2026-12-03T01:30:00Z"));

	@Test
	void cortaAlSuperarElLimitePorIpSinAfectarAOtras() {
		RateLimiter limiter = limiter(true, 2, 100);
		limiter.registrar("1.1.1.1");
		limiter.registrar("1.1.1.1");
		reloj.avanzar(Duration.ofMinutes(10));

		RateLimitExceededException ex = catchThrowableOfType(RateLimitExceededException.class,
				() -> limiter.registrar("1.1.1.1"));
		assertThat(ex).hasMessage("Mandaste muchos mensajes seguidos. Probá de nuevo en un rato.");
		assertThat(ex.retryAfterSeconds()).isEqualTo(50 * 60);
		limiter.registrar("2.2.2.2");
	}

	@Test
	void laVentanaSeReiniciaALaHoraYNoQuedanVentanasVencidas() {
		InMemoryRateLimiter limiter = limiter(true, 1, 100);
		limiter.registrar("1.1.1.1");
		limiter.registrar("2.2.2.2");
		assertThat(limiter.ventanasAbiertas()).isEqualTo(2);

		reloj.avanzar(Duration.ofHours(1));
		limiter.registrar("1.1.1.1");
		assertThat(limiter.ventanasAbiertas()).isEqualTo(1);
	}

	@Test
	void elTopeGlobalSeReiniciaALaMedianocheArgentina() {
		RateLimiter limiter = limiter(true, 100, 2);
		limiter.registrar("1.1.1.1");
		limiter.registrar("2.2.2.2");

		RateLimitExceededException ex = catchThrowableOfType(RateLimitExceededException.class,
				() -> limiter.registrar("3.3.3.3"));
		assertThat(ex).hasMessage("La demo llegó al límite de hoy. Volvé mañana.");
		assertThat(ex.retryAfterSeconds()).isEqualTo(90 * 60);

		reloj.avanzar(Duration.ofMinutes(90));
		limiter.registrar("3.3.3.3");
	}

	@Test
	void losRechazadosPorIpNoGastanElTopeGlobal() {
		RateLimiter limiter = limiter(true, 1, 2);
		limiter.registrar("1.1.1.1");
		for (int i = 0; i < 5; i++) {
			assertThatThrownBy(() -> limiter.registrar("1.1.1.1")).isInstanceOf(RateLimitExceededException.class);
		}
		limiter.registrar("2.2.2.2");
	}

	@Test
	void apagadoNoLimita() {
		RateLimiter limiter = limiter(false, 1, 1);
		for (int i = 0; i < 5; i++) {
			limiter.registrar("1.1.1.1");
		}
	}

	private InMemoryRateLimiter limiter(boolean enabled, int perIp, int global) {
		return new InMemoryRateLimiter(new LimitsProperties(enabled, perIp, global), reloj);
	}

	private static final class RelojManual extends Clock {

		private Instant ahora;

		RelojManual(Instant ahora) {
			this.ahora = ahora;
		}

		void avanzar(Duration duracion) {
			ahora = ahora.plus(duracion);
		}

		@Override
		public Instant instant() {
			return ahora;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

	}

}
