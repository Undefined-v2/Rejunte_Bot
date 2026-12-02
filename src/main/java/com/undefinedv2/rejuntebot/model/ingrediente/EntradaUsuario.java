package com.undefinedv2.rejuntebot.model.ingrediente;

public sealed interface EntradaUsuario {
    record Texto(String texto) implements EntradaUsuario {}
    record Foto(byte[] bytes, String mimeType) implements EntradaUsuario {}
    record Audio(byte[] bytes, String mimeType) implements EntradaUsuario {}
}
