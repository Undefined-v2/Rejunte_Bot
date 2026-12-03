package com.undefinedv2.rejuntebot.config.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de Gemini, que se usa solo para la Transcripción de los audios. Se llama por su API
 * compatible con OpenAI ({@code /chat/completions}), con los audios como {@code input_audio}.
 *
 * @param apiKey API key de Google AI Studio ({@code GEMINI_API_KEY}); sin ella, los audios los
 * transcribe Nemotron
 * @param baseUrl URL base de la API compatible con OpenAI, sin {@code /chat/completions}
 * @param model id del modelo; tiene que aceptar audio
 * @param maxTokens tope de tokens de la respuesta (incluye el razonamiento del modelo)
 * @param reasoningEffort cuánto razona el modelo ({@code low}, {@code medium}...); vacío para no
 * mandarlo y usar el del modelo
 * @param timeout cuánto esperar la respuesta
 * @param maxRetries cuántas veces reintentar si la API responde 429
 * @param retryWait espera antes de reintentar, si la API no dice cuánto
 */
@ConfigurationProperties("gemini")
public record GeminiProperties(String apiKey,
		@DefaultValue("https://generativelanguage.googleapis.com/v1beta/openai") String baseUrl,
		@DefaultValue("gemini-3.5-flash-lite") String model,
		@DefaultValue("2048") int maxTokens,
		@DefaultValue("low") String reasoningEffort,
		@DefaultValue("30s") Duration timeout,
		@DefaultValue("1") int maxRetries,
		@DefaultValue("2s") Duration retryWait) {

	public boolean hasApiKey() {
		return apiKey != null && !apiKey.isBlank();
	}

}
