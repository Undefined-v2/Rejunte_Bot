package com.undefinedv2.rejuntebot.model.ingrediente;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ListaIngredientesTest {

    @Test
    void leeElJsonDeEjemplo() throws Exception {
        InputStream json = getClass().getResourceAsStream("/ingredientes/heladera.json");

        ListaIngredientes lista = JsonMapper.builder().build().readValue(json, ListaIngredientes.class);

        assertThat(lista.ingredientes()).hasSize(3);
        assertThat(lista.ingredientes().get(0).nombre()).isEqualTo("papa");
        assertThat(lista.ingredientes().get(2).confianza()).isEqualTo(Confianza.DUDOSO);
    }
}
