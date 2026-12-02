# Balance del plato — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Agregar a cada `Recipe` el campo `plateBalance` (los 4 pilares nutricionales del plato —verduras/fibra, proteína, carbohidratos y grasas saludables— más una sugerencia breve de acompañamiento si falta alguno), instruir al modelo para generarlo sin cultura de dieta y documentar el contrato para el frontend.

**Architecture:** Se introduce un record inmutable `PlateBalance` en `model.recetas` con la misma filosofía defensiva que `NutritionInfo` (`@JsonIgnoreProperties(ignoreUnknown = true)`, normalización en constructor compacto y colapso de objetos vacíos a `null` desde `Recipe`). El modelo Nemotron devuelve `plateBalance` dentro de cada receta según el esquema de `RecipePrompt`, Jackson lo deserializa/serializa automáticamente a través de `ReplyParser` y `ChatResponse`, y `ReplyPolicy` lo preserva intacto en todas las transformaciones de `Recipe`.

**Tech Stack:** Java 21, Spring Boot 4.2.0, Jackson 3 (`tools.jackson.databind.json.JsonMapper` + `com.fasterxml.jackson.annotation.*`), JUnit 5, AssertJ, Maven Wrapper (`./mvnw` / `.\mvnw.cmd`).

**Spec:** Definida en la conversación de diseño de la feature "Balance del plato" (sin documento de spec previo).

## Global Constraints

- Todo texto visible al usuario y comentarios de negocio deben estar en **español rioplatense con voseo** (`sumale`, `agregá`, `acompañalo`), sin cultura de dieta ni juicios morales sobre alimentos.
- El vocabulario del dominio sigue `GLOSSARY.md` (`Ingrediente`, `Faltante`, `Receta`, `Alternativa saludable`, `Categoría`, `Balance del plato`).
- Sin cuentas ni base de datos (`docs/adr/0002-sin-cuentas-ni-base-de-datos.md`): `PlateBalance` viaja en la respuesta JSON de la API y en el historial en memoria dentro de `Reply`.
- Degradación elegante: si el modelo omite `plateBalance` o devuelve un objeto vacío (`{}`), la receta sigue siendo válida con `plateBalance == null` y nunca falla el parseo.
- Sin dependencias nuevas en `pom.xml`.

## Review Focus

1. **`plateBalance` omitido o vacío (`{}`) en la respuesta del modelo:** `recipe.plateBalance()` debe quedar en `null` sin lanzar `AiProviderException` (cubierto en Task 1 y Task 2).
2. **`pairingTip` con solo espacios en blanco (`"   "`):** debe normalizarse a `null` para evitar recuadros vacíos en el frontend (cubierto en Task 1 y Task 2).
3. **Campos desconocidos dentro de `plateBalance` (ej. `"score": 9`):** Jackson debe ignorarlos gracias a `@JsonIgnoreProperties(ignoreUnknown = true)` (cubierto en Task 2).
4. **Transformaciones de `ReplyPolicy` (`withIngredients`, `withMissingIngredients`, `withHealthyAlternative`):** deben conservar `plateBalance` sin perderlo al ajustar ingredientes o alternativas (cubierto en Task 1).
5. **Serialización JSON de `PlateBalance`:** `@JsonIgnore` en `isEmpty()` debe evitar que se filtre `"empty": false` en la respuesta de la API (cubierto en Task 2).

---

## Mapa de archivos

| Archivo | Acción | Responsabilidad |
|---|---|---|
| `src/main/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalance.java` | Crear | Record de dominio con los 4 pilares (`Boolean`), `pairingTip` (`String`), normalización y `isEmpty()`. |
| `src/main/java/com/undefinedv2/rejuntebot/model/recetas/Recipe.java` | Modificar | Agregar `PlateBalance plateBalance`, colapsar vacío a `null` y propagarlo en los métodos `with*`. |
| `src/test/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalanceTests.java` | Crear | Pruebas unitarias de normalización, `isEmpty()` y propagación en `Recipe.with*`. |
| `src/test/java/com/undefinedv2/rejuntebot/controller/chat/ChatControllerTests.java` | Modificar | Actualizar la llamada a `new Recipe(...)` con el nuevo parámetro `plateBalance`. |
| `src/test/java/com/undefinedv2/rejuntebot/service/recetas/IngredientGroundingTests.java` | Modificar | Actualizar la llamada a `new Recipe(...)` con el nuevo parámetro `plateBalance`. |
| `src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyPolicyTests.java` | Modificar | Actualizar las llamadas a `new Recipe(...)` y verificar que `ReplyPolicy` preserva `plateBalance`. |
| `src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyParserTests.java` | Modificar | Actualizar `withIngredients(...)` y sumar tests de parseo, normalización, campos extra y roundtrip JSON de `plateBalance`. |
| `src/main/java/com/undefinedv2/rejuntebot/service/ai/RecipePrompt.java` | Modificar | Agregar sección `# Balance del plato` y el campo `"plateBalance"` en `# Formato`. |
| `src/test/java/com/undefinedv2/rejuntebot/service/ai/RecipePromptTests.java` | Modificar | Verificar que `RecipePrompt.SYSTEM` incluye las reglas y campos de `plateBalance`. |
| `GLOSSARY.md` | Modificar | Documentar el término **Balance del plato** bajo `### Recetas`. |
| `docs/api.md` | Modificar | Documentar `PlateBalance` en los tipos TypeScript, sección explicativa y ejemplo JSON. |

---

### Task 1: Modelo `PlateBalance` e integración en `Recipe`

**Files:**
- Create: `src/main/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalance.java`
- Modify: `src/main/java/com/undefinedv2/rejuntebot/model/recetas/Recipe.java:20-62`
- Create: `src/test/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalanceTests.java`
- Modify: `src/test/java/com/undefinedv2/rejuntebot/controller/chat/ChatControllerTests.java:55-58`
- Modify: `src/test/java/com/undefinedv2/rejuntebot/service/recetas/IngredientGroundingTests.java:18-20`
- Modify: `src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyParserTests.java:45-48`
- Modify: `src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyPolicyTests.java:22-25,72-76,141-145`

**Interfaces:**
- Produces:
  - `public record PlateBalance(Boolean veggiesAndFiber, Boolean protein, Boolean carbs, Boolean healthyFats, String pairingTip)` en `com.undefinedv2.rejuntebot.model.recetas` con `@JsonIgnoreProperties(ignoreUnknown = true)` y `@JsonIgnore public boolean isEmpty()`.
  - `public record Recipe(..., NutritionInfo nutrition, PlateBalance plateBalance)` con `plateBalance()` devolviendo `null` cuando recibe `null` o `plateBalance.isEmpty()`.

- [ ] **Step 1: Escribir los tests unitarios de `PlateBalance` y su integración con `Recipe`**

Crear `src/test/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalanceTests.java`:

```java
package com.undefinedv2.rejuntebot.model.recetas;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class PlateBalanceTests {

	@Test
	void normalizaPairingTipYDetectaObjetoVacio() {
		PlateBalance conEspacios = new PlateBalance(true, true, false, true, "  Sumale arroz integral  ");
		assertThat(conEspacios.pairingTip()).isEqualTo("Sumale arroz integral");
		assertThat(conEspacios.isEmpty()).isFalse();

		PlateBalance tipEnBlanco = new PlateBalance(true, true, true, true, "   ");
		assertThat(tipEnBlanco.pairingTip()).isNull();
		assertThat(tipEnBlanco.isEmpty()).isFalse();

		PlateBalance vacio = new PlateBalance(null, null, null, null, "  ");
		assertThat(vacio.isEmpty()).isTrue();
	}

	@Test
	void recipeColapsaBalanceVacioANullYLoPreservaEnTransformaciones() {
		Recipe conVacio = new Recipe("Tortilla", null, 20, "fácil", 2, List.of("2 huevos"), List.of(),
				List.of("Batí"), false, RecipeCategory.HEALTHY, null,
				new PlateBalance(null, null, null, null, null));
		assertThat(conVacio.plateBalance()).isNull();

		PlateBalance balance = new PlateBalance(false, true, true, false,
				"Sumale un tomate cortado con aceite de oliva.");
		Recipe receta = new Recipe("Tortilla", null, 20, "fácil", 2, List.of("2 huevos"), List.of("1 cebolla"),
				List.of("Batí"), false, RecipeCategory.HEALTHY, null, balance);

		assertThat(receta.withMissingIngredients(List.of()).plateBalance()).isEqualTo(balance);
		assertThat(receta.withIngredients(List.of("2 huevos"), List.of()).plateBalance()).isEqualTo(balance);
		assertThat(receta.withHealthyAlternative(true).plateBalance()).isEqualTo(balance);
	}

}
```

- [ ] **Step 2: Ejecutar los tests para verificar que fallan antes de implementar**

Run: `.\mvnw.cmd test -Dtest=PlateBalanceTests`
Expected: FAIL de compilación porque `PlateBalance` no existe todavía.

- [ ] **Step 3: Implementar `PlateBalance` y actualizar `Recipe`**

1. Crear `src/main/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalance.java`:
   - `@JsonIgnoreProperties(ignoreUnknown = true)`
   - `public record PlateBalance(Boolean veggiesAndFiber, Boolean protein, Boolean carbs, Boolean healthyFats, String pairingTip)`
   - Constructor compacto: normalizar `pairingTip = (pairingTip == null || pairingTip.isBlank()) ? null : pairingTip.strip();`.
   - `@JsonIgnore public boolean isEmpty()` devuelve `true` si y solo si los 5 campos son `null`.
2. Modificar `src/main/java/com/undefinedv2/rejuntebot/model/recetas/Recipe.java`:
   - Agregar `PlateBalance plateBalance` al final de los componentes del record (después de `NutritionInfo nutrition`).
   - En el constructor compacto: `plateBalance = plateBalance != null && plateBalance.isEmpty() ? null : plateBalance;`.
   - Propagar `plateBalance` en `withMissingIngredients`, `withIngredients` y `withHealthyAlternative`.
   - Actualizar el Javadoc del record con `@param plateBalance`.

- [ ] **Step 4: Actualizar las llamadas existentes a `new Recipe(...)` en los 4 archivos de test y sumar verificación en `ReplyPolicyTests`**

1. Agregar `null` como último argumento en los `new Recipe(...)` de:
   - `ChatControllerTests.java:55`
   - `IngredientGroundingTests.java:18`
   - `ReplyParserTests.java:46`
   - `ReplyPolicyTests.java:23,72,141`
2. En `ReplyPolicyTests.java`, agregar un test `preservaElBalanceDelPlatoAlAjustarIngredientes` que construya una `Recipe` con un `PlateBalance` no nulo, pase el `Reply` por `policy.apply(...)` y verifique que `result.recipes().getFirst().plateBalance()` sea igual al original.

- [ ] **Step 5: Ejecutar los tests para verificar que pasan**

Run: `.\mvnw.cmd test -Dtest=PlateBalanceTests,ReplyPolicyTests,IngredientGroundingTests,ChatControllerTests`
Expected: `BUILD SUCCESS`, 0 failures, 0 errors.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalance.java \
        src/main/java/com/undefinedv2/rejuntebot/model/recetas/Recipe.java \
        src/test/java/com/undefinedv2/rejuntebot/model/recetas/PlateBalanceTests.java \
        src/test/java/com/undefinedv2/rejuntebot/controller/chat/ChatControllerTests.java \
        src/test/java/com/undefinedv2/rejuntebot/service/recetas/IngredientGroundingTests.java \
        src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyParserTests.java \
        src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyPolicyTests.java
git commit -m "feat: agregar modelo PlateBalance en Recipe"
```

---

### Task 2: Parseo, normalización y serialización JSON en `ReplyParser`

**Files:**
- Test: `src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyParserTests.java:226-270`

**Interfaces:**
- Consumes: `PlateBalance`, `Recipe.plateBalance()` (de Task 1) y `ReplyParser.parse(String)`.
- Produces: Cobertura de contrato JSON para `plateBalance` (deserialización, normalización, campos desconocidos, ausencia y serialización sin `"empty"`).

- [ ] **Step 1: Agregar los tests de `plateBalance` en `ReplyParserTests`**

Agregar en `src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyParserTests.java` dos tests siguiendo el patrón de `leeYSerializaLaInformacionNutricionalYTacc`:

```java
@Test
void leeYSerializaElBalanceDelPlato() {
	String input = VALID.replace("\"healthyAlternative\": false,", """
			"healthyAlternative": false,
			"plateBalance": {
			  "veggiesAndFiber": false,
			  "protein": true,
			  "carbs": true,
			  "healthyFats": true,
			  "pairingTip": "  Sumale una ensalada rápida de tomate y lechuga.  ",
			  "extra": "ignorado"
			},""");

	Reply reply = parser.parse(input);
	PlateBalance balance = reply.recipes().getFirst().plateBalance();

	assertThat(balance).isEqualTo(new PlateBalance(false, true, true, true,
			"Sumale una ensalada rápida de tomate y lechuga."));

	String json = JSON.writeValueAsString(reply);
	assertThat(json).contains("\"plateBalance\":", "\"veggiesAndFiber\":false", "\"protein\":true",
			"\"carbs\":true", "\"healthyFats\":true",
			"\"pairingTip\":\"Sumale una ensalada rápida de tomate y lechuga.\"")
		.doesNotContain("\"empty\"");
	assertThat(JSON.readValue(json, Reply.class)).isEqualTo(reply);
}

@Test
void normalizaBalanceVacioYTipEnBlanco() {
	Reply tipEnBlanco = parser.parse("""
			{"ingredients":["huevos"],"recipes":[{"name":"Ensalada completa","steps":["Mezclá"],
			"plateBalance":{"veggiesAndFiber":true,"protein":true,"carbs":true,"healthyFats":true,"pairingTip":"   "}}],
			"message":"ok"}""");
	assertThat(tipEnBlanco.recipes().getFirst().plateBalance())
		.isEqualTo(new PlateBalance(true, true, true, true, null));

	Reply vacio = parser.parse("""
			{"ingredients":["huevos"],"recipes":[{"name":"Huevos revueltos","steps":["Cociná"],
			"plateBalance":{}}],"message":"ok"}""");
	assertThat(vacio.recipes().getFirst().plateBalance()).isNull();

	Reply omitido = parser.parse(VALID);
	assertThat(omitido.recipes().getFirst().plateBalance()).isNull();
}
```

- [ ] **Step 2: Ejecutar `ReplyParserTests` para verificar que pasan**

Run: `.\mvnw.cmd test -Dtest=ReplyParserTests`
Expected: `BUILD SUCCESS`, todos los tests de `ReplyParserTests` en verde (Jackson ya integra `PlateBalance` en `Recipe`; si alguno falla por configuración de Jackson o anotación faltante, corregirlo en `PlateBalance`).

- [ ] **Step 3: Commit**

```bash
git add src/test/java/com/undefinedv2/rejuntebot/service/recetas/ReplyParserTests.java
git commit -m "test: cubrir parseo y serialización de plateBalance en ReplyParser"
```

---

### Task 3: Instrucciones y esquema JSON en `RecipePrompt`

**Files:**
- Modify: `src/main/java/com/undefinedv2/rejuntebot/service/ai/RecipePrompt.java:144-226`
- Modify: `src/test/java/com/undefinedv2/rejuntebot/service/ai/RecipePromptTests.java:30-48`

**Interfaces:**
- Consumes: Nombres exactos de campos de `PlateBalance`: `plateBalance`, `veggiesAndFiber`, `protein`, `carbs`, `healthyFats`, `pairingTip`.
- Produces: `RecipePrompt.SYSTEM` actualizado con la sección `# Balance del plato` y el objeto `"plateBalance"` en `# Formato`.

- [ ] **Step 1: Escribir el test en `RecipePromptTests`**

Agregar en `src/test/java/com/undefinedv2/rejuntebot/service/ai/RecipePromptTests.java`:

```java
@Test
void elPromptPideBalanceDelPlatoYSugerenciaDeAcompanamiento() {
	assertThat(RecipePrompt.SYSTEM).contains("# Balance del plato", "\"plateBalance\"", "\"veggiesAndFiber\"",
			"\"protein\"", "\"carbs\"", "\"healthyFats\"", "\"pairingTip\"");
}
```

- [ ] **Step 2: Ejecutar `RecipePromptTests` para verificar que falla**

Run: `.\mvnw.cmd test -Dtest=RecipePromptTests`
Expected: FAIL en `elPromptPideBalanceDelPlatoYSugerenciaDeAcompanamiento`.

- [ ] **Step 3: Actualizar `RecipePrompt.java`**

En `src/main/java/com/undefinedv2/rejuntebot/service/ai/RecipePrompt.java`:
1. En el Javadoc de la clase, sumar `Balance del plato` al listado de vocabulario de `GLOSSARY.md`.
2. Agregar la sección `# Balance del plato` justo después de `# Información nutricional y TACC`:
   - Indicar que en cada receta se incluya el objeto `"plateBalance"` evaluando de forma honesta (sin inventar verduras ni atributos que no estén en la receta) qué pilares cubre el plato:
     - `"veggiesAndFiber"`: `true` si aporta verduras, frutas o fibra relevante (ej. legumbres, avena, cereales integrales); `false` si no.
     - `"protein"`: `true` si tiene una fuente clara de proteína (huevos, carnes, pescado, legumbres, lácteos, tofu); `false` si no.
     - `"carbs"`: `true` si aporta carbohidratos de energía (arroz, papa, pasta, pan, avena, legumbres, batata); `false` si no.
     - `"healthyFats"`: `true` si incluye grasas saludables (aceite de oliva, palta, frutos secos, semillas, pescados grasos); `false` si no.
     - `"pairingTip"`: si falta al menos un pilar, una sugerencia corta, práctica y en español rioplatense con voseo para sumar un acompañamiento simple de 2 minutos sin culpa ni sermones (ej.: `"Sumale un tomate cortado con un chorrito de aceite de oliva para aportar frescura y grasas saludables."`); si los 4 pilares son `true`, poné `null`.
3. En la sección `# Formato`, agregar el bloque `"plateBalance"` dentro de cada objeto de `"recipes"`, inmediatamente después de `"nutrition"`:
   ```json
   "plateBalance": {
     "veggiesAndFiber": true,
     "protein": true,
     "carbs": true,
     "healthyFats": true,
     "pairingTip": null
   }
   ```

- [ ] **Step 4: Ejecutar `RecipePromptTests` para verificar que pasa**

Run: `.\mvnw.cmd test -Dtest=RecipePromptTests`
Expected: `BUILD SUCCESS`, todos los tests de `RecipePromptTests` en verde.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/undefinedv2/rejuntebot/service/ai/RecipePrompt.java \
        src/test/java/com/undefinedv2/rejuntebot/service/ai/RecipePromptTests.java
git commit -m "feat: pedir balance del plato y sugerencia de acompañamiento en el prompt"
```

---

### Task 4: Documentación de dominio (`GLOSSARY.md`), contrato API (`docs/api.md`) y verificación completa

**Files:**
- Modify: `GLOSSARY.md:35-43`
- Modify: `docs/api.md:54-77,114-174`

**Interfaces:**
- Consumes: Contrato JSON final de `Recipe` y `PlateBalance` (de Task 1–3).
- Produces: Documentación sincronizada para el equipo frontend y el glosario del proyecto.

- [ ] **Step 1: Actualizar `GLOSSARY.md`**

Agregar bajo `### Recetas` (después de **Categoría**):
- **Balance del plato**: Resumen visual y descriptivo de los cuatro pilares que cubre una **Receta** (verduras y fibra, proteína, carbohidratos y grasas saludables), acompañado de una sugerencia simple para redondear el plato si falta alguno. Es informativo y sin juicios: nunca prohíbe ni penaliza alimentos.
- `_Avoid_`: puntaje nutricional, semáforo de calorías, score saludable.

- [ ] **Step 2: Actualizar `docs/api.md`**

1. En `interface Recipe`, agregar `plateBalance: PlateBalance | null; // pilares nutricionales que cubre el plato y sugerencia breve de acompañamiento`.
2. Agregar `interface PlateBalance` debajo de `interface NutritionInfo` con los 5 campos (`veggiesAndFiber`, `protein`, `carbs`, `healthyFats` como `boolean | null` y `pairingTip` como `string | null`).
3. Agregar la subsección `### Balance del plato (plateBalance)` debajo de `### Información nutricional y TACC (nutrition)` explicando qué significa cada pilar, que `pairingTip` viene `null` cuando el plato cubre los cuatro pilares y que `plateBalance` viene `null` si el modelo no lo informó.
4. Agregar `"plateBalance"` a las dos recetas del JSON de `### Ejemplo`.

- [ ] **Step 3: Correr la suite completa de tests**

Run: `.\mvnw.cmd test`
Expected: `BUILD SUCCESS`, toda la suite de tests del proyecto pasando sin errores ni regresiones.

- [ ] **Step 4: Commit**

```bash
git add GLOSSARY.md docs/api.md
git commit -m "docs: documentar balance del plato en glosario y contrato de API"
```
