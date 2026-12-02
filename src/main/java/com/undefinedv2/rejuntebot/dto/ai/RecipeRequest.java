package com.undefinedv2.rejuntebot.dto.ai;

import java.util.List;

import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;

/**
 * Pedido a la IA: el mensaje actual (texto y archivos) más los mensajes anteriores de la
 * Conversación.
 *
 * @param noQuestions si es {@code true}, la IA no puede responder con una Consulta
 */
public record RecipeRequest(String text, List<MediaAttachment> media, List<ConversationTurn> history,
		boolean noQuestions) {

	public RecipeRequest {
		media = media == null ? List.of() : List.copyOf(media);
		history = history == null ? List.of() : List.copyOf(history);
	}

	public RecipeRequest(String text, List<MediaAttachment> media, List<ConversationTurn> history) {
		this(text, media, history, false);
	}

	/**
	 * El mismo pedido, pero sin permitir una Consulta: lo que no se confirmó se descarta y se arman
	 * las Recetas con los Ingredientes que quedan.
	 */
	public RecipeRequest withoutQuestions() {
		return new RecipeRequest(text, media, history, true);
	}

}
