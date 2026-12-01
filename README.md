# Rejunte_Bot

Bot de WhatsApp con IA: mandale los ingredientes que tenés y te dice qué cocinar. Hecho con Java y Spring Boot.

## Arquitectura

```
WhatsApp ─▶ Twilio Sandbox ─▶ WebhookController ─▶ ConversationService ─▶ RecipeAIClient (LLM, JSON validado)
                                                         │
                                                         └─▶ WhatsAppClient ─▶ Twilio ─▶ WhatsApp
```

- **WebhookController**: recibe el webhook de Twilio.
- **ConversationService**: maneja el estado de cada conversación.
- **RecipeAIClient**: interfaz para pedirle recetas a un LLM; devuelve JSON que validamos.
- **WhatsAppClient**: manda la respuesta al usuario.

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
| `TWILIO_ACCOUNT_SID` | Cuenta de Twilio |
| `TWILIO_AUTH_TOKEN` | Token de Twilio |
| `TWILIO_WHATSAPP_FROM` | Número del Sandbox |
| `AI_API_KEY` | API key del proveedor de IA |

## Cómo trabajamos

- `main`: lo que se presenta. Solo recibe merges desde `develop`.
- `develop`: integración. Todo PR va hacia acá.
- Ramas: `feature/<nro-issue>-descripcion-corta` (ej: `feature/3-webhook-twilio`), o `fix/...`, `docs/...`.
- Commits y títulos de PR con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): `feat:`, `fix:`, `chore:`, `docs:`, `test:`, `refactor:`.
- PRs chicos, con `Closes #N` en la descripción, al menos 1 aprobación y CI en verde.
- Se mergea con **squash merge**.

Flujo típico:

```bash
git switch develop && git pull
git switch -c feature/3-webhook-twilio
# ...cambios...
git commit -m "feat: recibir mensajes de WhatsApp en el webhook"
git push -u origin feature/3-webhook-twilio
gh pr create --base develop
```

## Etapas

1. **Eco**: el bot responde lo mismo que recibe.
2. **IA con texto**: ingredientes por texto, recetas sugeridas.
3. **Memoria**: recuerda la conversación y las preferencias.
4. **Extras**: fotos de ingredientes, favoritos.

Ver los [milestones](https://github.com/Undefined-v2/Rejunte_Bot/milestones) y los [issues](https://github.com/Undefined-v2/Rejunte_Bot/issues).
