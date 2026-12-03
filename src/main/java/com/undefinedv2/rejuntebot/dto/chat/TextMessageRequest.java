package com.undefinedv2.rejuntebot.dto.chat;

/**
 * Mensaje solo de texto, para el endpoint JSON.
 *
 * @param confirmTranscript {@code true} para confirmar la Transcripción pendiente tal cual (el texto
 * puede ir vacío)
 */
public record TextMessageRequest(String conversationId, String text, Boolean confirmTranscript) {
}
