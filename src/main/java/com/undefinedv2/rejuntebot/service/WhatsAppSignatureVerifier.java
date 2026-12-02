package com.undefinedv2.rejuntebot.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.config.WhatsAppProperties;

/**
 * Valida el header {@code X-Hub-Signature-256} que Meta manda en cada POST al webhook:
 * {@code sha256=<HMAC-SHA256 del body crudo, usando el App Secret como clave>}.
 */
@Component
public class WhatsAppSignatureVerifier {

	private static final String PREFIX = "sha256=";
	private static final String ALGORITHM = "HmacSHA256";

	private final byte[] appSecret;

	public WhatsAppSignatureVerifier(WhatsAppProperties properties) {
		this.appSecret = properties.appSecret().getBytes(StandardCharsets.UTF_8);
	}

	public boolean isValid(byte[] body, String signatureHeader) {
		if (appSecret.length == 0 || signatureHeader == null || !signatureHeader.startsWith(PREFIX)) {
			return false;
		}
		byte[] received;
		try {
			received = HexFormat.of().parseHex(signatureHeader.substring(PREFIX.length()));
		}
		catch (IllegalArgumentException ex) {
			return false;
		}
		return MessageDigest.isEqual(hmac(body), received);
	}

	private byte[] hmac(byte[] body) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(appSecret, ALGORITHM));
			return mac.doFinal(body);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("No se pudo calcular el HMAC de la firma de WhatsApp", ex);
		}
	}

}
