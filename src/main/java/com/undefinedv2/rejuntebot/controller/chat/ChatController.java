package com.undefinedv2.rejuntebot.controller.chat;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.undefinedv2.rejuntebot.controller.limite.MessageQuota;
import com.undefinedv2.rejuntebot.dto.chat.ChatResponse;
import com.undefinedv2.rejuntebot.dto.chat.TextMessageRequest;
import com.undefinedv2.rejuntebot.service.chat.ChatService;
import com.undefinedv2.rejuntebot.service.chat.ChatService.PreparedMessage;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

	private final ChatService chatService;

	private final ChatStreamer chatStreamer;

	private final MessageQuota messageQuota;

	ChatController(ChatService chatService, ChatStreamer chatStreamer, MessageQuota messageQuota) {
		this.chatService = chatService;
		this.chatStreamer = chatStreamer;
		this.messageQuota = messageQuota;
	}

	/**
	 * Valida el mensaje y lo cuenta contra los límites, antes de abrir el stream o llamar a la IA.
	 * Un mensaje inválido (400, 413, 415) no cuenta.
	 */
	private PreparedMessage prepare(HttpServletRequest http, String conversationId, String text,
			List<MultipartFile> files, Boolean confirmTranscript) {
		PreparedMessage message = chatService.prepare(conversationId, text, files, confirmTranscript);
		messageQuota.count(http, message);
		return message;
	}

	/**
	 * Igual que {@code POST /messages} con archivos, pero responde Server-Sent Events con el
	 * progreso. Los errores de validación (400, 413, 415) se responden como siempre, antes de abrir
	 * el stream; los de la IA llegan como evento {@code error}.
	 */
	@PostMapping(path = "/messages/stream", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<SseEmitter> streamWithFiles(HttpServletRequest http,
			@RequestParam(required = false) String conversationId,
			@RequestParam(required = false) String text,
			@RequestParam(required = false) Boolean confirmTranscript,
			@RequestPart(name = "files", required = false) List<MultipartFile> files) {
		return unbuffered(chatStreamer.stream(prepare(http, conversationId, text, files, confirmTranscript)));
	}

	/** Igual que {@code POST /messages} con JSON, pero responde Server-Sent Events con el progreso. */
	@PostMapping(path = "/messages/stream", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<SseEmitter> streamText(HttpServletRequest http, @RequestBody TextMessageRequest request) {
		return unbuffered(chatStreamer.stream(
				prepare(http, request.conversationId(), request.text(), List.of(), request.confirmTranscript())));
	}

	/**
	 * Le pide a los proxies que pasen cada evento apenas llega. Sin esto, un proxy que comprime (el
	 * de Next.js en desarrollo comprime con gzip) junta todo el stream y lo entrega al final, y el
	 * usuario no ve el progreso. {@code no-transform} frena la compresión y
	 * {@code X-Accel-Buffering: no} el buffer de nginx.
	 */
	private static ResponseEntity<SseEmitter> unbuffered(SseEmitter emitter) {
		return ResponseEntity.ok()
			.header(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform")
			.header("X-Accel-Buffering", "no")
			.body(emitter);
	}

	/**
	 * Mensaje con archivos: {@code multipart/form-data} con {@code text}, {@code files},
	 * {@code conversationId} y {@code confirmTranscript}.
	 */
	@PostMapping(path = "/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ChatResponse sendWithFiles(HttpServletRequest http, @RequestParam(required = false) String conversationId,
			@RequestParam(required = false) String text,
			@RequestParam(required = false) Boolean confirmTranscript,
			@RequestPart(name = "files", required = false) List<MultipartFile> files) {
		return chatService.answer(prepare(http, conversationId, text, files, confirmTranscript), ProgressListener.NONE);
	}

	/** Mensaje solo de texto, en JSON. */
	@PostMapping(path = "/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ChatResponse sendText(HttpServletRequest http, @RequestBody TextMessageRequest request) {
		return chatService.answer(
				prepare(http, request.conversationId(), request.text(), List.of(), request.confirmTranscript()),
				ProgressListener.NONE);
	}

	/** Borra el historial de una conversación (por ejemplo, al tocar "nueva conversación"). */
	@DeleteMapping("/conversations/{conversationId}")
	public ResponseEntity<Void> reset(@PathVariable String conversationId) {
		return chatService.reset(conversationId) ? ResponseEntity.noContent().build()
				: ResponseEntity.notFound().build();
	}

}
