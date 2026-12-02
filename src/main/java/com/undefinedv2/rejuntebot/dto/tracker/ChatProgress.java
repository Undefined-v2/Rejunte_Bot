package com.undefinedv2.rejuntebot.dto.tracker;

/**
 * Aviso de progreso mientras la IA arma la respuesta.
 *
 * @param stage etapa, para que el frontend pueda elegir ícono o animación: {@code analyzing},
 * {@code thinking}, {@code ingredients}, {@code recipe}, {@code searching} o
 * {@code waiting}
 * @param message texto listo para mostrar al usuario
 */
public record ChatProgress(String stage, String message) {

	public static final String ANALYZING = "analyzing";

	public static final String THINKING = "thinking";

	public static final String INGREDIENTS = "ingredients";

	public static final String RECIPE = "recipe";

	public static final String SEARCHING = "searching";

	public static final String WAITING = "waiting";

}
