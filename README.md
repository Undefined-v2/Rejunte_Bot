# Rejunte

Web para el celular: sacás una foto de la heladera, dictás un audio o escribís lo que tenés, y te muestra recetas reales con link, agrupadas por categoría (saludable, más rica pero menos sana, bajonera, rápida). La demo es un link que cualquiera abre sin registrarse.

## Arquitectura

```
Navegador (Next.js)                         Spring Boot (Java 21)                  Afuera
─────────────────────                       ─────────────────────                  ──────
foto ─▶ achicar con canvas ─┐
audio ─▶ Web Speech API ────┼─▶ POST /api/ingredients ─▶ ServicioIngredientes ─▶ NVIDIA (visión / texto)
texto ──────────────────────┘          │
                                       ▼
            chips editables ◀─ ListaIngredientes (JSON)
                   │
                   └──────────▶ POST /api/recipes ─▶ búsqueda (Tavily / Brave) ─▶ NVIDIA (clasifica)
                                       │
            tarjetas por categoría ◀───┘
```

- El front **solo** habla con el back. Spring es el único que conoce las claves y llama a NVIDIA y a la búsqueda.
- El audio no viaja: el navegador lo transcribe y manda texto.
- La **lista de ingredientes en JSON** es el centro del diseño: es el contrato entre "entender" (Fase 3) y "recomendar" (Fase 4).
- Las recetas salen de una API de búsqueda y el modelo solo las clasifica, así los links son reales.
- El back no guarda estado: la conversación vive en el front (y las preferencias en `localStorage`).

| Pieza | Elección | Por qué |
|---|---|---|
| Front | Next.js (App Router) + TypeScript | Deploy gratis en Vercel con HTTPS |
| Back | Java 21 + Spring Boot | Las claves nunca llegan al navegador |
| Modelos | NVIDIA build, API compatible con OpenAI | Gratis para prototipar |
| Fotos | Modelo con visión del catálogo de NVIDIA | Detecta ingredientes en la foto |
| Audio | Web Speech API del navegador (`es-AR`) | Gratis; anda en Chrome y Safari, no en Firefox |
| Recetas | Tavily o Brave + modelo que clasifica | Links reales; el modelo no inventa fuentes |
| Estado | En el front (+ `localStorage`) | Back sin estado, más simple de deployar |

## Estructura del repo

```
backend/    Spring Boot (Maven Wrapper incluido)
  src/main/java/com/undefinedv2/rejuntebot/
    controller/   endpoints REST
    service/      lógica (ej. service/ingrediente/ServicioIngredientes)
    client/       interfaces hacia APIs de afuera (NVIDIA, búsqueda)
    model/        records de dominio (ej. model/ingrediente/ListaIngredientes)
    dto/  config/  exception/
frontend/   Next.js (se crea en el issue #49, ver frontend/README.md)
```

## Contrato de la API

| Endpoint | Entrada | Salida |
|---|---|---|
| `POST /api/ingredients` | `multipart/form-data`: `text` opcional, `image` opcional | `ListaIngredientes` |
| `POST /api/recipes` | JSON con los ingredientes confirmados (y filtros) | recetas agrupadas por categoría |

Los errores siempre vuelven como `{ "code": "...", "message": "..." }`.

## Cómo correrlo

Requisitos: JDK 21+ y Node.js LTS. No hace falta instalar Maven.

```bash
cd backend
./mvnw spring-boot:run        # Linux / macOS / Git Bash
.\mvnw.cmd spring-boot:run    # Windows PowerShell
./mvnw test                   # tests
```

Chequeo de salud: <http://localhost:8080/actuator/health>

El front se va a correr con `cd frontend && npm run dev` (puerto 3000) una vez creado.

## Variables de entorno

Solo el backend tiene claves. Copiá `backend/.env.example` a `backend/.env` y completalo (`.env` está en el `.gitignore`).

| Variable | Para qué |
|---|---|
| `NVIDIA_API_KEY` | Key `nvapi-...` de build.nvidia.com |
| `NVIDIA_BASE_URL` | `https://integrate.api.nvidia.com/v1` |
| `NVIDIA_VISION_MODEL` | Modelo con visión para las fotos |
| `NVIDIA_TEXT_MODEL` | Modelo de texto para ingredientes y clasificar recetas |
| `SEARCH_PROVIDER` | `tavily` o `brave` |
| `SEARCH_API_KEY` | Key de la API de búsqueda |

## Fases

Regla: no se da por terminada una fase sin cumplir su criterio de "terminado" (está en cada [milestone](https://github.com/Undefined-v2/Rejunte_Bot/milestones)). Tablero: [Rejunte - Tablero](https://github.com/orgs/Undefined-v2/projects/1).

| Fase | Qué |
|---|---|
| 0 | Cuentas, claves y modelos |
| 1 | Esqueleto Next.js + Spring Boot con mocks |
| 2 | Entradas en el navegador (foto, audio, texto) |
| 3 | Ingredientes con IA |
| 4 | Buscar recetas y clasificarlas |
| 5 | Interfaz de resultados y conversación |
| 6 | Robustez, límites y créditos |
| 7 | Deploy y demo |

**Trabajo en paralelo (somos 3):** una vez fijado el contrato de la API (Fase 1), el front avanza con mocks, uno hace ingredientes con IA (Fase 3) y otro recetas (Fase 4) con una lista de ingredientes escrita a mano.

### Riesgos conocidos

| Riesgo | Síntoma | Qué hacer |
|---|---|---|
| Se agotan los créditos de NVIDIA | Errores en todas las consultas | Límite por IP, límite diario y cache (Fase 6) |
| Rate limit de NVIDIA | Error 429 en picos | Reintento con espera; mensaje claro |
| El modelo devuelve JSON roto | Error al parsear | Validar, reintentar una vez, error amable |
| Links inventados | "Ver receta" no abre | Aceptar solo URLs que vinieron de la búsqueda |
| Micrófono o cámara no andan | El botón no hace nada | Servir siempre por HTTPS; ocultar el micrófono en Firefox |
| Back dormido en hosting gratis | La primera consulta tarda | Mensaje de "despertando" o ping programado |
| Secretos en git | Keys filtradas | `.env` en `.gitignore`; claves solo en el back |

## Cómo trabajamos

- `main` protegida: todo entra por PR desde una rama `feature/<nro-issue>-descripcion`, con 1 aprobación y CI en verde.
- Commits y títulos de PR con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): `feat:`, `fix:`, `chore:`, `docs:`, `test:`, `refactor:`.
- PRs chicos, con `Closes #N` en la descripción. Se mergea con **squash merge**.

```bash
git switch main && git pull
git switch -c feature/50-endpoints-mock
# ...cambios...
git commit -m "feat: endpoints mock de ingredientes y recetas"
git push -u origin feature/50-endpoints-mock
gh pr create --base main
```

> El código de WhatsApp (`WhatsAppWebhookController` y compañía) queda en `backend/` como referencia del roadmap anterior; se puede borrar si no volvemos a ese canal.
