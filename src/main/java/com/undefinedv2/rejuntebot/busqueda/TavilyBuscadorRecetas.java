package com.undefinedv2.rejuntebot.busqueda;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.undefinedv2.rejuntebot.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.ai.AiProviderException;
import com.undefinedv2.rejuntebot.ingredientes.Confianza;
import com.undefinedv2.rejuntebot.ingredientes.Ingrediente;
import com.undefinedv2.rejuntebot.ingredientes.ListaIngredientes;

/**
 * Busca recetas con la API de Tavily ({@code POST /search}).
 *
 * <p>Hace una consulta con los ingredientes seguros y, si hay alguno dudoso, otra con todos.
 * Junta los resultados, saca las URLs repetidas y se queda con los más relevantes.
 */
@Component
public class TavilyBuscadorRecetas implements BuscadorRecetas {

	private static final Logger log = LoggerFactory.getLogger(TavilyBuscadorRecetas.class);

	/** Con más ingredientes la consulta queda tan específica que no encuentra nada. */
	static final int MAX_INGREDIENTES_POR_CONSULTA = 6;

	private final RestClient restClient;

	private final SearchProperties properties;

	public TavilyBuscadorRecetas(RestClient tavilyRestClient, SearchProperties properties) {
		this.restClient = tavilyRestClient;
		this.properties = properties;
	}

	@Override
	public List<ResultadoBusqueda> buscar(ListaIngredientes ingredientes) {
		if (!properties.hasApiKey()) {
			throw new AiNotConfiguredException("Falta configurar SEARCH_API_KEY.");
		}
		List<String> consultas = consultas(ingredientes);

		List<TavilyResult> todos = new ArrayList<>();
		for (String consulta : consultas) {
			todos.addAll(consultar(consulta));
		}

		Map<String, TavilyResult> porUrl = new LinkedHashMap<>();
		todos.stream()
			.filter(r -> esValido(r))
			.sorted(Comparator.comparingDouble(TavilyResult::puntaje).reversed())
			.forEach(r -> porUrl.putIfAbsent(normalizarUrl(r.url()), r));

		List<ResultadoBusqueda> resultados = porUrl.values()
			.stream()
			.limit(properties.maxResults())
			.map(r -> new ResultadoBusqueda(r.title().strip(), r.url().strip(), r.content() == null ? "" : r.content().strip()))
			.toList();
		log.info("Tavily: {} consulta(s), {} resultado(s) únicos", consultas.size(), resultados.size());
		return resultados;
	}

	/** Arma 1 o 2 consultas en español a partir de los ingredientes. */
	static List<String> consultas(ListaIngredientes ingredientes) {
		if (ingredientes == null || ingredientes.ingredientes() == null) {
			throw new IllegalArgumentException("La lista de ingredientes está vacía");
		}
		List<Ingrediente> validos = ingredientes.ingredientes()
			.stream()
			.filter(Objects::nonNull)
			.filter(i -> i.nombre() != null && !i.nombre().isBlank())
			.toList();
		if (validos.isEmpty()) {
			throw new IllegalArgumentException("La lista de ingredientes está vacía");
		}

		List<String> seguros = validos.stream()
			.filter(i -> i.confianza() != Confianza.DUDOSO)
			.map(i -> i.nombre().strip())
			.toList();
		List<String> todos = validos.stream().map(i -> i.nombre().strip()).toList();

		List<String> consultas = new ArrayList<>();
		if (!seguros.isEmpty()) {
			consultas.add(consulta(seguros));
		}
		if (seguros.size() < todos.size()) {
			consultas.add(consulta(todos));
		}
		return consultas;
	}

	private static String consulta(List<String> nombres) {
		return "receta con " + String.join(" ", nombres.stream().limit(MAX_INGREDIENTES_POR_CONSULTA).toList());
	}

	private List<TavilyResult> consultar(String consulta) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("query", consulta);
		body.put("max_results", properties.maxResults());
		body.put("search_depth", "basic");
		body.put("topic", "general");
		body.put("country", properties.country());

		TavilyResponse response;
		try {
			response = restClient.post()
				.uri("/search")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(TavilyResponse.class);
		}
		catch (RestClientResponseException ex) {
			log.warn("Tavily respondió {}: {}", ex.getStatusCode(), ex.getResponseBodyAsString());
			throw new AiProviderException("El buscador de recetas respondió con error " + ex.getStatusCode().value() + ".",
					ex);
		}
		catch (ResourceAccessException ex) {
			throw new AiProviderException("No se pudo conectar con el buscador de recetas.", ex);
		}
		if (response == null || response.results() == null) {
			return List.of();
		}
		return response.results();
	}

	private static boolean esValido(TavilyResult resultado) {
		return resultado != null && resultado.title() != null && !resultado.title().isBlank() && resultado.url() != null
				&& (resultado.url().startsWith("https://") || resultado.url().startsWith("http://"));
	}

	/** Para detectar repetidos: la misma página con o sin barra final, o con el host en mayúscula. */
	static String normalizarUrl(String url) {
		String limpia = url.strip();
		int fragmento = limpia.indexOf('#');
		if (fragmento >= 0) {
			limpia = limpia.substring(0, fragmento);
		}
		while (limpia.endsWith("/")) {
			limpia = limpia.substring(0, limpia.length() - 1);
		}
		return limpia.toLowerCase();
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record TavilyResponse(List<TavilyResult> results) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record TavilyResult(String title, String url, String content, Double score) {

		double puntaje() {
			return score == null ? 0 : score;
		}

	}

}
