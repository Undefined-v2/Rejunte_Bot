package com.undefinedv2.rejuntebot.controller.chat;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.undefinedv2.rejuntebot.config.ai.NvidiaProperties;
import com.undefinedv2.rejuntebot.config.chat.ChatProperties;
import com.undefinedv2.rejuntebot.controller.web.ApiExceptionHandler;
import com.undefinedv2.rejuntebot.dto.chat.ChatResponse;
import com.undefinedv2.rejuntebot.service.chat.ChatService;

/**
 * Responde un mensaje como Server-Sent Events: eventos {@code progress} mientras la IA trabaja y
 * al final un {@code result} (la misma respuesta que el endpoint común) o un {@code error}
 * (Problem Details). La IA corre en un hilo virtual para no bloquear el hilo del request.
 *
 * <p>
 * Mientras el stream está abierto se manda cada {@code chat.heartbeat-interval} un comentario
 * {@code : ping}, que los clientes SSE ignoran, para que los proxies no corten la conexión por
 * inactividad (con un video, el modelo puede pasar un minuto sin escribir nada). Si un envío
 * falla, el cliente se fue: se interrumpe el hilo de la IA para cortar el pedido a NVIDIA.
 */
@Component
class ChatStreamer implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(ChatStreamer.class);

	/** Margen sobre el timeout de la IA para que el error llegue antes de que se corte el stream. */
	private static final Duration EXTRA_TIMEOUT = Duration.ofSeconds(60);

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	private final ScheduledExecutorService heartbeats = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "sse-heartbeat");
		thread.setDaemon(true);
		return thread;
	});

	private final ChatService chatService;

	private final ApiExceptionHandler exceptionHandler;

	private final long timeoutMillis;

	private final long heartbeatMillis;

	ChatStreamer(ChatService chatService, ApiExceptionHandler exceptionHandler, NvidiaProperties nvidiaProperties,
			ChatProperties chatProperties) {
		this.chatService = chatService;
		this.exceptionHandler = exceptionHandler;
		this.timeoutMillis = nvidiaProperties.timeout().plus(EXTRA_TIMEOUT).toMillis();
		this.heartbeatMillis = chatProperties.heartbeatInterval().toMillis();
	}

	SseEmitter stream(ChatService.PreparedMessage message) {
		Stream stream = new Stream(new SseEmitter(timeoutMillis));
		stream.emitter.onCompletion(stream::close);
		stream.emitter.onTimeout(stream::clientGone);
		stream.emitter.onError(error -> stream.clientGone());

		executor.execute(() -> {
			stream.worker = Thread.currentThread();
			stream.heartbeat = heartbeats.scheduleAtFixedRate(stream::ping, heartbeatMillis, heartbeatMillis,
					TimeUnit.MILLISECONDS);
			try {
				ChatResponse response = chatService.answer(message, progress -> stream.send("progress", progress));
				stream.send("result", response);
				stream.complete();
			}
			catch (ClientGoneException ex) {
				log.debug("El cliente cerró la conexión; se cortó el pedido a la IA");
			}
			catch (Exception ex) {
				if (stream.isGone()) {
					log.debug("El cliente cerró la conexión mientras la IA respondía");
					return;
				}
				try {
					stream.send("error", exceptionHandler.problemFor(ex));
					stream.complete();
				}
				catch (ClientGoneException ignored) {
					// El cliente ya no está: no hay a quién avisarle.
				}
			}
			finally {
				stream.close();
				Thread.interrupted(); // por si el heartbeat interrumpió el hilo al final
			}
		});
		return stream.emitter;
	}

	@Override
	public void destroy() {
		heartbeats.shutdownNow();
		executor.shutdownNow();
	}

	/** Un stream abierto. Los envíos se sincronizan porque los hacen dos hilos (la IA y el heartbeat). */
	private static final class Stream {

		private final SseEmitter emitter;

		private volatile Thread worker;

		private volatile ScheduledFuture<?> heartbeat;

		private volatile boolean gone;

		private volatile boolean closed;

		Stream(SseEmitter emitter) {
			this.emitter = emitter;
		}

		void send(String event, Object data) {
			send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
		}

		void ping() {
			try {
				send(SseEmitter.event().comment("ping"));
			}
			catch (ClientGoneException ex) {
				// clientGone() ya canceló el heartbeat e interrumpió a la IA.
			}
		}

		private synchronized void send(SseEmitter.SseEventBuilder event) {
			if (gone || closed) {
				throw new ClientGoneException(null);
			}
			try {
				emitter.send(event);
			}
			catch (IOException | IllegalStateException ex) {
				clientGone();
				throw new ClientGoneException(ex);
			}
		}

		synchronized void complete() {
			closed = true;
			emitter.complete();
		}

		boolean isGone() {
			return gone;
		}

		void clientGone() {
			if (gone || closed) {
				return;
			}
			gone = true;
			close();
			Thread current = worker;
			if (current != null) {
				current.interrupt();
			}
		}

		void close() {
			ScheduledFuture<?> current = heartbeat;
			if (current != null) {
				current.cancel(false);
			}
		}

	}

	/** El cliente cerró la conexión. Sale del listener de progreso y corta el pedido a la IA. */
	private static final class ClientGoneException extends RuntimeException {

		ClientGoneException(Throwable cause) {
			super(cause);
		}

	}

}
