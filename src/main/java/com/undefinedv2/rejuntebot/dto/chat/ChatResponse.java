package com.undefinedv2.rejuntebot.dto.chat;

import java.util.List;
import java.util.UUID;

import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.model.recetas.ReplyKind;

/**
 * Respuesta de la API. Ver {@code docs/api.md}.
 *
 * @param kind {@code recipes}, {@code question} (Consulta), {@code guide} (Guía) o
 * {@code transcript} (Transcripción)
 * @param ingredients los Ingredientes que el usuario tiene según la Conversación
 * @param uncertainIngredients los Ingredientes dudosos a confirmar; solo en una Consulta
 * @param webRecipes recetas reales de la web para ese pedido; solo en una respuesta con Recetas
 * @param transcript lo que Rejunte entendió de los audios, para confirmar o corregir; solo en una
 * Transcripción
 */
public record ChatResponse(UUID conversationId, ReplyKind kind, String message, List<String> ingredients,
		List<String> uncertainIngredients, List<Recipe> recipes, List<WebRecipe> webRecipes, String transcript) {

	public static ChatResponse of(UUID conversationId, Reply reply, List<WebRecipe> webRecipes) {
		// Una Guía no muestra Ingredientes, aunque la Conversación ya tenga algunos (por ejemplo, si el
		// mensaje no tenía que ver con cocinar). Se conservan en el historial, no en la respuesta.
		List<String> ingredients = reply.kind() == ReplyKind.GUIDE ? List.of() : reply.ingredients();
		return new ChatResponse(conversationId, reply.kind(), reply.message(), ingredients,
				reply.uncertainIngredients(), reply.recipes(), List.copyOf(webRecipes), reply.transcript());
	}

}
