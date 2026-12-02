package com.undefinedv2.rejuntebot.config.limite;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Límites de uso del chat.
 *
 * @param enabled si se aplican los límites
 * @param perIpPerHour mensajes por IP en una hora. Es generoso porque mucha gente en el mismo wifi
 * puede compartir la IP
 * @param dailyGlobal mensajes por día entre todos los usuarios
 */
@ConfigurationProperties("limits")
public record LimitsProperties(@DefaultValue("true") boolean enabled,
		@DefaultValue("30") int perIpPerHour,
		@DefaultValue("500") int dailyGlobal) {
}
