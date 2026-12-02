package com.undefinedv2.rejuntebot.chat;

/** Mensaje solo de texto, para el endpoint JSON. */
public record TextMessageRequest(String conversationId, String text) {
}
