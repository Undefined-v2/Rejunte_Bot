package com.undefinedv2.rejuntebot.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Límites del chat.
 *
 * @param maxFiles archivos por mensaje
 * @param maxTextLength caracteres del texto de un mensaje
 * @param historyTurns mensajes anteriores (del usuario y de la IA) que se le pasan a la IA
 * @param maxConversations conversaciones guardadas en memoria; al pasarse se descarta la más vieja
 */
@ConfigurationProperties("chat")
public record ChatProperties(@DefaultValue("5") int maxFiles, @DefaultValue("2000") int maxTextLength,
		@DefaultValue("10") int historyTurns, @DefaultValue("1000") int maxConversations) {
}
