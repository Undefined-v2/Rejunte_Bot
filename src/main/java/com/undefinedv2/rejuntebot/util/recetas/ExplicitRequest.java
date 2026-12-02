package com.undefinedv2.rejuntebot.util.recetas;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Señales de que el usuario hizo un pedido explícito (una preparación o cocción concreta), que es
 * lo único que justifica una Alternativa saludable. El modelo a veces dice que hubo pedido cuando el
 * usuario solo listó ingredientes ("tengo papas y salchichas"), así que en un mensaje de texto se
 * exige además alguna de estas señales.
 */
public final class ExplicitRequest {

	private static final Pattern MARKERS = Pattern.compile("\\b(quiero|quisiera|queria|tengo ganas|con ganas"
			+ "|se me antoja|antojo|me pinta|recetas? (?:de|para)|buscame|como (?:se )?hago|como se hace|haceme|hacime|preparame|frit[oa]s?)\\b");

	private ExplicitRequest() {
	}

	public static boolean hasMarkers(String text) {
		if (text == null || text.isBlank()) {
			return false;
		}
		String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "");
		return MARKERS.matcher(normalized).find();
	}

}
