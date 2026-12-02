package com.undefinedv2.rejuntebot.recetas;

import java.util.Arrays;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.ingredientes.Confianza;
import com.undefinedv2.rejuntebot.ingredientes.Ingrediente;
import com.undefinedv2.rejuntebot.ingredientes.ListaIngredientes;

/**
 * Arma el prompt para buscar recetas. Se divide en dos partes, igual que la Responses API:
 * {@link #instrucciones()} va en el campo {@code instructions} y {@link #entrada(ListaIngredientes)}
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

	public String entrada(ListaIngredientes lista) {
		if (lista == null || lista.ingredientes() == null || lista.ingredientes().isEmpty()) {
			throw new IllegalArgumentException("La lista de ingredientes está vacía");
		}
		return lista.ingredientes()
			.stream()
			.map(RecetasPrompt::linea)
			.collect(Collectors.joining("\n", "Ingredientes que tengo:\n", ""));
	}

	private static String linea(Ingrediente ingrediente) {
		StringBuilder linea = new StringBuilder("- ").append(ingrediente.nombre());
		String cantidad = ingrediente.cantidadAproximada();
		if (cantidad != null && !cantidad.isBlank()) {
			linea.append(" (").append(cantidad).append(")");
		}
		if (ingrediente.confianza() == Confianza.DUDOSO) {
			linea.append(" [no seguro]");
		}
		return linea.toString();
	}

}
