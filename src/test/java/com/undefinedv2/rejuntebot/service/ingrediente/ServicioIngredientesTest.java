package com.undefinedv2.rejuntebot.service.ingrediente;

import static org.assertj.core.api.Assertions.assertThat;

import com.undefinedv2.rejuntebot.client.ExtractorIngredientes;
import com.undefinedv2.rejuntebot.client.Transcriptor;
import com.undefinedv2.rejuntebot.model.ingrediente.Confianza;
import com.undefinedv2.rejuntebot.model.ingrediente.EntradaUsuario;
import com.undefinedv2.rejuntebot.model.ingrediente.Ingrediente;
import com.undefinedv2.rejuntebot.model.ingrediente.ListaIngredientes;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServicioIngredientesTest {

    static final ListaIngredientes PAPA_Y_HUEVO = new ListaIngredientes(List.of(
            new Ingrediente("papa", "4 unidades", Confianza.SEGURO),
            new Ingrediente("huevo", "6 unidades", Confianza.SEGURO)));

    // Extractor falso: siempre devuelve papa y huevo, y anota qué le pidieron
    static class ExtractorFalso implements ExtractorIngredientes {
        String ultimoTexto;
        boolean llamaronConFoto;

        @Override
        public ListaIngredientes desdeTexto(String texto) {
            ultimoTexto = texto;
            return PAPA_Y_HUEVO;
        }

        @Override
        public ListaIngredientes desdeFoto(byte[] bytes, String mimeType) {
            llamaronConFoto = true;
            return PAPA_Y_HUEVO;
        }
    }

    ExtractorFalso extractor = new ExtractorFalso();
    Transcriptor transcriptor = (bytes, mimeType) -> "tengo papa y huevo";
    ServicioIngredientes servicio = new ServicioIngredientes(extractor, transcriptor);

    @Test
    void textoVaDirectoAlExtractor() {
        servicio.extraer(new EntradaUsuario.Texto("papa y huevo"));
        assertThat(extractor.ultimoTexto).isEqualTo("papa y huevo");
    }

    @Test
    void fotoUsaElExtractorDeFotos() {
        servicio.extraer(new EntradaUsuario.Foto(new byte[] {1, 2}, "image/jpeg"));
        assertThat(extractor.llamaronConFoto).isTrue();
    }

    @Test
    void audioSeTranscribePrimero() {
        servicio.extraer(new EntradaUsuario.Audio(new byte[] {1, 2}, "audio/ogg"));
        assertThat(extractor.ultimoTexto).isEqualTo("tengo papa y huevo");
    }

    @Test
    void armaLaRespuesta() {
        assertThat(servicio.respuesta(PAPA_Y_HUEVO)).isEqualTo("Veo: papa, huevo. ¿Agrego algo?");
    }
}
