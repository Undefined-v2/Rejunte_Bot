package com.undefinedv2.rejuntebot.chat;

import java.util.List;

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

@RestController
@RequestMapping("/api/chat")
public class ChatController {

	private final ChatService chatService;

	public ChatController(ChatService chatService) {
		this.chatService = chatService;
	}

	/** Mensaje con archivos: {@code multipart/form-data} con {@code text}, {@code files} y {@code conversationId}. */
	@PostMapping(path = "/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ChatResponse sendWithFiles(@RequestParam(required = false) String conversationId,
			@RequestParam(required = false) String text,
			@RequestPart(name = "files", required = false) List<MultipartFile> files) {
		return chatService.send(conversationId, text, files);
	}

	/** Mensaje solo de texto, en JSON. */
	@PostMapping(path = "/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ChatResponse sendText(@RequestBody TextMessageRequest request) {
		return chatService.send(request.conversationId(), request.text(), List.of());
	}

	/** Borra el historial de una conversación (por ejemplo, al tocar "nueva conversación"). */
	@DeleteMapping("/conversations/{conversationId}")
	public ResponseEntity<Void> reset(@PathVariable String conversationId) {
		return chatService.reset(conversationId) ? ResponseEntity.noContent().build()
				: ResponseEntity.notFound().build();
	}

}
