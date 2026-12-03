# API de Rejunte

El contrato entre el backend y el frontend del chat. Los términos (Ingrediente, Ingrediente dudoso, Faltante, Receta, Alternativa saludable, Consulta, Guía, Transcripción, Conversación) están definidos en el [glosario](../GLOSSARY.md).

Base: `http://localhost:8080` en desarrollo. Todo el texto que se muestra al usuario viene en español rioplatense.

## Enviar un mensaje

Hay dos endpoints que reciben lo mismo y devuelven la misma respuesta:

- `POST /api/chat/messages/stream`: responde con Server-Sent Events y avisa el progreso. **Es el que usa el chat.**
- `POST /api/chat/messages`: devuelve la respuesta entera de una vez. Sirve para pruebas o clientes sin streaming.

### Cuerpo

**Con archivos** (`multipart/form-data`):

| Campo | Tipo | Notas |
|---|---|---|
| `text` | texto, opcional | Hasta 2000 caracteres |
| `files` | archivo, se repite | Hasta 5. Imágenes JPG, PNG o GIF; video MP4 (hasta 2 minutos); audio WAV, MP3 o FLAC. Hasta 20 MB cada uno y 50 MB en total. El tipo se detecta por el contenido del archivo, no por su nombre ni por el Content-Type |
| `conversationId` | UUID, opcional | El de la respuesta anterior. Sin él, empieza una Conversación nueva |
| `confirmTranscript` | `true`, opcional | Confirma la Transcripción pendiente (ver [Transcripción](#transcripción-audios)). Va sin archivos |

Tiene que haber texto o al menos un archivo, salvo que venga `confirmTranscript: true`. No hay que setear el header `Content-Type` a mano: el navegador lo pone con el boundary.

**Solo texto** (`application/json`):

```json
{ "conversationId": "5b0f6b0e-3c1a-4a8e-9a57-2f0d4c1e9b11", "text": "tengo arroz, huevos y atún" }
```

También acepta `confirmTranscript` (`boolean`, opcional), igual que con archivos.

```bash
curl -F "text=esto tengo en la heladera" -F "files=@heladera.jpg" http://localhost:8080/api/chat/messages
```

## Respuesta

```ts
interface ChatResponse {
  conversationId: string;          // guardarlo y mandarlo en el próximo mensaje
  kind: "recipes" | "question" | "guide" | "transcript";
  message: string;                 // texto para mostrar arriba de todo
  ingredients: string[];           // Ingredientes que el usuario tiene según la Conversación
  uncertainIngredients: string[];  // Ingredientes dudosos a confirmar (solo en "question")
  recipes: Recipe[];               // solo en "recipes"
  webRecipes: WebRecipe[];         // recetas reales de la web (hasta 5); solo en "recipes", puede venir vacío
  transcript: string | null;       // lo que Rejunte entendió del audio; solo en "transcript", si no null
}

interface WebRecipe {
  title: string;                   // título de la página
  url: string;                     // link a la receta; abrirlo en otra pestaña
}

interface Recipe {
  name: string;
  description: string | null;
  timeMinutes: number | null;
  difficulty: string | null;       // texto libre, normalmente "fácil" | "media" | "difícil"
  servings: number | null;
  usedIngredients: string[];       // Ingredientes y Básicos de despensa que usa, con cantidades (si pidió un plato sin nombrar ingredientes, trae todos los ingredientes que va a necesitar)
  missingIngredients: string[];    // Faltantes (puede venir vacío; siempre viene vacío si el usuario no mencionó ingredientes)
  steps: string[];                 // nunca vacío
  healthyAlternative: boolean;     // true si es la Alternativa saludable de un pedido explícito
  category: "HEALTHY" | "TASTY" | "MUNCHIES" | "QUICK"; // Categoría (ver abajo); siempre viene
  categoryLabel: string;           // texto de la Categoría para mostrar, en español
  nutrition: NutritionInfo | null; // información nutricional aproximada por porción y detalle sobre TACC
  plateBalance: PlateBalance | null; // pilares nutricionales que cubre el plato y sugerencia breve de acompañamiento
}

interface NutritionInfo {
  calories: number | null;         // calorías aproximadas por porción (kcal)
  carbsGrams: number | null;       // gramos aproximados de carbohidratos por porción
  proteinGrams: number | null;     // gramos aproximados de proteína por porción
  glutenFree: boolean | null;      // true si es sin TACC, false si contiene TACC
  taccNote: string | null;         // comentario corto en español sobre si es con o sin TACC
}

interface PlateBalance {
  veggiesAndFiber: boolean | null; // true si aporta verduras, frutas o fibra relevante
  protein: boolean | null;         // true si aporta una fuente de proteína
  carbs: boolean | null;           // true si aporta carbohidratos de energía
  healthyFats: boolean | null;     // true si incluye grasas saludables
  pairingTip: string | null;       // sugerencia breve para completar el plato si falta algún pilar; null si cubre los cuatro o no aplica
}
```

### Los cuatro tipos (`kind`)

| `kind` | Qué es | `ingredients` | `uncertainIngredients` | `recipes` | `webRecipes` |
|---|---|---|---|---|---|
| `recipes` | Respuesta con Recetas | Los que tiene (o vacío si pidió un plato sin nombrar ingredientes) | vacío | 1 o más | 0 a 5 |
| `question` | **Consulta**: hay Ingredientes dudosos (en una foto, video o audio) y antes de armar Recetas se le pregunta al usuario si son eso. `message` trae la pregunta | Los seguros (puede venir vacío) | 1 o más | vacío | vacío |
| `guide` | **Guía**: no hay ningún Ingrediente (por ejemplo "hola" o "algo rápido con lo que hay en la heladera") o el mensaje no tiene que ver con cocinar. `message` explica cómo seguir | vacío | vacío | vacío | vacío |
| `transcript` | **Transcripción**: el usuario mandó un audio y, antes de armar Recetas, se le muestra lo que se entendió para que lo confirme o lo corrija. `transcript` trae ese texto y `message` la pregunta | vacío | vacío | vacío | vacío |

`transcript` viene `null` en los otros tres tipos.

### Transcripción (audios)

Cuando el mensaje trae **solo audios** (con o sin texto escrito, pero sin fotos ni videos), el backend no arma Recetas de una. Primero responde `kind: "transcript"` con lo que entendió:

```json
{
  "conversationId": "5b0f6b0e-3c1a-4a8e-9a57-2f0d4c1e9b11",
  "kind": "transcript",
  "message": "Entendí esto: «Tengo arroz, huevos y atún, y quiero algo rápido para la cena.» ¿Es así? Si algo no está bien, corregime.",
  "transcript": "Tengo arroz, huevos y atún, y quiero algo rápido para la cena.",
  "ingredients": [],
  "uncertainIngredients": [],
  "recipes": [],
  "webRecipes": []
}
```

El usuario puede seguir de cualquiera de estas formas. Todas van al mismo endpoint con el mismo `conversationId`:

| El usuario… | Qué manda el frontend | Qué pasa |
|---|---|---|
| Toca **"Sí, es eso"** | `{ "conversationId": "…", "confirmTranscript": true }` | Se arman las Recetas con `transcript` como si lo hubiera escrito |
| **Corrige** el texto (por ejemplo, en un input precargado con `transcript`) | `{ "conversationId": "…", "confirmTranscript": true, "text": "<texto corregido>" }` | Se arman las Recetas con el texto corregido |
| Escribe a mano "sí", "dale", "exacto"… | `{ "conversationId": "…", "text": "sí" }` | Igual que "Sí, es eso" |
| Escribe "no" (sin decir qué era) | `{ "conversationId": "…", "text": "no" }` | Responde una Guía pidiéndole que repita el audio o lo escriba |
| Escribe otra cosa ("no, dije arroz y fideos") | `{ "conversationId": "…", "text": "…" }` | Se toma como el pedido corregido y se arman las Recetas con eso |
| Manda **otro audio** | multipart con el audio nuevo | Responde otra Transcripción y la anterior se descarta |

Detalles:

- La respuesta a la confirmación es una respuesta normal: `recipes`, `question` o `guide`, con `webRecipes`. Nunca es una Consulta por algo del audio, porque lo confirmado cuenta como escrito.
- Si el backend no entendió el audio (sin voz, puro ruido), responde directamente una **Guía** (`kind: "guide"`) pidiendo que lo repita o lo escriba, y no hay nada para confirmar.
- `confirmTranscript: true` sin una Transcripción pendiente (por ejemplo, si la última respuesta no fue una Transcripción o el backend se reinició) da **400**. Conviene mostrar `detail` y ofrecer grabar de nuevo.
- `confirmTranscript: true` con archivos da **400**.
- Para el límite de mensajes por IP cuenta solo el audio: la respuesta a la Transcripción (confirmarla, corregirla o decir que no) no suma. Después de esa respuesta ya no hay nada pendiente, así que el mensaje siguiente cuenta normalmente.
- En el stream, la Transcripción llega igual que cualquier respuesta: `progress` con `stage: "analyzing"` ("Escuchando tu audio…") y después `result` con `kind: "transcript"`.

**UI sugerida:** una burbuja con `transcript` destacado (por ejemplo, entre comillas o en un recuadro), un botón primario **"Sí, es eso"**, un botón **"Corregir"** que abra un input editable precargado con `transcript` (al enviar: `confirmTranscript: true` + `text`) y la opción de **grabar de nuevo**. El input común del chat sigue habilitado para responder a mano. Para la burbuja, alcanza con mostrar `message`; `transcript` está aparte para precargar el input.

### Recetas de la web (`webRecipes`)

En una respuesta con Recetas, el backend busca en la web (con Tavily) recetas reales de lo que pidió el usuario (la consulta la arma la IA con lo que entendió del mensaje, como el plato pedido; si no armó ninguna, se busca con los Ingredientes) y devuelve hasta 5, las más relevantes primero. Son links para mostrar aparte de las Recetas de Rejunte (por ejemplo, "Más recetas en la web"). Si la búsqueda falla o no está configurada, viene vacío y el resto de la respuesta es igual: el frontend no tiene que mostrar ningún error.

Cómo sigue una Consulta: el usuario contesta con un mensaje común (por ejemplo "sí", "no, es ricota" o "dale, armame algo"). Lo que confirma pasa a ser Ingrediente, lo que corrige queda como lo dijo, y lo que niega o deja sin responder se descarta. La respuesta a ese mensaje nunca es otra Consulta.

### Alternativa saludable

Por defecto, todas las Recetas son las opciones de mejor valor nutricional y llevan `healthyAlternative: false`. Si el usuario pide explícitamente algo menos saludable ("quiero milanesas fritas"), vienen dos Recetas, en este orden:

1. Lo que pidió, con `healthyAlternative: false`.
2. Una Alternativa saludable con los mismos Ingredientes, con `healthyAlternative: true`.

Una receta con `healthyAlternative: true` siempre viene después de una con `false`.

### Categoría (`category`)

Cada Receta trae una Categoría que la describe, para mostrarla como etiqueta. No cambia qué Recetas vienen: siguen las reglas de arriba. Por ejemplo, unas milanesas fritas pedidas pueden venir como `TASTY` y su Alternativa saludable como `HEALTHY`.

| `category` | `categoryLabel` | Qué es |
|---|---|---|
| `HEALTHY` | Saludable | Verduras, legumbres, proteínas magras o integrales; al horno, vapor, plancha o salteado |
| `TASTY` | Más rica pero menos sana | Prioriza el sabor: admite fritura, queso, crema y manteca |
| `MUNCHIES` | Bajonera | Antojo contundente y simple: sándwiches, pizzas, empanadas, algo dulce |
| `QUICK` | Rápida | 20 minutos o menos en total |

Siempre viene. Si el modelo no elige una válida, el backend pone `QUICK` si `timeMinutes` es 20 o menos, y si no `HEALTHY`. Conviene mostrar `categoryLabel` en vez de traducir `category`.

### Información nutricional y TACC (`nutrition`)

Cada Receta trae valores aproximados **por porción** (`calories`, `carbsGrams`, `proteinGrams`) y si es con o sin TACC (`glutenFree` y `taccNote`). Si el modelo no mandó ningún dato nutricional, `nutrition` viene `null`. Si mandó `glutenFree` pero omitió `taccNote`, el backend completa `"Sin TACC"` o `"Con TACC"`.

### Balance del plato (`plateBalance`)

Resumen informativo y sin juicios sobre los cuatro pilares que cubre cada Receta: `veggiesAndFiber` (verduras, frutas o fibra), `protein` (proteína), `carbs` (carbohidratos de energía) y `healthyFats` (grasas saludables). Si falta al menos un pilar, `pairingTip` trae una sugerencia breve de acompañamiento simple en español rioplatense; si el plato cubre los cuatro pilares, viene `null`. Si el modelo no informó ningún dato de balance, `plateBalance` viene `null`.

### Ejemplo

```json
{
  "conversationId": "5b0f6b0e-3c1a-4a8e-9a57-2f0d4c1e9b11",
  "kind": "recipes",
  "message": "¡Listo! Te armé las milanesas fritas como pediste y una versión al horno.",
  "ingredients": ["carne", "pan rallado", "huevos", "papas"],
  "uncertainIngredients": [],
  "recipes": [
    {
      "name": "Milanesas fritas con papas fritas",
      "description": "Las clásicas.",
      "timeMinutes": 40,
      "difficulty": "media",
      "servings": 2,
      "usedIngredients": ["2 bifes de carne", "1 taza de pan rallado", "2 huevos", "3 papas"],
      "missingIngredients": [],
      "steps": ["Batí los huevos", "..."],
      "healthyAlternative": false,
      "category": "TASTY",
      "categoryLabel": "Más rica pero menos sana",
      "nutrition": {
        "calories": 680,
        "carbsGrams": 58,
        "proteinGrams": 36,
        "glutenFree": false,
        "taccNote": "Con TACC (lleva pan rallado)"
      },
      "plateBalance": {
        "veggiesAndFiber": false,
        "protein": true,
        "carbs": true,
        "healthyFats": false,
        "pairingTip": "Sumale una ensalada rápida de tomate y lechuga con un chorrito de aceite de oliva."
      }
    },
    {
      "name": "Milanesas al horno con papas al horno",
      "description": "Mismo sabor, menos aceite.",
      "timeMinutes": 45,
      "difficulty": "fácil",
      "servings": 2,
      "usedIngredients": ["2 bifes de carne", "1 taza de pan rallado", "2 huevos", "3 papas"],
      "missingIngredients": [],
      "steps": ["Precalentá el horno a 200 °C", "..."],
      "healthyAlternative": true,
      "category": "HEALTHY",
      "categoryLabel": "Saludable",
      "nutrition": {
        "calories": 490,
        "carbsGrams": 52,
        "proteinGrams": 36,
        "glutenFree": false,
        "taccNote": "Con TACC (lleva pan rallado)"
      },
      "plateBalance": {
        "veggiesAndFiber": false,
        "protein": true,
        "carbs": true,
        "healthyFats": true,
        "pairingTip": "Acompañalo con zanahoria rallada o una ensalada fresca para sumar fibra."
      }
    }
  ],
  "webRecipes": [
    { "title": "Milanesas de carne al horno", "url": "https://www.ejemplo.com/milanesas-al-horno" }
  ]
}
```

## Streaming (`/api/chat/messages/stream`)

Hay que mandar el header `Accept: text/event-stream, application/problem+json`. La respuesta es `text/event-stream` en UTF-8, con estos eventos:

| Evento | `data` (JSON) | Cuántos |
|---|---|---|
| `progress` | `{ "stage": string, "message": string }` | Cero o más |
| `result` | `ChatResponse` | Uno, y termina el stream |
| `error` | Problem Details (ver abajo) | Uno, en vez de `result`, y termina el stream |

```
event:progress
data:{"stage":"analyzing","message":"Mirando tu foto…"}

: ping

event:progress
data:{"stage":"recipe","message":"Escribiendo la receta 1…"}

event:result
data:{"conversationId":"…","kind":"recipes",…}
```

Etapas (`stage`). El texto para mostrar siempre viene en `message`; conviene tolerar etapas nuevas:

| `stage` | Cuándo |
|---|---|
| `analyzing` | Al arrancar. Con video puede durar bastante |
| `thinking` | Solo si el backend tiene prendido el razonamiento del modelo |
| `ingredients` | El modelo terminó de reconocer los Ingredientes y va a armar Recetas (no aparece en una Consulta ni en una Guía) |
| `recipe` | Empieza cada Receta |
| `searching` | Las Recetas están listas y el backend busca recetas en la web (solo en una respuesta con Recetas) |
| `waiting` | La IA está saturada (429): el backend espera unos segundos y reintenta |

A veces el backend le pide la respuesta al modelo una segunda vez (por ejemplo, si faltó la Alternativa saludable). Por eso las etapas pueden repetirse: hay que mostrar siempre la última.

**Heartbeat:** mientras la IA trabaja, cada 15 s llega una línea de comentario `: ping` para que los proxies no corten la conexión. El parser tiene que ignorar las líneas que empiezan con `:`. No es un evento y no reinicia ningún timeout.

**Cómo leerlo:** `EventSource` no sirve porque solo hace GET. Se usa `fetch` y se lee `response.body` con un parser SSE: decodificar en UTF-8 en modo stream, separar los eventos por línea vacía (tolerando `\r\n`) y acumular en un buffer, porque un pedazo de la red puede traer medio evento.

**Cancelar:** cerrar la conexión (por ejemplo, con `AbortController`) corta también el pedido a la IA.

**Timeout:** con video, la respuesta puede tardar hasta 2 minutos. Conviene un timeout total de 180 s.

## Errores

Vienen en formato [Problem Details](https://www.rfc-editor.org/rfc/rfc9457) (`application/problem+json`). El campo `detail` se puede mostrar al usuario tal cual:

```json
{ "title": "Bad Request", "status": 400, "detail": "Mandá un texto o al menos un archivo con tus ingredientes." }
```

| Código | Cuándo | En el stream |
|---|---|---|
| 400 | Mensaje vacío, texto muy largo, más de 5 archivos, `conversationId` que no es UUID, o `confirmTranscript` sin Transcripción pendiente o con archivos | Respuesta HTTP, antes de abrir el stream |
| 413 | Archivos más grandes que el máximo | Respuesta HTTP, antes de abrir el stream |
| 415 | Formato de archivo no soportado (`detail` nombra el archivo) | Respuesta HTTP, antes de abrir el stream |
| 429 | Muchos mensajes desde la misma IP, o la demo llegó al límite del día (`detail` dice cuál). `Retry-After` trae los segundos a esperar | Respuesta HTTP, antes de abrir el stream |
| 500 | Error inesperado | Evento `error` |
| 502 | La IA falló o respondió algo inválido | Evento `error` |
| 503 | Falta configurar `NVIDIA_API_KEY`, o la IA está saturada y no alcanzó con reintentar (`detail` dice cuál) | Evento `error` |

En el stream, hay que mirar `response.ok` y el `Content-Type` antes de leer eventos. Si el stream se corta sin `result` ni `error`, es un error de red.

## Nueva Conversación

`DELETE /api/chat/conversations/{conversationId}` borra el contexto que el backend guarda de esa Conversación. Responde 204 si existía y 404 si no; las dos sirven.

El backend guarda en memoria solo los últimos mensajes de cada Conversación (ver [ADR 0002](adr/0002-sin-cuentas-ni-base-de-datos.md)). Si se reinicia, un `conversationId` viejo sigue siendo válido, pero arranca sin contexto.
