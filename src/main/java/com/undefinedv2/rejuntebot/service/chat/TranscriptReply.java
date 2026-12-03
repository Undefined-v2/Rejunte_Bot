package com.undefinedv2.rejuntebot.service.chat;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cómo respondió el usuario a una Transcripción. Se decide sin la IA: solo cuenta como
 * confirmación o rechazo un mensaje corto que no dice nada más; cualquier otra cosa es una
 * corrección y se usa tal cual como el pedido.
 */
public enum TranscriptReply {

	/** "sí", "dale", "exacto": el pedido es la Transcripción. */
	CONFIRM,

	/** "no", "no es eso", sin decir qué era: hay que pedirle que lo repita. */
	REJECT,

	/** Cualquier otra cosa ("no, dije arroz y fideos"): el pedido es lo que escribió. */
	CORRECTION;

	private static final String CONFIRM_WORD = "(si+|sip|sep|dale|exacto|exactamente|correcto|perfecto|ok|okey"
			+ "|eso|asi es|tal cual|es eso|eso es|esta bien|bien|joya|genial|de una|claro|obvio)";

	/** Una o más afirmaciones, opcionalmente seguidas de un "armame algo" o parecido. */
	private static final Pattern CONFIRM_PATTERN = Pattern.compile("^" + CONFIRM_WORD + "( " + CONFIRM_WORD + ")*"
			+ "( (armame|haceme|hacelo|segui|mandale|adelante|dale)( algo| las recetas| la receta)?)?$");

	private static final Pattern REJECT_PATTERN = Pattern
		.compile("^(no+|nop|nope|para nada|no es eso|eso no|no era eso|no dije eso|no no|mal|esta mal)$");

	public static TranscriptReply classify(String text) {
		String normalized = normalize(text);
		if (CONFIRM_PATTERN.matcher(normalized).matches()) {
			return CONFIRM;
		}
		if (REJECT_PATTERN.matcher(normalized).matches()) {
			return REJECT;
		}
		return CORRECTION;
	}

	/** Minúsculas, sin tildes, sin signos y con un solo espacio entre palabras. */
	private static String normalize(String text) {
		if (text == null) {
			return "";
		}
		return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.replaceAll("[^a-z0-9 ]", " ")
			.replaceAll("\\s+", " ")
			.strip();
	}

}
