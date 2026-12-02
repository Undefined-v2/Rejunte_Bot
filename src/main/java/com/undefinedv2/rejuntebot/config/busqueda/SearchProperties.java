package com.undefinedv2.rejuntebot.config.busqueda;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración del buscador de recetas (Tavily).
 *
 * @param apiKey API key de Tavily ({@code SEARCH_API_KEY})
 * @param baseUrl URL base de la API, sin {@code /search}
 * @param maxResults cuántos resultados devolver en total (Tavily acepta hasta 20 por consulta)
 * @param country país al que se le da prioridad, en minúscula y en inglés, como lo pide Tavily
 * @param timeout cuánto esperar la respuesta
 */
@ConfigurationProperties("search")
public record SearchProperties(String apiKey,
		@DefaultValue("https://api.tavily.com") String baseUrl,
		@DefaultValue("10") int maxResults,
		@DefaultValue("argentina") String country,
		@DefaultValue("20s") Duration timeout) {

	public boolean hasApiKey() {
		return apiKey != null && !apiKey.isBlank();
	}

}
