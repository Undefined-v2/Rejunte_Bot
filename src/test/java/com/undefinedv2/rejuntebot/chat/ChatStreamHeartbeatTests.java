package com.undefinedv2.rejuntebot.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.undefinedv2.rejuntebot.recipe.ChatProgress;
import com.undefinedv2.rejuntebot.recipe.ProgressListener;
import com.undefinedv2.rejuntebot.recipe.RecipeAIClient;
import com.undefinedv2.rejuntebot.recipe.RecipeSuggestion;

@SpringBootTest(properties = "chat.heartbeat-interval=50ms")
@AutoConfigureMockMvc
class ChatStreamHeartbeatTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private RecipeAIClient aiClient;

	@Test
	void mandaPingsMientrasLaIaTarda() throws Exception {
		when(aiClient.suggest(any(), any())).thenAnswer(invocation -> {
			ProgressListener listener = invocation.getArgument(1);
			listener.onProgress(new ChatProgress(ChatProgress.ANALYZING, "Mirando tu video…"));
			Thread.sleep(300);
			return new RecipeSuggestion(List.of(), List.of(), "No veo ingredientes.");
		});

		MvcResult result = mockMvc
			.perform(post("/api/chat/messages/stream").contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"tomates\"}"))
			.andExpect(request().asyncStarted())
			.andReturn();
		result.getAsyncResult(5000);

		String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(body).containsSubsequence("event:progress", ":ping", ":ping", "event:result");
		// Después del resultado no se manda nada más.
		assertThat(body.substring(body.indexOf("event:result"))).doesNotContain(":ping");
	}

}
