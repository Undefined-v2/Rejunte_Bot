# Rejunte_Bot

Asistente de WhatsApp: le mandás una foto, un audio o un texto con lo que tenés en la heladera y te devuelve recetas reales buscadas en la web, agrupadas por categoría (saludable, más rica pero menos sana, bajonera, rápida). Hecho con Java 21 y Spring Boot.

## Arquitectura

Todo pasa por un solo backend en Spring Boot: Meta le avisa cada mensaje, él habla con OpenAI y contesta.

```
WhatsApp ─▶ Meta ─▶ Webhook
                      │
                      ├─ texto ─────────────────────────────────▶ ┐
                      ├─ foto  ─▶ descarga ─▶ OpenAI (visión) ──▶ ├─▶ lista de ingredientes (JSON)
                      └─ audio ─▶ descarga ─▶ gpt-transcribe ───▶ ┘              │
                                                                                 ▼
WhatsApp ◀─ Meta ◀─ WhatsAppClient ◀─ recetas por categoría ◀─ OpenAI + web_search
```

La clave del diseño es la **lista de ingredientes en JSON**: las tres entradas convergen ahí, y la búsqueda de recetas solo depende de esa lista. Por eso "entender" (Fase 3) y "recomendar" (Fase 4) se pueden desarrollar y probar por separado.

| Pieza | Elección | Por qué |
|---|---|---|
| Canal | WhatsApp Cloud API (Meta), número de prueba | Oficial, sin riesgo de baneo, gratis para desarrollar |
| Backend | Java 21 + Spring Boot | `RestClient`, `@Async` y JPA cubren todo |
| Audio a texto | OpenAI `gpt-transcribe` | Acepta ogg, el formato de las notas de voz |
| Fotos e ingredientes | OpenAI Responses API con imagen + Structured Outputs | Salida en JSON validado |
| Búsqueda de recetas | Herramienta `web_search` de la Responses API | Recetas reales con URL, sin scraping propio |
| Datos | H2 en desarrollo, PostgreSQL en producción | Sesión y preferencias (Fase 5) |
| Túnel en desarrollo | ngrok o cloudflared | Meta exige HTTPS público |

### Webhook de Meta

- `GET /webhook/whatsapp`: verificación. Meta manda `hub.mode=subscribe`, `hub.verify_token` y `hub.challenge`; si el token coincide con `WHATSAPP_VERIFY_TOKEN`, respondemos el `hub.challenge` tal cual con 200, si no 403.
- `POST /webhook/whatsapp`: llegan los mensajes en JSON (`entry → changes → value → messages`, con `from`, `id`, `type` y `text.body`, `image.id` o `audio.id`). Respondemos 200 enseguida, validamos `X-Hub-Signature-256` con el app secret y procesamos en segundo plano.
- Para responder: `POST https://graph.facebook.com/v25.0/<WHATSAPP_PHONE_NUMBER_ID>/messages` con `Authorization: Bearer <WHATSAPP_ACCESS_TOKEN>`.

### Trampas conocidas

| Trampa | Síntoma | Qué hacer |
|---|---|---|
| Número argentino con 9 | Llega el mensaje pero falla la respuesta con error 131030 | Enviar a `54…` sin el 9 que viene en el `from` |
| Token temporal vencido | Error 190 / 401 al responder | Generar otro; en la Fase 7, token permanente |
| Respuesta lenta al webhook | Mensajes duplicados | Responder 200, procesar en segundo plano y deduplicar por `id` |
| URL de ngrok cambió | Meta deja de entregar mensajes | Actualizar la URL en Meta o usar el dominio fijo gratis de ngrok |
| Ventana de 24 h | No podés escribir primero ni responder después de un día | Para la demo, siempre escribís vos primero |
| Recetas inventadas | Links que no abren | Exigir URL en la salida y descartar las que no tengan |
| Gasto descontrolado | Factura de OpenAI alta | Límite mensual en el panel + límite por usuario |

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
| `WHATSAPP_ACCESS_TOKEN` | Token para llamar a la Graph API de Meta |
| `WHATSAPP_PHONE_NUMBER_ID` | ID del número que envía (no es el número de teléfono) |
| `WHATSAPP_VERIFY_TOKEN` | Texto que elegimos nosotros para verificar el webhook |
| `WHATSAPP_APP_SECRET` | Para validar la firma `X-Hub-Signature-256` |
| `OPENAI_API_KEY` | API key de OpenAI (con límite de gasto mensual bajo) |

## Fases

Regla: no se da por terminada una fase sin cumplir su criterio de "terminado" (está en la descripción de cada [milestone](https://github.com/Undefined-v2/Rejunte_Bot/milestones)).

| Fase | Qué | MVP |
|---|---|---|
| 0 | Cuenta y app de Meta | ✓ |
| 1 | Webhook y eco | ✓ |
| 2 | Recibir fotos y audios | ✓ |
| 3 | Entender la entrada con IA (lista de ingredientes) | ✓ |
| 4 | Buscar recetas y clasificarlas | ✓ |
| 5 | Conversación, memoria y preferencias | |
| 6 | Robustez, errores y costos | |
| 7 | Deploy y demo | deploy mínimo |

**Trabajo en paralelo (somos 3):** hay tres líneas que se pueden hacer a la vez con datos falsos. Los issues con la label `paralelo` son los puntos de arranque.

1. **WhatsApp (Fases 1 y 2)**: webhook, eco, descarga de media. Se prueba con payloads de ejemplo.
2. **Entender (Fase 3)**: texto, foto y audio a lista de ingredientes. Se prueba con fotos y audios guardados en disco.
3. **Recomendar (Fase 4)**: lista de ingredientes a recetas por categoría. Se prueba con una lista escrita a mano.

Lo primero es acordar el contrato de la lista de ingredientes (#22), porque es lo que conecta la línea 2 con la 3.

## Cómo trabajamos

- `main`: la rama principal. Todo cambio entra por PR desde una rama `feature/...`, con 1 aprobación.
- Ramas: `feature/<nro-issue>-descripcion-corta` (ej: `feature/3-webhook-whatsapp`), o `fix/...`, `docs/...`.
- Commits y títulos de PR con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): `feat:`, `fix:`, `chore:`, `docs:`, `test:`, `refactor:`.
- PRs chicos, con `Closes #N` en la descripción, al menos 1 aprobación y CI en verde.
- Se mergea con **squash merge**.

Flujo típico:

```bash
git switch main && git pull
git switch -c feature/3-webhook-whatsapp
# ...cambios...
git commit -m "feat: recibir mensajes de WhatsApp en el webhook"
git push -u origin feature/3-webhook-whatsapp
gh pr create --base main
```
