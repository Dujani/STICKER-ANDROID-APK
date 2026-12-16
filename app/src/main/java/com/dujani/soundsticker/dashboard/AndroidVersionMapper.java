/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

/**
 * Conversión de API Level a nombre comercial de Android.
 * No inventa versiones: los niveles desconocidos se muestran como "Android API N".
 */
public final class AndroidVersionMapper {

    private AndroidVersionMapper() {
    }

    public static String name(int sdk) {
        switch (sdk) {
            case 19: return "Android 4.4 KitKat";
            case 20: return "Android 4.4W KitKat Wear";
            case 21: return "Android 5.0 Lollipop";
            case 22: return "Android 5.1 Lollipop";
            case 23: return "Android 6.0 Marshmallow";
            case 24: return "Android 7.0 Nougat";
            case 25: return "Android 7.1 Nougat";
            case 26: return "Android 8.0 Oreo";
            case 27: return "Android 8.1 Oreo";
            case 28: return "Android 9 Pie";
            case 29: return "Android 10";
            case 30: return "Android 11";
            case 31: return "Android 12";
            case 32: return "Android 12L";
            case 33: return "Android 13";
            case 34: return "Android 14";
            case 35: return "Android 15";
            case 36: return "Android 16";
            case 37: return "Android 17";
            default: return "Android API " + sdk;
        }
    }

    public static String shortName(int sdk) {
        switch (sdk) {
            case 19: return "Android 4.4";
            case 20: return "Android 4.4W";
            case 21: return "Android 5.0";
            case 22: return "Android 5.1";
            case 23: return "Android 6.0";
            case 24: return "Android 7.0";
            case 25: return "Android 7.1";
            case 26: return "Android 8.0";
            case 27: return "Android 8.1";
            case 28: return "Android 9";
            case 29: return "Android 10";
            case 30: return "Android 11";
            case 31: return "Android 12";
            case 32: return "Android 12L";
            case 33: return "Android 13";
            case 34: return "Android 14";
            case 35: return "Android 15";
            case 36: return "Android 16";
            case 37: return "Android 17";
            default: return "Android API " + sdk;
        }
    }
}
