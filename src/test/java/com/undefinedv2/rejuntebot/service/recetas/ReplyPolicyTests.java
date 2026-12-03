package com.undefinedv2.rejuntebot.service.recetas;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;
import com.undefinedv2.rejuntebot.model.recetas.PlateBalance;
import com.undefinedv2.rejuntebot.model.recetas.Recipe;
import com.undefinedv2.rejuntebot.model.recetas.Reply;
import com.undefinedv2.rejuntebot.model.recetas.ReplyKind;

import tools.jackson.databind.json.JsonMapper;

class ReplyPolicyTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final ReplyPolicy policy = new ReplyPolicy(new IngredientGrounding(), JSON);

	private static Recipe recipe(List<String> missing) {
		return new Recipe("Zapallo al horno", null, 30, "fácil", 2, List.of(), missing, List.of("Hornear"), false, null,
				null, null);
	}

	private static ConversationTurn assistant(Reply reply) {
		return new ConversationTurn(ConversationTurn.Role.ASSISTANT, JSON.writeValueAsString(reply));
	}

	private static ConversationTurn user(String text) {
		return new ConversationTurn(ConversationTurn.Role.USER, text);
	}

	@Test
	void losBasicosDeDespensaNoSonFaltantes() {
		Reply reply = new Reply(List.of("zapallo"), List.of(), List.of(recipe(List.of("Aceite de oliva",
				"sal y pimienta", "una pizca de sal", "Agua", "zanahoria", "salsa de soja", "pimiento"))), "ok");

		Reply result = policy.apply(reply, "tengo zapallo", false, List.of());

		assertThat(result.recipes().getFirst().missingIngredients())
			.containsExactly("zanahoria", "salsa de soja", "pimiento");
	}

	@Test
	void losBasicosConCantidadTampocoSonFaltantes() {
		Reply reply = new Reply(List.of("zapallo"), List.of(),
				List.of(recipe(List.of("1 cucharada de aceite", "2 cucharadas de aceite de oliva", "1/2 taza de agua",
						"100 ml de agua", "media cucharadita de sal", "sal y pimienta a gusto", "200 g de harina",
						"1 cebolla"))),
				"ok");

		Reply result = policy.apply(reply, "tengo zapallo", false, List.of());

		assertThat(result.recipes().getFirst().missingIngredients()).containsExactly("200 g de harina", "1 cebolla");
	}

	@Test
	void unBasicoDelQueHabloElUsuarioPuedeFaltar() {
		Reply reply = new Reply(List.of("zapallo"), List.of(),
				List.of(recipe(List.of("aceite de oliva", "sal"))), "ok");

		Reply result = policy.apply(reply, "algo con zapallo", false, List.of(user("tengo zapallo pero no tengo aceite")));

		assertThat(result.recipes().getFirst().missingIngredients()).containsExactly("aceite de oliva");
	}

	@Test
	void loQueLaRecetaUsaYElUsuarioNoTieneEsFaltante() {
		// Pidió un plato que no puede hacer con lo que tiene: el modelo puso harina y leche como usados.
		Recipe rolls = new Recipe("Roles de canela", null, 90, "media", 6,
				List.of("500 g de harina", "1 taza de leche", "1 cucharada de aceite", "jugo de medio limón"),
				List.of("levadura"), List.of("Amasar"), false, null, null, null);
		Reply reply = new Reply(List.of("arroz", "atún", "medio limón"), List.of(), List.of(rolls), "ok");

		Reply result = policy.apply(reply, "buscame recetas de roles de canela", false,
				List.of(user("tengo arroz, atún y medio limón")));

		Recipe recipe = result.recipes().getFirst();
		assertThat(recipe.usedIngredients()).containsExactly("1 cucharada de aceite", "jugo de medio limón");
		assertThat(recipe.missingIngredients()).containsExactly("levadura", "500 g de harina", "1 taza de leche");
	}

	@Test
	void unMensajeDeTextoNuncaTraeDudosos() {
		Reply reply = new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Eso es queso?");

		Reply result = policy.apply(reply, "tengo tomate", false, List.of());

		assertThat(result.uncertainIngredients()).isEmpty();
		assertThat(result.kind()).isNotEqualTo(ReplyKind.QUESTION);
	}

	@Test
	void conArchivosLosDudososSeRespetan() {
		Reply reply = new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Eso es queso?");

		Reply result = policy.apply(reply, "", true, List.of());

		assertThat(result.kind()).isEqualTo(ReplyKind.QUESTION);
		assertThat(result.uncertainIngredients()).containsExactly("queso");
	}

	@Test
	void unDudosoConfirmadoConUnSiCuentaComoMencionado() {
		// Antes: foto con tomate seguro y queso dudoso. Ahora el usuario responde "sí".
		List<ConversationTurn> history = List.of(user("[Adjuntó 1 imagen]"),
				assistant(new Reply(List.of("tomate"), List.of("queso"), List.of(), "¿Eso es queso?")));
		Reply reply = new Reply(List.of("tomate", "queso"), List.of(), List.of(recipe(List.of())), "¡Listo!");

		Reply result = policy.apply(reply, "sí", false, history);

		assertThat(result.kind()).isEqualTo(ReplyKind.RECIPES);
		assertThat(result.ingredients()).containsExactly("tomate", "queso");
	}

	@Test
	void sinSenalDePedidoNoHayAlternativaSaludable() {
		Recipe first = recipe(List.of());
		Recipe alternative = recipe(List.of()).withHealthyAlternative(true);
		Reply reply = new Reply(List.of("zapallo"), List.of(), List.of(first, alternative), "ok");

		assertThat(policy.apply(reply, "tengo zapallo", false, List.of()).recipes())
			.extracting(Recipe::healthyAlternative)
			.containsExactly(false, false);
		assertThat(policy.apply(reply, "tengo zapallo, quiero zapallo frito", false, List.of()).recipes())
			.extracting(Recipe::healthyAlternative)
			.containsExactly(false, true);
		// Pedir un plato por su nombre también es un pedido explícito.
		assertThat(policy.apply(reply, "buscame recetas de zapallo relleno", false, List.of()).recipes())
			.extracting(Recipe::healthyAlternative)
			.containsExactly(false, true);
		// Con archivos el pedido puede venir en un audio: se le cree al modelo.
		assertThat(policy.apply(reply, "", true, List.of()).recipes()).extracting(Recipe::healthyAlternative)
			.containsExactly(false, true);
	}

	@Test
	void pedirRecetaSinIngredientesMueveTodoAUsedYDejaMissingVacio() {
		Recipe pizza = new Recipe("Pizza casera", "Clásica al molde", 60, "fácil", 4,
				List.of("300 ml de agua", "1 cucharadita de sal"),
				List.of("500 g de harina", "25 g de levadura", "200 g de salsa de tomate", "300 g de muzzarella"),
				List.of("Amasar", "Hornear"), false, null, null, null);
		Reply reply = new Reply(List.of(), List.of(), List.of(pizza),
				"¡Dale! Para hacer pizza casera vas a necesitar harina, levadura, agua, salsa de tomate y muzzarella.");

		Reply result = policy.apply(reply, "dame una receta para hacer pizza", false, List.of());

		assertThat(result.kind()).isEqualTo(ReplyKind.RECIPES);
		assertThat(result.ingredients()).isEmpty();
		Recipe recipe = result.recipes().getFirst();
		assertThat(recipe.usedIngredients()).containsExactly("300 ml de agua", "1 cucharadita de sal",
				"500 g de harina", "25 g de levadura", "200 g de salsa de tomate", "300 g de muzzarella");
		assertThat(recipe.missingIngredients()).isEmpty();
	}

	@Test
	void pedidoVagoConIngredientesInventadosSigueSiendoGuia() {
		Reply reply = new Reply(List.of("huevo", "tomate"), List.of(), List.of(recipe(List.of())), "¡Te armé algo!");

		Reply result = policy.apply(reply, "quiero algo rápido con lo que hay en la heladera", false, List.of());

		assertThat(result.kind()).isEqualTo(ReplyKind.GUIDE);
		assertThat(result.recipes()).isEmpty();
		assertThat(result.ingredients()).isEmpty();
	}

	@Test
	void preservaElBalanceDelPlatoAlAjustarIngredientes() {
		PlateBalance balance = new PlateBalance(false, true, true, false,
				"Sumale una ensalada rápida de tomate para aportar frescura.");
		Recipe receta = new Recipe("Arroz con atún", null, 15, "fácil", 2, List.of("1 taza de arroz", "1 lata de atún",
				"100 g de queso"), List.of("aceite de oliva"), List.of("Mezclá"), true, null, null, balance);
		Reply reply = new Reply(List.of("arroz", "atún"), List.of(), List.of(receta), "ok");

		Reply result = policy.apply(reply, "tengo arroz y atún", false, List.of());

		assertThat(result.recipes().getFirst().plateBalance()).isEqualTo(balance);
	}

}
