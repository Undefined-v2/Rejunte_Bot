package com.undefinedv2.rejuntebot.config.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de la API de NVIDIA (build.nvidia.com), que es compatible con la de chat
 * completions de OpenAI.
 *
 * @param apiKey API key de build.nvidia.com ({@code NVIDIA_API_KEY})
 * @param baseUrl URL base de la API, sin {@code /chat/completions}
 * @param model id del modelo; tiene que aceptar imagen, video y audio
 * @param maxTokens tope de tokens de la respuesta
 * @param temperature temperatura de muestreo
 * @param enableThinking si el modelo razona antes de responder (más lento, a veces mejor)
 * @param timeout cuánto esperar la respuesta; un video puede tardar
 * @param maxRetries cuántas veces reintentar si la API responde 429
 * @param retryWait espera antes del primer reintento, si la API no dice cuánto; después se duplica
 * @param maxRetryWait espera máxima por reintento; si la API pide más, no se reintenta
 */
@ConfigurationProperties("nvidia")
public record NvidiaProperties(String apiKey,
		@DefaultValue("https://integrate.api.nvidia.com/v1") String baseUrl,
		@DefaultValue("nvidia/nemotron-3-nano-omni-30b-a3b-reasoning") String model,
		@DefaultValue("4096") int maxTokens,
		@DefaultValue("0.3") double temperature,
		@DefaultValue("false") boolean enableThinking,
		@DefaultValue("120s") Duration timeout,
		@DefaultValue("2") int maxRetries,
		@DefaultValue("2s") Duration retryWait,
		@DefaultValue("10s") Duration maxRetryWait) {

	public boolean hasApiKey() {
		return apiKey != null && !apiKey.isBlank();
	}

}
