/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * Comprobaciones reales de audio para el pipeline de sound stickers.
 *
 * No basta con que el archivo exista: se abre con el decodificador de Android
 * para confirmar que contiene una pista de audio y para leer su duración
 * efectiva. Es el equivalente local de `ffprobe` que usa la terminal.
 */
public final class AudioProbe {

    public static final class Info {
        public boolean tieneAudio;
        public String codec;
        public int sampleRate;
        public int channels;
        public long durationMs;
        public String error;
    }

    /** Resultado de decodificar el archivo completo a PCM. */
    public static final class Decoded {
        public boolean ok;
        public long samples;
        public double rmsDbfs = -120.0;
        public int peak;
        public double[] windowRmsDbfs = new double[0];
        public String error = "";
    }

    private AudioProbe() {
    }

    /**
     * Decodifica el audio completo (no solo recorre timestamps) y mide
     * muestras, RMS total y por ventanas de 500 ms. Es la puerta que
     * detecta un Ogg estructuralmente válido pero mudo o truncado.
     */
    public static Decoded decodificarCompleto(File file) {
        Decoded out = new Decoded();
        if (file == null || !file.isFile() || file.length() <= 0) {
            out.error = "archivo vacío";
            return out;
        }
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    format = f;
                    break;
                }
            }
            if (track < 0) {
                out.error = "sin pista de audio";
                return out;
            }
            extractor.selectTrack(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            int rate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 48_000;
            int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(format, null, null, 0);
            decoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int encoding = android.media.AudioFormat.ENCODING_PCM_16BIT;
            boolean inputDone = false;
            boolean outputDone = false;
            long deadline = System.currentTimeMillis() + 60_000L;
            // Acumuladores primitivos: antes cada muestra hacía get/set con
            // boxing sobre listas (240k-1,44M operaciones por decodificación).
            double[] windowSums = new double[64];
            long[] windowCounts = new long[64];
            int windowTotal = 0;
            double sumSquares = 0;
            long totalFrames = 0;
            int peak = 0;
            while (!outputDone) {
                if (System.currentTimeMillis() > deadline) {
                    out.error = "decodificación sin terminar en 60 s";
                    return out;
                }
                if (!inputDone) {
                    int inIndex = decoder.dequeueInputBuffer(10_000);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(inIndex);
                        int size = buffer == null ? -1
                                : extractor.readSampleData(buffer, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size,
                                    Math.max(0L, extractor.getSampleTime()), 0);
                            extractor.advance();
                        }
                    }
                }
                int outIndex = decoder.dequeueOutputBuffer(info, 10_000);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat = decoder.getOutputFormat();
                    if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        int value = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (value > 0) rate = value;
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        int value = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (value > 0) channels = value;
                    }
                    continue;
                }
                if (outIndex >= 0) {
                    boolean eos = (info.flags
                            & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0) {
                        ByteBuffer buffer = decoder.getOutputBuffer(outIndex);
                        if (buffer != null) {
                            buffer.position(info.offset);
                            buffer.limit(info.offset + info.size);
                            int ch = Math.max(1, channels);
                            int windowFrames = Math.max(1, rate / 2);
                            if (encoding
                                    == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
                                java.nio.FloatBuffer fb = buffer.asFloatBuffer();
                                while (fb.remaining() >= ch) {
                                    float sum = 0f;
                                    for (int c = 0; c < ch; c++) sum += fb.get();
                                    int value = Math.round(sum / ch * 32767f);
                                    peak = Math.max(peak, Math.abs(value));
                                    sumSquares += (double) value * value;
                                    int w = (int) (totalFrames / windowFrames);
                                    if (w >= windowSums.length) {
                                        int nuevoTamano = Math.max(w + 1,
                                                windowSums.length * 2);
                                        windowSums = java.util.Arrays.copyOf(
                                                windowSums, nuevoTamano);
                                        windowCounts = java.util.Arrays.copyOf(
                                                windowCounts, nuevoTamano);
                                    }
                                    if (w + 1 > windowTotal) {
                                        windowTotal = w + 1;
                                    }
                                    windowSums[w] += (double) value * value;
                                    windowCounts[w]++;
                                    totalFrames++;
                                }
                            } else {
                                java.nio.ShortBuffer sb = buffer.asShortBuffer();
                                while (sb.remaining() >= ch) {
                                    int sum = 0;
                                    for (int c = 0; c < ch; c++) sum += sb.get();
                                    int value = sum / ch;
                                    peak = Math.max(peak, Math.abs(value));
                                    sumSquares += (double) value * value;
                                    int w = (int) (totalFrames / windowFrames);
                                    if (w >= windowSums.length) {
                                        int nuevoTamano = Math.max(w + 1,
                                                windowSums.length * 2);
                                        windowSums = java.util.Arrays.copyOf(
                                                windowSums, nuevoTamano);
                                        windowCounts = java.util.Arrays.copyOf(
                                                windowCounts, nuevoTamano);
                                    }
                                    if (w + 1 > windowTotal) {
                                        windowTotal = w + 1;
                                    }
                                    windowSums[w] += (double) value * value;
                                    windowCounts[w]++;
                                    totalFrames++;
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false);
                    if (eos) outputDone = true;
                }
            }
            out.samples = rate > 0 ? totalFrames * 48_000L / rate : totalFrames;
            out.peak = peak;
            double rms = totalFrames == 0 ? 0 : Math.sqrt(sumSquares / totalFrames);
            out.rmsDbfs = rms <= 0 ? -120.0 : 20.0 * Math.log10(rms / 32768.0);
            out.windowRmsDbfs = new double[windowTotal];
            for (int i = 0; i < windowTotal; i++) {
                long count = windowCounts[i];
                double wrms = count == 0 ? 0
                        : Math.sqrt(windowSums[i] / count);
                out.windowRmsDbfs[i] = wrms <= 0 ? -120.0
                        : 20.0 * Math.log10(wrms / 32768.0);
            }
            out.ok = totalFrames > 0;
            if (!out.ok) out.error = "sin muestras decodificadas";
            return out;
        } catch (Exception e) {
            out.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return out;
        } finally {
            if (decoder != null) {
                try { decoder.stop(); } catch (Exception ignored) { }
                try { decoder.release(); } catch (Exception ignored) { }
            }
            try { extractor.release(); } catch (Exception ignored) { }
        }
    }

    /** Inspecciona el contenedor con MediaExtractor (códec, canales, frecuencia). */
    public static Info inspeccionar(File file) {
        Info info = new Info();
        if (file == null || !file.isFile() || file.length() <= 0) {
            info.error = "El archivo de audio no existe o está vacío";
            return info;
        }
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                info.tieneAudio = true;
                info.codec = mime;
                info.sampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                        ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
                info.channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                        ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    info.durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L;
                }
                break;
            }
            if (!info.tieneAudio) info.error = "No contiene una pista de audio";
        } catch (Exception e) {
            info.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        } finally {
            try {
                extractor.release();
            } catch (Exception ignored) {
            }
        }
        if (info.tieneAudio && info.durationMs <= 0) {
            info.durationMs = duracionMs(file);
        }
        return info;
    }

    /** Duración efectiva reproducida; devuelve 0 si el decodificador no la expone. */
    public static long duracionMs(File file) {
        if (file == null || !file.isFile()) return 0L;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String value = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (value != null) return Math.max(0L, Long.parseLong(value));
        } catch (Exception ignored) {
            // Se intenta el reproductor como segunda vía.
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        MediaPlayer player = new MediaPlayer();
        try {
            player.setDataSource(file.getAbsolutePath());
            player.prepare();
            return Math.max(0L, player.getDuration());
        } catch (Exception ignored) {
            return 0L;
        } finally {
            try {
                player.release();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Recorre todos los paquetes del audio y confirma que el último timestamp
     * cubre la duración esperada. Detecta Ogg truncados que el contenedor
     * todavía abre pero que terminan antes de tiempo.
     */
    public static boolean recorreCompleto(File file, long durationMs) {
        if (file == null || !file.isFile() || file.length() <= 0) return false;
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            int track = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i)
                        .getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    break;
                }
            }
            if (track < 0) return false;
            extractor.selectTrack(track);
            ByteBuffer buffer = ByteBuffer.allocateDirect(64 * 1024);
            long ultimoUs = -1L;
            while (true) {
                int size = extractor.readSampleData(buffer, 0);
                if (size < 0) break;
                ultimoUs = extractor.getSampleTime();
                if (!extractor.advance()) break;
            }
            if (ultimoUs < 0) return false;
            long realMs = ultimoUs / 1000L;
            if (durationMs <= 0) return realMs > 0;
            return realMs + 60L >= durationMs;
        } catch (Exception e) {
            return false;
        } finally {
            try {
                extractor.release();
            } catch (Exception ignored) {
            }
        }
    }
}
