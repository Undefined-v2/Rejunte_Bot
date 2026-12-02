package com.undefinedv2.rejuntebot.client;

import com.undefinedv2.rejuntebot.model.ingrediente.ListaIngredientes;

public interface ExtractorIngredientes {
    ListaIngredientes desdeTexto(String texto);
    ListaIngredientes desdeFoto(byte[] bytes, String mimeType);
}
