package com.undefinedv2.rejuntebot.controller.limite;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.service.ai.RecipeAIClient;
import com.undefinedv2.rejuntebot.service.busqueda.BuscadorRecetas;

/** Los límites vistos desde HTTP: 2 mensajes por IP y 3 en total. */
@SpringBootTest(properties = { "limits.enabled=true", "limits.per-ip-per-hour=2", "limits.daily-global=3" })
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RateLimitTests {

	private static final String MENSAJES = "/api/chat/messages";

	private static final String ORIGEN = "http://localhost:3000";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private RecipeAIClient aiClient;

	@MockitoBean
	private BuscadorRecetas buscadorRecetas;

	@Test
	void alSuperarElLimitePorIpResponde429SinLlamarALaIa() throws Exception {
		conGuia();
		mockMvc.perform(mensaje(MENSAJES, "9.9.9.9")).andExpect(status().isOk());
		mockMvc.perform(mensaje(MENSAJES, "9.9.9.9, 10.0.0.1")).andExpect(status().isOk());

		mockMvc.perform(mensaje(MENSAJES, "9.9.9.9").header("Origin", ORIGEN))
			.andExpect(status().isTooManyRequests())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(header().exists("Retry-After"))
			.andExpect(header().string("Access-Control-Allow-Origin", ORIGEN))
			.andExpect(header().string("Access-Control-Expose-Headers", "Retry-After"))
			.andExpect(
					jsonPath("$.detail").value("Mandaste muchos mensajes seguidos. Probá de nuevo en un rato."));
		verify(aiClient, times(2)).suggest(any(), any());

		mockMvc.perform(mensaje(MENSAJES, "8.8.8.8")).andExpect(status().isOk());
	}

	@Test
	void alLlegarAlTopeGlobalResponde429() throws Exception {
		conGuia();
		for (String ip : List.of("1.1.1.1", "2.2.2.2", "3.3.3.3")) {
			mockMvc.perform(mensaje(MENSAJES, ip)).andExpect(status().isOk());
		}
		mockMvc.perform(mensaje(MENSAJES, "4.4.4.4"))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(jsonPath("$.detail").value("La demo llegó al límite de hoy. Volvé mañana."));
	}

	@Test
	void unStreamCuentaUnaVezYEl429SaleAntesDeAbrirlo() throws Exception {
		conGuia();
		for (int i = 0; i < 2; i++) {
			MvcResult stream = mockMvc.perform(mensaje(MENSAJES + "/stream", null))
				.andExpect(request().asyncStarted())
				.andReturn();
			stream.getAsyncResult(5000);
			mockMvc.perform(asyncDispatch(stream)).andExpect(status().isOk());
		}
		mockMvc.perform(mensaje(MENSAJES + "/stream", null).accept(MediaType.TEXT_EVENT_STREAM))
			.andExpect(request().asyncNotStarted())
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(
					jsonPath("$.detail").value("Mandaste muchos mensajes seguidos. Probá de nuevo en un rato."));
	}

	@Test
	void otrosEndpointsNoSeLimitanNiCuentan() throws Exception {
		conGuia();
		for (int i = 0; i < 5; i++) {
			mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
			mockMvc.perform(delete("/api/chat/conversations/7b0c7b8e-6c0f-4a55-9d5a-0d5f3c1f6a11"))
				.andExpect(status().isNotFound());
			mockMvc.perform(options(MENSAJES).header("Origin", ORIGEN).header("Access-Control-Request-Method", "POST"))
				.andExpect(status().isOk());
		}
		mockMvc.perform(mensaje(MENSAJES, null)).andExpect(status().isOk());
	}

	private void conGuia() {
		when(aiClient.suggest(any(), any())).thenReturn(new Reply(List.of(), List.of(), List.of(), "Contame."));
	}

	private static MockHttpServletRequestBuilder mensaje(String path, String forwardedFor) {
		MockHttpServletRequestBuilder builder = post(path).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"hola\"}");
		return forwardedFor == null ? builder : builder.header("X-Forwarded-For", forwardedFor);
	}

}
