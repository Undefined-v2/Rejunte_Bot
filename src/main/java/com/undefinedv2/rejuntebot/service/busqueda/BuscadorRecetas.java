package com.undefinedv2.rejuntebot.service.busqueda;

import java.util.List;

import com.undefinedv2.rejuntebot.dto.busqueda.ResultadoBusqueda;

public interface BuscadorRecetas {

	/**
	 * Busca recetas en la web. Si hay una consulta del modelo, busca con esa; si no hay, o no
	 * encuentra nada, busca con los ingredientes.
	 *
	 * @param consulta la consulta que armó el modelo con lo que entendió del pedido (puede ser
	 * {@code null})
	 * @param ingredients los Ingredientes del usuario
	 * @param uncertainIngredients los Ingredientes dudosos (pueden no estar)
	 * @return resultados sin URLs repetidas, los más relevantes primero
	 */
	List<ResultadoBusqueda> buscar(String consulta, List<String> ingredients, List<String> uncertainIngredients);

}
