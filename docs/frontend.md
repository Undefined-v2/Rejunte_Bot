# Frontend del chat: especificación

Cómo tiene que ser el frontend web de Rejunte. El backend ya está hecho (ver [README](../README.md)); este documento tiene todo lo que hace falta para implementar el frontend sin leer el código Java.

## Qué hace

Un chat donde la persona cuenta qué ingredientes tiene, con texto, fotos, video o audio, y recibe recetas. Puede seguir la conversación ("algo sin horno", "soy vegetariano") y empezar una nueva.

Todo el texto de la interfaz va en español rioplatense ("Mandá", "Sacá una foto", "Probá de nuevo").

### Temática: bienestar

La app es de **bienestar**: todas las recetas que devuelve el backend son saludables, y la interfaz tiene que acompañar esa idea.

- **Tono de los textos:** positivo, cálido y motivador ("Cocinemos algo rico y que te haga bien"). Sin culpa ni juicios, sin hablar de calorías, de "quemar" o de bajar de peso, y sin promesas de salud.
- **Estética:** colores naturales y suaves (verdes, tonos tierra, crema), mucho aire, bordes redondeados e íconos simples de hojas, frutas o verduras. Nada estridente.
- **Nombre y bajada sugeridos para el header:** "Rejunte", con la bajada "Recetas saludables con lo que tenés".
- El `message` de la IA a veces trae un tip corto de bienestar. Se muestra tal cual, como parte del mensaje.
- Pie de página o texto chico en el `EmptyState`: "Las recetas son sugerencias generales y no reemplazan el consejo de un profesional de la salud.

## Stack

- **Vite + React + TypeScript**, en la carpeta `frontend/` de este repo.
- CSS plano o CSS Modules. No hace falta librería de componentes.
- `fetch` nativo para la API. No hace falta librería de estado: alcanza con `useReducer` y un hook.
- **Vitest + Testing Library** para los tests.
- Mobile first: la mayoría va a sacar la foto desde el celular.

## Estructura de carpetas

```
frontend/
├── index.html
├── package.json
├── vite.config.ts            # proxy /api -> http://localhost:8080 en desarrollo
├── .env.example              # VITE_API_BASE_URL, VITE_USE_MOCK
└── src/
    ├── main.tsx
    ├── App.tsx               # solo renderiza <ChatPage />
    ├── api/
    │   ├── types.ts          # tipos del contrato (copiados de abajo)
    │   ├── chatApi.ts        # sendMessageStream, resetConversation, ApiError
    │   ├── sse.ts            # lee eventos SSE de un ReadableStream (fetch)
    │   └── mockChatApi.ts    # misma interfaz, respuestas y progreso falsos (VITE_USE_MOCK=true)
    ├── hooks/
    │   ├── useChat.ts        # estado del chat: mensajes, envío, errores, nueva conversación
    │   └── useAudioRecorder.ts  # grabar audio desde el micrófono y devolverlo como WAV
    ├── lib/
    │   ├── validateFiles.ts  # mismas reglas que el backend (formatos, cantidad, tamaño)
    │   ├── wav.ts            # convierte PCM a WAV (ver "Audio")
    │   └── storage.ts        # guardar/leer conversationId y mensajes en localStorage
    ├── components/
    │   ├── ChatPage.tsx      # layout: header, lista de mensajes, composer
    │   ├── ChatHeader.tsx    # título + botón "Nueva conversación"
    │   ├── MessageList.tsx   # scroll automático al último mensaje
    │   ├── UserMessage.tsx   # texto + miniaturas de lo adjuntado
    │   ├── AssistantMessage.tsx  # mensaje, chips de ingredientes y recetas
    │   ├── IngredientChips.tsx
    │   ├── RecipeCard.tsx
    │   ├── ThinkingIndicator.tsx # mensaje de progreso del backend + botón cancelar
    │   ├── ErrorBanner.tsx   # error con botón "Reintentar"
    │   ├── EmptyState.tsx    # pantalla inicial con ejemplos
    │   └── composer/
    │       ├── Composer.tsx      # textarea + botones + adjuntos + enviar
    │       ├── AttachmentList.tsx  # previews de lo adjuntado, con botón quitar
    │       └── RecordButton.tsx    # grabar audio
    └── styles/
        └── global.css
```

## Configuración

| Variable | Default | Para qué |
|---|---|---|
| `VITE_API_BASE_URL` | `""` (mismo origen) | URL del backend en producción. En desarrollo se deja vacía y Vite hace de proxy |
| `VITE_USE_MOCK` | `false` | Usa `mockChatApi` en lugar del backend. Sirve para trabajar sin `NVIDIA_API_KEY` (sin key, el backend responde 503 a todo) |

`vite.config.ts` tiene que hacer de proxy de `/api` hacia `http://localhost:8080`. El backend igual permite CORS desde `http://localhost:5173` y `http://localhost:3000`.

## Contrato de la API

### Enviar un mensaje con archivos

`POST /api/chat/messages` con `multipart/form-data`:

| Campo | Tipo | Notas |
|---|---|---|
| `text` | string, opcional | Hasta 2000 caracteres |
| `files` | archivo, se repite | Hasta 5. Se agrega un `files` por archivo |
| `conversationId` | string, opcional | UUID de la respuesta anterior. Sin él, el backend crea una conversación nueva |

Tiene que haber `text` o al menos un archivo. **No** setear el header `Content-Type` a mano: `fetch` lo pone con el boundary cuando el body es un `FormData`.

### Enviar solo texto

`POST /api/chat/messages` con `application/json`:

```json
{ "conversationId": "5b0f6b0e-...", "text": "tengo arroz y atún" }
```

Se puede usar siempre la versión multipart, también para texto solo. Las dos responden igual.

### Enviar con progreso (el que usa el chat)

`POST /api/chat/messages/stream` acepta exactamente lo mismo que `/api/chat/messages` (multipart o JSON), pero responde **Server-Sent Events** (`text/event-stream`, UTF-8) mientras la IA trabaja. **El chat usa siempre este endpoint**; `/api/chat/messages` queda para pruebas o clientes sin streaming.

Hay que mandar el header `Accept: text/event-stream, application/problem+json`.

Eventos, en este orden:

| Evento | `data` | Cuántos |
|---|---|---|
| `progress` | `ChatProgress` (JSON) | Cero o más |
| `result` | `ChatResponse` (JSON, igual que la respuesta de `/messages`) | Uno, y termina el stream |
| `error` | `ProblemDetail` (JSON) | Uno, en vez de `result`, y termina el stream |

```
event:progress
data:{"stage":"analyzing","message":"Mirando tu foto…"}

event:progress
data:{"stage":"ingredients","message":"Ya tengo los ingredientes. Ahora armo las recetas…"}

event:progress
data:{"stage":"recipe","message":"Escribiendo la receta 1…"}

event:result
data:{"conversationId":"…","message":"…","detectedIngredients":[…],"recipes":[…]}
```

Etapas (`stage`) posibles, por si se quiere un ícono por etapa. El texto para mostrar siempre viene en `message`:

| `stage` | Cuándo | Ejemplo de `message` |
|---|---|---|
| `analyzing` | Apenas arranca. Con video puede durar bastante | "Mirando tu video…", "Escuchando tu audio…", "Leyendo tus ingredientes…" |
| `thinking` | Solo si el backend tiene prendido el razonamiento del modelo | "Pensando qué podés cocinar…" |
| `ingredients` | El modelo terminó de reconocer los ingredientes | "Ya tengo los ingredientes. Ahora armo las recetas…" |
| `recipe` | Empieza cada receta (una vez por receta) | "Escribiendo la receta 2…" |

Cómo se manejan los errores en este endpoint:

- **Antes de abrir el stream** (mensaje vacío, más de 5 archivos, archivo no soportado o muy grande), el backend responde como siempre: código 400, 413 o 415 con `application/problem+json`. Hay que mirar `response.ok` y el `Content-Type` antes de leer eventos.
- **Una vez abierto** (status 200), los errores de la IA (502, 503 o uno inesperado, 500) llegan como evento `error` con el `ProblemDetail`. Su campo `status` dice qué pasó.
- Si el stream se corta sin `result` ni `error` (se cayó la conexión), se trata como error de red.

**No se puede usar `EventSource`**, porque solo hace GET. Se usa `fetch` y se lee `response.body` con un parser SSE propio (`api/sse.ts`): decodificar con `TextDecoder("utf-8")` en modo stream, separar los eventos por línea vacía (`\n\n`; tolerar `\r\n`), y de cada evento tomar la línea `event:` y juntar las líneas `data:`. Un pedazo de la red puede traer medio evento, así que hay que acumular en un buffer.

**Heartbeat:** mientras la IA trabaja, el backend manda cada 15 s una línea de comentario (`: ping`) para que los proxies no corten la conexión por inactividad. El parser tiene que **ignorar las líneas que empiezan con `:`** (así lo pide el estándar SSE) y un bloque que solo tiene comentarios no genera ningún evento. No hay que mostrar nada ni reiniciar el timeout por eso.

```ts
// src/api/chatApi.ts (firma sugerida)
export async function sendMessageStream(
  input: { conversationId: string | null; text: string; files: File[] },
  onProgress: (p: ChatProgress) => void,
  signal: AbortSignal,
): Promise<ChatResponse>; // rechaza con ApiError (status + detail) o error de red/abort
```

Cancelar con el `AbortController` cierra la conexión, y el backend corta el pedido a la IA.

### Respuesta (200)

```ts
// src/api/types.ts
export interface ChatResponse {
  conversationId: string;          // guardarlo y mandarlo en el siguiente mensaje
  message: string;                 // texto para mostrar arriba de las recetas
  detectedIngredients: string[];   // lo que la IA reconoció (puede venir vacío)
  recipes: Recipe[];               // puede venir vacío: entonces `message` explica qué mandar
}

export interface Recipe {
  name: string;
  description: string | null;
  timeMinutes: number | null;
  difficulty: string | null;       // texto libre, normalmente "fácil" | "media" | "difícil"
  servings: number | null;
  usedIngredients: string[];       // lo que ya tiene, con cantidades
  missingIngredients: string[];    // lo que le falta comprar (puede venir vacío)
  steps: string[];                 // nunca vacío
}

export interface ChatProgress {
  stage: "analyzing" | "thinking" | "ingredients" | "recipe" | string; // tolerar etapas nuevas
  message: string;                 // texto listo para mostrar
}

export interface ProblemDetail {
  title: string;
  status: number;
  detail: string;                  // se puede mostrar tal cual al usuario
}
```

### Nueva conversación

`DELETE /api/chat/conversations/{conversationId}`: responde 204 si existía y 404 si no. Las dos están bien: en ambos casos se borra el estado local.

### Errores

El cuerpo es un `ProblemDetail`. Mostrar `detail` al usuario.

| Código | Cuándo | Qué hace el frontend |
|---|---|---|
| 400 | Mensaje vacío, texto largo, más de 5 archivos, `conversationId` inválido | Mostrar `detail`. No debería pasar si la validación local anda bien |
| 413 | Archivos muy grandes | Mostrar `detail` |
| 415 | Formato no soportado | Mostrar `detail` (nombra el archivo) |
| 502 | La IA falló | Mostrar `detail` con botón "Reintentar" |
| 503 | Backend sin API key | Mostrar `detail` |
| Error de red o timeout | Backend caído o lento | "No pudimos conectarnos. Revisá tu conexión y probá de nuevo." + "Reintentar" |

Si la respuesta no es JSON (por ejemplo un 502 de un proxy), usar el mensaje genérico de error de red.

## Archivos: reglas y limitaciones

`validateFiles.ts` replica las reglas del backend para avisar antes de mandar. El backend es el que decide: detecta el tipo por el contenido del archivo, así que el chequeo local es solo para dar un aviso rápido.

| Tipo | Formatos aceptados | `accept` del input |
|---|---|---|
| Imagen | JPG, PNG, GIF | `image/jpeg,image/png,image/gif` |
| Video | MP4 (hasta 2 minutos) | `video/mp4` |
| Audio | WAV, MP3, FLAC | `audio/wav,audio/mpeg,audio/flac` |

- Máximo 5 archivos por mensaje, 20 MB cada uno y 50 MB en total.
- **No se aceptan** WebP, HEIC, MOV, WebM, OGG ni M4A. Esto importa en el celular:
  - El iPhone saca fotos en HEIC y videos en MOV. Usar `<input type="file" accept="image/jpeg,image/png">`: en la mayoría de los casos iOS convierte la foto a JPEG al subirla. Si igual llega HEIC o MOV, mostrar el aviso de formato.
  - Para fotos, ofrecer un botón "Sacar foto" con `capture="environment"`.
  - Para imágenes, opcionalmente se puede achicar en el cliente con un `<canvas>` a 1600 px de lado máximo y exportar a JPEG. Así sube más rápido y convierte de paso los formatos no soportados (WebP, y HEIC en Safari). Recomendado.
- Previews: usar `URL.createObjectURL` y llamar a `revokeObjectURL` al quitar el adjunto o desmontar el componente.
- Permitir arrastrar y soltar archivos sobre el chat, y pegar imágenes con Ctrl+V en el textarea.

### Audio

`MediaRecorder` graba en WebM/Opus (Chrome) o MP4/AAC (Safari), y **el backend no acepta ninguno de los dos**. `useAudioRecorder` tiene que grabar con la Web Audio API (`getUserMedia` + `AudioContext` + un `AudioWorklet` que junte las muestras PCM) y armar un WAV mono de 16 bits con `wav.ts`. Bajar la frecuencia a 16 kHz alcanza para voz y deja archivos chicos (~32 KB por segundo).

- Botón de micrófono: un toque para empezar y otro para terminar. Mostrar el tiempo grabado. Cortar solo a los 2 minutos.
- El audio grabado queda como un adjunto más (`grabacion.wav`) y se puede escuchar antes de mandarlo.
- Si se niega el permiso del micrófono, avisar y dejar el resto funcionando.

## Comportamiento del chat

### Estado (`useChat`)

```ts
type ChatMessage =
  | { id: string; role: "user"; text: string; attachments: AttachmentPreview[] }
  | { id: string; role: "assistant"; response: ChatResponse };

interface AttachmentPreview { name: string; kind: "image" | "video" | "audio"; url?: string }

interface ChatState {
  conversationId: string | null;
  messages: ChatMessage[];
  status: "idle" | "sending" | "error";
  progress: ChatProgress | null;   // último evento `progress`; null cuando no hay envío en curso
  error: { message: string; retry: () => void } | null;
}
```

- Al mandar: agregar el mensaje del usuario a la lista, limpiar el composer, poner `status: "sending"` y llamar a la API. Si sale bien, guardar `conversationId` y agregar la respuesta.
- Si falla: sacar el mensaje del usuario de la lista y **devolver el texto y los adjuntos al composer**, para que no se pierda lo que escribió. Mostrar `ErrorBanner` con "Reintentar".
- Mientras manda: deshabilitar el botón de enviar (no permitir dos envíos a la vez) y mostrar `ThinkingIndicator`. Hasta que llegue el primer evento muestra "Enviando…"; después, el `message` del último `progress`, con una transición suave entre textos.
- Con cada `progress` se actualiza `state.progress`. Con `result` o `error`, vuelve a `null`.
- **Timeouts:** con video, la respuesta puede tardar hasta 2 minutos (el backend espera 120 s a la IA), y durante `analyzing` puede no llegar ningún evento por un buen rato. Usar `AbortController` con un timeout total de 180 s. El botón "Cancelar" del indicador aborta el pedido.
- Mostrar el progreso de subida no es obligatorio. Si se quiere, hay que usar `XMLHttpRequest` (`upload.onprogress`), porque `fetch` no lo da. Con archivos grandes, la subida es la parte más lenta antes del primer evento.

### Persistencia

- Guardar en `localStorage` el `conversationId` y los mensajes (sin las previews de los archivos: los object URLs no sobreviven a una recarga; guardar solo nombre y tipo y mostrar un ícono).
- El backend guarda el historial en memoria y lo pierde al reiniciarse. Si eso pasa, el `conversationId` viejo sigue siendo válido y simplemente arranca sin contexto. No hace falta manejarlo.
- Envolver toda lectura y escritura de `localStorage` en `try/catch`: en modo privado puede fallar.

### "Nueva conversación"

Pedir confirmación si hay mensajes, llamar al `DELETE` (si falla, ignorarlo), borrar el estado local y volver al `EmptyState`.

## Componentes

### `EmptyState`
Bienvenida corta con el tono de bienestar y 3 o 4 ejemplos tocables que llenan el composer: "Tengo zapallo, huevos y espinaca", "Algo liviano con lo que hay en la heladera", "Un postre con fruta" y un "Sacá una foto de tu heladera" que abre la cámara.

### `UserMessage`
Burbuja a la derecha con el texto y las miniaturas: imágenes como thumbnails, video con `<video>` sin autoplay y audio con `<audio controls>`.

### `AssistantMessage`
Burbuja a la izquierda, en este orden:
1. `message`.
2. `IngredientChips` con `detectedIngredients`, bajo el título "Detecté:". No se muestra si viene vacío.
3. Una `RecipeCard` por receta. Si `recipes` viene vacío, solo se muestra el mensaje.
4. **Respuesta de guía**: cuando `recipes` y `detectedIngredients` vienen vacíos, el backend no encontró ingredientes (por ejemplo, ante "algo rápido con lo que hay en la heladera" o "hola") y `message` le pide al usuario que los mande. Debajo del mensaje se muestran tres acciones rápidas para que sea fácil seguir:
   - "Sacar foto": abre la cámara, como el botón del composer.
   - "Grabar audio": empieza a grabar.
   - "Escribir ingredientes": pone el foco en el textarea con el placeholder "Ej.: huevos, tomate y espinaca".

   Las acciones solo aparecen en el último mensaje y se ocultan cuando el usuario manda otro.

### `RecipeCard`
- Encabezado: `name`, más badges de `timeMinutes` ("40 min"), `difficulty` y `servings` ("4 porciones"). Cada badge se omite si su valor es `null`.
- `description`, si hay.
- "Tenés": `usedIngredients`.
- "Te falta": `missingIngredients`, resaltado. Si está vacío, mostrar "¡Tenés todo!".
- "Pasos": lista numerada (`<ol>`) con `steps`. Colapsada por defecto con "Ver pasos" cuando hay más de una receta, expandida si hay una sola.
- Botón "Copiar receta": copia la receta como texto al portapapeles.

### `Composer`
- `textarea` que crece con el texto (hasta unas 6 líneas). Enter envía y Shift+Enter hace salto de línea; en mobile, Enter hace salto de línea y se envía con el botón.
- Contador de caracteres cuando pasa de 1800 (máximo 2000).
- Botones: adjuntar archivo, sacar foto (solo mobile), grabar audio y enviar.
- `AttachmentList` muestra los adjuntos con su botón "quitar" y los errores de validación de cada archivo.
- El botón enviar se habilita solo si hay texto o adjuntos válidos y no hay un envío en curso.

## Accesibilidad

- La lista de mensajes es `role="log"` con `aria-live="polite"`, así el lector de pantalla anuncia las respuestas.
- Todos los botones de ícono tienen `aria-label` ("Adjuntar archivo", "Grabar audio", "Enviar").
- Se puede usar todo con teclado y el foco vuelve al textarea después de enviar.
- Contraste AA, con soporte de modo oscuro (`prefers-color-scheme`).

## Tests mínimos

- `validateFiles`: formatos aceptados y rechazados, más de 5 archivos, archivo de más de 20 MB, total de más de 50 MB.
- `wav.ts`: el encabezado WAV generado es correcto (RIFF, WAVE, frecuencia y tamaño).
- `sse.ts`: eventos partidos entre dos pedazos, varios eventos en un mismo pedazo, `\r\n`, caracteres con tilde partidos al medio, y comentarios `: ping` (se ignoran, solos o mezclados con eventos).
- `chatApi`: arma bien el `FormData` (un `files` por archivo, `conversationId` solo si existe); llama a `onProgress` por cada `progress` y resuelve con el `result`; rechaza con `ApiError` ante un 4xx con `ProblemDetail`, ante un evento `error` y ante un stream que termina sin `result`.
- `useChat`: guarda el `conversationId` de la respuesta y lo manda en el siguiente mensaje; muestra el último progreso y lo limpia al terminar; ante un error, devuelve texto y adjuntos al composer.
- `RecipeCard`: oculta los badges nulos y muestra "¡Tenés todo!" sin faltantes.
- `AssistantMessage`: con `recipes` vacío muestra solo el mensaje; si además `detectedIngredients` está vacío y es el último mensaje, muestra las tres acciones rápidas.

## Criterios de aceptación

1. Con `VITE_USE_MOCK=true`, todo el flujo anda sin backend, incluidos los mensajes de progreso (el mock emite `analyzing`, `ingredients` y `recipe` con pausas de ~1 s).
2. Con el backend corriendo (`.\mvnw.cmd spring-boot:run` en la raíz) y `NVIDIA_API_KEY` cargada, se puede mandar texto, una foto, un video MP4 y un audio grabado, y se ven las recetas.
3. Mientras espera, el usuario ve los mensajes de progreso que manda el backend.
4. Un segundo mensaje en la misma conversación usa el contexto (ej.: mandar una foto y después "algo sin horno").
5. Un archivo no soportado muestra un aviso claro antes de mandarlo, y el error 415 del backend también se ve bien.
6. Si se corta el backend, aparece el error con "Reintentar" y no se pierde lo que escribió el usuario.
7. Se ve y se usa bien en un celular de 360 px de ancho, sin scroll horizontal.

## Fuera de alcance

Login, favoritos, historial de varias conversaciones, mostrar el texto de las recetas mientras se escribe (el backend manda progreso, no texto parcial) y deploy.
