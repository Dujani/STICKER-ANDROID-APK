package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Extrae fotogramas de un vídeo y los recorta en cuadrado para elegir sticker. */
public final class FrameExtractor {

    public static final class Frame {
        public final long timeMs;
        public final Bitmap bitmap;

        Frame(long timeMs, Bitmap bitmap) {
            this.timeMs = timeMs;
            this.bitmap = bitmap;
        }
    }

    private FrameExtractor() {
    }

    public static List<Frame> extract(Context context, Uri uri, int count, int size)
            throws IOException {
        return extract(context, uri, count, size, (Map<Long, CropSettings>) null);
    }

    public static List<Frame> extract(Context context, Uri uri, int count, int size,
                                      Map<Long, CropSettings> crops)
            throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            long duration = durationMs(retriever);
            if (duration <= 0) duration = 1000;
            List<Frame> frames = new ArrayList<>();
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            for (int i = 0; i < count; i++) {
                long timeMs = (long) ((i + 0.5) * duration / count);
                Bitmap source = retriever.getFrameAtTime(timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST);
                if (source == null) continue;
                CropSettings crop = crops == null ? null : crops.get(timeMs);
                Bitmap square = square(source, size, paint, crop);
                if (square != source) source.recycle();
                frames.add(new Frame(timeMs, square));
            }
            if (frames.isEmpty()) {
                throw new IOException("No se pudo extraer ningún fotograma");
            }
            return frames;
        } catch (RuntimeException e) {
            throw new IOException("No se pudieron extraer fotogramas: " + e.getMessage(), e);
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Extrae fotogramas aplicando la transformación compartida: ajuste
     * propio del fotograma o, si no tiene, el del vídeo en ese instante.
     */
    public static List<Frame> extract(Context context, Uri uri, int count, int size,
                                      StickerTransformConfig transform)
            throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            long duration = durationMs(retriever);
            if (duration <= 0) duration = 1000;
            List<Long> times = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                times.add((long) ((i + 0.5) * duration / count));
            }
            Map<Long, CropSettings> crops = transform == null
                    ? null : transform.cropsFotogramas(times);
            return extractAt(context, uri, times, size, crops);
        } catch (RuntimeException e) {
            throw new IOException("No se pudieron extraer fotogramas: "
                    + e.getMessage(), e);
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    public static Bitmap frameAt(Context context, Uri uri, long timeMs, int size)
            throws IOException {
        return frameAt(context, uri, timeMs, size, null);
    }

    /**
     * Extrae varios fotogramas reutilizando un único
     * {@link MediaMetadataRetriever}. Evita abrir y cerrar el contenedor una vez
     * por fotograma, que era el mayor coste al crear packs de imágenes.
     *
     * Devuelve solo los fotogramas disponibles, en el mismo orden solicitado.
     */
    public static List<Frame> extractAt(Context context, Uri uri, List<Long> timesMs,
                                        int size, Map<Long, CropSettings> crops)
            throws IOException {
        if (timesMs == null || timesMs.isEmpty()) {
            throw new IOException("No hay fotogramas seleccionados");
        }
        // Extraccion en paralelo acotado con un retriever por hilo
        // (no es seguro compartirlo): buscar/decodificar cada
        // fotograma era secuencial y dominaba el pack estatico.
        // El orden solicitado se conserva por indice.
        int total = timesMs.size();
        Frame[] porIndice = new Frame[total];
        int hilos = Math.max(1, Math.min(3, total));
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(hilos);
        try {
            java.util.List<java.util.concurrent.Future<?>> futuros =
                    new ArrayList<>();
            for (int i = 0; i < total; i++) {
                final int indice = i;
                final long timeMs = timesMs.get(i);
                futuros.add(pool.submit(() -> {
                    MediaMetadataRetriever retriever =
                            new MediaMetadataRetriever();
                    try {
                        retriever.setDataSource(context, uri);
                        Bitmap source = retriever.getFrameAtTime(
                                timeMs * 1000L,
                                MediaMetadataRetriever.OPTION_CLOSEST);
                        if (source == null) return null;
                        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG
                                | Paint.ANTI_ALIAS_FLAG);
                        CropSettings crop = crops == null
                                ? null : crops.get(timeMs);
                        Bitmap square = square(source, size, paint, crop);
                        if (square != source) source.recycle();
                        porIndice[indice] = new Frame(timeMs, square);
                        return null;
                    } finally {
                        try {
                            retriever.release();
                        } catch (Exception ignored) {
                        }
                    }
                }));
            }
            for (java.util.concurrent.Future<?> futuro : futuros) {
                try {
                    futuro.get();
                } catch (Exception e) {
                    Throwable causa = e.getCause() == null ? e : e.getCause();
                    throw new IOException("No se pudieron extraer fotogramas: "
                            + causa.getMessage(), causa);
                }
            }
        } finally {
            pool.shutdown();
        }
        List<Frame> frames = new ArrayList<>();
        for (Frame frame : porIndice) {
            if (frame != null) frames.add(frame);
        }
        if (frames.isEmpty()) {
            throw new IOException("No se pudo extraer ningún fotograma");
        }
        return frames;
    }

    public static Bitmap frameAt(Context context, Uri uri, long timeMs, int size,
                                 CropSettings crop)
            throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            Bitmap source = retriever.getFrameAtTime(timeMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST);
            if (source == null) throw new IOException("Fotograma no disponible");
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            Bitmap square = square(source, size, paint, crop);
            if (square != source) source.recycle();
            return square;
        } catch (RuntimeException e) {
            throw new IOException("No se pudo extraer el fotograma: " + e.getMessage(), e);
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    /** Fotograma completo (sin recortar), reducido para el editor de centrado. */
    public static Bitmap rawFrameAt(Context context, Uri uri, long timeMs, int maxSize)
            throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            Bitmap source = retriever.getFrameAtTime(timeMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST);
            if (source == null) throw new IOException("Fotograma no disponible");
            int max = Math.max(source.getWidth(), source.getHeight());
            if (max <= maxSize) return source;
            float scale = maxSize / (float) max;
            Bitmap scaled = Bitmap.createScaledBitmap(source,
                    Math.max(1, Math.round(source.getWidth() * scale)),
                    Math.max(1, Math.round(source.getHeight() * scale)), true);
            if (scaled != source) source.recycle();
            return scaled;
        } catch (RuntimeException e) {
            throw new IOException("No se pudo extraer el fotograma: " + e.getMessage(), e);
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    public static long durationMs(Context context, Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            return durationMs(retriever);
        } catch (Exception e) {
            return 0;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static long durationMs(MediaMetadataRetriever retriever) {
        String value = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        if (value == null) return 0;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Bitmap square(Bitmap source, int size, Paint paint,
                                 CropSettings crop) {
        Rect src;
        if (crop == null || crop.isDefault()) {
            int side = Math.min(source.getWidth(), source.getHeight());
            int left = (source.getWidth() - side) / 2;
            int top = (source.getHeight() - side) / 2;
            src = new Rect(left, top, left + side, top + side);
        } else {
            src = crop.sourceRect(source.getWidth(), source.getHeight());
        }
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawBitmap(source, src, new Rect(0, 0, size, size), paint);
        return out;
    }
}
