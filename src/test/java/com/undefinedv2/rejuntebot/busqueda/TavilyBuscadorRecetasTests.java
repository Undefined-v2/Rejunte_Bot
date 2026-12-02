package com.undefinedv2.rejuntebot.busqueda;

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

import com.undefinedv2.rejuntebot.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.ai.AiProviderException;
import com.undefinedv2.rejuntebot.ingredientes.Confianza;
import com.undefinedv2.rejuntebot.ingredientes.Ingrediente;
import com.undefinedv2.rejuntebot.ingredientes.ListaIngredientes;

import tools.jackson.databind.json.JsonMapper;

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

	private static ListaIngredientes heladera() throws IOException {
		try (InputStream json = TavilyBuscadorRecetasTests.class.getResourceAsStream("/ingredientes/heladera.json")) {
			return JsonMapper.builder().build().readValue(json, ListaIngredientes.class);
		}
	}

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

		List<ResultadoBusqueda> resultados = buscador.buscar(heladera());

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
		ListaIngredientes soloSeguros = new ListaIngredientes(
				List.of(new Ingrediente("papa", "4 unidades", Confianza.SEGURO)));
		server.expect(requestTo(BASE_URL + "/search"))
			.andExpect(jsonPath("$.query").value("receta con papa"))
			.andExpect(jsonPath("$.max_results").value(1))
			.andRespond(withSuccess(recurso("/busqueda/tavily-papa-huevo.json"), MediaType.APPLICATION_JSON));

		List<ResultadoBusqueda> resultados = buscador.buscar(soloSeguros);

		server.verify();
		assertThat(resultados).hasSize(1);
	}

	@Test
	void sinApiKeyNoLlamaATavily() {
		TavilyBuscadorRecetas buscador = buscador("", 10);

		assertThatThrownBy(() -> buscador.buscar(heladera())).isInstanceOf(AiNotConfiguredException.class)
			.hasMessageContaining("SEARCH_API_KEY");
		server.verify();
	}

	@Test
	void unErrorDeTavilySeConvierteEnAiProviderException() {
		TavilyBuscadorRecetas buscador = buscador("tvly-test", 10);
		server.expect(requestTo(BASE_URL + "/search"))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"detail\":{\"error\":\"Unauthorized\"}}")
				.contentType(MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> buscador.buscar(heladera())).isInstanceOf(AiProviderException.class)
			.hasMessageContaining("401");
	}

	@Test
	void armaUnaSolaConsultaSiNoHayDudosos() {
		ListaIngredientes lista = new ListaIngredientes(List.of(new Ingrediente("arroz", null, Confianza.SEGURO),
				new Ingrediente("atún", "1 lata", Confianza.SEGURO)));

		assertThat(TavilyBuscadorRecetas.consultas(lista)).containsExactly("receta con arroz atún");
	}

	@Test
	void armaSoloLaConsultaConTodosSiSonTodosDudosos() {
		ListaIngredientes lista = new ListaIngredientes(List.of(new Ingrediente("queso", null, Confianza.DUDOSO)));

		assertThat(TavilyBuscadorRecetas.consultas(lista)).containsExactly("receta con queso");
	}

	@Test
	void limitaLaCantidadDeIngredientesPorConsulta() {
		List<Ingrediente> muchos = List.of("a", "b", "c", "d", "e", "f", "g", "h")
			.stream()
			.map(n -> new Ingrediente(n, null, Confianza.SEGURO))
			.toList();

		assertThat(TavilyBuscadorRecetas.consultas(new ListaIngredientes(muchos)))
			.containsExactly("receta con a b c d e f");
	}

	@Test
	void rechazaUnaListaVacia() {
		assertThatThrownBy(() -> TavilyBuscadorRecetas.consultas(new ListaIngredientes(List.of())))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void normalizaLasUrlsParaDetectarRepetidos() {
		assertThat(TavilyBuscadorRecetas.normalizarUrl("https://Sitio.com/receta/#paso-2"))
			.isEqualTo(TavilyBuscadorRecetas.normalizarUrl("https://sitio.com/receta"));
	}

}
