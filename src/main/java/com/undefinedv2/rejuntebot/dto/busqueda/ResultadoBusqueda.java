package com.undefinedv2.rejuntebot.dto.busqueda;

/**
 * Un resultado del buscador: una página que probablemente tiene una receta.
 *
 * @param titulo título de la página
 * @param url dirección de la página; es la única URL que el modelo puede devolver después
 * @param fragmento texto de la página que muestra el buscador, para que el modelo sepa de qué trata
 */
public record ResultadoBusqueda(String titulo, String url, String fragmento) {

}
