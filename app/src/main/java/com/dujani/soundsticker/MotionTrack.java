/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Seguimiento manual de encuadre mediante fotogramas clave.
 *
 * Cada clave guarda el centro y el zoom de un instante del vídeo de origen.
 * Entre dos claves el encuadre se interpola linealmente; antes de la primera y
 * después de la última se mantiene el valor de la clave más cercana. El tiempo
 * se expresa en milisegundos del vídeo original, no del clip exportado.
 */
public final class MotionTrack {

    public static final class Keyframe {
        public final long timeMs;
        public final CropSettings crop;

        public Keyframe(long timeMs, CropSettings crop) {
            this.timeMs = Math.max(0, timeMs);
            this.crop = crop == null ? CropSettings.center() : crop.copy();
        }
    }

    private final List<Keyframe> keyframes = new ArrayList<>();
    private static final Comparator<Keyframe> ORDER =
            (a, b) -> Long.compare(a.timeMs, b.timeMs);

    public MotionTrack() {
    }

    public MotionTrack(MotionTrack other) {
        if (other != null) {
            for (Keyframe keyframe : other.keyframes) {
                keyframes.add(new Keyframe(keyframe.timeMs, keyframe.crop));
            }
        }
    }

    public boolean isEmpty() {
        return keyframes.isEmpty();
    }

    public int size() {
        return keyframes.size();
    }

    public List<Keyframe> keyframes() {
        return Collections.unmodifiableList(new ArrayList<>(keyframes));
    }

    public long firstTimeMs() {
        return keyframes.isEmpty() ? 0 : keyframes.get(0).timeMs;
    }

    public long lastTimeMs() {
        return keyframes.isEmpty() ? 0 : keyframes.get(keyframes.size() - 1).timeMs;
    }

    /** Inserta o reemplaza la clave de ese instante (tolerancia de 1 ms). */
    public void put(long timeMs, CropSettings crop) {
        long time = Math.max(0, timeMs);
        CropSettings value = crop == null ? CropSettings.center() : crop.copy();
        for (int i = 0; i < keyframes.size(); i++) {
            if (Math.abs(keyframes.get(i).timeMs - time) <= 1L) {
                keyframes.set(i, new Keyframe(time, value));
                return;
            }
        }
        keyframes.add(new Keyframe(time, value));
        keyframes.sort(ORDER);
    }

    /**
     * Índice del encuadre del segundo actual: el más cercano dentro
     * de ±1 s. El deslizador de posición casi nunca cae en el
     * milisegundo exacto en que se guardó el encuadre, así que
     * «− ENCUADRE» debe quitar el de ese segundo, no exigir el ms.
     */
    private int indiceDelSegundo(long timeMs) {
        int mejor = -1;
        long mejorDistancia = Long.MAX_VALUE;
        for (int i = 0; i < keyframes.size(); i++) {
            long distancia = Math.abs(keyframes.get(i).timeMs - timeMs);
            if (distancia < mejorDistancia) {
                mejorDistancia = distancia;
                mejor = i;
            }
        }
        return mejorDistancia <= 1000L ? mejor : -1;
    }

    /** ¿Existe encuadre en ese segundo (±1 s)? */
    public boolean tieneClave(long timeMs) {
        return indiceDelSegundo(timeMs) >= 0;
    }

    /** Elimina el encuadre del segundo actual. True si existía. */
    public boolean remove(long timeMs) {
        int indice = indiceDelSegundo(timeMs);
        if (indice < 0) return false;
        keyframes.remove(indice);
        return true;
    }

    /** Elimina todas las claves. */
    public void clear() {
        keyframes.clear();
    }

    /**
     * Encuadre en un instante. Sin claves devuelve el centro; con una sola
     * clave devuelve esa clave durante todo el vídeo.
     */
    public CropSettings cropAt(long timeMs) {
        if (keyframes.isEmpty()) return CropSettings.center();
        if (keyframes.size() == 1) return keyframes.get(0).crop.copy();

        Keyframe before = keyframes.get(0);
        Keyframe after = keyframes.get(keyframes.size() - 1);
        if (timeMs <= before.timeMs) return before.crop.copy();
        if (timeMs >= after.timeMs) return after.crop.copy();

        for (int i = 1; i < keyframes.size(); i++) {
            after = keyframes.get(i);
            if (timeMs <= after.timeMs) {
                before = keyframes.get(i - 1);
                break;
            }
        }
        long span = Math.max(1L, after.timeMs - before.timeMs);
        float amount = Math.max(0f, Math.min(1f,
                (timeMs - before.timeMs) / (float) span));
        return new CropSettings(
                lerp(before.crop.centerX, after.crop.centerX, amount),
                lerp(before.crop.centerY, after.crop.centerY, amount),
                lerp(before.crop.zoom, after.crop.zoom, amount));
    }

    /** Texto compacto para la evidencia del panel. */
    public String summary() {
        if (keyframes.isEmpty()) return "sin fotogramas clave";
        StringBuilder text = new StringBuilder();
        for (Keyframe keyframe : keyframes) {
            if (text.length() > 0) text.append(" · ");
            text.append(formatSeconds(keyframe.timeMs)).append("s");
        }
        return keyframes.size() + " clave(s): " + text;
    }

    public static String formatSeconds(long timeMs) {
        return String.format(java.util.Locale.US, "%.1f", Math.max(0, timeMs) / 1000f);
    }

    private static float lerp(float from, float to, float amount) {
        return from + (to - from) * amount;
    }
}
