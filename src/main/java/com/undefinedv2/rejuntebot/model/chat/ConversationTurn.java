package com.undefinedv2.rejuntebot.model.chat;

/** Un mensaje anterior de la conversación, guardado como texto para dárselo de contexto a la IA. */
public record ConversationTurn(Role role, String content) {

	public enum Role {
		USER, ASSISTANT
	}

}
