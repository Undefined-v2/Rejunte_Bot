package com.undefinedv2.rejuntebot.config.chat;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Límites del chat.
 *
 * @param maxFiles archivos por mensaje
 * @param maxTextLength caracteres del texto de un mensaje
 * @param historyTurns mensajes anteriores (del usuario y de la IA) que se le pasan a la IA
 * @param maxConversations conversaciones guardadas en memoria; al pasarse se descarta la más vieja
 * @param heartbeatInterval cada cuánto se manda un comentario {@code : ping} en el stream para que
 * los proxies no corten la conexión mientras la IA trabaja
 * @param confirmAudio si un mensaje con audio primero devuelve una Transcripción para que el
 * usuario confirme lo que se entendió, antes de armar Recetas
 */
@ConfigurationProperties("chat")
public record ChatProperties(@DefaultValue("5") int maxFiles, @DefaultValue("2000") int maxTextLength,
		@DefaultValue("10") int historyTurns, @DefaultValue("1000") int maxConversations,
		@DefaultValue("15s") Duration heartbeatInterval, @DefaultValue("true") boolean confirmAudio) {
}
