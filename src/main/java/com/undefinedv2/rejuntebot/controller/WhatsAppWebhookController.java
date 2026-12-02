package com.undefinedv2.rejuntebot.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.undefinedv2.rejuntebot.service.WhatsAppWebhookService;

/**
 * Webhook de WhatsApp Cloud API. Solo traduce HTTP ↔ servicio; los errores los
 * convierte a status {@link GlobalExceptionHandler}.
 */
@RestController
@RequestMapping("/webhook")
public class WhatsAppWebhookController {

	public static final String SIGNATURE_HEADER = "X-Hub-Signature-256";

	private final WhatsAppWebhookService webhookService;

	public WhatsAppWebhookController(WhatsAppWebhookService webhookService) {
		this.webhookService = webhookService;
	}

	/** Verificación: devuelve hub.challenge tal cual (200) o 403. */
	@GetMapping
	public ResponseEntity<String> verify(
			@RequestParam(name = "hub.mode", required = false) String mode,
			@RequestParam(name = "hub.verify_token", required = false) String token,
			@RequestParam(name = "hub.challenge", required = false) String challenge) {
		return ResponseEntity.ok(webhookService.verifySubscription(mode, token, challenge));
	}

	/**
	 * Mensajes entrantes: el body llega crudo (bytes) porque la firma se calcula sobre
	 * él. Responde 200 enseguida; firma inválida 401, JSON inválido 400.
	 */
	@PostMapping
	public ResponseEntity<Void> receive(@RequestBody byte[] body,
			@RequestHeader(name = SIGNATURE_HEADER, required = false) String signature) {
		webhookService.handleIncoming(body, signature);
		return ResponseEntity.ok().build();
	}

}
