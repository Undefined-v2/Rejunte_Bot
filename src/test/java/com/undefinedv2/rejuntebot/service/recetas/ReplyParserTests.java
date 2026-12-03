package com.undefinedv2.rejuntebot.service.recetas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.exception.ai.AiProviderException;
import com.undefinedv2.rejuntebot.model.recetas.NutritionInfo;
import com.undefinedv2.rejuntebot.model.recetas.PlateBalance;
import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.RecipeCategory;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.model.recetas.ReplyKind;

import tools.jackson.databind.json.JsonMapper;

class ReplyParserTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final ReplyParser parser = new ReplyParser(JSON);

	static final String VALID = """
			{
			  "kind": "recipes",
			  "ingredients": ["huevos", "papas"],
			  "uncertainIngredients": [],
			  "recipes": [{
			    "name": "Tortilla de papas",
			    "description": "Clásica",
			    "timeMinutes": 40,
			    "difficulty": "media",
			    "servings": 4,
			    "usedIngredients": ["4 huevos", "3 papas"],
			    "missingIngredients": ["cebolla"],
			    "steps": ["Pelar las papas", "Cocinar", "Mezclar con huevo y cocinar"],
			    "healthyAlternative": false,
			    "extra": "campo que no conocemos"
			  }],
			  "message": "¡Mirá lo que podés hacer!"
			}""";

	private static Recipe withIngredients(List<String> used, List<String> missing) {
		return new Recipe("Panqueques", null, 20, "fácil", 2, used, missing, List.of("Batí"), false, null,
				null, null);
	}

	@Test
	void losIngredientesVanSinCantidades() {
		// Lo que devolvió el modelo con la foto: copió las cantidades de la receta.
		assertThat(ReplyParser.withoutQuantities(List.of("4 huevos", "200 g de harina", "100 g de azúcar",
				"1 cucharadita de esencia de vainilla", "200 ml de leche", "1 pizca de sal", "1/2 taza de aceite",
				"2 latas de atún", "3 dientes de ajo", "1 l de leche", "4 limones", "2 gr. de sal", "200g de queso")))
			.containsExactly("huevos", "harina", "azúcar", "esencia de vainilla", "leche", "sal", "aceite", "atún",
					"ajo", "leche", "limones", "sal", "queso");
		// Sin números no se toca: puede ser lo que escribió el usuario.
		assertThat(ReplyParser.withoutQuantities(List.of("medio limón", "manteca", "7up", "  queso "))).containsExactly(
				"medio limón", "manteca", "7up", "queso");
		assertThat(ReplyParser.withoutQuantities(null)).isEmpty();

		String conCantidades = VALID.replace("[\"huevos\", \"papas\"]", "[\"4 huevos\", \"3 papas\"]");
		assertThat(parser.parse(conCantidades).ingredients()).containsExactly("huevos", "papas");
	}

	@Test
	void detectaUnaRecetaSinCantidades() {
		// Lo que devolvió el modelo con la foto de huevos, harina, azúcar, leche y manteca.
		assertThat(ReplyParser.hasQuantities(withIngredients(
				List.of("huevos", "harina", "azúcar", "sal", "polvo de hornear", "leche", "vainilla", "manteca"),
				List.of())))
			.isFalse();
		assertThat(ReplyParser.hasQuantities(withIngredients(
				List.of("2 huevos", "200 g de harina", "una pizca de sal", "media taza de leche", "manteca"),
				List.of("½ cucharadita de canela"))))
			.isTrue();
		assertThat(ReplyParser.hasQuantities(withIngredients(List.of(), List.of()))).isTrue();
		// "atún" o "aceituna" no cuentan como "un"/"una".
		assertThat(ReplyParser.hasQuantities(withIngredients(List.of("atún", "aceitunas"), List.of())))
			.isFalse();
	}

	@Test
	void leeLaConsultaParaLaWebEIgnoraUnaQueNoEsTexto() {
		String conConsulta = VALID.replace("\"message\":", "\"webSearchQuery\": \" receta tortilla de papas \",\n  \"message\":");
		assertThat(parser.parse(conConsulta).webSearchQuery()).isEqualTo("receta tortilla de papas");

		String conObjeto = VALID.replace("\"message\":", "\"webSearchQuery\": {\"q\": \"tortilla\"},\n  \"message\":");
		Reply reply = parser.parse(conObjeto);
		assertThat(reply.webSearchQuery()).isNull();
		assertThat(reply.recipes()).hasSize(1);

		assertThat(parser.parse(VALID).webSearchQuery()).isNull();
	}

	@Test
	void parseaUnaRespuestaConRecetas() {
		Reply reply = parser.parse(VALID);

		assertThat(reply.kind()).isEqualTo(ReplyKind.RECIPES);
		assertThat(reply.ingredients()).containsExactly("huevos", "papas");
		assertThat(reply.recipes()).singleElement().satisfies(r -> {
			assertThat(r.name()).isEqualTo("Tortilla de papas");
			assertThat(r.timeMinutes()).isEqualTo(40);
			assertThat(r.missingIngredients()).containsExactly("cebolla");
			assertThat(r.steps()).hasSize(3);
			assertThat(r.healthyAlternative()).isFalse();
		});
	}

	@Test
	void toleraCercoDeMarkdownYRazonamiento() {
		String content = "<think>Veo huevos {y} papas</think>\nAcá va:\n```json\n" + VALID + "\n```";
		assertThat(parser.parse(content).recipes()).hasSize(1);
	}

	@Test
	void elTipoSaleDelContenidoYNoDeLoQueDiceElModelo() {
		Reply guide = parser.parse("""
				{"kind":"recipes","ingredients":[],"recipes":[],"message":"Contame qué tenés."}""");
		assertThat(guide.kind()).isEqualTo(ReplyKind.GUIDE);

		Reply question = parser.parse("""
				{"kind":"guide","ingredients":["tomate"],"uncertainIngredients":["queso"],"recipes":[],
				"message":"¿Eso es queso?"}""");
		assertThat(question.kind()).isEqualTo(ReplyKind.QUESTION);
		assertThat(question.ingredients()).containsExactly("tomate");
		assertThat(question.uncertainIngredients()).containsExactly("queso");
		assertThat(question.message()).isEqualTo("¿Eso es queso?");
	}

	@Test
	void conDudososNoHayRecetasYSePregunta() {
		Reply reply = parser.parse("""
				{"ingredients":["tomate"],"uncertainIngredients":["queso","manteca"],
				"recipes":[{"name":"Tostadas","steps":["Tostar"]}],"message":"¡Te armé unas tostadas!"}""");

		assertThat(reply.kind()).isEqualTo(ReplyKind.QUESTION);
		assertThat(reply.recipes()).isEmpty();
		// El mensaje del modelo hablaba de recetas que ya no van: se reemplaza por la pregunta.
		assertThat(reply.message()).contains("queso y manteca").doesNotContain("tostadas");
	}

	@Test
	void laAlternativaSaludableVaDespuesDeLaRecetaPedida() {
		Reply reply = parser.parse("""
				{"ingredients":["papas","carne"],"recipes":[
				{"name":"Milanesas fritas","steps":["Freír"],"healthyAlternative":false},
				{"name":"Milanesas al horno","steps":["Hornear"],"healthyAlternative":true}],"message":"ok"}""");
		assertThat(reply.recipes()).extracting(Recipe::healthyAlternative).containsExactly(false, true);

		Reply alone = parser.parse("""
				{"ingredients":["papas"],"recipes":[{"name":"Papas al horno","steps":["Hornear"],
				"healthyAlternative":true}],"message":"ok"}""");
		assertThat(alone.recipes().getFirst().healthyAlternative()).isFalse();

		Reply missing = parser.parse("""
				{"ingredients":["papas"],"recipes":[{"name":"Papas al horno","steps":["Hornear"],
				"healthyAlternative":null}],"message":"ok"}""");
		assertThat(missing.recipes().getFirst().healthyAlternative()).isFalse();
	}

	@Test
	void sinPedidoExplicitoNoHayAlternativaSaludable() {
		ReplyParser.Parsed parsed = parser.parseDetailed("""
				{"explicitRequest":false,"ingredients":["papas","salchichas"],"recipes":[
				{"name":"Salchichas con papas al horno","steps":["Hornear"],"healthyAlternative":false},
				{"name":"Con zanahoria","steps":["Hornear"],"healthyAlternative":true}],"message":"ok"}""");

		assertThat(parsed.reply().recipes()).extracting(Recipe::healthyAlternative).containsExactly(false, false);
		assertThat(parsed.alternativeMissing()).isFalse();
	}

	@Test
	void avisaSiElPedidoExplicitoNoTraeAlternativa() {
		ReplyParser.Parsed parsed = parser.parseDetailed("""
				{"explicitRequest":true,"ingredients":["carne"],"recipes":[
				{"name":"Milanesas fritas","steps":["Freír"]}],"message":"ok"}""");
		assertThat(parsed.alternativeMissing()).isTrue();

		ReplyParser.Parsed complete = parser.parseDetailed("""
				{"explicitRequest":true,"ingredients":["carne"],"recipes":[
				{"name":"Milanesas fritas","steps":["Freír"]},
				{"name":"Milanesas al horno","steps":["Hornear"],"healthyAlternative":true}],"message":"ok"}""");
		assertThat(complete.alternativeMissing()).isFalse();
	}

	@Test
	void laRespuestaSeSerializaConElContrato() {
		String json = JSON.writeValueAsString(parser.parse(VALID));

		assertThat(json).contains("\"kind\":\"recipes\"", "\"ingredients\":[\"huevos\",\"papas\"]",
				"\"uncertainIngredients\":[]", "\"healthyAlternative\":false");
		// Y se puede volver a leer (el historial se guarda así).
		assertThat(JSON.readValue(json, Reply.class)).isEqualTo(parser.parse(VALID));
	}

	@Test
	void leeLaCategoriaDeCadaReceta() {
		assertThat(parser.parse(withCategory(40, "\"TASTY\"")).recipes().getFirst().category())
			.isEqualTo(RecipeCategory.TASTY);
		assertThat(parser.parse(withCategory(40, "\"munchies\"")).recipes().getFirst().category())
			.isEqualTo(RecipeCategory.MUNCHIES);
	}

	@Test
	void sinCategoriaValidaSeDeduceDelTiempo() {
		// Inválida o faltante: Rápida si tarda 20 minutos o menos, si no Saludable.
		assertThat(parser.parse(withCategory(15, "\"POSTRE\"")).recipes().getFirst().category())
			.isEqualTo(RecipeCategory.QUICK);
		assertThat(parser.parse(withCategory(20, "null")).recipes().getFirst().category())
			.isEqualTo(RecipeCategory.QUICK);
		assertThat(parser.parse(withCategory(40, "\"POSTRE\"")).recipes().getFirst().category())
			.isEqualTo(RecipeCategory.HEALTHY);
		assertThat(parser.parse(VALID).recipes().getFirst().category()).isEqualTo(RecipeCategory.HEALTHY);
	}

	@Test
	void laCategoriaSaleConSuTexto() {
		String json = JSON.writeValueAsString(parser.parse(withCategory(40, "\"MUNCHIES\"")));

		assertThat(json).contains("\"category\":\"MUNCHIES\"", "\"categoryLabel\":\"Bajonera\"");
	}

	@Test
	void leeYSerializaLaInformacionNutricionalYTacc() {
		String input = VALID.replace("\"healthyAlternative\": false,", """
				"healthyAlternative": false,
				"nutrition": {
				  "calories": 320,
				  "carbsGrams": 28,
				  "proteinGrams": 12,
				  "glutenFree": true,
				  "taccNote": "  Sin TACC (verificá el logo en productos envasados)  "
				},""");

		Reply reply = parser.parse(input);
		NutritionInfo nutrition = reply.recipes().getFirst().nutrition();

		assertThat(nutrition).isEqualTo(new NutritionInfo(320, 28, 12, true,
				"Sin TACC (verificá el logo en productos envasados)"));

		String json = JSON.writeValueAsString(reply);
		assertThat(json).contains("\"calories\":320", "\"carbsGrams\":28", "\"proteinGrams\":12", "\"glutenFree\":true",
				"\"taccNote\":\"Sin TACC (verificá el logo en productos envasados)\"").doesNotContain("\"empty\"");
		assertThat(JSON.readValue(json, Reply.class)).isEqualTo(reply);
	}

	@Test
	void normalizaValoresNutricionalesInvalidosYNotaDeTaccPorDefecto() {
		Reply sinNota = parser.parse("""
				{"ingredients":["harina"],"recipes":[{"name":"Pan casero","steps":["Hornear"],
				"nutrition":{"calories":-10,"carbsGrams":45,"proteinGrams":8,"glutenFree":false,"taccNote":"  "}}],
				"message":"ok"}""");
		assertThat(sinNota.recipes().getFirst().nutrition())
			.isEqualTo(new NutritionInfo(null, 45, 8, false, "Con TACC"));

		Reply sinTaccSinNota = parser.parse("""
				{"ingredients":["huevos"],"recipes":[{"name":"Huevos revueltos","steps":["Cocinar"],
				"nutrition":{"calories":180,"carbsGrams":2,"proteinGrams":14,"glutenFree":true}}],
				"message":"ok"}""");
		assertThat(sinTaccSinNota.recipes().getFirst().nutrition().taccNote()).isEqualTo("Sin TACC");

		Reply vacia = parser.parse("""
				{"ingredients":["huevos"],"recipes":[{"name":"Huevos revueltos","steps":["Cocinar"],
				"nutrition":{}}],"message":"ok"}""");
		assertThat(vacia.recipes().getFirst().nutrition()).isNull();
	}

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

	private static String withCategory(int timeMinutes, String category) {
		return VALID.replace("\"timeMinutes\": 40", "\"timeMinutes\": " + timeMinutes)
			.replace("\"healthyAlternative\": false,", "\"healthyAlternative\": false, \"category\": " + category + ",");
	}

	@Test
	void rechazaRespuestasInutilizables() {
		assertThatThrownBy(() -> parser.parse("")).isInstanceOf(AiProviderException.class);
		assertThatThrownBy(() -> parser.parse("Te recomiendo una tortilla")).isInstanceOf(AiProviderException.class);
		assertThatThrownBy(() -> parser.parse("{\"recipes\": [")).isInstanceOf(AiProviderException.class);
		assertThatThrownBy(() -> parser.parse("{\"recipes\":[{\"name\":\"Algo\",\"steps\":[]}]}"))
			.isInstanceOf(AiProviderException.class);
		assertThatThrownBy(() -> parser.parse("{\"recipes\":[],\"message\":\"\"}"))
			.isInstanceOf(AiProviderException.class);
	}

}
