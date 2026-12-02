package com.undefinedv2.rejuntebot.model.recetas;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum RecipeCategory {
    HEALTHY(
            "Saludable",
            "Base de verduras, legumbres, proteínas magras o cereales integrales. "
                    + "Cocción al horno, vapor, plancha o salteado. "
                    + "Sin fritura ni exceso de crema, manteca o queso, y con poca azúcar agregada."
    ),

    TASTY(
            "Más rica pero menos sana",
            "Prioriza el sabor sobre lo nutricional. "
                    + "Admite fritura, queso, crema y manteca. "
                    + "Es un plato principal casero, tipo almuerzo de domingo, y puede llevar más tiempo."
    ),

    MUNCHIES(
            "Bajonera",
            "Comida de antojo, contundente y simple, que se come con la mano o en el sillón: " +
                    "sándwiches, pizzas, empanadas, papas, tostados, algo dulce. "
                    + "Pocos pasos y nada de técnica."
    ),

    QUICK(
            "Rápida",
            "Tiempo total de 20 minutos o menos, contando preparación y cocción. "
                    + "Sin horno largo, marinados ni reposos."
    );

    private final String label;

    private final String description;

    RecipeCategory(String label, String description){
        this.label = label;
        this.description = description;
    }

    public String getLabel(){return label;}
    public String getDescription(){return description;}

    /**
     * Lee la categoría que manda el modelo sin importar mayúsculas. Si no existe devuelve null, para
     * que {@code Recipe} use la categoría por defecto en vez de fallar.
     */
    @JsonCreator
    public static RecipeCategory fromValue(String value) {
        if (value == null) {
            return null;
        }
        for (RecipeCategory category : values()) {
            if (category.name().equalsIgnoreCase(value.strip())) {
                return category;
            }
        }
        return null;
    }

}
