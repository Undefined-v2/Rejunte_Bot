package com.undefinedv2.rejuntebot.service.ingrediente;

import com.undefinedv2.rejuntebot.client.ExtractorIngredientes;
import com.undefinedv2.rejuntebot.client.Transcriptor;
import com.undefinedv2.rejuntebot.model.ingrediente.EntradaUsuario;
import com.undefinedv2.rejuntebot.model.ingrediente.Ingrediente;
import com.undefinedv2.rejuntebot.model.ingrediente.ListaIngredientes;
import java.util.stream.Collectors;

public class ServicioIngredientes {

    private final ExtractorIngredientes extractor;
    private final Transcriptor transcriptor;

    public ServicioIngredientes(ExtractorIngredientes extractor, Transcriptor transcriptor) {
        this.extractor = extractor;
        this.transcriptor = transcriptor;
    }

    public ListaIngredientes extraer(EntradaUsuario entrada) {
        return switch (entrada) {
            case EntradaUsuario.Texto t -> extractor.desdeTexto(t.texto());
            case EntradaUsuario.Foto f -> extractor.desdeFoto(f.bytes(), f.mimeType());
            case EntradaUsuario.Audio a -> extractor.desdeTexto(transcriptor.transcribir(a.bytes(), a.mimeType()));
        };
    }

    public String respuesta(ListaIngredientes lista) {
        String nombres = lista.ingredientes().stream()
                .map(Ingrediente::nombre)
                .collect(Collectors.joining(", "));
        return "Veo: " + nombres + ". ¿Agrego algo?";
    }
}
