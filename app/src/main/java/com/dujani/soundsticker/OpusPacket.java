/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

/**
 * Duración real de un paquete Opus desde su byte TOC (RFC 6716 §3.1),
 * en muestras a 48 kHz. El granule Ogg debe salir de aquí, no del delta
 * de PTS entre paquetes consecutivos.
 */
final class OpusPacket {

    private OpusPacket() {
    }

    /** @return muestras a 48 kHz del paquete, o -1 si el TOC es inválido. */
    static int durationSamples(byte[] packet, int offset, int length) {
        if (packet == null || length <= 0 || offset < 0
                || offset + length > packet.length) {
            return -1;
        }
        int toc = packet[offset] & 0xff;
        int config = toc >>> 3;
        int code = toc & 0x03;
        int frameSamples = frameSamples(config);
        if (frameSamples <= 0) return -1;
        int frames;
        switch (code) {
            case 0:
                frames = 1;
                break;
            case 1:
            case 2:
                frames = 2;
                break;
            default:
                if (length < 2) return -1;
                frames = packet[offset + 1] & 0x3f;
                if (frames == 0) return -1;
                break;
        }
        int total = frameSamples * frames;
        // Un paquete Opus no puede superar 120 ms (5760 muestras a 48 kHz).
        if (total <= 0 || total > 5760) return -1;
        return total;
    }

    private static int frameSamples(int config) {
        // Tabla RFC 6716: duración de trama por configuración.
        if (config < 12) {
            // SILK: 10, 20, 40, 60 ms según config % 4.
            int[] silk = {480, 960, 1920, 2880};
            return silk[config % 4];
        }
        if (config < 16) {
            // Híbrido: 10 o 20 ms.
            return (config % 2 == 0) ? 480 : 960;
        }
        // CELT: 2,5, 5, 10, 20 ms según config % 4.
        int[] celt = {120, 240, 480, 960};
        return celt[config % 4];
    }
}
