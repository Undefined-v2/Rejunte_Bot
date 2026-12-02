package com.undefinedv2.rejuntebot.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.ai.AiProviderException;

import tools.jackson.databind.json.JsonMapper;

class RecipeSuggestionParserTests {

	private final RecipeSuggestionParser parser = new RecipeSuggestionParser(JsonMapper.builder().build());

	static final String VALID = """
			{
			  "detectedIngredients": ["huevos", "papas"],
			  "recipes": [{
			    "name": "Tortilla de papas",
			    "description": "Clásica",
			    "timeMinutes": 40,
			    "difficulty": "media",
			    "servings": 4,
			    "usedIngredients": ["4 huevos", "3 papas"],
			    "missingIngredients": ["cebolla"],
			    "steps": ["Pelar las papas", "Freír", "Mezclar con huevo y cocinar"],
			    "extra": "campo que no conocemos"
			  }],
			  "message": "¡Mirá lo que podés hacer!"
			}""";

	@Test
	void parseaJsonValido() {
		RecipeSuggestion suggestion = parser.parse(VALID);
		assertThat(suggestion.detectedIngredients()).containsExactly("huevos", "papas");
		assertThat(suggestion.recipes()).singleElement().satisfies(r -> {
			assertThat(r.name()).isEqualTo("Tortilla de papas");
			assertThat(r.timeMinutes()).isEqualTo(40);
			assertThat(r.missingIngredients()).containsExactly("cebolla");
			assertThat(r.steps()).hasSize(3);
		});
	}

	@Test
	void toleraCercoDeMarkdownYRazonamiento() {
		String content = "<think>Veo huevos {y} papas</think>\nAcá va:\n```json\n" + VALID + "\n```";
		assertThat(parser.parse(content).recipes()).hasSize(1);
	}

	@Test
	void aceptaSinRecetasSiHayMensaje() {
		RecipeSuggestion suggestion = parser
			.parse("{\"detectedIngredients\":[],\"recipes\":[],\"message\":\"No veo ingredientes en la foto.\"}");
		assertThat(suggestion.recipes()).isEmpty();
		assertThat(suggestion.message()).contains("No veo");
	}

	@Test
	void sacaLosBasicosDeDespensaDeLosFaltantes() {
		RecipeSuggestion suggestion = parser.parse("""
				{"recipes":[{"name":"Zapallo al horno","steps":["Hornear"],
				"missingIngredients":["Aceite de oliva","sal y pimienta","una pizca de sal","Agua","zanahoria",
				"salsa de soja","aceitunas","pimiento"]}],"message":"ok"}""");

		assertThat(suggestion.recipes().getFirst().missingIngredients())
			.containsExactly("zanahoria", "salsa de soja", "aceitunas", "pimiento");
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
