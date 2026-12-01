# Rejunte_Bot

Bot de WhatsApp con IA: mandale los ingredientes que tenés y te dice qué cocinar. Hecho con Java y Spring Boot.

## Arquitectura

```
WhatsApp ─▶ Meta (WhatsApp Cloud API) ─▶ WebhookController ─▶ ConversationService ─▶ RecipeAIClient (LLM, JSON validado)
                                                                  │
                                                                  └─▶ WhatsAppClient ─▶ Graph API de Meta ─▶ WhatsApp
```

- **WebhookController**: recibe el webhook de la WhatsApp Cloud API.
  - `GET /webhook/whatsapp`: verificación. Meta manda `hub.mode=subscribe`, `hub.verify_token` y `hub.challenge`; si el token coincide con `WHATSAPP_VERIFY_TOKEN`, respondemos el `hub.challenge` tal cual con 200, si no 403.
  - `POST /webhook/whatsapp`: llegan los mensajes en JSON (`entry[].changes[].value.messages[]`, con `from`, `type` y `text.body` o `image.id`). Hay que responder 200 rápido y validar el header `X-Hub-Signature-256` con el app secret.
- **ConversationService**: maneja el estado de cada conversación.
- **RecipeAIClient**: interfaz para pedirle recetas a un LLM; devuelve JSON que validamos.
- **WhatsAppClient**: manda la respuesta con `POST https://graph.facebook.com/<versión>/<WHATSAPP_PHONE_NUMBER_ID>/messages`, header `Authorization: Bearer <WHATSAPP_ACCESS_TOKEN>` y body `{"messaging_product":"whatsapp","to":"<número>","type":"text","text":{"body":"..."}}`.

### Cosas a tener en cuenta de la API de Meta

- Con el número de prueba de Meta solo se puede escribir a números que agreguemos como destinatarios en el panel (hasta 5).
- El access token temporal del panel dura 24 hs. Para la demo conviene generar uno de un usuario del sistema (Business Manager).
- Solo podemos responder texto libre dentro de las 24 hs desde el último mensaje del usuario. Para el bot alcanza, porque siempre responde a algo que mandó el usuario.
- Para que Meta llegue a la app local hay que exponerla con HTTPS (ngrok o similar) y cargar esa URL en el panel de Webhooks, suscribiendo el campo `messages`.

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
| `AI_API_KEY` | API key del proveedor de IA |

## Cómo trabajamos

- `main`: lo que se presenta. Solo recibe merges desde `develop`.
- `develop`: integración. Todo PR va hacia acá.
- Ramas: `feature/<nro-issue>-descripcion-corta` (ej: `feature/3-webhook-whatsapp`), o `fix/...`, `docs/...`.
- Commits y títulos de PR con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): `feat:`, `fix:`, `chore:`, `docs:`, `test:`, `refactor:`.
- PRs chicos, con `Closes #N` en la descripción, al menos 1 aprobación y CI en verde.
- Se mergea con **squash merge**.

Flujo típico:

```bash
git switch develop && git pull
git switch -c feature/3-webhook-whatsapp
# ...cambios...
git commit -m "feat: recibir mensajes de WhatsApp en el webhook"
git push -u origin feature/3-webhook-whatsapp
gh pr create --base develop
```

## Etapas

1. **Eco**: el bot responde lo mismo que recibe.
2. **IA con texto**: ingredientes por texto, recetas sugeridas.
3. **Memoria**: recuerda la conversación y las preferencias.
4. **Extras**: fotos de ingredientes, favoritos.

Ver los [milestones](https://github.com/Undefined-v2/Rejunte_Bot/milestones) y los [issues](https://github.com/Undefined-v2/Rejunte_Bot/issues).
