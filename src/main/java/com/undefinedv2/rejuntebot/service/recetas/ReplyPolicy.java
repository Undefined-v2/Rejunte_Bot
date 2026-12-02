package com.undefinedv2.rejuntebot.service.recetas;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.util.recetas.ExplicitRequest;
import com.undefinedv2.rejuntebot.util.recetas.PantryBasics;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reglas del dominio que se aplican a la respuesta del modelo con el contexto de la Conversación,
 * porque el modelo no siempre las respeta:
 * <ul>
 * <li>Lo que el usuario escribe nunca es dudoso: en un mensaje solo de texto no hay Ingredientes
 * dudosos (si el modelo vuelve a preguntar, lo no confirmado se descarta).</li>
 * <li>En un mensaje solo de texto, los Ingredientes tienen que haberlos nombrado el usuario
 * ({@link IngredientGrounding}), y lo que una Receta usa tiene que estar entre esos Ingredientes
 * (si no, es un Faltante).</li>
 * <li>En un mensaje solo de texto, una Alternativa saludable solo existe si el usuario hizo un pedido
 * explícito ({@link ExplicitRequest}).</li>
 * <li>Los Básicos de despensa no son Faltantes, salvo que el usuario haya hablado de ellos
 * ({@link PantryBasics}).</li>
 * </ul>
 */
@Component
public class ReplyPolicy {

	private final IngredientGrounding grounding;

	private final JsonMapper jsonMapper;

	public ReplyPolicy(IngredientGrounding grounding, JsonMapper jsonMapper) {
		this.grounding = grounding;
		this.jsonMapper = jsonMapper;
	}

	public Reply apply(Reply reply, String text, boolean hasMedia, List<ConversationTurn> history) {
		String userText = userText(text, history);
		if (!hasMedia) {
			boolean explicit = ExplicitRequest.hasMarkers(text);
			reply = reply.withUncertainIngredients(List.of());
			reply = grounding.apply(knownText(userText, history), reply, explicit);
			if (reply.ingredients().isEmpty()) {
				reply = moveAllIngredientsToUsed(reply);
			}
			else {
				reply = grounding.moveUngroundedUsedToMissing(reply);
			}
			if (!explicit) {
				reply = reply.withRecipes(reply.recipes().stream().map(r -> r.withHealthyAlternative(false)).toList());
			}
		}
		else if (reply.ingredients().isEmpty()) {
			reply = moveAllIngredientsToUsed(reply);
		}
		return PantryBasics.removeFromMissing(reply, userText);
	}

	/**
	 * Si el usuario pidió una receta sin haber mencionado ningún Ingrediente, no tiene sentido
	 * mostrarle una lista de "faltantes": todos los ingredientes de la receta van en
	 * {@code usedIngredients} y {@code missingIngredients} queda vacío.
	 */
	private static Reply moveAllIngredientsToUsed(Reply reply) {
		if (reply.recipes().isEmpty()) {
			return reply;
		}
		List<Recipe> recipes = reply.recipes().stream().map(recipe -> {
			if (recipe.missingIngredients().isEmpty()) {
				return recipe;
			}
			List<String> all = new ArrayList<>(recipe.usedIngredients());
			for (String item : recipe.missingIngredients()) {
				if (all.stream().noneMatch(existing -> existing.equalsIgnoreCase(item))) {
					all.add(item);
				}
			}
			return recipe.withIngredients(all, List.of());
		}).toList();
		return reply.withRecipes(recipes);
	}

	/** Todo lo que escribió el usuario en la Conversación, incluido este mensaje. */
	private static String userText(String text, List<ConversationTurn> history) {
		StringBuilder said = new StringBuilder(text);
		history.stream()
			.filter(turn -> turn.role() == ConversationTurn.Role.USER)
			.forEach(turn -> said.append('\n').append(turn.content()));
		return said.toString();
	}

	/**
	 * Lo que escribió el usuario más los Ingredientes y dudosos de respuestas anteriores (que pueden
	 * venir de fotos o audios; un dudoso puede confirmarse con un "sí"). No incluye las Recetas ni los
	 * mensajes de Rejunte, para que un Faltante sugerido no cuente como si el usuario lo tuviera.
	 */
	private String knownText(String userText, List<ConversationTurn> history) {
		StringBuilder known = new StringBuilder(userText);
		for (ConversationTurn turn : history) {
			if (turn.role() != ConversationTurn.Role.ASSISTANT) {
				continue;
			}
			try {
				Reply previous = jsonMapper.readValue(turn.content(), Reply.class);
				previous.ingredients().forEach(i -> known.append('\n').append(i));
				previous.uncertainIngredients().forEach(i -> known.append('\n').append(i));
			}
			catch (JacksonException ignored) {
				// Turno con otro formato: no aporta ingredientes.
			}
		}
		return known.toString();
	}

}
