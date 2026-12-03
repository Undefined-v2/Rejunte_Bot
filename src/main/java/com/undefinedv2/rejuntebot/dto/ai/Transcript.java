package com.undefinedv2.rejuntebot.dto.ai;

/**
 * Lo que la IA entendió de los audios del usuario (junto con lo que escribió en el mismo mensaje).
 *
 * @param text el pedido como lo entendió, en primera persona; {@code null} si no entendió nada
 * @param understood si se pudo entender lo que dijo
 */
public record Transcript(String text, boolean understood) {

	public Transcript {
		text = text == null || text.isBlank() ? null : text.strip();
		understood = understood && text != null;
	}

	public static Transcript notUnderstood() {
		return new Transcript(null, false);
	}

}
