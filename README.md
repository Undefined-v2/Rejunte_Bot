# Rejunte_Bot

Backend de un chat web de bienestar con IA: mandale los ingredientes que tenés (por texto, foto, video o audio) y te propone recetas saludables. Hecho con Java y Spring Boot.

## Arquitectura

Todo pasa por un solo backend en Spring Boot: el frontend le manda cada mensaje, él se lo pasa a la IA de NVIDIA y devuelve las recetas.

```
Frontend del chat ─▶ ChatController ─▶ ChatService ─┬─▶ MediaInspector (valida los archivos)
                                                    ├─▶ ConversationStore (historial en memoria)
                                                    └─▶ RecipeAIClient ─▶ NemotronRecipeClient ─▶ API de NVIDIA
```

- **ChatController** (`/api/chat`): recibe los mensajes del frontend.
- **ChatService**: valida el mensaje, arma el pedido con el historial y guarda la respuesta.
- **MediaInspector**: detecta el tipo real de cada archivo por sus primeros bytes (no confía en el Content-Type del navegador) y rechaza lo que el modelo no soporta.
- **ConversationStore**: guarda los últimos mensajes de cada conversación en memoria, para que se pueda pedir "algo sin horno" después de mandar la foto. Se pierde al reiniciar. Los archivos no se vuelven a mandar: queda lo que la IA detectó en ellos.
- **RecipeAIClient**: interfaz para pedirle recetas a la IA. **NemotronRecipeClient** la implementa con [Nemotron 3 Nano Omni](https://build.nvidia.com/nvidia/nemotron-3-nano-omni-30b-a3b-reasoning) por la API de NVIDIA (compatible con la de OpenAI): los archivos viajan como data URIs en base64 (`image_url`, `video_url`, `audio_url`) y el modelo responde un JSON que validamos con **RecipeSuggestionParser**.
- **RecipePrompt**: las instrucciones del modelo. La regla principal es que **todas las recetas sean saludables**: alimentos frescos o poco procesados, verdura en las comidas, horno, plancha o vapor en vez de fritura, y poca sal y azúcar. Si el usuario pide algo frito o muy dulce, recibe una versión saludable. El tono es de bienestar: sin culpa, sin hablar de calorías ni de bajar de peso y sin consejos médicos (si menciona una enfermedad, se le recomienda consultar a un profesional). Como el modelo no siempre respeta todo, algunas reglas se aplican además en el código: por ejemplo, el parser saca sal, pimienta, aceite y agua de los ingredientes faltantes.
- **IngredientGrounding**: en mensajes solo de texto, controla que cada ingrediente detectado lo haya nombrado el usuario (en este mensaje o antes en la conversación), porque el modelo a veces los inventa (con "algo rápido con lo que hay en la heladera" devolvía huevo, queso, tomate...). Si no queda ninguno, en vez de recetas se responde con una guía para que mande sus ingredientes, una foto o un audio.

## API

### `POST /api/chat/messages` (multipart/form-data)

Para mandar archivos. Campos, todos opcionales pero tiene que haber texto o al menos un archivo:

| Campo | Qué es |
|---|---|
| `text` | Texto del usuario (hasta 2000 caracteres) |
| `files` | Hasta 5 archivos: imágenes JPG, PNG o GIF; video MP4 (hasta 2 minutos); audio WAV, MP3 o FLAC. Máximo 20 MB por archivo y 50 MB en total |
| `conversationId` | UUID que devolvió la respuesta anterior. Sin él empieza una conversación nueva |

```bash
curl -F "text=esto tengo en la heladera" -F "files=@heladera.jpg" -F "files=@audio.mp3"   http://localhost:8080/api/chat/messages
```

### `POST /api/chat/messages` (application/json)

Para mensajes solo de texto: `{"conversationId": "...", "text": "tengo arroz, huevos y una lata de atún"}`.

### Respuesta

```json
{
  "conversationId": "5b0f6b0e-3c1a-4a8e-9a57-2f0d4c1e9b11",
  "message": "¡Con eso te sale una tortilla!",
  "detectedIngredients": ["huevos", "papas"],
  "recipes": [
    {
      "name": "Tortilla de papas",
      "description": "Clásica y rendidora.",
      "timeMinutes": 40,
      "difficulty": "media",
      "servings": 4,
      "usedIngredients": ["4 huevos", "3 papas"],
      "missingIngredients": ["cebolla"],
      "steps": ["Pelá y cortá las papas", "..."]
    }
  ]
}
```

Si la IA no reconoce ingredientes, `recipes` viene vacío y `message` explica qué mandar.

### `POST /api/chat/messages/stream`

Acepta lo mismo que `/api/chat/messages` (multipart o JSON), pero responde [Server-Sent Events](https://developer.mozilla.org/es/docs/Web/API/Server-sent_events) para mostrar el progreso. Es el que usa el chat. Manda eventos `progress` (`{"stage": "analyzing", "message": "Mirando tu foto…"}`) mientras la IA trabaja y termina con un `result` (la misma respuesta de arriba) o un `error` (Problem Details). Los errores de validación (400, 413, 415) se responden antes de abrir el stream, como en el otro endpoint.

```bash
curl -N -H "Content-Type: application/json" -d '{"text":"tengo arroz y atún"}' \
  http://localhost:8080/api/chat/messages/stream
```

Por dentro, el backend le pide la respuesta en streaming a NVIDIA y deduce las etapas del JSON que el modelo va escribiendo (primero los ingredientes, después cada receta). Mientras tanto manda cada 15 s un comentario `: ping` (heartbeat, configurable con `chat.heartbeat-interval`) para que los proxies no corten la conexión cuando el modelo tarda, por ejemplo analizando un video. Si el cliente cierra la conexión, se corta el pedido a la IA.

### `DELETE /api/chat/conversations/{conversationId}`

Borra el historial (botón "nueva conversación"). 204 si existía, 404 si no.

### Errores

Vienen en formato [Problem Details](https://www.rfc-editor.org/rfc/rfc9457) y el campo `detail` se puede mostrar al usuario:

| Código | Cuándo |
|---|---|
| 400 | Mensaje vacío, texto muy largo, demasiados archivos o `conversationId` que no es UUID |
| 413 | Archivos más grandes que el máximo |
| 415 | Formato de archivo no soportado |
| 502 | La IA falló o respondió algo inválido |
| 503 | Falta configurar `NVIDIA_API_KEY` |

## Requisitos

- JDK 21 o superior
- No hace falta instalar Maven: el repo trae el Maven Wrapper (`mvnw`).

## Cómo correrlo

```bash
./mvnw spring-boot:run        # Linux / macOS / Git Bash
.\mvnw.cmd spring-boot:run    # Windows PowerShell
```

Chequeo de salud: <http://localhost:8080/actuator/health>

Tests:

```bash
./mvnw test
```

## Variables de entorno

Las API keys van en variables de entorno, nunca en el código. Copiá `.env.example` a `.env` y completalo (`.env` está en el `.gitignore`).

| Variable | Para qué |
|---|---|
| `NVIDIA_API_KEY` | API key de [build.nvidia.com](https://build.nvidia.com) (en la página del modelo, "Get API Key") |
| `NVIDIA_BASE_URL` | URL base de la API. Por defecto `https://integrate.api.nvidia.com/v1` |
| `NVIDIA_MODEL` | Modelo a usar. Por defecto `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning`; tiene que aceptar imagen, video y audio |
| `SEARCH_API_KEY` | API key de [Tavily](https://tavily.com), el buscador de recetas |
| `CORS_ALLOWED_ORIGINS` | Orígenes del frontend que pueden llamar a la API, separados por coma |

Otros ajustes (tope de tokens, razonamiento del modelo, timeout, límites del chat y de subida) están en `src/main/resources/application.properties`.

## Cómo trabajamos

- `main`: lo que se presenta. Solo recibe merges desde `develop`.
- `develop`: integración. Todo PR va hacia acá.
- Ramas: `feature/<nro-issue>-descripcion-corta` (ej: `feature/3-chat-con-imagenes`), o `fix/...`, `docs/...`.
- Commits y títulos de PR con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): `feat:`, `fix:`, `chore:`, `docs:`, `test:`, `refactor:`.
- PRs chicos, con `Closes #N` en la descripción, al menos 1 aprobación y CI en verde.
- Se mergea con **squash merge**.

Flujo típico:

```bash
git switch develop && git pull
git switch -c feature/3-chat-con-imagenes
# ...cambios...
git commit -m "feat: aceptar imágenes en el chat"
git push -u origin feature/3-chat-con-imagenes
gh pr create --base develop
```

## Etapas

1. **IA con texto**: ingredientes por texto, recetas sugeridas.
2. **Multimedia**: ingredientes por foto, video o audio.
3. **Memoria**: recuerda la conversación (hoy en memoria; después, persistida) y las preferencias.
4. **Extras**: favoritos, frontend del chat.

Ver los [milestones](https://github.com/Undefined-v2/Rejunte_Bot/milestones) y los [issues](https://github.com/Undefined-v2/Rejunte_Bot/issues).
