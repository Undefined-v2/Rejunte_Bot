package com.undefinedv2.rejuntebot.controller.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.busqueda.ResultadoBusqueda;
import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.media.MediaKind;
import com.undefinedv2.rejuntebot.model.recetas.NutritionInfo;
import com.undefinedv2.rejuntebot.model.recetas.PlateBalance;
import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.RecipeCategory;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.service.ai.RecipeAIClient;
import com.undefinedv2.rejuntebot.service.busqueda.BuscadorRecetas;
import com.undefinedv2.rejuntebot.service.chat.ChatService;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "limits.enabled=false")
@AutoConfigureMockMvc
class ChatControllerTests {

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0 };

	private static final Reply SUGGESTION = new Reply(List.of("huevos", "papas"), List.of(),
			List.of(new Recipe("Tortilla de papas", "Clásica", 40, "media", 4, List.of("huevos", "papas"),
					List.of("cebolla"), List.of("Pelar", "Freír", "Cuajar"), false, RecipeCategory.TASTY,
					new NutritionInfo(320, 28, 12, true,
							"Sin TACC (verificá el logo Sin TACC en los productos envasados)"),
					new PlateBalance(false, true, true, false,
							"Sumale una ensalada rápida de tomate con aceite de oliva."))),
			"¡Mirá lo que podés hacer!");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@MockitoBean
	private RecipeAIClient aiClient;

	@MockitoBean
	private BuscadorRecetas buscadorRecetas;

	@Test
	void unaRespuestaConRecetasSumaRecetasDeLaWeb() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);
		List<ResultadoBusqueda> resultados = new java.util.ArrayList<>();
		for (int i = 1; i <= 7; i++) {
			resultados.add(new ResultadoBusqueda("Receta " + i, "https://recetas.com/" + i, "fragmento"));
		}
		when(buscadorRecetas.buscar(any(), any(), any())).thenReturn(resultados);

		String body = mockMvc
			.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"))
			.andExpect(jsonPath("$.webRecipes.length()").value(ChatService.MAX_WEB_RECIPES))
			.andExpect(jsonPath("$.webRecipes[0].title").value("Receta 1"))
			.andExpect(jsonPath("$.webRecipes[0].url").value("https://recetas.com/1"))
			.andExpect(jsonPath("$.webRecipes[0].fragmento").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();
		verify(buscadorRecetas).buscar(null, List.of("huevos", "papas"), List.of());

		// Las recetas de la web no quedan en el historial.
		String conversationId = jsonMapper.readTree(body).get("conversationId").asString();
		mockMvc.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
			.content("{\"conversationId\":\"" + conversationId + "\",\"text\":\"otra con huevos y papas\"}"));
		ArgumentCaptor<RecipeRequest> captor = ArgumentCaptor.forClass(RecipeRequest.class);
		verify(aiClient, times(2)).suggest(captor.capture(), any());
		assertThat(captor.getAllValues().get(1).history().get(1).content()).doesNotContain("recetas.com");
	}

	@Test
	void laConsultaDelModeloLlegaAlBuscadorYNoSaleEnLaRespuesta() throws Exception {
		Reply conConsulta = new Reply(SUGGESTION.ingredients(), List.of(), SUGGESTION.recipes(), SUGGESTION.message(),
				"receta tortilla de papas al horno");
		when(aiClient.suggest(any(), any())).thenReturn(conConsulta);
		when(buscadorRecetas.buscar(any(), any(), any()))
			.thenReturn(List.of(new ResultadoBusqueda("Tortilla", "https://recetas.com/tortilla", "")));

		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.webRecipes[0].url").value("https://recetas.com/tortilla"))
			.andExpect(jsonPath("$.webSearchQuery").doesNotExist());
		verify(buscadorRecetas).buscar("receta tortilla de papas al horno", List.of("huevos", "papas"), List.of());
	}

	@Test
	void siElBuscadorFallaLasRecetasDeLaWebVienenVacias() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);
		when(buscadorRecetas.buscar(any(), any(), any())).thenThrow(new AiProviderException("Tavily se cayó"));

		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"))
			.andExpect(jsonPath("$.recipes[0].name").value("Tortilla de papas"))
			.andExpect(jsonPath("$.webRecipes").isEmpty());
	}

	@Test
	void sinSearchApiKeyLasRecetasDeLaWebVienenVacias() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);
		when(buscadorRecetas.buscar(any(), any(), any()))
			.thenThrow(new AiNotConfiguredException("Falta configurar SEARCH_API_KEY."));

		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.webRecipes").isEmpty());
	}

	@Test
	void enUnaConsultaOUnaGuiaNoSeBuscaEnLaWeb() throws Exception {
		when(aiClient.suggest(any(), any()))
			.thenReturn(new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Eso es queso?"));
		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("question"))
			.andExpect(jsonPath("$.webRecipes").isEmpty());

		when(aiClient.suggest(any(), any())).thenReturn(Reply.guide("Contame qué tenés."));
		mockMvc.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hola\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("guide"))
			.andExpect(jsonPath("$.webRecipes").isEmpty());

		verify(buscadorRecetas, never()).buscar(any(), any(), any());
	}

	@Test
	void streamAvisaQueEstaBuscandoEnLaWeb() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);
		when(buscadorRecetas.buscar(any(), any(), any()))
			.thenReturn(List.of(new ResultadoBusqueda("Tortilla", "https://recetas.com/tortilla", "")));

		MvcResult result = mockMvc
			.perform(multipart("/api/chat/messages/stream").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(request().asyncStarted())
			.andReturn();
		result.getAsyncResult(5000);

		// Sin esto, el proxy de Next.js comprime el stream y lo entrega todo junto al final.
		assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-transform");
		assertThat(result.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
		String body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(body).containsSubsequence("event:progress", "\"stage\":\"searching\"", "Buscando recetas en la web",
				"event:result", "\"webRecipes\"", "https://recetas.com/tortilla");
	}

	@Test
	void mensajeConImagenDevuelveRecetas() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(multipart("/api/chat/messages")
				.file(new MockMultipartFile("files", "heladera.png", "image/png", PNG))
				.param("text", "esto tengo en la heladera"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.conversationId").isNotEmpty())
			.andExpect(jsonPath("$.kind").value("recipes"))
			.andExpect(jsonPath("$.message").value("¡Mirá lo que podés hacer!"))
			.andExpect(jsonPath("$.ingredients[0]").value("huevos"))
			.andExpect(jsonPath("$.uncertainIngredients").isEmpty())
			.andExpect(jsonPath("$.recipes[0].name").value("Tortilla de papas"))
			.andExpect(jsonPath("$.recipes[0].healthyAlternative").value(false))
			.andExpect(jsonPath("$.recipes[0].category").value("TASTY"))
			.andExpect(jsonPath("$.recipes[0].categoryLabel").value("Más rica pero menos sana"))
			.andExpect(jsonPath("$.recipes[0].nutrition.calories").value(320))
			.andExpect(jsonPath("$.recipes[0].nutrition.carbsGrams").value(28))
			.andExpect(jsonPath("$.recipes[0].nutrition.proteinGrams").value(12))
			.andExpect(jsonPath("$.recipes[0].nutrition.glutenFree").value(true))
			.andExpect(jsonPath("$.recipes[0].nutrition.taccNote")
				.value("Sin TACC (verificá el logo Sin TACC en los productos envasados)"))
			.andExpect(jsonPath("$.recipes[0].plateBalance.veggiesAndFiber").value(false))
			.andExpect(jsonPath("$.recipes[0].plateBalance.protein").value(true))
			.andExpect(jsonPath("$.recipes[0].plateBalance.carbs").value(true))
			.andExpect(jsonPath("$.recipes[0].plateBalance.healthyFats").value(false))
			.andExpect(jsonPath("$.recipes[0].plateBalance.pairingTip")
				.value("Sumale una ensalada rápida de tomate con aceite de oliva."))
			.andExpect(jsonPath("$.recipes[0].plateBalance.empty").doesNotExist())
			.andExpect(jsonPath("$.recipes[0].missingIngredients[0]").value("cebolla"))
			.andExpect(jsonPath("$.recipes[0].steps.length()").value(3));

		ArgumentCaptor<RecipeRequest> captor = ArgumentCaptor.forClass(RecipeRequest.class);
		verify(aiClient).suggest(captor.capture(), any());
		assertThat(captor.getValue().text()).isEqualTo("esto tengo en la heladera");
		assertThat(captor.getValue().media()).singleElement().satisfies(m -> {
			assertThat(m.kind()).isEqualTo(MediaKind.IMAGE);
			assertThat(m.mimeType()).isEqualTo("image/png");
		});
		assertThat(captor.getValue().history()).isEmpty();
	}

	@Test
	void elSegundoMensajeLlevaElHistorial() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		String body = mockMvc
			.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String conversationId = jsonMapper.readTree(body).get("conversationId").asString();

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId + "\",\"text\":\"algo sin horno\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.conversationId").value(conversationId));

		ArgumentCaptor<RecipeRequest> captor = ArgumentCaptor.forClass(RecipeRequest.class);
		verify(aiClient, times(2)).suggest(captor.capture(), any());
		List<ConversationTurn> history = captor.getAllValues().get(1).history();
		assertThat(history).hasSize(2);
		assertThat(history.get(0).role()).isEqualTo(ConversationTurn.Role.USER);
		assertThat(history.get(0).content()).isEqualTo("[Adjuntó 1 imagen]");
		assertThat(history.get(1).role()).isEqualTo(ConversationTurn.Role.ASSISTANT);
		assertThat(history.get(1).content()).contains("Tortilla de papas");

		mockMvc.perform(delete("/api/chat/conversations/" + conversationId)).andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/chat/conversations/" + conversationId)).andExpect(status().isNotFound());
	}

	@Test
	void mensajeVacioDa400() throws Exception {
		mockMvc.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"  \"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").isNotEmpty());
		verify(aiClient, never()).suggest(any(), any());
	}

	@Test
	void conversationIdInvalidoDa400() throws Exception {
		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"no-es-uuid\",\"text\":\"tomates\"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void archivoNoSoportadoDa415() throws Exception {
		mockMvc
			.perform(multipart("/api/chat/messages")
				.file(new MockMultipartFile("files", "lista.txt", "text/plain", "tomates".getBytes())))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("lista.txt")));
		verify(aiClient, never()).suggest(any(), any());
	}

	@Test
	void demasiadosArchivosDa400() throws Exception {
		var request = multipart("/api/chat/messages");
		for (int i = 0; i < 6; i++) {
			request.file(new MockMultipartFile("files", i + ".png", "image/png", PNG));
		}
		mockMvc.perform(request).andExpect(status().isBadRequest());
	}

	@Test
	void falloDeLaIaDa502() throws Exception {
		when(aiClient.suggest(any(), any())).thenThrow(new AiProviderException("se cayó"));

		mockMvc.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"tomates\"}"))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Probá de nuevo")));
	}

	@Test
	void iaSaturadaDa503() throws Exception {
		when(aiClient.suggest(any(), any())).thenThrow(new AiBusyException("429"));

		mockMvc.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"tomates\"}"))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("muchos pedidos")));

		MvcResult result = mockMvc
			.perform(post("/api/chat/messages/stream").contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"tomates\"}"))
			.andExpect(request().asyncStarted())
			.andReturn();
		result.getAsyncResult(5000);
		assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
			.contains("event:error", "\"status\":503", "muchos pedidos");
	}

	@Test
	void streamMandaProgresoYResultado() throws Exception {
		when(aiClient.suggest(any(), any())).thenAnswer(invocation -> {
			ProgressListener listener = invocation.getArgument(1);
			listener.onProgress(new ChatProgress(ChatProgress.ANALYZING, "Mirando tu foto…"));
			listener.onProgress(new ChatProgress(ChatProgress.RECIPE, "Escribiendo la receta 1…"));
			return SUGGESTION;
		});

		MvcResult result = mockMvc
			.perform(multipart("/api/chat/messages/stream").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(request().asyncStarted())
			.andReturn();
		result.getAsyncResult(5000);

		assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
		String body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(body).containsSubsequence("event:progress", "\"stage\":\"analyzing\"", "Mirando tu foto",
				"event:progress", "Escribiendo la receta 1", "event:result", "\"conversationId\"",
				"Tortilla de papas");
	}

	@Test
	void streamMandaElErrorDeLaIaComoEvento() throws Exception {
		when(aiClient.suggest(any(), any())).thenThrow(new AiProviderException("se cayó"));

		MvcResult result = mockMvc
			.perform(post("/api/chat/messages/stream").contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"tomates\"}"))
			.andExpect(request().asyncStarted())
			.andReturn();
		result.getAsyncResult(5000);

		assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).contains("event:error", "\"status\":502",
				"Probá de nuevo");
	}

	@Test
	void streamValidaAntesDeAbrirElStream() throws Exception {
		mockMvc
			.perform(post("/api/chat/messages/stream").contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_PROBLEM_JSON)
				.content("{\"text\":\"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").isNotEmpty());

		mockMvc
			.perform(multipart("/api/chat/messages/stream")
				.file(new MockMultipartFile("files", "lista.txt", "text/plain", "tomates".getBytes()))
				.accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(status().isUnsupportedMediaType());
		verify(aiClient, never()).suggest(any(), any());
	}

	@Test
	void unaFotoConDudososDevuelveUnaConsulta() throws Exception {
		when(aiClient.suggest(any(), any()))
			.thenReturn(new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Eso es queso?"));

		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("question"))
			.andExpect(jsonPath("$.ingredients[0]").value("tomate"))
			.andExpect(jsonPath("$.uncertainIngredients[0]").value("queso"))
			.andExpect(jsonPath("$.recipes").isEmpty());
	}

	@Test
	void sinIngredientesDevuelveUnaGuia() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		// El modelo inventó huevos y papas: no aparecen en el texto.
		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"algo rápido con lo que hay en la heladera\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("guide"))
			.andExpect(jsonPath("$.ingredients").isEmpty())
			.andExpect(jsonPath("$.recipes").isEmpty());
	}

	@Test
	void siUnTextoVuelveAPreguntarSePideDeNuevoSinConsulta() throws Exception {
		when(aiClient.suggest(any(), any()))
			.thenReturn(new Reply(List.of("huevos"), List.of("queso"), List.of(), "¿Eso es queso?"), SUGGESTION);

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"dale, tengo huevos y papas\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"));

		ArgumentCaptor<RecipeRequest> captor = ArgumentCaptor.forClass(RecipeRequest.class);
		verify(aiClient, times(2)).suggest(captor.capture(), any());
		assertThat(captor.getAllValues()).extracting(RecipeRequest::noQuestions).containsExactly(false, true);
	}

	@Test
	void unaGuiaNoMuestraIngredientes() throws Exception {
		// El usuario tiene huevos pero el mensaje no es de cocina: el modelo no arma Recetas.
		Reply offTopic = new Reply(List.of("huevos"), List.of(), List.of(), "Solo te ayudo con recetas.");
		when(aiClient.suggest(any(), any())).thenReturn(offTopic, offTopic);

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"tengo huevos, ¿cuánto sale un auto?\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("guide"))
			.andExpect(jsonPath("$.ingredients").isEmpty())
			.andExpect(jsonPath("$.message").value("Solo te ayudo con recetas."));
		verify(aiClient, times(2)).suggest(any(), any());
	}

}
