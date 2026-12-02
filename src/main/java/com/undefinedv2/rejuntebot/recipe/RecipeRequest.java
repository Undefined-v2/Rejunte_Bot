package com.undefinedv2.rejuntebot.recipe;

import java.util.List;

import com.undefinedv2.rejuntebot.media.MediaAttachment;

/**
 * Pedido de recetas: el mensaje actual (texto y archivos) más los mensajes anteriores de la
 * conversación.
 */
public record RecipeRequest(String text, List<MediaAttachment> media, List<ConversationTurn> history) {

	public RecipeRequest {
		media = media == null ? List.of() : List.copyOf(media);
		history = history == null ? List.of() : List.copyOf(history);
	}

}
