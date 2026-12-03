# Gemini Flash para los audios: plan de implementación

> **Implementado** con `gemini-3.5-flash-lite` por la API compatible con OpenAI (`/chat/completions` con `input_audio` y `response_format` `json_schema`), en vez de la API nativa que propone este plan. Ver [ADR 0004](adr/0004-gemini-flash-para-audios.md).

**Goal:** La Transcripción (lo que Rejunte entendió de un audio) la hace **Gemini Flash** en vez de Nemotron, que no entiende bien los audios. Nemotron sigue armando las Recetas y viendo las fotos y los videos. El contrato con el frontend no cambia.

**Architecture:** Se separa la Transcripción del cliente de recetas con una interfaz nueva, `AudioTranscriber`, que tiene dos implementaciones:

```
ChatService ──transcribe──► AudioTranscriber (bean principal)
                              ├─ GeminiAudioTranscriber   (si hay GEMINI_API_KEY)
                              │     └─ si falla ──► NemotronRecipeClient.transcribe (fallback)
                              └─ NemotronRecipeClient     (sin GEMINI_API_KEY: como hoy)
```

Gemini se llama por su **API nativa** (`POST {base}/models/{model}:generateContent`, header `x-goog-api-key`), sin streaming, con:

- el audio en `inline_data` (base64 y `mime_type` del `MediaAttachment`);
- `TranscriptPrompt.SYSTEM` como `systemInstruction`;
- `generationConfig` con `temperature: 0`, `maxOutputTokens: 1024`, `responseMimeType: "application/json"` y un `responseSchema` `{understood: boolean, transcript: string}`.

Con el JSON forzado por la API, el parseo no depende de que el modelo "se porte bien".

**Tech Stack:** Java 21, Spring Boot 4.2 (`RestClient`), Jackson 3, JUnit 5, `MockRestServiceServer`. No se suma ningún SDK: es un POST JSON y alcanza con `RestClient`, igual que con NVIDIA.

## Decisiones de diseño

1. **Solo la Transcripción pasa a Gemini.** Las Recetas siguen en Nemotron (ADR 0001), y también los audios que llegan con fotos o videos, porque esos no pasan por la Transcripción. Mover todo a Gemini es otra decisión y no entra acá.
2. **API nativa, no la compatible con OpenAI.** La nativa permite `responseSchema` (JSON garantizado) y documenta `inline_data` para audio con los mime types que ya aceptamos (WAV, MP3 y FLAC). No hay que convertir formatos.
3. **Sin streaming.** La respuesta es una o dos oraciones. El aviso de progreso sigue siendo `analyzing` ("Escuchando tu audio…"), que se manda antes de llamar.
4. **Fallback a Nemotron.** Si Gemini falla, la Transcripción la hace Nemotron y el usuario no ve un error. Cuenta como falla: error 5xx, 429 después de los reintentos, timeout o un JSON inválido. Se loguea en `WARN`.

   Los errores de configuración también hacen fallback, pero se loguean en `ERROR` para que se noten. Son el 400 de un modelo inexistente y el 401/403 de una clave inválida.
5. **Elegir el proveedor sin tocar código.** Con `GEMINI_API_KEY` vacía, todo queda como hoy, y los tests y el desarrollo local no necesitan otra clave.
6. **Modelo configurable** (`GEMINI_MODEL`). El default `gemini-flash-latest` es el alias que apunta al Flash vigente. En producción conviene fijar una versión concreta (ver ai.google.dev/gemini-api/docs/models), porque un alias puede cambiar de comportamiento sin aviso.
7. **Privacidad.** Los audios del usuario pasan a viajar también a Google. En el **plan gratis** de la Gemini API, Google puede usar el contenido para mejorar sus productos; en el pago, no. Para una demo alcanza el gratis, pero tiene que quedar escrito en el ADR, y si el producto sale a usuarios reales hay que usar una clave paga.

## Global Constraints

- El contrato de la API (`docs/api.md`) **no cambia**: el front no se entera de qué modelo transcribe.
- El texto visible va en español rioplatense con voseo, y el prompt es el mismo `TranscriptPrompt.SYSTEM` para los dos proveedores.
- Sin base de datos (ADR 0002).
- `TranscriptPrompt.SYSTEM` es package-private en `service.ai`, así que `GeminiAudioTranscriber` va en el mismo paquete.

## Review Focus

1. Sin `GEMINI_API_KEY`, el comportamiento es idéntico al actual y no se crea el cliente de Gemini ni se lo llama.
2. Ninguna falla de Gemini puede llegarle al usuario como error si Nemotron puede transcribir.
3. La API key no aparece en logs ni en mensajes de excepción. Va en el header `x-goog-api-key`, nunca en la URL (`?key=`), así no queda en logs de proxies.
4. El cliente se cancela si el usuario cierra la conexión: un `InterruptedException` durante la espera de un 429 corta igual que en `NemotronRecipeClient`.
5. `ChatService` no cambia de lógica: solo depende de `AudioTranscriber` en vez de `RecipeAIClient.transcribe`.

---

## Mapa de archivos

| Archivo | Acción | Responsabilidad |
|---|---|---|
| `service/ai/AudioTranscriber.java` | Crear | Interfaz con `Transcript transcribe(RecipeRequest, ProgressListener)`. |
| `service/ai/RecipeAIClient.java` | Modificar | Sacar `transcribe` (pasa a `AudioTranscriber`). |
| `service/ai/NemotronRecipeClient.java` | Modificar | Pasa a implementar también `AudioTranscriber`, con la misma lógica que hoy. |
| `config/ai/GeminiProperties.java` | Crear | `gemini.api-key`, `base-url` (default `https://generativelanguage.googleapis.com/v1beta`), `model` (default `gemini-flash-latest`), `timeout` (default `30s`), `max-retries` (default `1`) y `retry-wait` (default `2s`); con `hasApiKey()`. |
| `config/ai/GeminiConfig.java` | Crear | Bean `RestClient geminiRestClient` con timeouts y el header `x-goog-api-key` si hay clave. |
| `service/ai/GeminiAudioTranscriber.java` | Crear | Arma el body nativo, llama, reintenta ante 429 y parsea `candidates[0].content.parts[*].text`. |
| `service/ai/AudioTranscriberConfig.java` (o `config/ai`) | Crear | Bean `@Primary AudioTranscriber`: con clave, Gemini con fallback a Nemotron; sin clave, Nemotron. |
| `service/chat/ChatService.java` | Modificar | Inyectar `AudioTranscriber` y usarlo en `transcribe(...)`. |
| `src/main/resources/application.properties` | Modificar | `gemini.api-key=${GEMINI_API_KEY:}` y `gemini.model=${GEMINI_MODEL:gemini-flash-latest}`. |
| `.env.example` | Modificar | `GEMINI_API_KEY` y `GEMINI_MODEL`. **Ya hecho.** |
| `docs/adr/0004-gemini-flash-para-audios.md` | Crear | Decisión, alternativas y la nota de privacidad del plan gratis. |
| `docs/adr/0001-nemotron-omni-como-modelo.md` | Modificar | Una línea: "Los audios solos los transcribe Gemini Flash (ver ADR 0004)". |
| `README.md` | Modificar | Variables nuevas en la sección de configuración. |
| Tests | Crear/Modificar | Ver cada task. |

---

### Task 1: Separar `AudioTranscriber`

- [ ] Crear la interfaz `AudioTranscriber` y mover el contrato de `transcribe` desde `RecipeAIClient`.
- [ ] `NemotronRecipeClient implements RecipeAIClient, AudioTranscriber`, sin cambiar la lógica.
- [ ] `ChatService` recibe `AudioTranscriber`.
- [ ] Tests:
  - en `AudioTranscriptTests`, `ChatControllerTests` y `RateLimitTests`, agregar `@MockitoBean AudioTranscriber` y cambiar `aiClient.transcribe` por `transcriber.transcribe`;
  - `NemotronRecipeClientTests` sigue igual.
- [ ] Verificar que `.\mvnw.cmd verify` pasa sin cambios de comportamiento.

### Task 2: Configuración de Gemini

- [ ] Crear `GeminiProperties` y `GeminiConfig`, siguiendo el patrón de `NvidiaProperties` y `NvidiaConfig`.
- [ ] En `application.properties`, agregar las propiedades `gemini.*` con un comentario.
- [ ] Test: el contexto levanta sin `GEMINI_API_KEY`, y `hasApiKey()` da false con la clave vacía o en blanco.

### Task 3: `GeminiAudioTranscriber`

- [ ] Body:
  ```json
  {
    "systemInstruction": { "parts": [{ "text": "<TranscriptPrompt.SYSTEM>" }] },
    "contents": [{ "role": "user", "parts": [
      { "text": "(El usuario no escribió nada: solo mandó audio.)" },
      { "inline_data": { "mime_type": "audio/wav", "data": "<base64>" } }
    ]}],
    "generationConfig": {
      "temperature": 0,
      "maxOutputTokens": 1024,
      "responseMimeType": "application/json",
      "responseSchema": {
        "type": "OBJECT",
        "properties": { "understood": { "type": "BOOLEAN" }, "transcript": { "type": "STRING" } },
        "required": ["understood", "transcript"]
      }
    }
  }
  ```
  El texto del usuario usa la misma frase que `NemotronRecipeClient.buildTranscriptBody`: hay que extraerla a `TranscriptPrompt.userText(String)` para no duplicarla.
- [ ] Parseo con records `@JsonIgnoreProperties(ignoreUnknown = true)`: `GenerateResponse(List<Candidate> candidates, PromptFeedback promptFeedback)`, `Candidate(Content content, String finishReason)` y `Part(String text)`.
  - Se concatenan los `text` de las partes y se parsea con el mismo lector que Nemotron, que hay que extraer a `TranscriptPrompt.parse(JsonMapper, String)` o a una clase chica `TranscriptParser`.
  - Si no hay candidatos (`promptFeedback.blockReason`) o el `finishReason` es `SAFETY`, el resultado es `Transcript.notUnderstood()`. Eso termina en una Guía de "no te entendí", que es mejor que un error.
  - Un `finishReason` `MAX_TOKENS` lanza `AiProviderException`, que dispara el fallback.
- [ ] Errores: 429 reintenta con `Retry-After` o `retry-wait`, hasta `max-retries` veces; los otros 4xx y 5xx y un `ResourceAccessException` lanzan `AiProviderException` (fallback). Nunca se incluye el body del request en el log, porque lleva el audio.
- [ ] Antes de llamar, se avisa `listener.onProgress(ANALYZING, "Escuchando tu audio…")`.
- [ ] Tests en `GeminiAudioTranscriberTests`, con `MockRestServiceServer`:
  - URL `.../models/{model}:generateContent`, header `x-goog-api-key` y sin `?key=` en la URL;
  - `systemInstruction`, `inline_data` con el mime type y el base64 correctos, y el `responseSchema`;
  - parseo correcto, con `understood: false`, sin candidatos (bloqueado) y con `MAX_TOKENS`;
  - 429 y después 200 reintenta, y 500 da `AiProviderException`;
  - el progreso avisa "Escuchando tu audio…".

### Task 4: Selección y fallback

- [ ] Un bean `@Primary AudioTranscriber`:
  ```java
  if (!gemini.hasApiKey()) return nemotron;
  return (request, listener) -> {
      try { return geminiTranscriber.transcribe(request, listener); }
      catch (AiProviderException ex) {
          log.warn("Gemini no pudo transcribir; transcribe Nemotron: {}", ex.getMessage());
          return nemotron.transcribe(request, listener);
      }
  };
  ```
  No se atrapan `AiNotConfiguredException`, la cancelación (interrupción) ni las excepciones del listener cuando el cliente se fue (`ClientGoneException`): esas tienen que cortar todo.
- [ ] Hay que cuidar que el aviso "Escuchando tu audio…" no se repita en el fallback. `ChatService` ya envuelve el listener con `ProgressListener.withoutRepeats`, así que alcanza; hay que cubrirlo con un test.
- [ ] Tests en `AudioTranscriberSelectionTests`:
  - sin clave se usa Nemotron;
  - con clave se usa Gemini;
  - si Gemini lanza `AiProviderException`, transcribe Nemotron y la Transcripción llega bien;
  - si Gemini se cancela por interrupción, no hay fallback.

### Task 5: Documentación

- [ ] Escribir `docs/adr/0004-gemini-flash-para-audios.md`:
  - **Contexto:** Nemotron entiende mal los audios y las Transcripciones salían con errores.
  - **Decisión:** Gemini Flash solo para la Transcripción, con fallback a Nemotron.
  - **Alternativas consideradas:** Whisper u otro servicio de speech-to-text (literal, sin "interpretar" ni juntar con el texto escrito); mover todo a Gemini (fuera de alcance); seguir con Nemotron con mejor prompt (ya probado).
  - **Consecuencias:** segundo proveedor y segunda clave, los audios viajan a Google, privacidad del plan gratis y latencia de un pedido HTTP más.
- [ ] Agregar una línea en el ADR 0001 y en el README.
- [ ] `docs/api.md` no se toca, porque el contrato es el mismo.
- [ ] Correr `.\mvnw.cmd clean verify`.

### Task 6: Prueba manual

- [ ] Con `GEMINI_API_KEY` cargada, mandar 3 o 4 audios reales (WAV de navegador y MP3 de celular) que hoy fallen con Nemotron y comparar las Transcripciones.
- [ ] Con una clave inválida, verificar que aparece el log `ERROR` y que igual responde, por el fallback.
- [ ] Medir la latencia de punta a punta de la Transcripción con los dos proveedores.

---

## Orden y PRs

Conviene un PR con un commit por task. La task 1 es un refactor sin cambio de comportamiento y conviene mergearla primero. Las tasks 2 y 3 son independientes entre sí; la 4 depende de las dos.
