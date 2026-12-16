/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Lectura con tope sin {@code InputStream.readNBytes/readAllBytes}
 * (API 33; el mínimo de la app es 31 y lint lo marcaba como NewApi).
 * Lógica pura: se prueba en JVM (falla 138).
 */
public final class LecturaLimitada {

    private LecturaLimitada() {
    }

    /** Lee como máximo {@code max} bytes; si hay más, devuelve max. */
    public static byte[] leerHasta(InputStream in, int max)
            throws IOException {
        if (max <= 0) return new byte[0];
        ByteArrayOutputStream salida =
                new ByteArrayOutputStream(Math.min(max, 64 * 1024));
        byte[] buffer = new byte[Math.min(max, 32 * 1024)];
        int restante = max;
        while (restante > 0) {
            int leidos = in.read(buffer, 0, Math.min(buffer.length, restante));
            if (leidos < 0) break;
            salida.write(buffer, 0, leidos);
            restante -= leidos;
        }
        return salida.toByteArray();
    }
}
