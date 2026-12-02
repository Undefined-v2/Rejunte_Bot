# Rejunte_Bot

Backend de un chat web de bienestar con IA: mandale los ingredientes que tenés (por texto, foto, video o audio) y te propone recetas saludables. Hecho con Java y Spring Boot.

## Documentación

- [Glosario](GLOSSARY.md): el vocabulario del dominio (Ingrediente, Receta, Alternativa saludable, Consulta, Guía…). Usalo en código, issues y PRs.
- [API](docs/api.md): el contrato con el frontend.
- [Decisiones de arquitectura](docs/adr/): por qué Nemotron Omni, por qué sin base de datos, por qué solo web.

## Arquitectura

```
Frontend del chat ─▶ ChatController ─▶ ChatService ─┬─▶ MediaInspector (valida los archivos)
                                                    ├─▶ ConversationStore (historial en memoria)
                                                    ├─▶ RecipeAIClient ─▶ NemotronRecipeClient ─▶ API de NVIDIA
                                                    ├─▶ ReplyPolicy (reglas del dominio sobre la respuesta)
                                                    └─▶ BuscadorRecetas ─▶ TavilyBuscadorRecetas ─▶ API de Tavily
```

- **ChatController** (`/api/chat`): recibe los mensajes del frontend. **ChatStreamer** responde por Server-Sent Events con el progreso y un heartbeat.
- **ChatService**: valida el mensaje, arma el pedido con el historial, aplica las reglas y guarda la respuesta.
- **MediaInspector**: detecta el tipo real de cada archivo por sus primeros bytes y rechaza lo que el modelo no soporta.
- **ConversationStore**: guarda en memoria los últimos mensajes de cada Conversación. Se pierde al reiniciar.
- **NemotronRecipeClient**: le pide la respuesta a [Nemotron 3 Nano Omni](https://build.nvidia.com/nvidia/nemotron-3-nano-omni-30b-a3b-reasoning) por la API de NVIDIA, en streaming, con los archivos como data URIs en base64. Las instrucciones están en **RecipePrompt** y **ReplyParser** valida el JSON que devuelve.
- **Reply**: la respuesta de dominio. Su tipo (con Recetas, Consulta o Guía) se deduce del contenido, no de lo que diga el modelo.
- **Categoría** (`recetas/RecipeCategory`): cada Receta trae `category` (`HEALTHY`, `TASTY`, `MUNCHIES` o `QUICK`) y `categoryLabel` para mostrar. La elige el modelo con las descripciones de `RecipeCategory`; solo describe la Receta y no cambia cuáles se proponen. Si no manda una válida, se deduce del tiempo: 20 minutos o menos es `QUICK`, si no `HEALTHY`.
- **TavilyBuscadorRecetas** (`busqueda/`, con [Tavily](https://tavily.com)): cuando la respuesta trae Recetas, busca recetas reales en la web con los mismos Ingredientes y se devuelven hasta 5 en `webRecipes` (título y URL). Si Tavily falla o falta `SEARCH_API_KEY`, `webRecipes` viene vacío y el chat sigue andando. No se guardan en el historial.

### Reglas que se aplican en el código

El modelo es chico y no siempre sigue el prompt (ver [ADR 0001](docs/adr/0001-nemotron-omni-como-modelo.md)), así que estas reglas se garantizan en el backend:

- **Ingredientes nombrados** (`IngredientGrounding`): en un mensaje solo de texto, cada Ingrediente tiene que haberlo nombrado el usuario. Si no queda ninguno, la respuesta es una Guía.
- **Sin Consultas en texto** (`ReplyPolicy`): lo que el usuario escribe nunca es dudoso. Si el modelo repregunta ante un texto, se le pide una vez más que responda con Recetas.
- **Básicos de despensa** (`PantryBasics`): sal, pimienta, aceite y agua no son Faltantes, salvo que el usuario haya hablado de ellos ("no tengo aceite").
- **Alternativa saludable** (`ReplyParser`, `ExplicitRequest`): solo existe si hubo un pedido explícito, y va después de la Receta pedida. Si el modelo no la agrega, se le pide una vez más.
- **Sin Recetas mientras haya dudosos** (`Reply`, `ReplyParser`).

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
