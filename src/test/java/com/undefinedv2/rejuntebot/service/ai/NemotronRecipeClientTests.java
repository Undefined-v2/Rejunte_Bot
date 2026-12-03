package com.undefinedv2.rejuntebot.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.undefinedv2.rejuntebot.config.ai.NvidiaProperties;
import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.model.recetas.ReplyKind;
import com.undefinedv2.rejuntebot.service.recetas.ReplyParser;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

import tools.jackson.databind.json.JsonMapper;

class NemotronRecipeClientTests {

	private static final String BASE_URL = "https://nvidia.test/v1";

	private static final String MODEL = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning";

	private static final String ANSWER = """
			{"kind":"recipes","ingredients":["tomate","arroz"],"uncertainIngredients":[],"recipes":[
			{"name":"Salsa","steps":["Cocinar"]},
			{"name":"Arroz con tomate","steps":["Hervir","Mezclar"]}],"message":"Listo"}""";

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private MockRestServiceServer server;

	private NemotronRecipeClient client(String apiKey) {
		NvidiaProperties properties = new NvidiaProperties(apiKey, BASE_URL, MODEL, 4096, 0.6, false,
				Duration.ofSeconds(5), 2, Duration.ofMillis(1), Duration.ofSeconds(10));
		RestClient.Builder builder = RestClient.builder()
			.baseUrl(BASE_URL)
			.defaultHeader("Authorization", "Bearer " + apiKey);
		server = MockRestServiceServer.bindTo(builder).build();
		return new NemotronRecipeClient(builder.build(), properties, new ReplyParser(JSON), JSON);
	}

	/** Arma una respuesta SSE como la de NVIDIA, partiendo {@code content} en pedazos chicos. */
	private static String sse(String content, String finishReason, boolean withReasoning) {
		StringBuilder sb = new StringBuilder();
		if (withReasoning) {
			sb.append(event("{\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"reasoning\":\"mmm\"}}]}"));
		}
		for (int i = 0; i < content.length(); i += 7) {
			String piece = content.substring(i, Math.min(content.length(), i + 7));
			sb.append(event("{\"choices\":[{\"index\":0,\"delta\":{\"content\":" + JSON.writeValueAsString(piece)
					+ "},\"finish_reason\":null}]}"));
		}
		sb.append(event("{\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"" + finishReason + "\"}]}"));
		sb.append(event("{\"choices\":[],\"usage\":{\"total_tokens\":10}}"));
		sb.append("data: [DONE]\n\n");
		return sb.toString();
	}

	private static String event(String json) {
		return "data: " + json + "\n\n";
	}

	@Test
	void mandaTextoYArchivosEnElFormatoDeNvidia() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Authorization", "Bearer clave-test"))
			.andExpect(header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE))
			.andExpect(jsonPath("$.model").value(MODEL))
			.andExpect(jsonPath("$.stream").value(true))
			.andExpect(jsonPath("$.max_tokens").value(4096))
			.andExpect(jsonPath("$.chat_template_kwargs.enable_thinking").value(false))
			.andExpect(jsonPath("$.messages[0].role").value("system"))
			.andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("JSON")))
			.andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("Pedido explícito")))
			.andExpect(jsonPath("$.messages[1].role").value("user"))
			.andExpect(jsonPath("$.messages[1].content").value("tengo arroz"))
			.andExpect(jsonPath("$.messages[2].role").value("assistant"))
			.andExpect(jsonPath("$.messages[3].role").value("user"))
			.andExpect(jsonPath("$.messages[3].content[0].type").value("text"))
			.andExpect(jsonPath("$.messages[3].content[0].text").value("y esto"))
			.andExpect(jsonPath("$.messages[3].content[1].type").value("image_url"))
			.andExpect(jsonPath("$.messages[3].content[1].image_url.url").value("data:image/png;base64,AQI="))
			.andExpect(jsonPath("$.messages[3].content[2].type").value("video_url"))
			.andExpect(jsonPath("$.messages[3].content[2].video_url.url").value(Matchers.startsWith("data:video/mp4;base64,")))
			.andExpect(jsonPath("$.messages[3].content[3].type").value("audio_url"))
			.andExpect(jsonPath("$.messages[3].content[3].audio_url.url").value(Matchers.startsWith("data:audio/wav;base64,")))
			.andRespond(withSuccess(sse(ANSWER, "stop", false), MediaType.TEXT_EVENT_STREAM));

		RecipeRequest request = new RecipeRequest("y esto",
				List.of(new MediaAttachment(MediaKind.IMAGE, "image/png", new byte[] { 1, 2 }),
						new MediaAttachment(MediaKind.VIDEO, "video/mp4", new byte[] { 3 }),
						new MediaAttachment(MediaKind.AUDIO, "audio/wav", new byte[] { 4 })),
				List.of(new ConversationTurn(ConversationTurn.Role.USER, "tengo arroz"),
						new ConversationTurn(ConversationTurn.Role.ASSISTANT, "{\"recipes\":[]}")));

		Reply suggestion = client.suggest(request);

		assertThat(suggestion.ingredients()).containsExactly("tomate", "arroz");
		assertThat(suggestion.recipes()).extracting(r -> r.name()).containsExactly("Salsa", "Arroz con tomate");
		server.verify();
	}

	@Test
	void avisaElProgresoMientrasLlegaLaRespuesta() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse(ANSWER, "stop", true), MediaType.TEXT_EVENT_STREAM));

		List<ChatProgress> progress = new ArrayList<>();
		client.suggest(new RecipeRequest("", List.of(new MediaAttachment(MediaKind.IMAGE, "image/png", new byte[] { 1 })),
				List.of()), progress::add);

		assertThat(progress).extracting(ChatProgress::stage)
			.containsExactly(ChatProgress.ANALYZING, ChatProgress.THINKING, ChatProgress.INGREDIENTS,
					ChatProgress.RECIPE, ChatProgress.RECIPE);
		assertThat(progress.get(0).message()).isEqualTo("Mirando tu foto…");
		assertThat(progress.get(4).message()).isEqualTo("Escribiendo la receta 2…");
	}

	@Test
	void enUnaConsultaNoAvisaQueArmaRecetas() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse("""
					{"kind":"question","ingredients":["tomate"],"uncertainIngredients":["queso"],"recipes":[],
					"message":"¿Eso es queso?"}""", "stop", false), MediaType.TEXT_EVENT_STREAM));

		List<ChatProgress> progress = new ArrayList<>();
		Reply reply = client.suggest(new RecipeRequest("",
				List.of(new MediaAttachment(MediaKind.IMAGE, "image/png", new byte[] { 1 })), List.of()), progress::add);

		assertThat(reply.kind()).isEqualTo(ReplyKind.QUESTION);
		assertThat(progress).extracting(ChatProgress::stage).containsExactly(ChatProgress.ANALYZING);
	}

	@Test
	void siFaltaLaAlternativaSaludableLaPideUnaVezMas() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse("""
					{"explicitRequest":true,"ingredients":["carne"],"recipes":[
					{"name":"Milanesas fritas","steps":["Freír"]}],"message":"ok"}""", "stop", false),
					MediaType.TEXT_EVENT_STREAM));
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(jsonPath("$.messages[1].content[1].text").value(RecipePrompt.ADD_HEALTHY_ALTERNATIVE))
			.andRespond(withSuccess(sse("""
					{"explicitRequest":true,"ingredients":["carne"],"recipes":[
					{"name":"Milanesas fritas","steps":["Freír"]},
					{"name":"Milanesas al horno","steps":["Hornear"],"healthyAlternative":true}],"message":"ok"}""",
					"stop", false), MediaType.TEXT_EVENT_STREAM));

		Reply reply = client.suggest(new RecipeRequest("quiero milanesas fritas", List.of(), List.of()));

		assertThat(reply.recipes()).extracting(r -> r.healthyAlternative()).containsExactly(false, true);
		server.verify();
	}

	@Test
	void sinConsultaAgregaLaIndicacionAlMensajeDelUsuario() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(jsonPath("$.messages[1].content[0].text").value("dale, armame algo"))
			.andExpect(jsonPath("$.messages[1].content[1].text").value(RecipePrompt.NO_QUESTIONS))
			.andRespond(withSuccess(sse(ANSWER, "stop", false), MediaType.TEXT_EVENT_STREAM));

		client.suggest(new RecipeRequest("dale, armame algo", List.of(), List.of()).withoutQuestions());
		server.verify();
	}

	@Test
	void sinIngredientesNoAvisaQueLosTiene() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse("{\"ingredients\": [ ],\"recipes\":[],\"message\":\"Contame qué tenés\"}",
					"stop", false), MediaType.TEXT_EVENT_STREAM));

		List<ChatProgress> progress = new ArrayList<>();
		client.suggest(new RecipeRequest("hola", List.of(), List.of()), progress::add);

		assertThat(progress).extracting(ChatProgress::stage).containsExactly(ChatProgress.ANALYZING);
	}

	@Test
	void usaTextoPorDefectoSiSoloMandaArchivos() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(jsonPath("$.messages[1].content[0].text").value(RecipePrompt.DEFAULT_USER_TEXT))
			.andRespond(withSuccess(sse("{\"recipes\":[],\"message\":\"No veo nada\"}", "stop", false),
					MediaType.TEXT_EVENT_STREAM));

		client.suggest(new RecipeRequest("", List.of(new MediaAttachment(MediaKind.IMAGE, "image/png", new byte[] { 1 })),
				List.of()));
		server.verify();
	}

	@Test
	void errorDelServidorSeConvierteEnAiProviderException() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions")).andRespond(withServerError());

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiProviderException.class);
	}

	@Test
	void anteUn429EsperaAvisaYReintenta() {
		NemotronRecipeClient client = client("clave-test");
		respond429(null);
		respond429(null);
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse(ANSWER, "stop", false), MediaType.TEXT_EVENT_STREAM));

		List<ChatProgress> progress = new ArrayList<>();
		Reply reply = client.suggest(new RecipeRequest("tomates", List.of(), List.of()), progress::add);

		assertThat(reply.recipes()).hasSize(2);
		assertThat(progress).extracting(ChatProgress::stage)
			.containsSubsequence(ChatProgress.ANALYZING, ChatProgress.WAITING, ChatProgress.WAITING,
					ChatProgress.INGREDIENTS);
		server.verify();
	}

	@Test
	void siElRetryAfterEsCortoLoRespeta() {
		NemotronRecipeClient client = client("clave-test");
		respond429("1");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse(ANSWER, "stop", false), MediaType.TEXT_EVENT_STREAM));

		long start = System.nanoTime();
		client.suggest(new RecipeRequest("tomates", List.of(), List.of()));

		assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(950));
		server.verify();
	}

	@Test
	void siElRetryAfterNoEsUnNumeroUsaLaEsperaPorDefecto() {
		NemotronRecipeClient client = client("clave-test");
		respond429("Wed, 21 Oct 2026 07:28:00 GMT");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse(ANSWER, "stop", false), MediaType.TEXT_EVENT_STREAM));

		assertThat(client.suggest(new RecipeRequest("tomates", List.of(), List.of())).recipes()).hasSize(2);
		server.verify();
	}

	@Test
	void siElRetryAfterEsLargoNoReintenta() {
		NemotronRecipeClient client = client("clave-test");
		respond429("60");

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiBusyException.class);
		server.verify();
	}

	@Test
	void siSigueEl429SeRinde() {
		NemotronRecipeClient client = client("clave-test");
		respond429(null);
		respond429(null);
		respond429(null);

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiBusyException.class);
		server.verify();
	}

	@Test
	void siSeInterrumpeLaEsperaNoReintenta() {
		NemotronRecipeClient client = client("clave-test");
		respond429("5");

		try {
			assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of()), p -> {
				if (p.stage().equals(ChatProgress.WAITING)) {
					Thread.currentThread().interrupt();
				}
			})).isInstanceOf(AiProviderException.class).isNotInstanceOf(AiBusyException.class);
			assertThat(Thread.currentThread().isInterrupted()).isTrue();
		}
		finally {
			Thread.interrupted();
		}
		server.verify();
	}

	@Test
	void siLaAlternativaSaludableDa429QuedaLaPrimeraRespuesta() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse("""
					{"explicitRequest":true,"ingredients":["carne"],"recipes":[
					{"name":"Milanesas fritas","steps":["Freír"]}],"message":"ok"}""", "stop", false),
					MediaType.TEXT_EVENT_STREAM));
		respond429("60");

		Reply reply = client.suggest(new RecipeRequest("quiero milanesas fritas", List.of(), List.of()));

		assertThat(reply.recipes()).extracting(r -> r.name()).containsExactly("Milanesas fritas");
		server.verify();
	}

	private void respond429(String retryAfter) {
		var response = withStatus(HttpStatus.TOO_MANY_REQUESTS);
		if (retryAfter != null) {
			response.header("Retry-After", retryAfter);
		}
		server.expect(requestTo(BASE_URL + "/chat/completions")).andRespond(response);
	}

	@Test
	void errorDentroDelStreamEsUnError() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(event("{\"error\":{\"message\":\"overloaded\"}}"), MediaType.TEXT_EVENT_STREAM));

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiProviderException.class);
	}

	@Test
	void respuestaCortadaPorTokensEsUnError() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse("{\"recipes\": [", "length", false), MediaType.TEXT_EVENT_STREAM));

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiProviderException.class)
			.hasMessageContaining("max-tokens");
	}

	@Test
	void siElListenerFallaSeCortaElPedido() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse(ANSWER, "stop", false), MediaType.TEXT_EVENT_STREAM));

		IllegalStateException gone = new IllegalStateException("cliente desconectado");
		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of()), p -> {
			if (p.stage().equals(ChatProgress.INGREDIENTS)) {
				throw gone;
			}
		})).isSameAs(gone);
	}

	@Test
	void sinApiKeyNoLlamaANvidia() {
		NemotronRecipeClient client = client("");

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiNotConfiguredException.class);
		assertThatThrownBy(() -> client.transcribe(new RecipeRequest("", List.of(), List.of()), ProgressListener.NONE))
			.isInstanceOf(AiNotConfiguredException.class);
		server.verify();
	}

	private static final MediaAttachment AUDIO = new MediaAttachment(MediaKind.AUDIO, "audio/wav", new byte[] { 4 });

	@Test
	void transcribeMandaElAudioConElPromptDeTranscripcionYSinHistorial() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(jsonPath("$.max_tokens").value(TranscriptPrompt.MAX_TOKENS))
			.andExpect(jsonPath("$.temperature").value(0.0))
			.andExpect(jsonPath("$.chat_template_kwargs.enable_thinking").value(false))
			.andExpect(jsonPath("$.messages.length()").value(2))
			.andExpect(jsonPath("$.messages[0].content").value(TranscriptPrompt.SYSTEM))
			.andExpect(jsonPath("$.messages[1].content[0].text").value(Matchers.containsString("para la cena")))
			.andExpect(jsonPath("$.messages[1].content[1].type").value("audio_url"))
			.andExpect(jsonPath("$.messages[1].content[1].audio_url.url").value(Matchers.startsWith("data:audio/wav;")))
			.andRespond(withSuccess(sse("""
					{"understood": true, "transcript": " Tengo arroz y huevos, para la cena. "}""", "stop", false),
					MediaType.TEXT_EVENT_STREAM));

		List<ChatProgress> progress = new ArrayList<>();
		Transcript transcript = client.transcribe(new RecipeRequest("para la cena", List.of(AUDIO),
				List.of(new ConversationTurn(ConversationTurn.Role.USER, "hola"))), progress::add);

		assertThat(transcript).isEqualTo(new Transcript("Tengo arroz y huevos, para la cena.", true));
		assertThat(progress).extracting(ChatProgress::message).containsExactly("Escuchando tu audio…");
		server.verify();
	}

	@Test
	void transcripcionVaciaONoEntendidaNoSeEntendio() {
		NemotronRecipeClient client = client("clave-test");

		assertThat(client.parseTranscript("{\"understood\": false, \"transcript\": \"\"}").understood()).isFalse();
		assertThat(client.parseTranscript("{\"understood\": true, \"transcript\": \"  \"}").understood()).isFalse();
		assertThat(client.parseTranscript("</think>```json\n{\"transcript\": \"Tengo papas\"}\n```"))
			.isEqualTo(new Transcript("Tengo papas", true));
		assertThat(client.parseTranscript("{\"understood\": true, \"transcript\": 3}").understood()).isFalse();
		assertThatThrownBy(() -> client.parseTranscript("no entendí")).isInstanceOf(AiProviderException.class);
	}

	@Test
	void transcribeReintentaAnteUn429() {
		NemotronRecipeClient client = client("clave-test");
		respond429("0");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(sse("{\"understood\":true,\"transcript\":\"Tengo papas\"}", "stop", false),
					MediaType.TEXT_EVENT_STREAM));

		assertThat(client.transcribe(new RecipeRequest("", List.of(AUDIO), List.of()), ProgressListener.NONE).text())
			.isEqualTo("Tengo papas");
		server.verify();
	}

}
