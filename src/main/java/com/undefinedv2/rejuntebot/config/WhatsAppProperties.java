package com.undefinedv2.rejuntebot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de WhatsApp Cloud API ({@code whatsapp.*} en application.properties,
 * alimentada desde el .env o variables de entorno).
 *
 * @param verifyToken token que inventamos y cargamos en Meta para verificar el webhook
 * @param appSecret App Secret de Meta, para validar X-Hub-Signature-256
 */
@ConfigurationProperties("whatsapp")
public record WhatsAppProperties(String verifyToken, String appSecret) {

	public WhatsAppProperties {
		verifyToken = verifyToken == null ? "" : verifyToken;
		appSecret = appSecret == null ? "" : appSecret;
	}

}
