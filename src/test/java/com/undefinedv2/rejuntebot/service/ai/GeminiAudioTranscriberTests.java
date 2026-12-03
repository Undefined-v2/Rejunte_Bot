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

import com.undefinedv2.rejuntebot.config.ai.GeminiProperties;
import com.undefinedv2.rejuntebot.dto.ai.RecipeRequest;
import com.undefinedv2.rejuntebot.dto.ai.Transcript;
import com.undefinedv2.rejuntebot.dto.tracker.ChatProgress;
import com.undefinedv2.rejuntebot.exception.ai.AiBusyException;
import com.undefinedv2.rejuntebot.exception.ai.AiNotConfiguredException;
import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;
import com.undefinedv2.rejuntebot.service.tracker.ProgressListener;

import tools.jackson.databind.json.JsonMapper;

class GeminiAudioTranscriberTests {

	private static final String BASE_URL = "https://gemini.test/v1beta/openai";

	private static final String MODEL = "gemini-3.5-flash-lite";

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final MediaAttachment WAV = new MediaAttachment(MediaKind.AUDIO, "audio/wav", new byte[] { 1, 2 });

	private static final MediaAttachment MP3 = new MediaAttachment(MediaKind.AUDIO, "audio/mpeg", new byte[] { 3 });

	private MockRestServiceServer server;

	private GeminiAudioTranscriber transcriber(String apiKey) {
		GeminiProperties properties = new GeminiProperties(apiKey, BASE_URL, MODEL, 2048, "low", Duration.ofSeconds(5),
				1, Duration.ofMillis(1));
		RestClient.Builder builder = RestClient.builder()
			.baseUrl(BASE_URL)
			.defaultHeader("Authorization", "Bearer " + apiKey);
		server = MockRestServiceServer.bindTo(builder).build();
		return new GeminiAudioTranscriber(builder.build(), properties, JSON);
	}

	/** Una respuesta de chat completions con {@code content} como mensaje del modelo. */
	private static String completion(String content, String finishReason) {
		return "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":"
				+ JSON.writeValueAsString(content) + "},\"finish_reason\":\"" + finishReason + "\"}]}";
	}

	@Test
	void mandaLosAudiosComoInputAudioConElPromptYElEsquema() {
		GeminiAudioTranscriber transcriber = transcriber("clave-gemini");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Authorization", "Bearer clave-gemini"))
			.andExpect(jsonPath("$.model").value(MODEL))
			.andExpect(jsonPath("$.stream").doesNotExist())
			.andExpect(jsonPath("$.temperature").value(0.0))
			.andExpect(jsonPath("$.max_tokens").value(2048))
			.andExpect(jsonPath("$.reasoning_effort").value("low"))
			.andExpect(jsonPath("$.response_format.type").value("json_schema"))
			.andExpect(jsonPath("$.response_format.json_schema.schema.required[0]").value("understood"))
			// Sin historial: solo importa lo que dijo en este mensaje.
			.andExpect(jsonPath("$.messages.length()").value(2))
			.andExpect(jsonPath("$.messages[0].role").value("system"))
			.andExpect(jsonPath("$.messages[0].content").value(TranscriptPrompt.SYSTEM))
			.andExpect(jsonPath("$.messages[1].content[0].type").value("text"))
			.andExpect(jsonPath("$.messages[1].content[0].text").value(Matchers.containsString("para la cena")))
			.andExpect(jsonPath("$.messages[1].content[1].type").value("input_audio"))
			.andExpect(jsonPath("$.messages[1].content[1].input_audio.data").value("AQI="))
			.andExpect(jsonPath("$.messages[1].content[1].input_audio.format").value("wav"))
			.andExpect(jsonPath("$.messages[1].content[2].input_audio.format").value("mp3"))
			.andRespond(withSuccess(completion("{\"understood\":true,\"transcript\":\" Tengo arroz, para la cena. \"}",
					"stop"), MediaType.APPLICATION_JSON));

		List<ChatProgress> progress = new ArrayList<>();
		Transcript transcript = transcriber.transcribe(new RecipeRequest("para la cena", List.of(WAV, MP3),
				List.of(new ConversationTurn(ConversationTurn.Role.USER, "hola"))), progress::add);

		assertThat(transcript).isEqualTo(new Transcript("Tengo arroz, para la cena.", true));
		assertThat(progress).containsExactly(new ChatProgress(ChatProgress.ANALYZING, "Escuchando tu audio…"));
		server.verify();
	}

	@Test
	void sinTextoAvisaQueSoloMandoAudio() {
		GeminiAudioTranscriber transcriber = transcriber("clave-gemini");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andExpect(jsonPath("$.messages[1].content[0].text").value(Matchers.containsString("solo mandó audio")))
			.andRespond(withSuccess(completion("{\"understood\":false,\"transcript\":\"\"}", "stop"),
					MediaType.APPLICATION_JSON));

		assertThat(transcriber.transcribe(new RecipeRequest("", List.of(WAV), List.of()), ProgressListener.NONE)
			.understood()).isFalse();
	}

	@Test
	void elFormatoSaleDelTipoDelArchivo() {
		assertThat(GeminiAudioTranscriber.audioFormat("audio/wav")).isEqualTo("wav");
		assertThat(GeminiAudioTranscriber.audioFormat("audio/x-wav")).isEqualTo("wav");
		assertThat(GeminiAudioTranscriber.audioFormat("audio/mpeg")).isEqualTo("mp3");
		assertThat(GeminiAudioTranscriber.audioFormat("audio/flac")).isEqualTo("flac");
		assertThat(GeminiAudioTranscriber.audioFormat("audio/ogg")).isEqualTo("ogg");
	}

	@Test
	void anteUn429ReintentaUnaVez() {
		GeminiAudioTranscriber transcriber = transcriber("clave-gemini");
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "0"));
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(completion("{\"understood\":true,\"transcript\":\"Tengo papas\"}", "stop"),
					MediaType.APPLICATION_JSON));

		assertThat(transcriber.transcribe(new RecipeRequest("", List.of(WAV), List.of()), ProgressListener.NONE).text())
			.isEqualTo("Tengo papas");
		server.verify();
	}

	@Test
	void siSigueEl429SeRinde() {
		GeminiAudioTranscriber transcriber = transcriber("clave-gemini");
		for (int i = 0; i < 2; i++) {
			server.expect(requestTo(BASE_URL + "/chat/completions")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
		}

		assertThatThrownBy(
				() -> transcriber.transcribe(new RecipeRequest("", List.of(WAV), List.of()), ProgressListener.NONE))
			.isInstanceOf(AiBusyException.class);
		server.verify();
	}

	@Test
	void lasFallasSonAiProviderException() {
		GeminiAudioTranscriber transcriber = transcriber("clave-gemini");
		RecipeRequest request = new RecipeRequest("", List.of(WAV), List.of());

		server.expect(requestTo(BASE_URL + "/chat/completions")).andRespond(withServerError());
		assertThatThrownBy(() -> transcriber.transcribe(request, ProgressListener.NONE))
			.isInstanceOf(AiProviderException.class);

		server.reset();
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withStatus(HttpStatus.NOT_FOUND).body("{\"error\":{\"message\":\"model not found\"}}"));
		assertThatThrownBy(() -> transcriber.transcribe(request, ProgressListener.NONE))
			.isInstanceOf(AiProviderException.class)
			.hasMessageNotContaining("clave-gemini");

		server.reset();
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(completion("{\"understood\":true,\"transcript\":\"Tengo ar", "length"),
					MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> transcriber.transcribe(request, ProgressListener.NONE))
			.isInstanceOf(AiProviderException.class)
			.hasMessageContaining("cortada");

		server.reset();
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess("{\"choices\":[]}", MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> transcriber.transcribe(request, ProgressListener.NONE))
			.isInstanceOf(AiProviderException.class);

		server.reset();
		server.expect(requestTo(BASE_URL + "/chat/completions"))
			.andRespond(withSuccess(completion("no entendí nada", "stop"), MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> transcriber.transcribe(request, ProgressListener.NONE))
			.isInstanceOf(AiProviderException.class);
	}

	@Test
	void sinApiKeyNoLlama() {
		GeminiAudioTranscriber transcriber = transcriber("");

		assertThat(transcriber.isConfigured()).isFalse();
		assertThatThrownBy(
				() -> transcriber.transcribe(new RecipeRequest("", List.of(WAV), List.of()), ProgressListener.NONE))
			.isInstanceOf(AiNotConfiguredException.class);
		server.verify();
	}

}
