package com.undefinedv2.rejuntebot.busqueda;

import java.util.List;

import com.undefinedv2.rejuntebot.ingredientes.ListaIngredientes;

public interface BuscadorRecetas {

	/**
	 * Busca en la web recetas que usen esos ingredientes.
	 *
	 * @return resultados sin URLs repetidas, los más relevantes primero
	 */
	List<ResultadoBusqueda> buscar(ListaIngredientes ingredientes);

}
