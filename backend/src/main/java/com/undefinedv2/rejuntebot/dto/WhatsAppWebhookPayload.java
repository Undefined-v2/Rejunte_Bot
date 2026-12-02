package com.undefinedv2.rejuntebot.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Payload que Meta envía por POST al webhook de WhatsApp Cloud API.
 *
 * <p>Estructura: {@code object -> entry[] -> changes[] -> value -> messages[]}.
 * Se ignoran los campos desconocidos para no romper si Meta agrega cosas nuevas.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WhatsAppWebhookPayload(String object, List<Entry> entry) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Entry(String id, List<Change> changes) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Change(String field, Value value) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Value(
			@JsonProperty("messaging_product") String messagingProduct,
			Metadata metadata,
			List<Contact> contacts,
			List<Message> messages) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Metadata(
			@JsonProperty("display_phone_number") String displayPhoneNumber,
			@JsonProperty("phone_number_id") String phoneNumberId) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Contact(Profile profile, @JsonProperty("wa_id") String waId) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Profile(String name) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Message(String from, String id, String timestamp, String type, Text text) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Text(String body) {
	}

}
