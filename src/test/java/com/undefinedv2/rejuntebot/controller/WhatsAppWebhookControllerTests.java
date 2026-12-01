package com.undefinedv2.rejuntebot.controller;

import static com.undefinedv2.rejuntebot.controller.WhatsAppWebhookController.SIGNATURE_HEADER;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
		"whatsapp.verify-token=mi-token-secreto",
		"whatsapp.app-secret=" + WhatsAppWebhookControllerTests.APP_SECRET })
@AutoConfigureMockMvc
class WhatsAppWebhookControllerTests {

	static final String APP_SECRET = "app-secret-de-prueba";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void verificacionConTokenCorrectoDevuelveChallenge() throws Exception {
		mockMvc.perform(get("/webhook")
				.param("hub.mode", "subscribe")
				.param("hub.verify_token", "mi-token-secreto")
				.param("hub.challenge", "1158201444"))
			.andExpect(status().isOk())
			.andExpect(content().string("1158201444"));
	}

	@Test
	void verificacionConTokenIncorrectoDevuelve403() throws Exception {
		mockMvc.perform(get("/webhook")
				.param("hub.mode", "subscribe")
				.param("hub.verify_token", "otro")
				.param("hub.challenge", "1158201444"))
			.andExpect(status().isForbidden());
	}

	@Test
	void verificacionSinParametrosDevuelve403() throws Exception {
		mockMvc.perform(get("/webhook"))
			.andExpect(status().isForbidden());
	}

	@Test
	void mensajeConFirmaValidaDevuelve200() throws Exception {
		mockMvc.perform(post("/webhook").contentType(MediaType.APPLICATION_JSON)
				.header(SIGNATURE_HEADER, firmar(MENSAJE))
				.content(MENSAJE))
			.andExpect(status().isOk());
	}

	@Test
	void mensajeSinFirmaDevuelve401() throws Exception {
		mockMvc.perform(post("/webhook").contentType(MediaType.APPLICATION_JSON).content(MENSAJE))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void mensajeConFirmaInvalidaDevuelve401() throws Exception {
		mockMvc.perform(post("/webhook").contentType(MediaType.APPLICATION_JSON)
				.header(SIGNATURE_HEADER, "sha256=" + "00".repeat(32))
				.content(MENSAJE))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void mensajeAlteradoDespuesDeFirmarDevuelve401() throws Exception {
		mockMvc.perform(post("/webhook").contentType(MediaType.APPLICATION_JSON)
				.header(SIGNATURE_HEADER, firmar(MENSAJE))
				.content(MENSAJE.replace("arroz", "fideos")))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void jsonInvalidoConFirmaValidaDevuelve400() throws Exception {
		String body = "{no es json";
		mockMvc.perform(post("/webhook").contentType(MediaType.APPLICATION_JSON)
				.header(SIGNATURE_HEADER, firmar(body))
				.content(body))
			.andExpect(status().isBadRequest());
	}

	private static String firmar(String body) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
	}

	private static final String MENSAJE = """
				{
				  "object": "whatsapp_business_account",
				  "entry": [{
				    "id": "123",
				    "changes": [{
				      "field": "messages",
				      "value": {
				        "messaging_product": "whatsapp",
				        "metadata": {"display_phone_number": "5491100000000", "phone_number_id": "999"},
				        "contacts": [{"profile": {"name": "Juan"}, "wa_id": "5491111111111"}],
				        "messages": [{
				          "from": "5491111111111",
				          "id": "wamid.ABC",
				          "timestamp": "1700000000",
				          "type": "text",
				          "text": {"body": "tengo arroz y huevos"},
				          "campo_nuevo": true
				        }]
				      }
				    }]
				  }]
				}
				""";

}
