package com.undefinedv2.rejuntebot.service.busqueda;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.undefinedv2.rejuntebot.config.busqueda.SearchProperties;
import com.undefinedv2.rejuntebot.dto.busqueda.ResultadoBusqueda;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;

class TavilyBuscadorRecetasTests {

	private static final String BASE_URL = "https://tavily.test";

	private MockRestServiceServer server;

	private TavilyBuscadorRecetas buscador(String apiKey, int maxResults) {
		SearchProperties properties = new SearchProperties(apiKey, BASE_URL, maxResults, "argentina",
				Duration.ofSeconds(5));
		RestClient.Builder builder = RestClient.builder()
			.baseUrl(BASE_URL)
			.defaultHeader("Authorization", "Bearer " + apiKey);
		server = MockRestServiceServer.bindTo(builder).build();
		return new TavilyBuscadorRecetas(builder.build(), properties);
	}

	private static String recurso(String path) throws IOException {
		try (InputStream in = TavilyBuscadorRecetasTests.class.getResourceAsStream(path)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** Una heladera con papa y huevo, y algo que podría ser cebolla. */
	private static final List<String> SEGUROS = List.of("papa", "huevo");

	private static final List<String> DUDOSOS = List.of("cebolla");

	@Test
	void buscaConLosSegurosYDespuesConTodosYSacaRepetidos() throws IOException {
		TavilyBuscadorRecetas buscador = buscador("tvly-test", 10);
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Authorization", "Bearer tvly-test"))
			.andExpect(jsonPath("$.query").value("receta con papa huevo"))
			.andExpect(jsonPath("$.max_results").value(10))
			.andExpect(jsonPath("$.search_depth").value("basic"))
			.andExpect(jsonPath("$.topic").value("general"))
			.andExpect(jsonPath("$.country").value("argentina"))
			.andRespond(withSuccess(recurso("/busqueda/tavily-papa-huevo.json"), MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(jsonPath("$.query").value("receta con papa huevo cebolla"))
			.andRespond(withSuccess(recurso("/busqueda/tavily-papa-huevo-cebolla.json"), MediaType.APPLICATION_JSON));

		List<ResultadoBusqueda> resultados = buscador.buscar(null, SEGUROS, DUDOSOS);

		server.verify();
		assertThat(resultados).extracting(ResultadoBusqueda::url)
			.containsExactly("https://cocinerosargentinos.com/recetas/tortilla-de-papas",
					"https://www.recetasgratis.net/receta-de-revuelto-gramajo-12345.html",
					"https://www.paulinacocina.net/papas-rellenas-huevo/");
		assertThat(resultados.getFirst().titulo()).isEqualTo("Tortilla de papas - Cocineros Argentinos");
		assertThat(resultados.getFirst().fragmento()).startsWith("Pelar y cortar las papas");
	}

	@Test
	void respetaElMaximoDeResultados() throws IOException {
		TavilyBuscadorRecetas buscador = buscador("tvly-test", 1);
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(jsonPath("$.query").value("receta con papa"))
			.andExpect(jsonPath("$.max_results").value(1))
			.andRespond(withSuccess(recurso("/busqueda/tavily-papa-huevo.json"), MediaType.APPLICATION_JSON));

		List<ResultadoBusqueda> resultados = buscador.buscar(null, List.of("papa"), List.of());

		server.verify();
		assertThat(resultados).hasSize(1);
	}

	@Test
	void conUnaConsultaDelModeloBuscaSoloConEsa() throws IOException {
		TavilyBuscadorRecetas buscador = buscador("tvly-test", 10);
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(jsonPath("$.query").value("receta roles de canela caseros"))
			.andRespond(withSuccess(recurso("/busqueda/tavily-papa-huevo.json"), MediaType.APPLICATION_JSON));

		List<ResultadoBusqueda> resultados = buscador.buscar("receta roles de canela caseros",
				List.of("arroz", "atún"), List.of());

		server.verify();
		assertThat(resultados).isNotEmpty();
	}

	@Test
	void siLaConsultaDelModeloNoEncuentraNadaBuscaConLosIngredientes() throws IOException {
		TavilyBuscadorRecetas buscador = buscador("tvly-test", 10);
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(jsonPath("$.query").value("receta algo rarísimo"))
			.andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(jsonPath("$.query").value("receta con papa"))
			.andRespond(withSuccess(recurso("/busqueda/tavily-papa-huevo.json"), MediaType.APPLICATION_JSON));

		List<ResultadoBusqueda> resultados = buscador.buscar("algo rarísimo", List.of("papa"), List.of());

		server.verify();
		assertThat(resultados).isNotEmpty();
	}

	@Test
	void limpiaLaConsultaDelModelo() {
		assertThat(TavilyBuscadorRecetas.limpiarConsulta("  Receta   de\nguiso de lentejas ")).isEqualTo("Receta de guiso de lentejas");
		assertThat(TavilyBuscadorRecetas.limpiarConsulta("tarta de zapallitos")).isEqualTo("receta tarta de zapallitos");
		assertThat(TavilyBuscadorRecetas.limpiarConsulta("  ")).isNull();
		assertThat(TavilyBuscadorRecetas.limpiarConsulta(null)).isNull();
		assertThat(TavilyBuscadorRecetas.limpiarConsulta("receta " + "a".repeat(300)))
			.hasSize(TavilyBuscadorRecetas.MAX_LARGO_CONSULTA);
	}

	@Test
	void sinApiKeyNoLlamaATavily() {
		TavilyBuscadorRecetas buscador = buscador("", 10);

		assertThatThrownBy(() -> buscador.buscar(null, SEGUROS, DUDOSOS)).isInstanceOf(AiNotConfiguredException.class)
			.hasMessageContaining("SEARCH_API_KEY");
		server.verify();
	}

	@Test
	void unErrorDeTavilySeConvierteEnAiProviderException() {
		TavilyBuscadorRecetas buscador = buscador("tvly-test", 10);
		server.expect(requestTo(BASE_URL + "/search"))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"detail\":{\"error\":\"Unauthorized\"}}")
				.contentType(MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> buscador.buscar(null, SEGUROS, DUDOSOS)).isInstanceOf(AiProviderException.class)
			.hasMessageContaining("401");
	}

	@Test
	void armaUnaSolaConsultaSiNoHayDudosos() {
		assertThat(TavilyBuscadorRecetas.consultas(List.of("arroz", "atún"), List.of()))
			.containsExactly("receta con arroz atún");
	}

	@Test
	void armaSoloLaConsultaConTodosSiSonTodosDudosos() {
		assertThat(TavilyBuscadorRecetas.consultas(List.of(), List.of("queso"))).containsExactly("receta con queso");
	}

	@Test
	void limitaLaCantidadDeIngredientesPorConsulta() {
		assertThat(TavilyBuscadorRecetas.consultas(List.of("a", "b", "c", "d", "e", "f", "g", "h"), List.of()))
			.containsExactly("receta con a b c d e f");
	}

	@Test
	void rechazaUnaListaVacia() {
		assertThatThrownBy(() -> TavilyBuscadorRecetas.consultas(List.of(), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TavilyBuscadorRecetas.consultas(List.of(" "), null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void descartaBusquedasVideosYRedesSociales() {
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://cocinerosargentinos.com/pasteleria/rolls-de-canela-1"))
			.isTrue();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://www.paulinacocina.net/arroz-con-atun/42189")).isTrue();
		// Un plato que se llama "buscar" en el slug no es una página de búsqueda.
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://sitio.com/recetas/buscarla-es-facil")).isTrue();

		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://cookpad.com/ar/buscar/torta%20esponjosa")).isFalse();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://sitio.com/search?q=torta")).isFalse();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://www.youtube.com/watch?v=PxlXSXBUxIE")).isFalse();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://youtu.be/PxlXSXBUxIE")).isFalse();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://m.facebook.com/groups/recetas/posts/1")).isFalse();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://ar.pinterest.com/pin/123")).isFalse();
		assertThat(TavilyBuscadorRecetas.esRecetaParaLeer("https://sitio.com/una url con espacios")).isFalse();
	}

	@Test
	void normalizaLasUrlsParaDetectarRepetidos() {
		assertThat(TavilyBuscadorRecetas.normalizarUrl("https://Sitio.com/receta/#paso-2"))
			.isEqualTo(TavilyBuscadorRecetas.normalizarUrl("https://sitio.com/receta"));
	}

}
