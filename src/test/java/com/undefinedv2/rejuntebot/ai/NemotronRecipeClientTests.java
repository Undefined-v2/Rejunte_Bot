package com.undefinedv2.rejuntebot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.undefinedv2.rejuntebot.media.MediaAttachment;
import com.undefinedv2.rejuntebot.media.MediaKind;
import com.undefinedv2.rejuntebot.recipe.ConversationTurn;
import com.undefinedv2.rejuntebot.recipe.RecipeRequest;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestion;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestionParser;

import tools.jackson.databind.json.JsonMapper;

class NemotronRecipeClientTests {

	private static final String BASE_URL = "https://nvidia.test/v1";

	private static final String MODEL = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	private MockRestServiceServer server;

	private NemotronRecipeClient client(String apiKey) {
		NvidiaProperties properties = new NvidiaProperties(apiKey, BASE_URL, MODEL, 4096, 0.6, false,
				Duration.ofSeconds(5));
		RestClient.Builder builder = RestClient.builder()
			.baseUrl(BASE_URL)
			.defaultHeader("Authorization", "Bearer " + apiKey);
		server = MockRestServiceServer.bindTo(builder).build();
		return new NemotronRecipeClient(builder.build(), properties, new RecipeSuggestionParser(jsonMapper));
	}

	private static String completion(String content) {
		String escaped = JsonMapper.builder().build().writeValueAsString(content);
		return """
				{"id":"x","choices":[{"index":0,"finish_reason":"stop",
				"message":{"role":"assistant","content":%s,"reasoning":null}}]}""".formatted(escaped);
	}

	@Test
	void mandaTextoYArchivosEnElFormatoDeNvidia() {
		NemotronRecipeClient client = client("clave-test");
		String answer = """
				{"detectedIngredients":["tomate"],"recipes":[{"name":"Salsa","steps":["Cocinar"]}],"message":"Listo"}""";
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Authorization", "Bearer clave-test"))
			.andExpect(jsonPath("$.model").value(MODEL))
			.andExpect(jsonPath("$.stream").value(false))
			.andExpect(jsonPath("$.max_tokens").value(4096))
			.andExpect(jsonPath("$.chat_template_kwargs.enable_thinking").value(false))
			.andExpect(jsonPath("$.messages[0].role").value("system"))
			.andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("JSON")))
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
			.andRespond(withSuccess(completion(answer), MediaType.APPLICATION_JSON));

		RecipeRequest request = new RecipeRequest("y esto",
				List.of(new MediaAttachment(MediaKind.IMAGE, "image/png", new byte[] { 1, 2 }),
						new MediaAttachment(MediaKind.VIDEO, "video/mp4", new byte[] { 3 }),
						new MediaAttachment(MediaKind.AUDIO, "audio/wav", new byte[] { 4 })),
				List.of(new ConversationTurn(ConversationTurn.Role.USER, "tengo arroz"),
						new ConversationTurn(ConversationTurn.Role.ASSISTANT, "{\"recipes\":[]}")));

		RecipeSuggestion suggestion = client.suggest(request);

		assertThat(suggestion.detectedIngredients()).containsExactly("tomate");
		assertThat(suggestion.recipes()).singleElement().satisfies(r -> assertThat(r.name()).isEqualTo("Salsa"));
		server.verify();
	}

	@Test
	void usaTextoPorDefectoSiSoloMandaArchivos() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(jsonPath("$.messages[1].content[0].text").value(RecipePrompt.DEFAULT_USER_TEXT))
			.andRespond(withSuccess(completion("{\"recipes\":[],\"message\":\"No veo nada\"}"),
					MediaType.APPLICATION_JSON));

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
	void respuestaCortadaPorTokensEsUnError() {
		NemotronRecipeClient client = client("clave-test");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess("""
					{"choices":[{"finish_reason":"length","message":{"content":"{\\"recipes\\": ["}}]}""",
					MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiProviderException.class)
			.hasMessageContaining("max-tokens");
	}

	@Test
	void sinApiKeyNoLlamaANvidia() {
		NemotronRecipeClient client = client("");

		assertThatThrownBy(() -> client.suggest(new RecipeRequest("tomates", List.of(), List.of())))
			.isInstanceOf(AiNotConfiguredException.class);
		server.verify();
	}

}
