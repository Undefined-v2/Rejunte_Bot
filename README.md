# Rejunte_Bot

Backend de **Rejunte**, un chat web de bienestar con IA. Le contás qué tenés en casa (por texto, foto, video o audio) y te propone recetas saludables con eso, más links a recetas reales de la web. Está hecho en Java 21 con Spring Boot. El frontend vive en otro repo y habla con este backend por HTTP.

Ejemplo: mandás una foto de la heladera y el texto "algo rápido". El back reconoce los Ingredientes, te propone de 1 a 3 Recetas con pasos, Faltantes y Categoría, y suma hasta 5 links a recetas parecidas de la web.

## Documentación

- [Glosario](GLOSSARY.md): el vocabulario del dominio. Usalo en código, issues y PRs.
- [API](docs/api.md): el contrato completo con el frontend (tipos, eventos del stream, errores).
- [Decisiones de arquitectura](docs/adr/): por qué Nemotron Omni ([0001](docs/adr/0001-nemotron-omni-como-modelo.md)), por qué sin cuentas ni base de datos ([0002](docs/adr/0002-sin-cuentas-ni-base-de-datos.md)), por qué solo web ([0003](docs/adr/0003-solo-canal-web.md)), por qué Gemini para los audios ([0004](docs/adr/0004-gemini-flash-para-audios.md)).

## Cómo funciona un mensaje

```
Frontend
   │  POST /api/chat/messages (o /messages/stream)
   ▼
ChatController ──▶ ChatService.prepare ──▶ MediaInspector        valida texto y archivos
                        │
                        ▼
                  ChatService.answer
                        ├─▶ ConversationStore                   trae el historial
                        ├─▶ AudioTranscriber (solo audios) ──▶ Gemini, o Nemotron si falla
                        ├─▶ RecipeAIClient = NemotronRecipeClient ──▶ API de NVIDIA
                        │       └─ ReplyParser                  JSON del modelo → Reply
                        ├─▶ ReplyPolicy                         reglas del dominio
                        │       └─ IngredientGrounding, ExplicitRequest, PantryBasics
                        ├─▶ ConversationStore                   guarda el intercambio
                        └─▶ BuscadorRecetas = TavilyBuscadorRecetas ──▶ API de Tavily
                        │
                        ▼
                  ChatResponse (JSON)  o  eventos SSE vía ChatStreamer
```

Paso a paso:

1. **Entrada** (`ChatController`). El mensaje llega como JSON (solo texto) o `multipart/form-data` (texto + archivos), con un `conversationId` opcional.
2. **Validación** (`ChatService.prepare`). Tiene que haber texto o archivos, con un máximo de 2000 caracteres y 5 archivos. `MediaInspector` mira los primeros bytes de cada archivo para saber qué es de verdad (JPEG, PNG, GIF, MP4, WAV, MP3 o FLAC) y rechaza el resto con 415. Esto pasa en el hilo del request, porque después Spring borra los archivos subidos.
3. **Historial** (`ConversationStore`). Se traen los últimos mensajes de esa Conversación. Los archivos no se reenvían: en el historial queda una nota del tipo "[Adjuntó 1 imagen]" y lo que la IA vio en ellos queda en su respuesta.
4. **IA** (`NemotronRecipeClient`). Le manda a NVIDIA las instrucciones (`RecipePrompt`), el historial y el mensaje, con los archivos como data URIs en base64. Lee la respuesta en streaming y `StreamProgressTracker` va avisando el progreso ("Mirando tu foto…", "Escribiendo la receta 1…").
5. **Parseo** (`ReplyParser`). Limpia lo que el modelo agrega alrededor del JSON (`</think>`, cercos de Markdown) y lo convierte en un `Reply`. El tipo de respuesta no se le cree al modelo: sale del contenido.
6. **Reglas** (`ReplyPolicy`). Corrige lo que el modelo chico suele hacer mal (ver [Reglas](#reglas-que-garantiza-el-código)). Si hace falta, se le pide la respuesta una segunda vez.
7. **Guardado**. Se guarda el mensaje del usuario y la respuesta en el historial.
8. **Búsqueda web** (`TavilyBuscadorRecetas`). Solo si la respuesta trae Recetas: se buscan recetas reales con la consulta que armó el modelo (`webSearchQuery`, a partir de lo que entendió del texto, las fotos, los videos o los audios: por ejemplo, el plato pedido). Si el modelo no armó ninguna, o no encuentra nada, se busca con los Ingredientes. Se agregan hasta 5 en `webRecipes`. Si falla, la lista viene vacía y el chat sigue andando.
9. **Salida**. Con `/messages` vuelve un `ChatResponse` en JSON. Con `/messages/stream`, `ChatStreamer` manda eventos `progress` y al final un `result` (o un `error`).

## Paquetes

Todo está en `src/main/java/com/undefinedv2/rejuntebot/`, organizado en capas y, dentro de cada capa, por feature (`ai`, `busqueda`, `chat`, `limite`, `media`, `recetas`, `tracker`, `web`). Los tests siguen la misma estructura.

Las dependencias van en un solo sentido: `controller` → `service` → `util`. Las capas `dto`, `model`, `exception` y `config` se pueden usar desde cualquier lado.

| Capa | Feature | Clase | Qué hace |
|---|---|---|---|
| `controller` | `chat` | `ChatController` | Endpoints `/api/chat`. |
| | | `ChatStreamer` | Responde por Server-Sent Events, en un hilo virtual, con heartbeat. |
| | `limite` | `RateLimitInterceptor` | Aplica los límites de uso antes del controller. |
| | `web` | `ApiExceptionHandler` | Convierte las excepciones en errores Problem Details. |
| `service` | `chat` | `ChatService` | Orquesta todo el flujo de arriba. |
| | | `ConversationStore` | Historial en memoria, con tope de Conversaciones y de mensajes por Conversación. |
| | `ai` | `RecipeAIClient`, `NemotronRecipeClient` | Interfaz para pedirle una respuesta a la IA y su implementación contra la API de NVIDIA (compatible con la de OpenAI). |
| | | `RecipePrompt` | Las instrucciones del modelo. |
| | `recetas` | `ReplyParser` | Texto del modelo → `Reply`. |
| | | `ReplyPolicy` | Reglas del dominio con el contexto de la Conversación. |
| | | `IngredientGrounding` | Controla que los Ingredientes los haya nombrado el usuario (ver abajo). |
| | `busqueda` | `BuscadorRecetas`, `TavilyBuscadorRecetas` | Busca recetas en la web con Tavily: con la consulta del modelo o, si no hay, con los Ingredientes (1 o 2 consultas), sin URLs repetidas. |
| | `limite` | `RateLimiter`, `InMemoryRateLimiter` | Cuenta los mensajes por IP y por día. |
| | `media` | `MediaInspector` | Valida los archivos por sus bytes y los pasa a data URI. |
| | `tracker` | `ProgressListener` | Recibe los avisos de progreso; `withoutRepeats` descarta los repetidos. |
| | | `StreamProgressTracker` | Saca el progreso del JSON a medida que llega. |
| `util` | `recetas` | `ExplicitRequest`, `PantryBasics` | Reglas puntuales sin estado (ver abajo). |
| `dto` | `chat` | `TextMessageRequest`, `ChatResponse`, `WebRecipe` | Lo que entra y sale de la API. |
| | `ai` | `RecipeRequest` | El pedido a la IA: mensaje, archivos e historial. |
| | `busqueda` | `ResultadoBusqueda` | Un resultado del buscador. |
| | `tracker` | `ChatProgress` | Un aviso de progreso del stream. |
| `model` | `recetas` | `Reply`, `ReplyKind` | La respuesta de dominio y sus 3 tipos: `recipes`, `question` (Consulta) y `guide` (Guía). |
| | | `Recipe`, `NutritionInfo`, `RecipeCategory` | Una Receta, su información nutricional y las 4 Categorías. |
| | `chat` | `ConversationTurn` | Un mensaje del historial. |
| | `media` | `MediaAttachment`, `MediaKind` | Un archivo ya validado y su tipo. |
| `exception` | `ai`, `chat`, `limite`, `media` | `AiProviderException`, `AiBusyException`, `AiNotConfiguredException`, `InvalidChatRequestException`, `RateLimitExceededException`, `UnsupportedMediaException` | Los errores que `ApiExceptionHandler` convierte en respuestas HTTP. |
| `config` | `ai` | `NvidiaConfig`, `NvidiaProperties` | El `RestClient` y la configuración (`nvidia.*`). |
| | `busqueda` | `SearchConfig`, `SearchProperties` | El `RestClient` y la configuración (`search.*`). |
| | `chat` | `ChatProperties` | Límites del chat (`chat.*` en `application.properties`). |
| | `limite` | `LimitsConfig`, `LimitsProperties` | El reloj y la configuración (`limits.*`). |
| | `web` | `CorsConfig` | Qué orígenes del frontend pueden llamar a la API. |

`service/recetas/RecetasPrompt` es un prompt aparte que el chat no usa: la Categoría se pide en `RecipePrompt`.

## Conceptos del dominio

Están definidos en el [glosario](GLOSSARY.md). Los que más aparecen en el código:

- **Ingrediente** / **Ingrediente dudoso**: lo que el usuario tiene, y lo que la IA no está segura de haber visto bien en una foto, video o audio.
- **Receta**, **Faltante** y **Básico de despensa** (sal, pimienta, aceite, agua: nunca son Faltantes).
- **Alternativa saludable**: si el usuario pide algo menos sano ("milanesas fritas"), se le da eso y después una versión saludable.
- **Categoría**: etiqueta de cada Receta (Saludable, Más rica pero menos sana, Bajonera, Rápida). Solo la describe.
- **Consulta**: hay Ingredientes dudosos y antes de armar Recetas se pregunta.
- **Guía**: no hay ningún Ingrediente (o el mensaje no es de cocina) y se explica cómo seguir.

### Reglas que garantiza el código

El modelo es chico y no siempre sigue el prompt (ver [ADR 0001](docs/adr/0001-nemotron-omni-como-modelo.md)). Por eso estas reglas se aplican en Java:

- **Ingredientes nombrados** (`IngredientGrounding`): en un mensaje solo de texto, cada Ingrediente tiene que haberlo nombrado el usuario. Si no queda ninguno, la respuesta es una Guía.
- **Sin Consultas en texto** (`ReplyPolicy`): lo que el usuario escribe nunca es dudoso. Si el modelo repregunta ante un texto, se le pide una vez más que responda con Recetas.
- **Básicos de despensa** (`PantryBasics`): no son Faltantes, salvo que el usuario haya hablado de ellos ("no tengo aceite").
- **Alternativa saludable** (`ReplyParser`, `ExplicitRequest`): solo existe si hubo un pedido explícito, y va después de la Receta pedida. Si el modelo no la agrega, se le pide una vez más.
- **Sin Recetas mientras haya dudosos** (`Reply`, `ReplyParser`).
- **Categoría siempre presente** (`Recipe`): si el modelo no manda una válida, 20 minutos o menos es `QUICK` y si no, `HEALTHY`.

## API

El detalle completo está en [docs/api.md](docs/api.md). En resumen:

| Método y ruta | Para qué |
|---|---|
| `POST /api/chat/messages` | Manda un mensaje. JSON `{ "conversationId"?, "text" }` o multipart con `text`, `files` y `conversationId`. |
| `POST /api/chat/messages/stream` | Lo mismo, pero responde con Server-Sent Events: `progress`, y al final `result` o `error`. |
| `DELETE /api/chat/conversations/{id}` | Borra el historial ("nueva conversación"). 204, o 404 si no existía. |
| `GET /actuator/health` | Chequeo de salud. |

Ejemplo de respuesta (recortada):

```json
{
  "conversationId": "5b0f6b0e-3c1a-4a8e-9a57-2f0d4c1e9b11",
  "kind": "recipes",
  "message": "¡Listo! Te armé las milanesas fritas como pediste y una versión al horno.",
  "ingredients": ["carne", "pan rallado", "huevos"],
  "uncertainIngredients": [],
  "recipes": [
    {
      "name": "Milanesas al horno",
      "description": "Mismo sabor, menos aceite.",
      "timeMinutes": 45,
      "difficulty": "fácil",
      "servings": 2,
      "usedIngredients": ["2 bifes de carne", "1 taza de pan rallado", "2 huevos"],
      "missingIngredients": [],
      "steps": ["Precalentá el horno a 200 °C", "..."],
      "healthyAlternative": true,
      "category": "HEALTHY",
      "categoryLabel": "Saludable"
    }
  ],
  "webRecipes": [
    { "title": "Milanesas de carne al horno", "url": "https://www.ejemplo.com/milanesas-al-horno" }
  ]
}
```

Los errores vienen en formato [Problem Details](https://www.rfc-editor.org/rfc/rfc9457), con un `detail` que se puede mostrar al usuario: 400 (mensaje inválido), 413 (archivo muy grande), 415 (formato no soportado), 429 (límite de uso, con `Retry-After`), 502 (falló la IA) y 503 (falta la API key de NVIDIA, o la IA está saturada).

## Decisiones de diseño

- **Un solo modelo multimodal, una sola llamada.** Nemotron 3 Nano Omni entiende texto, imagen, video y audio, así que no hay un paso aparte para extraer ingredientes: el modelo los reconoce y arma las Recetas en la misma respuesta. Es más simple y más rápido, pero el modelo es chico, y por eso las reglas importantes se validan en Java.
- **Validar los bytes, no el Content-Type.** El navegador puede mandar cualquier Content-Type. `MediaInspector` decide el tipo por la firma del archivo, así a NVIDIA solo llega lo que el modelo soporta.
- **Historial en memoria, sin base de datos.** No hay cuentas ([ADR 0002](docs/adr/0002-sin-cuentas-ni-base-de-datos.md)). `ConversationStore` guarda los últimos 10 mensajes de hasta 1000 Conversaciones y descarta la que se usó hace más tiempo. Se pierde al reiniciar.
- **La búsqueda web nunca rompe el chat.** Si Tavily falla o falta `SEARCH_API_KEY`, se loguea un warn y `webRecipes` viene vacío. Las recetas de la web no se guardan en el historial.
- **La Categoría es solo una etiqueta.** No cambia qué Recetas se proponen: la regla de recetas nutritivas y la Alternativa saludable siguen igual. El texto de las categorías en el prompt se genera desde `RecipeCategory`, así no se desincroniza, y si el modelo no manda una válida hay un fallback.
- **Reintento ante un 429.** Si NVIDIA responde que hay demasiados pedidos, `NemotronRecipeClient` espera lo que diga `Retry-After` (o 2 y 4 s) y reintenta hasta 2 veces, avisando con la etapa `waiting`. Si pide más de 10 s o sigue saturada, se responde 503 para no dejar al usuario colgado.
- **Límites de uso en memoria.** `RateLimitInterceptor` cuenta los mensajes antes de que el controller haga algo: 30 por IP en una hora y 500 por día entre todos (se reinicia a la medianoche argentina). El de IP es generoso porque en una presentación muchos comparten el wifi. La IP sale de `X-Forwarded-For`, que se puede falsear: el tope global es la protección de fondo. Los contadores se pierden al reiniciar; `RateLimiter` es una interfaz por si hace falta Redis.
- **Streaming con heartbeat.** Con un video, el modelo puede tardar un minuto sin escribir nada. `ChatStreamer` manda un comentario `: ping` cada 15 s para que los proxies no corten la conexión. Si el cliente se va, se interrumpe el pedido a NVIDIA.
- **El modelo no decide el tipo de respuesta.** `Reply` lo deduce: con dudosos es una Consulta, con Recetas es `recipes` y sin Recetas es una Guía.

## Configuración

Las API keys van en variables de entorno, nunca en el código. Copiá `.env.example` a `.env` y completalo: Spring lo lee solo, y `.env` está en el `.gitignore`.

| Variable | Para qué |
|---|---|
| `NVIDIA_API_KEY` | API key de [build.nvidia.com](https://build.nvidia.com) (en la página del modelo, "Get API Key"). Sin ella, el chat responde 503. |
| `NVIDIA_BASE_URL` | URL base de la API. Por defecto `https://integrate.api.nvidia.com/v1`. |
| `NVIDIA_MODEL` | Modelo a usar. Por defecto `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning`; tiene que aceptar imagen, video y audio. |
| `GEMINI_API_KEY` | API key de [Google AI Studio](https://aistudio.google.com/apikey). Se usa solo para entender los audios (Transcripción). Sin ella, o si Gemini falla, los transcribe Nemotron. |
| `GEMINI_MODEL` | Modelo de Gemini para los audios. Por defecto `gemini-3.5-flash-lite`; tiene que aceptar audio. |
| `SEARCH_API_KEY` | API key de [Tavily](https://tavily.com). Sin ella, `webRecipes` viene vacío. |
| `LIMITS_ENABLED` | Si se aplican los límites de uso. Por defecto `true`. |
| `LIMITS_PER_IP_PER_HOUR` | Mensajes por IP en una hora. Por defecto 30. |
| `LIMITS_DAILY_GLOBAL` | Mensajes por día entre todos. Por defecto 500. |
| `CORS_ALLOWED_ORIGINS` | Orígenes del frontend que pueden llamar a la API, separados por coma. |

El resto (tope de tokens, razonamiento del modelo, timeouts, límites del chat y de subida) está en `src/main/resources/application.properties`.

## Cómo correrlo

Necesitás JDK 21 o superior. No hace falta instalar Maven: el repo trae el Maven Wrapper.

```bash
./mvnw spring-boot:run        # Linux / macOS / Git Bash
.\mvnw.cmd spring-boot:run    # Windows PowerShell
```

Queda en <http://localhost:8080>. Para probarlo sin frontend:

```bash
curl -X POST localhost:8080/api/chat/messages -H "Content-Type: application/json" -d '{"text":"tengo huevos y papas"}'
```

## Docker y deploy

Las claves se pasan al correrlo; no quedan en la imagen.

```bash
docker build -t rejunte-bot .
docker run --rm -p 8080:8080 --env-file .env rejunte-bot
```

En el hosting se cargan `NVIDIA_API_KEY`, `GEMINI_API_KEY`, `SEARCH_API_KEY` y `CORS_ALLOWED_ORIGINS` (el dominio del front). `PORT` es el puerto (por defecto 8080); Railway y Render lo cargan solos. El chequeo de salud es `/actuator/health`.

Tiene que correr **una sola instancia**, porque el historial vive en memoria. Recomendado: Railway, en un plan que no se duerma.

## Tests

```bash
./mvnw test                   # Linux / macOS / Git Bash
.\mvnw.cmd test               # Windows PowerShell
```

Ningún test llama a NVIDIA ni a Tavily de verdad:

- `controller/chat/ChatControllerTests`: el flujo completo con `MockMvc`, con `RecipeAIClient` y `BuscadorRecetas` mockeados (`@MockitoBean`). Cubre los 3 tipos de respuesta, el historial, el stream, los errores y `webRecipes`.
- `controller/chat/ChatStreamHeartbeatTests`: que el stream mande el `: ping`.
- `service/ai/NemotronRecipeClientTests` y `service/busqueda/TavilyBuscadorRecetasTests`: el HTTP contra NVIDIA y Tavily, simulado con `MockRestServiceServer`.
- `service/recetas/*Tests` y `service/tracker/ProgressListenerTests`: el parser, cada regla del dominio y el filtro de avisos repetidos, sin Spring.
- `service/limite/InMemoryRateLimiterTests` y `controller/limite/RateLimitTests`: los límites de uso, con un reloj manual y por HTTP.
- `service/media/MediaInspectorTests`, `service/ai/RecipePromptTests`, `service/recetas/RecetasPromptTest`: piezas sueltas.

## Cómo trabajamos

- Ramas `feature/<nro-issue>-descripcion-corta` (o `fix/...`, `docs/...`).
- Commits y títulos de PR con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): `feat:`, `fix:`, `chore:`, `docs:`, `test:`, `refactor:`.
- PRs chicos, con `Closes #N`, siguiendo `.github/pull_request_template.md`. Se mergea con **squash merge**.

Ver los [milestones](https://github.com/Undefined-v2/Rejunte_Bot/milestones) y los [issues](https://github.com/Undefined-v2/Rejunte_Bot/issues).
