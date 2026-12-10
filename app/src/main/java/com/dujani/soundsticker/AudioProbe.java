package com.dujani.soundsticker;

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

    private AudioProbe() {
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
            return realMs + 250L >= durationMs;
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
