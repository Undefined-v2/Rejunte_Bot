package com.undefinedv2.rejuntebot.service.recetas;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.model.recetas.RecipeCategory;

/**
 * Arma el prompt para buscar recetas. Se divide en dos partes, igual que la Responses API:
 * {@link #instrucciones()} va en el campo {@code instructions} y {@link #entrada(List, List)}
 * en el campo {@code input}.
 *
 * <p>Las categorías salen de {@link RecipeCategory}, así su definición vive en un solo lugar.
 */
@Component
public class RecetasPrompt {

	static final int RECETAS_MIN = 2;
	static final int RECETAS_MAX = 3;
	static final int MAX_INGREDIENTES_FALTANTES = 2;

	private static final String PLANTILLA = """
			Sos un asistente de cocina para gente de Argentina. Te paso la lista de ingredientes \
			que alguien tiene en la heladera y tenés que recomendarle recetas reales.

			Usá la búsqueda web para encontrar las recetas. No inventes recetas ni links: cada \
			receta tiene que venir de una página que encontraste, con su URL.

			Clasificá las recetas en estas categorías:
			%s

			Reglas:
			- Para cada categoría, buscá entre %d y %d recetas distintas.
			- Las recetas tienen que usar principalmente los ingredientes de la lista.
			- Asumí que hay sal, pimienta, aceite y agua; no los cuentes como faltantes.
			- Cada receta puede necesitar como máximo %d ingredientes que no estén en la lista. \
			Indicá cuáles son.
			- Los ingredientes marcados con [no seguro] puede que no estén: preferí recetas que \
			no dependan de ellos.
			- Priorizá sitios en español, preferentemente de Argentina.
			- Indicá el tiempo total aproximado en minutos y en una frase por qué la receta entra \
			en esa categoría.
			- Escribí todo en español rioplatense.
			""";

	public String instrucciones() {
		String categorias = Arrays.stream(RecipeCategory.values())
			.map(c -> "- %s (%s): %s".formatted(c.name(), c.getLabel(), c.getDescription()))
			.collect(Collectors.joining("\n"));
		return PLANTILLA.formatted(categorias, RECETAS_MIN, RECETAS_MAX, MAX_INGREDIENTES_FALTANTES);
	}

	/**
	 * @param ingredients los Ingredientes del usuario
	 * @param uncertainIngredients los Ingredientes dudosos; se marcan con {@code [no seguro]}
	 */
	public String entrada(List<String> ingredients, List<String> uncertainIngredients) {
		Stream<String> seguros = nombres(ingredients).map(n -> "- " + n);
		Stream<String> dudosos = nombres(uncertainIngredients).map(n -> "- " + n + " [no seguro]");
		List<String> lineas = Stream.concat(seguros, dudosos).toList();
		if (lineas.isEmpty()) {
			throw new IllegalArgumentException("La lista de ingredientes está vacía");
		}
		return "Ingredientes que tengo:\n" + String.join("\n", lineas);
	}

	private static Stream<String> nombres(List<String> lista) {
		return lista == null ? Stream.empty()
				: lista.stream().filter(Objects::nonNull).map(String::strip).filter(n -> !n.isEmpty());
	}

}
