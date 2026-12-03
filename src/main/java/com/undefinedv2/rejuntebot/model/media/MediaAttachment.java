package com.undefinedv2.rejuntebot.model.media;

import java.util.Base64;

/**
 * Archivo que mandó el usuario, ya validado. El {@code mimeType} sale de los bytes del archivo,
 * no del Content-Type que declaró el navegador.
 */
public record MediaAttachment(MediaKind kind, String mimeType, byte[] data) {

	public String toDataUri() {
		return "data:" + mimeType + ";base64," + toBase64();
	}

	public String toBase64() {
		return Base64.getEncoder().encodeToString(data);
	}

}
