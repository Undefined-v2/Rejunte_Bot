package com.undefinedv2.rejuntebot.service.busqueda;

import java.net.URI;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.undefinedv2.rejuntebot.config.busqueda.SearchProperties;
import com.undefinedv2.rejuntebot.dto.busqueda.ResultadoBusqueda;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;

/**
 * Busca recetas con la API de Tavily ({@code POST /search}).
 *
 * <p>Si el modelo armó una consulta, busca con esa. Si no, o si no encuentra nada, hace una consulta
 * con los ingredientes seguros y, si hay alguno dudoso, otra con todos. Junta los resultados, saca
 * las URLs repetidas y se queda con los más relevantes.
 */
@Component
public class TavilyBuscadorRecetas implements BuscadorRecetas {

	private static final Logger log = LoggerFactory.getLogger(TavilyBuscadorRecetas.class);

	/** Con más ingredientes la consulta queda tan específica que no encuentra nada. */
	static final int MAX_INGREDIENTES_POR_CONSULTA = 6;

	/** Tavily acepta hasta 400 caracteres; una consulta de buscador real es mucho más corta. */
	static final int MAX_LARGO_CONSULTA = 150;

	private final RestClient restClient;

	private final SearchProperties properties;

	public TavilyBuscadorRecetas(RestClient tavilyRestClient, SearchProperties properties) {
		this.restClient = tavilyRestClient;
		this.properties = properties;
	}

	@Override
	public List<ResultadoBusqueda> buscar(String consulta, List<String> ingredients,
			List<String> uncertainIngredients) {
		if (!properties.hasApiKey()) {
			throw new AiNotConfiguredException("Falta configurar SEARCH_API_KEY.");
		}
		String delModelo = limpiarConsulta(consulta);
		boolean hayIngredientes = !nombres(ingredients).isEmpty() || !nombres(uncertainIngredients).isEmpty();
		if (delModelo == null) {
			return buscarCon(consultas(ingredients, uncertainIngredients));
		}
		List<ResultadoBusqueda> resultados = buscarCon(List.of(delModelo));
		if (resultados.isEmpty() && hayIngredientes) {
			log.info("Tavily: la consulta del modelo no encontró nada; se busca con los ingredientes");
			return buscarCon(consultas(ingredients, uncertainIngredients));
		}
		return resultados;
	}

	/**
	 * Deja la consulta del modelo lista para el buscador: en una línea, no muy larga y con la palabra
	 * "receta", para que no traiga páginas que no son recetas. {@code null} si no hay consulta.
	 */
	static String limpiarConsulta(String consulta) {
		if (consulta == null) {
			return null;
		}
		String limpia = consulta.replaceAll("\\s+", " ").strip();
		if (limpia.isEmpty()) {
			return null;
		}
		if (limpia.length() > MAX_LARGO_CONSULTA) {
			limpia = limpia.substring(0, MAX_LARGO_CONSULTA).strip();
		}
		String sinTildes = Normalizer.normalize(limpia.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "");
		return sinTildes.contains("receta") ? limpia : "receta " + limpia;
	}

	private List<ResultadoBusqueda> buscarCon(List<String> consultas) {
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
		log.info("Tavily: consultas {}, {} resultado(s) únicos", consultas, resultados.size());
		return resultados;
	}

	/**
	 * Arma 1 o 2 consultas en español: una con los Ingredientes seguros y, si hay dudosos, otra con
	 * todos.
	 */
	static List<String> consultas(List<String> ingredients, List<String> uncertainIngredients) {
		List<String> seguros = nombres(ingredients);
		List<String> todos = new ArrayList<>(seguros);
		todos.addAll(nombres(uncertainIngredients));
		if (todos.isEmpty()) {
			throw new IllegalArgumentException("La lista de ingredientes está vacía");
		}

		List<String> consultas = new ArrayList<>();
		if (!seguros.isEmpty()) {
			consultas.add(consulta(seguros));
		}
		if (seguros.size() < todos.size()) {
			consultas.add(consulta(todos));
		}
		return consultas;
	}

	private static List<String> nombres(List<String> lista) {
		return lista == null ? List.of()
				: lista.stream().filter(Objects::nonNull).map(String::strip).filter(n -> !n.isEmpty()).toList();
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
				&& (resultado.url().startsWith("https://") || resultado.url().startsWith("http://"))
				&& esRecetaParaLeer(resultado.url());
	}

	/** Videos y redes sociales: no son una receta para leer. */
	private static final Set<String> SITIOS_DESCARTADOS = Set.of("youtube.com", "youtu.be", "facebook.com",
			"instagram.com", "tiktok.com", "pinterest.com", "x.com", "twitter.com");

	/** Partes de la ruta de una página de resultados de búsqueda ("cookpad.com/ar/buscar/torta"). */
	private static final Pattern RUTA_DE_BUSQUEDA = Pattern.compile("/(buscar|busqueda|search|tag|tags)(/|$)");

	/**
	 * Si el link lleva a una receta puntual. Se descartan las páginas de resultados de búsqueda de
	 * otros sitios ("981 recetas caseras"), los videos y las redes sociales.
	 */
	static boolean esRecetaParaLeer(String url) {
		URI uri;
		try {
			uri = URI.create(url.strip());
		}
		catch (IllegalArgumentException ex) {
			return false;
		}
		String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
		boolean sitioDescartado = SITIOS_DESCARTADOS.stream()
			.anyMatch(sitio -> host.equals(sitio) || host.endsWith("." + sitio));
		String ruta = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
		return !host.isEmpty() && !sitioDescartado && !RUTA_DE_BUSQUEDA.matcher(ruta).find();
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
