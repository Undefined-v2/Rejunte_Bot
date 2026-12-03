package com.undefinedv2.rejuntebot.controller.chat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.service.ai.AudioTranscriber;
import com.undefinedv2.rejuntebot.service.ai.RecipeAIClient;
import com.undefinedv2.rejuntebot.service.busqueda.BuscadorRecetas;

/** Con {@code chat.confirm-audio=false}, un audio se responde de una, como antes. */
@SpringBootTest(properties = { "limits.enabled=false", "chat.confirm-audio=false" })
@AutoConfigureMockMvc
class AudioTranscriptDisabledTests {

	private static final byte[] WAV = "RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.ISO_8859_1);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private RecipeAIClient aiClient;

	@MockitoBean
	private AudioTranscriber transcriber;

	@MockitoBean
	private BuscadorRecetas buscadorRecetas;

	@Test
	void unAudioNoPasaPorLaTranscripcion() throws Exception {
		when(aiClient.suggest(any(), any()))
			.thenReturn(new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Dijiste queso?"));

		mockMvc.perform(multipart("/api/chat/messages").file(new MockMultipartFile("files", "a.wav", "audio/wav", WAV)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("question"));
		verify(transcriber, never()).transcribe(any(), any());
	}

}
