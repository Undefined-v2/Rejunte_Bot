package com.undefinedv2.rejuntebot.controller.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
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
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.RecipeCategory;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.service.ai.AudioTranscriber;
import com.undefinedv2.rejuntebot.service.ai.RecipeAIClient;
import com.undefinedv2.rejuntebot.service.busqueda.BuscadorRecetas;

import tools.jackson.databind.json.JsonMapper;

/** La Transcripción: un audio primero devuelve lo que se entendió y las Recetas llegan al confirmar. */
@SpringBootTest(properties = "limits.enabled=false")
@AutoConfigureMockMvc
class AudioTranscriptTests {

	private static final byte[] WAV = "RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.ISO_8859_1);

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0 };

	private static final String TRANSCRIPT = "Tengo huevos y papas, y quiero algo para la cena.";

	private static final Reply SUGGESTION = new Reply(List.of("huevos", "papas"), List.of(),
			List.of(new Recipe("Tortilla de papas", "Clásica", 40, "media", 4, List.of("4 huevos", "3 papas"), List.of(),
					List.of("Pelá las papas", "Cociná la tortilla"), false, RecipeCategory.HEALTHY, null, null)),
			"¡Mirá lo que podés hacer!");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@MockitoBean
	private RecipeAIClient aiClient;

	@MockitoBean
	private AudioTranscriber transcriber;

	@MockitoBean
	private BuscadorRecetas buscadorRecetas;

	private String sendAudio() throws Exception {
		when(transcriber.transcribe(any(), any())).thenReturn(new Transcript(TRANSCRIPT, true));
		String body = mockMvc
			.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.wav", "audio/wav", WAV)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("transcript"))
			.andExpect(jsonPath("$.transcript").value(TRANSCRIPT))
			.andExpect(jsonPath("$.message").value("Entendí esto: «" + TRANSCRIPT + "» ¿Es así? Si algo no está bien, corregime."))
			.andExpect(jsonPath("$.ingredients").isEmpty())
			.andExpect(jsonPath("$.recipes").isEmpty())
			.andExpect(jsonPath("$.webRecipes").isEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		verify(aiClient, never()).suggest(any(), any());
		verify(buscadorRecetas, never()).buscar(any(), any(), any());
		return jsonMapper.readTree(body).get("conversationId").asString();
	}

	private RecipeRequest lastSuggestRequest() {
		ArgumentCaptor<RecipeRequest> captor = ArgumentCaptor.forClass(RecipeRequest.class);
		verify(aiClient).suggest(captor.capture(), any());
		return captor.getValue();
	}

	@Test
	void confirmarConElBotonArmaLasRecetasConLaTranscripcionComoTexto() throws Exception {
		String conversationId = sendAudio();
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId + "\",\"confirmTranscript\":true}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"))
			.andExpect(jsonPath("$.transcript").isEmpty())
			// Lo confirmado cuenta como escrito: el grounding conserva los Ingredientes.
			.andExpect(jsonPath("$.ingredients[0]").value("huevos"))
			.andExpect(jsonPath("$.recipes[0].name").value("Tortilla de papas"));

		RecipeRequest request = lastSuggestRequest();
		assertThat(request.text()).isEqualTo(TRANSCRIPT);
		assertThat(request.media()).isEmpty();
		assertThat(request.history()).extracting(ConversationTurn::content)
			.first()
			.isEqualTo("[Adjuntó 1 audio]");
		assertThat(request.history().get(1).content()).contains("\"transcript\"");
	}

	@Test
	void confirmarEnMultipartTambienFunciona() throws Exception {
		String conversationId = sendAudio();
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(multipart("/api/chat/messages").param("conversationId", conversationId)
				.param("confirmTranscript", "true"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"));
		assertThat(lastSuggestRequest().text()).isEqualTo(TRANSCRIPT);
	}

	@Test
	void unSiEscritoAManoConfirma() throws Exception {
		String conversationId = sendAudio();
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId + "\",\"text\":\"Sí, dale\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"));
		assertThat(lastSuggestRequest().text()).isEqualTo(TRANSCRIPT);
	}

	@Test
	void confirmarConTextoUsaLaVersionCorregida() throws Exception {
		String conversationId = sendAudio();
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId
						+ "\",\"text\":\"Tengo huevos y papas\",\"confirmTranscript\":true}"))
			.andExpect(status().isOk());
		assertThat(lastSuggestRequest().text()).isEqualTo("Tengo huevos y papas");
	}

	@Test
	void unaCorreccionSeUsaTalCual() throws Exception {
		String conversationId = sendAudio();
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId + "\",\"text\":\"no, dije huevos y papas\"}"))
			.andExpect(status().isOk());
		assertThat(lastSuggestRequest().text()).isEqualTo("no, dije huevos y papas");
	}

	@Test
	void unNoSinContenidoPideRepetirSinLlamarALaIa() throws Exception {
		String conversationId = sendAudio();

		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId + "\",\"text\":\"no\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("guide"))
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Mandame el audio de nuevo")));
		verify(aiClient, never()).suggest(any(), any());

		// Ya no hay Transcripción pendiente.
		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"conversationId\":\"" + conversationId + "\",\"confirmTranscript\":true}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void confirmarSinTranscripcionPendienteDa400() throws Exception {
		mockMvc
			.perform(post("/api/chat/messages").contentType(MediaType.APPLICATION_JSON)
				.content("{\"confirmTranscript\":true}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("No hay ningún audio para confirmar. Mandalo de nuevo."));
		verify(aiClient, never()).suggest(any(), any());
	}

	@Test
	void confirmarConArchivosDa400() throws Exception {
		String conversationId = sendAudio();

		mockMvc
			.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.wav", "audio/wav", WAV))
				.param("conversationId", conversationId)
				.param("confirmTranscript", "true"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void siNoEntendioElAudioDevuelveUnaGuia() throws Exception {
		when(transcriber.transcribe(any(), any())).thenReturn(Transcript.notUnderstood());

		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.wav", "audio/wav", WAV)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("guide"))
			.andExpect(jsonPath("$.transcript").isEmpty())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No te llegué a entender")));
		verify(aiClient, never()).suggest(any(), any());
	}

	@Test
	void unAudioConUnaFotoSigueElCaminoDeSiempre() throws Exception {
		when(aiClient.suggest(any(), any())).thenReturn(SUGGESTION);

		mockMvc
			.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.wav", "audio/wav", WAV))
				.file(new MockMultipartFile("files", "a.png", "image/png", PNG)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("recipes"));
		verify(transcriber, never()).transcribe(any(), any());
	}

	@Test
	void elStreamDevuelveLaTranscripcion() throws Exception {
		when(transcriber.transcribe(any(), any())).thenReturn(new Transcript(TRANSCRIPT, true));

		MvcResult result = mockMvc
			.perform(multipart("/api/chat/messages/stream").file(new MockMultipartFile("files", "a.wav", "audio/wav", WAV)))
			.andExpect(request().asyncStarted())
			.andReturn();
		result.getAsyncResult(5000);

		String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(body).containsSubsequence("event:result", "\"kind\":\"transcript\"", "\"transcript\":\"" + TRANSCRIPT);
	}

}
