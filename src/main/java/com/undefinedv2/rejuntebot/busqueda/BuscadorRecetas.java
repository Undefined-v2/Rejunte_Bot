package com.undefinedv2.rejuntebot.busqueda;

import java.util.List;

public interface BuscadorRecetas {

	/**
	 * Busca en la web recetas que usen esos ingredientes.
	 *
	 * @param ingredients los Ingredientes del usuario
	 * @param uncertainIngredients los Ingredientes dudosos (pueden no estar)
	 * @return resultados sin URLs repetidas, los más relevantes primero
	 */
	List<ResultadoBusqueda> buscar(List<String> ingredients, List<String> uncertainIngredients);

}
