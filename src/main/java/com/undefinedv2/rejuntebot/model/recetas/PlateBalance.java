package com.undefinedv2.rejuntebot.model.recetas;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Balance del plato de una Receta: resume qué pilares nutricionales cubre (verduras y fibra,
 * proteína, carbohidratos y grasas saludables) y una sugerencia breve de acompañamiento si falta
 * alguno.
 *
 * @param veggiesAndFiber {@code true} si aporta verduras, frutas o fibra relevante
 * @param protein {@code true} si aporta una fuente de proteína
 * @param carbs {@code true} si aporta carbohidratos de energía
 * @param healthyFats {@code true} si incluye grasas saludables
 * @param pairingTip sugerencia breve en español rioplatense para redondear el plato si falta algún
 * pilar; {@code null} si no aplica o si vino vacía
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PlateBalance(Boolean veggiesAndFiber, Boolean protein, Boolean carbs, Boolean healthyFats,
		String pairingTip) {

	public PlateBalance {
		boolean allCovered = Boolean.TRUE.equals(veggiesAndFiber) && Boolean.TRUE.equals(protein)
				&& Boolean.TRUE.equals(carbs) && Boolean.TRUE.equals(healthyFats);
		pairingTip = allCovered || pairingTip == null || pairingTip.isBlank() ? null : pairingTip.strip();
	}

	@JsonIgnore
	public boolean isEmpty() {
		return veggiesAndFiber == null && protein == null && carbs == null && healthyFats == null
				&& pairingTip == null;
	}

}
