/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

/**
 * Ensamblador PCM mono 48 kHz por línea de tiempo.
 *
 * Cada buffer decodificado se coloca en la posición que marca su PTS
 * relativo al inicio del segmento, no en orden de llegada. Así un hueco
 * real queda como silencio localizado, un solape se recorta sobrescribiendo
 * su posición y un PTS no monótono no desplaza ni comprime el resto del
 * audio. El conteo de muestras sin cubrir permite fallar en vez de rellenar
 * con silencio inventado (la causa de stickers mudos con duración perfecta).
 */
final class PcmTimeline {

    static final int RATE = 48_000;

    private final short[] samples;
    private final boolean[] filled;
    private int filledCount;

    PcmTimeline(int targetSamples) {
        int target = Math.max(1, targetSamples);
        samples = new short[target];
        filled = new boolean[target];
    }

    int length() {
        return samples.length;
    }

    int missingSamples() {
        return samples.length - filledCount;
    }

    /** Muestras sin cubrir en [desde, hasta): valida el tramo que se repite. */
    int missingInRange(int desde, int hasta) {
        int falta = 0;
        int fin = Math.min(hasta, samples.length);
        for (int i = Math.max(0, desde); i < fin; i++) {
            if (!filled[i]) falta++;
        }
        return falta;
    }

    long missingMs() {
        return missingSamples() * 1000L / RATE;
    }

    short[] samples() {
        return samples;
    }

    /** Añade PCM mono flotante (-1..1) cuyo primer sample está en startUs. */
    void addFloat(float[] mono, int count, int srcRate, long startUs) {
        if (mono == null || count <= 0 || srcRate <= 0) return;
        int outCount = (int) Math.round(count * (double) RATE / srcRate);
        long outStart = Math.round(startUs * (double) RATE / 1_000_000.0);
        double step = srcRate / (double) RATE;
        for (int i = 0; i < outCount; i++) {
            long pos = outStart + i;
            if (pos < 0) continue;
            if (pos >= samples.length) break;
            double srcPos = i * step;
            int index = (int) srcPos;
            double frac = srcPos - index;
            float a = mono[Math.min(index, count - 1)];
            float b = mono[Math.min(index + 1, count - 1)];
            float value = (float) (a + (b - a) * frac);
            if (value > 1f) value = 1f;
            if (value < -1f) value = -1f;
            put((int) pos, (short) Math.round(value * 32767f));
        }
    }

    /** Añade PCM mono 16-bit cuyo primer sample está en startUs. */
    void addShort(short[] mono, int offset, int count, int srcRate, long startUs) {
        if (mono == null || count <= 0 || srcRate <= 0) return;
        int outCount = (int) Math.round(count * (double) RATE / srcRate);
        long outStart = Math.round(startUs * (double) RATE / 1_000_000.0);
        double step = srcRate / (double) RATE;
        for (int i = 0; i < outCount; i++) {
            long pos = outStart + i;
            if (pos < 0) continue;
            if (pos >= samples.length) break;
            double srcPos = i * step;
            int index = (int) srcPos;
            double frac = srcPos - index;
            int a = mono[offset + Math.min(index, count - 1)];
            int b = mono[offset + Math.min(index + 1, count - 1)];
            put((int) pos, (short) Math.round(a + (b - a) * frac));
        }
    }

    private void put(int pos, short value) {
        if (!filled[pos]) {
            filled[pos] = true;
            filledCount++;
        }
        samples[pos] = value;
    }

    double rmsDbfs() {
        return rmsDbfs(0, samples.length);
    }

    double rmsDbfs(int from, int to) {
        int start = Math.max(0, from);
        int end = Math.min(samples.length, to);
        if (end <= start) return -120.0;
        double sum = 0;
        for (int i = start; i < end; i++) {
            sum += (double) samples[i] * samples[i];
        }
        double rms = Math.sqrt(sum / (end - start));
        return rms <= 0 ? -120.0 : 20.0 * Math.log10(rms / 32768.0);
    }

    int peak() {
        int peak = 0;
        for (short v : samples) peak = Math.max(peak, Math.abs((int) v));
        return peak;
    }

    /** RMS por ventanas (p. ej. 250 ms) para detectar silencio parcial. */
    double[] windowRmsDbfs(int windowMs) {
        int window = Math.max(1, RATE * windowMs / 1000);
        int count = (samples.length + window - 1) / window;
        double[] out = new double[count];
        for (int i = 0; i < count; i++) {
            out[i] = rmsDbfs(i * window, Math.min(samples.length, (i + 1) * window));
        }
        return out;
    }
}
