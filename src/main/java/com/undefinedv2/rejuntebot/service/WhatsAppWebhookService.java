package com.undefinedv2.rejuntebot.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.undefinedv2.rejuntebot.config.WhatsAppProperties;
import com.undefinedv2.rejuntebot.dto.WhatsAppWebhookPayload;
import com.undefinedv2.rejuntebot.exception.InvalidPayloadException;
import com.undefinedv2.rejuntebot.exception.InvalidSignatureException;
import com.undefinedv2.rejuntebot.exception.WebhookVerificationException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class WhatsAppWebhookService {

	private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookService.class);

	private final WhatsAppProperties properties;
	private final WhatsAppSignatureVerifier signatureVerifier;
	private final JsonMapper jsonMapper;

	public WhatsAppWebhookService(WhatsAppProperties properties, WhatsAppSignatureVerifier signatureVerifier,
			JsonMapper jsonMapper) {
		this.properties = properties;
		this.signatureVerifier = signatureVerifier;
		this.jsonMapper = jsonMapper;
	}

	/**
	 * Verificación del webhook: si mode es subscribe y el token coincide devuelve el
	 * challenge; si no, lanza {@link WebhookVerificationException}.
	 */
	public String verifySubscription(String mode, String token, String challenge) {
		if ("subscribe".equals(mode) && tokenMatches(token) && challenge != null) {
			return challenge;
		}
		throw new WebhookVerificationException();
	}

	/**
	 * Valida la firma, parsea el body y procesa los mensajes.
	 *
	 * @throws InvalidSignatureException si la firma falta o no coincide
	 * @throws InvalidPayloadException si el body no es un JSON válido
	 */
	public WhatsAppWebhookPayload handleIncoming(byte[] body, String signature) {
		if (!signatureVerifier.isValid(body, signature)) {
			throw new InvalidSignatureException();
		}
		WhatsAppWebhookPayload payload = parse(body);
		List<WhatsAppWebhookPayload.Message> messages = extractMessages(payload);
		log.info("Webhook de WhatsApp recibido con {} mensaje(s)", messages.size());
		// TODO: acá se engancha la lógica del bot (IA + respuesta por WhatsApp)
		return payload;
	}

	private WhatsAppWebhookPayload parse(byte[] body) {
		try {
			return jsonMapper.readValue(body, WhatsAppWebhookPayload.class);
		}
		catch (JacksonException ex) {
			throw new InvalidPayloadException("JSON inválido en el webhook: " + ex.getOriginalMessage(), ex);
		}
	}

	private static List<WhatsAppWebhookPayload.Message> extractMessages(WhatsAppWebhookPayload payload) {
		if (payload.entry() == null) {
			return List.of();
		}
		return payload.entry().stream()
			.filter(Objects::nonNull)
			.flatMap(entry -> entry.changes() == null ? Stream.empty() : entry.changes().stream())
			.filter(change -> change != null && change.value() != null && change.value().messages() != null)
			.flatMap(change -> change.value().messages().stream())
			.toList();
	}

	private boolean tokenMatches(String token) {
		String expected = properties.verifyToken();
		if (expected.isBlank() || token == null) {
			return false;
		}
		return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
				token.getBytes(StandardCharsets.UTF_8));
	}

}
