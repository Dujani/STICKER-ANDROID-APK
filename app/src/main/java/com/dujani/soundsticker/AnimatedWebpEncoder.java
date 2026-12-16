/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Convierte un MP4 ya recortado (512×512) en un WebP animado real apto para
 * WhatsApp: VP8 por frame + contenedor RIFF/WebP con chunks VP8X, ANIM y ANMF.
 * No usa fotogramas sueltos ni necesita librerías nativas.
 */
public final class AnimatedWebpEncoder {

    public static final int SIZE = 512;
    public static final int FPS = 15;
    public static final int FRAME_DURATION_MS = 1000 / FPS;
    private static final long FRAME_US = 1_000_000L / FPS;
    // Límite duro de WhatsApp para animado: 499 KiB (510 976 B). Se usa todo
    // el presupuesto disponible para conservar la máxima calidad posible.
    public static final int MAX_BYTES = 510_976;
    private static final int BITRATE = 240_000;

    /**
     * Escalera de bitrates que aprovecha todo el presupuesto de WhatsApp
     * (500 KB por sticker). Antes se empezaba siempre en 400 kbps, así que un
     * sticker de 5 s podía usar solo ~250 KB y perdía detalle. Ahora se parte
     * del bitrate que llenaría el 95 % del límite y se baja un 25 % por intento.
     */
    public static int[] qualityBitrateLadder(long durationUs) {
        double seconds = Math.max(0.3, Math.min(30.0, durationUs / 1_000_000.0));
        int budgetBits = (int) (MAX_BYTES * 8 * 0.95);
        int start = (int) Math.min(1_200_000, budgetBits / seconds);
        start = Math.max(30_000, (start / 10_000) * 10_000);
        int[] ladder = new int[9];
        int count = 0;
        int bitrate = start;
        while (count < ladder.length - 1 && bitrate > 40_000) {
            ladder[count++] = bitrate;
            int next = (int) (bitrate * 0.75);
            next = (next / 10_000) * 10_000;
            if (next >= bitrate) next = bitrate - 10_000;
            bitrate = next;
        }
        ladder[count++] = 30_000;
        int[] result = new int[count];
        System.arraycopy(ladder, 0, result, 0, count);
        return result;
    }

    public interface Listener {
        void onProgress(int percent, String stage);
    }

    /**
     * Parámetros del optimizador adaptativo (punto 9.3). Permiten bajar de
     * nivel sin cambiar el resto del flujo: primero codificación, después
     * paleta, FPS, cuadros diferenciales y resolución interna.
     */
    public static final class EncodeOptions {
        public int fps = FPS;
        public int scale = SIZE;
        public int paletteBits = 8;
        public boolean dropSimilarFrames = false;
        public double similarThreshold = 2.5;
        public int bitrate = BITRATE;
        public int maxBytes = MAX_BYTES;
        public int sampleFrames = 0;
        public QualitySink qualitySink;
        /** Cache opcional de fotogramas extraidos (ver FrameCache). */
        public FrameCache cache;
        /**
         * Predictor opcional del bitrate inicial: recibe la complejidad
         * medida de los fotogramas crudos (diferencia media entre
         * consecutivos) antes de crear el codificador y devuelve el
         * bitrate a usar, o <= 0 para conservar {@link #bitrate}. Solo
         * lo usa el optimizador en el primer intento de cada nivel;
         * los reintentos ya ajustan por el tamaño real medido.
         */
        public BitratePredictor bitratePredictor;
        /** Complejidad medida en esta codificación (-1 si no se midió). */
        public double complejidadMedida = -1;
    }

    /** Ver {@link EncodeOptions#bitratePredictor}. */
    public interface BitratePredictor {
        int predecir(double complejidad, int fps, int escala, int paletaBits);
    }

    /**
     * Cache de fotogramas YUV ya extraidos de un segmento. El
     * optimizador prueba varios bitrates/perfiles sobre el mismo
     * tramo: antes cada intento volvia a buscar y decodificar cada
     * fotograma con el retriever (el coste dominante), aunque los
     * fotogramas fueran identicos. Con la cache, los intentos al
     * mismo FPS reutilizan los YUV exactos y solo se repite la
     * codificacion VP8. Presupuesto global de memoria acotado: si no
     * cabe, se trabaja sin cache como antes.
     */
    public static final class FrameCache {
        private static final java.util.concurrent.atomic.AtomicLong BYTES =
                new java.util.concurrent.atomic.AtomicLong();

        /**
         * Presupuesto global de fotogramas retenidos entre intentos.
         * Antes era fijo (128 MiB): con hasta 4 segmentos en paralelo
         * los crudos de 5/10/20/30 s lo llenaban y los procesados de
         * 2.65.94 no cabían casi nunca en tandas (medido: 4×5 s ya
         * suman 128,5 MiB solo en crudos+referencias). Ahora crece con
         * el montón real de la app, acotado entre 128 y 256 MiB y sin
         * pasar de un tercio del montón máximo.
         */
        static long presupuesto() {
            long maximo = Runtime.getRuntime().maxMemory();
            long tercio = maximo > 0 ? maximo / 3 : 0;
            return Math.max(128L * 1024 * 1024,
                    Math.min(256L * 1024 * 1024, tercio));
        }
        int fps = -1;
        List<byte[]> yuv;
        List<Long> iniciosUs;
        List<Bitmap> referencias;
        List<Float> posiciones;
        private long reservado = 0;
        // Fotogramas ya procesados (escala/paleta) del último perfil
        // probado: los reintentos de bitrate del mismo nivel no vuelven
        // a reescalar ni cuantizar (0,2-0,3 s de Java por intento en
        // 20/30 s medidos en Termux; con caché completa, ~2 ms). Solo
        // se guarda un perfil: al cambiar de nivel se sustituye. La
        // clave incluye FPS y número de fotogramas, no la identidad de
        // los crudos: así la caché actúa también cuando los crudos no
        // cupieron en el presupuesto (tandas en paralelo de 5/10/30 s)
        // y el reintento tuvo que re-extraerlos.
        List<byte[]> procesados;
        // Forma compacta (solo el plano reducido a la escala interna)
        // cuando la completa no cabe: ocupa el 14-77 % según la escala
        // (192→14 %, 320→39 %, 448→77 %) y al reutilizarla solo se
        // repite ampliar+cuantizar, no reducir. Salida byte a byte
        // idéntica a procesar el crudo.
        List<byte[]> compactos;
        int procFps = -1;
        int procCuenta = -1;
        int procEscala = -1;
        int procPaleta = -1;
        // Decisiones de cuadro diferencial del perfil cacheado: dependen
        // solo de los procesados y del umbral, no del bitrate.
        boolean[] repetidos;
        double umbralRepetidos = -1;
        private long reservadoProcesados = 0;
        /** Complejidad de los crudos (diferencia media); -1 sin medir. */
        double complejidad = -1;
        /** FPS al que se midió la complejidad; a otro FPS se remide. */
        int complejidadFps = -1;

        synchronized boolean reservar(long bytes) {
            // Solo se sueltan los crudos anteriores: los procesados y la
            // complejidad del perfil en curso sobreviven a una
            // re-extracción (si no, un segmento cuyos crudos no cupieron
            // perdía también su caché de procesados en cada reintento).
            liberarCrudosInterno();
            if (bytes <= 0 || bytes > presupuesto()) return false;
            // Iterativo, nunca recursivo: con varios segmentos en paralelo
            // compitiendo por el presupuesto global, cada CAS perdido antes
            // sumaba un marco de pila (reservar -> reservar -> ...) sin
            // cota, hasta agotar la pila del hilo («stack size 4109KB»).
            while (true) {
                long actual = BYTES.get();
                if (actual + bytes > presupuesto()) return false;
                if (BYTES.compareAndSet(actual, actual + bytes)) {
                    reservado = bytes;
                    return true;
                }
                // Otro segmento ganó la carrera: se reintenta en el bucle.
            }
        }

        /**
         * Reserva presupuesto para los procesados sin tocar la reserva
         * de los crudos. Si no cabe, no se cachean y se procesa en cada
         * intento como antes (nunca se aborta por la caché).
         */
        synchronized boolean reservarProcesados(long bytes) {
            liberarProcesadosInterno();
            if (bytes <= 0) return true;
            while (true) {
                long actual = BYTES.get();
                if (actual + bytes > presupuesto()) return false;
                if (BYTES.compareAndSet(actual, actual + bytes)) {
                    reservadoProcesados = bytes;
                    return true;
                }
            }
        }

        private void liberarProcesadosInterno() {
            if (reservadoProcesados > 0) {
                BYTES.addAndGet(-reservadoProcesados);
                reservadoProcesados = 0;
            }
            procesados = null;
            compactos = null;
            procFps = -1;
            procCuenta = -1;
            procEscala = -1;
            procPaleta = -1;
            repetidos = null;
            umbralRepetidos = -1;
        }

        /** ¿La clave guardada corresponde a este perfil exacto? */
        boolean claveProcesados(int fpsBuscado, int cuenta, int escala,
                                int paleta) {
            return procFps == fpsBuscado && procCuenta == cuenta
                    && procEscala == escala && procPaleta == paleta;
        }

        /** Fija la clave del perfil cuyos procesados se acaban de guardar. */
        synchronized void fijarClaveProcesados(int fpsNuevo, int cuenta,
                                               int escala, int paleta) {
            procFps = fpsNuevo;
            procCuenta = cuenta;
            procEscala = escala;
            procPaleta = paleta;
        }

        /** Bytes reservados ahora mismo en el presupuesto global. */
        static long bytesReservados() {
            return BYTES.get();
        }

        private void liberarCrudosInterno() {
            if (reservado > 0) {
                BYTES.addAndGet(-reservado);
                reservado = 0;
            }
            if (referencias != null) {
                for (Bitmap b : referencias) {
                    if (b != null && !b.isRecycled()) b.recycle();
                }
            }
            fps = -1;
            yuv = null;
            iniciosUs = null;
            referencias = null;
            posiciones = null;
        }

        private void liberarInterno() {
            liberarProcesadosInterno();
            complejidad = -1;
            complejidadFps = -1;
            liberarCrudosInterno();
        }

        public synchronized void liberar() {
            liberarInterno();
        }
    }

    /** Recibe pares de fotogramas (original y ya decodificado del WebP). */
    public interface QualitySink {
        void onPair(int indice, Bitmap referencia, Bitmap codificada);
    }

    private AnimatedWebpEncoder() {
    }

    /** @return duración real del WebP en milisegundos. */
    public static long encode(Context context, File source, long startUs, long endUs,
                              File outFile, Listener listener) throws IOException {
        return encode(context, source, startUs, endUs, outFile, BITRATE, listener);
    }

    public static long encode(Context context, File source, long startUs, long endUs,
                              File outFile, int bitrate, Listener listener) throws IOException {
        EncodeOptions options = new EncodeOptions();
        options.bitrate = bitrate;
        return encode(context, source, startUs, endUs, outFile, options, listener);
    }

    public static long encode(Context context, File source, long startUs, long endUs,
                              File outFile, EncodeOptions options, Listener listener)
            throws IOException {
        if (options == null) options = new EncodeOptions();
        final int fps = Math.max(1, Math.min(30, options.fps)); // 1 FPS: último recurso a 30 s
        if (fps <= 30) { // ruta retriever siempre: el decodificador se atasca
            // Ruta de fotogramas sueltos: el decodificador MediaCodec se
            // atasca de forma determinista en ciertos inicios de segmentos
            // largos (medido: fed=21 y sin salida durante 120 s a 30 s).
            // El retriever entrega cada fotograma sin ese atasco a cualquier FPS.
            return encodeConRetriever(source, startUs, endUs, outFile, options,
                    listener, fps);
        }
        final long frameUs = 1_000_000L / fps;
        final int frameDurationMs = Math.max(20, Math.round(1000f / fps));
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        try {
            extractor.setDataSource(source.getAbsolutePath());
            int track = -1;
            MediaFormat inputFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    track = i;
                    inputFormat = format;
                    break;
                }
            }
            if (track < 0 || inputFormat == null) {
                throw new IOException("El MP4 no tiene pista de vídeo");
            }
            extractor.selectTrack(track);
            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            }

            long durationUs = inputFormat.containsKey(MediaFormat.KEY_DURATION)
                    ? inputFormat.getLong(MediaFormat.KEY_DURATION) : endUs;
            if (endUs <= 0 || endUs > durationUs) endUs = durationUs;
            if (startUs < 0) startUs = 0;
            if (endUs - startUs < 200_000L) {
                throw new IOException("El fragmento es demasiado corto para animarlo");
            }

            String mime = inputFormat.getString(MediaFormat.KEY_MIME);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(inputFormat, null, null, 0);
            decoder.start();

            Vp8Encoder choice = findVp8Encoder();
            MediaFormat format = MediaFormat.createVideoFormat("video/x-vnd.on2.vp8",
                    SIZE, SIZE);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, choice.colorFormat);
            format.setInteger(MediaFormat.KEY_BIT_RATE, options.bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0);
            if (choice.vbr) {
                format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            } else if (choice.cbr) {
                format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            }
            encoder = MediaCodec.createByCodecName(choice.name);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            List<byte[]> frames = new ArrayList<>();
            List<Integer> frameDurations = new ArrayList<>();
            List<Long> frameStartsUs = new ArrayList<>();
            List<Bitmap> referencias = new ArrayList<>();
            List<Float> posiciones = new ArrayList<>();
            List<byte[]> anteriores = new ArrayList<>();
            int muestras = Math.max(0, Math.min(8, options.sampleFrames));
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            // BufferInfo separado para el codificador: compartirlo con el
            // decodificador pisaba flags/tamaño del fotograma en curso.
            MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            boolean segmentDone = false;
            long basePtsUs = Long.MIN_VALUE;
            long segmentDurationUs = endUs - startUs;
            long nextRelUs = 0;
            int fed = 0;
            int maxFrames = (int) (segmentDurationUs / frameUs) + 2;

            long limiteMs = System.currentTimeMillis() + 120_000L;
            while (!outputDone) {
                if (System.currentTimeMillis() > limiteMs) {
                    throw new IllegalStateException(
                            "Codificación sin terminar en 120 s fed=" + fed
                            + " inputDone=" + inputDone + " basePts=" + basePtsUs
                            + " nextRel=" + nextRelUs + " segDur=" + segmentDurationUs
                            + " sampleTime=" + extractor.getSampleTime()
                            + " startUs=" + startUs + " fps=" + fps);
                }
                if (!inputDone) {
                    int inIndex = decoder.dequeueInputBuffer(10_000);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(inIndex);
                        int size = buffer == null ? -1 : extractor.readSampleData(buffer, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size,
                                    extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }

                int outIndex = decoder.dequeueOutputBuffer(info, 10_000);
                if (outIndex >= 0) {
                    boolean bufferLiberadoPorImagen = false;
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0) {
                        long ptsUs = info.presentationTimeUs;
                        // Sincronía con el audio: el tiempo relativo es
                        // PTS-INICIO del segmento. Antes se restaba el PTS
                        // del primer fotograma (>= INICIO), desplazando la
                        // imagen respecto al audio, que sí empieza exacto
                        // en INICIO. Los fotogramas anteriores se descartan.
                        if (ptsUs >= startUs) {
                            if (basePtsUs == Long.MIN_VALUE) {
                                basePtsUs = startUs;
                            }
                            long relUs = ptsUs - startUs;
                            if (relUs >= segmentDurationUs) {
                                segmentDone = true;
                            } else if (fed < maxFrames && relUs >= nextRelUs) {
                                Image image = decoder.getOutputImage(outIndex);
                                if (image != null) {
                                    // Muestra de referencia para SSIM/MS-SSIM antes
                                    // de escalar o cuantizar el fotograma.
                                    if (muestras > 0 && options.qualitySink != null) {
                                        int siguiente = referencias.size();
                                        if (siguiente < muestras) {
                                            double objetivo = (siguiente + 0.5) / muestras;
                                            if (relUs >= objetivo * segmentDurationUs
                                                    || (siguiente == muestras - 1
                                                    && relUs >= segmentDurationUs * 0.9)) {
                                                referencias.add(toBitmap(image));
                                                posiciones.add((float) Math.min(0.999,
                                                        relUs / Math.max(1.0,
                                                                (double) segmentDurationUs)));
                                            }
                                        }
                                    }
                                    byte[] yuv = procesar(toYuv(image, choice.colorFormat),
                                            options);
                                    // Image.close() devuelve el búfer al códec:
                                    // releaseOutputBuffer después es ilegal
                                    // («Invalid to call at Released state»,
                                    // medido intermitente a 30 s).
                                    image.close();
                                    bufferLiberadoPorImagen = true;
                                    boolean repetido = false;
                                    if (options.dropSimilarFrames && !anteriores.isEmpty()) {
                                        double diferencia = diferenciaMedia(
                                                anteriores.get(anteriores.size() - 1), yuv);
                                        repetido = diferencia < options.similarThreshold;
                                    }
                                    if (!repetido) {
                                        feedEncoder(encoder, yuv, relUs, encInfo);
                                        drainEncoder(encoder, frames, encInfo);
                                        // La duración de cada fotograma sale de
                                        // su marca real, no de 1000/fps fijo: con
                                        // origen a menos FPS que el objetivo
                                        // (p. ej. 12→15) la animación quedaba
                                        // ~20 % más corta y el audio se cortaba.
                                        frameStartsUs.add(relUs);
                                        frameDurations.add(frameDurationMs);
                                        if (anteriores.size() >= 2) anteriores.remove(0);
                                        anteriores.add(yuv);
                                    }
                                    fed++;
                                    while (nextRelUs <= relUs) nextRelUs += frameUs;
                                    if (listener != null) {
                                        int percent = (int) Math.min(96,
                                                relUs * 100 / Math.max(1, segmentDurationUs));
                                        listener.onProgress(percent,
                                                "Creando animación…");
                                    }
                                }
                            }
                        }
                    }
                    if (!bufferLiberadoPorImagen) {
                        decoder.releaseOutputBuffer(outIndex, false);
                    }
                    if (eos) outputDone = true;
                    if (segmentDone) break;
                }
            }

            int inIndex;
            while ((inIndex = encoder.dequeueInputBuffer(10_000)) < 0) {
                if (System.currentTimeMillis() > limiteMs
                        || Thread.currentThread().isInterrupted()) {
                    throw new IllegalStateException(
                            "Codificador VP8 sin búfer libre en plazo");
                }
                drainEncoder(encoder, frames, encInfo);
            }
            encoder.queueInputBuffer(inIndex, 0, 0, segmentDurationUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            while (!drainEncooderUntilEos(encoder, frames, encInfo)) {
                if (System.currentTimeMillis() > limiteMs
                        || Thread.currentThread().isInterrupted()) {
                    throw new IllegalStateException(
                            "Codificador VP8 sin EOS en plazo");
                }
            }

            if (frames.isEmpty()) {
                throw new IOException("El codificador VP8 no generó ningún fotograma");
            }

            int[] duraciones = new int[frameDurations.size()];
            long objetivoMs = Math.round(segmentDurationUs / 1000.0);
            long fronteraAnterior = 0L;
            for (int i = 0; i < duraciones.length; i++) {
                long frontera = i + 1 < frameStartsUs.size()
                        ? Math.round(frameStartsUs.get(i + 1) / 1000.0)
                        : objetivoMs;
                duraciones[i] = (int) Math.max(1L,
                        Math.min(16_777_215L, frontera - fronteraAnterior));
                fronteraAnterior = frontera;
            }
            long durationMs = 0;
            for (int duracion : duraciones) durationMs += duracion;
            byte[] webp = WebpMuxer.build(frames, SIZE, duraciones);
            if (webp.length > options.maxBytes) {
                throw new IOException("El WebP animado ocupa " + webp.length
                        + " bytes y el objetivo es " + options.maxBytes);
            }
            try (FileOutputStream stream = new FileOutputStream(outFile)) {
                stream.write(webp);
            }
            if (options.qualitySink != null && !referencias.isEmpty() && !frames.isEmpty()) {
                for (int i = 0; i < referencias.size(); i++) {
                    int indice = Math.min(frames.size() - 1,
                            Math.max(0, Math.round(posiciones.get(i) * (frames.size() - 1))));
                    byte[] simple = WebpMuxer.buildStatic(frames.get(indice), SIZE);
                    Bitmap codificada = BitmapFactoryShim.decode(simple);
                    if (codificada != null) {
                        options.qualitySink.onPair(i, referencias.get(i), codificada);
                        codificada.recycle();
                    }
                }
            }
            if (listener != null) listener.onProgress(100, "WebP animado listo");
            return durationMs;
        } finally {
            if (decoder != null) {
                try {
                    decoder.stop();
                } catch (RuntimeException ignored) {
                }
                decoder.release();
            }
            if (encoder != null) {
                try {
                    encoder.stop();
                } catch (RuntimeException ignored) {
                }
                encoder.release();
            }
            extractor.release();
        }
    }


    private static long encodeConRetriever(File source, long startUs, long endUs,
                                           File outFile, EncodeOptions options,
                                           Listener listener, int fps)
            throws IOException {
        long segmentDurationUs = endUs - startUs;
        if (segmentDurationUs < 200_000L) {
            throw new IOException("El fragmento es demasiado corto para animarlo");
        }
        long frameUs = 1_000_000L / fps;
        Vp8Encoder choice = findVp8Encoder();
        MediaCodec encoder = null;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            List<byte[]> frames = new ArrayList<>();
            List<Long> frameStartsUs = new ArrayList<>();
            List<Bitmap> referencias = new ArrayList<>();
            List<Float> posiciones = new ArrayList<>();
            int muestras = Math.max(0, Math.min(8, options.sampleFrames));
            MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();
            byte[] anterior = null;
            int total = (int) Math.max(1, segmentDurationUs / frameUs);
            // Fotogramas crudos (YUV antes de procesar) y sus inicios:
            // de la cache si el intento anterior ya los extrajo a este
            // FPS, o extraidos ahora y guardados para los reintentos.
            List<byte[]> crudos;
            List<Long> iniciosCrudos;
            FrameCache cache = options.cache;
            if (cache != null && cache.fps == fps && cache.yuv != null) {
                crudos = cache.yuv;
                iniciosCrudos = cache.iniciosUs;
                if (muestras > 0 && options.qualitySink != null
                        && cache.referencias != null) {
                    for (Bitmap ref : cache.referencias) {
                        referencias.add(ref.copy(Bitmap.Config.ARGB_8888, false));
                    }
                    posiciones.addAll(cache.posiciones);
                }
            } else {
                retriever.setDataSource(source.getAbsolutePath());
                // Si el origen ya es cuadrado, el retriever decodifica
                // directo a 512x512 sin escalar despues.
                boolean cuadrado = false;
                try {
                    String aw = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                    String ah = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                    cuadrado = aw != null && aw.equals(ah);
                } catch (RuntimeException ignored) {
                }
                crudos = new ArrayList<>();
                iniciosCrudos = new ArrayList<>();
                List<Bitmap> refsExtraidas = new ArrayList<>();
                List<Float> posExtraidas = new ArrayList<>();
                for (int i = 0; i < total; i++) {
                    long relUs = i * frameUs;
                    Bitmap bmp = cuadrado
                            ? retriever.getScaledFrameAtTime(startUs + relUs,
                                    MediaMetadataRetriever.OPTION_CLOSEST, SIZE, SIZE)
                            : retriever.getFrameAtTime(startUs + relUs,
                                    MediaMetadataRetriever.OPTION_CLOSEST);
                    if (bmp == null) {
                        bmp = retriever.getFrameAtTime(startUs + relUs,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    }
                    if (bmp == null) continue;
                    Bitmap escalado = bmp.getWidth() == SIZE && bmp.getHeight() == SIZE
                            ? bmp : Bitmap.createScaledBitmap(bmp, SIZE, SIZE, true);
                    if (muestras > 0 && refsExtraidas.size() < muestras) {
                        double objetivo = (refsExtraidas.size() + 0.5) / muestras;
                        if (relUs >= objetivo * segmentDurationUs) {
                            refsExtraidas.add(escalado.copy(
                                    Bitmap.Config.ARGB_8888, false));
                            posExtraidas.add((float) Math.min(0.999,
                                    relUs / (double) segmentDurationUs));
                        }
                    }
                    crudos.add(bitmapToYuv(escalado, choice.colorFormat));
                    iniciosCrudos.add(relUs);
                    if (escalado != bmp) escalado.recycle();
                    bmp.recycle();
                    if (listener != null) {
                        listener.onProgress(
                                (int) Math.min(48, (i + 1) * 48 / total),
                                "Creando animación…");
                    }
                }
                if (cache != null) {
                    long bytes = 0;
                    for (byte[] f : crudos) bytes += f.length;
                    bytes += (long) refsExtraidas.size() * SIZE * SIZE * 4L;
                    if (cache.reservar(bytes)) {
                        cache.fps = fps;
                        cache.yuv = crudos;
                        cache.iniciosUs = iniciosCrudos;
                        cache.referencias = refsExtraidas;
                        cache.posiciones = posExtraidas;
                        if (muestras > 0 && options.qualitySink != null) {
                            for (Bitmap ref : refsExtraidas) {
                                referencias.add(ref.copy(
                                        Bitmap.Config.ARGB_8888, false));
                            }
                            posiciones.addAll(posExtraidas);
                        }
                    } else {
                        referencias.addAll(refsExtraidas);
                        posiciones.addAll(posExtraidas);
                    }
                } else {
                    referencias.addAll(refsExtraidas);
                    posiciones.addAll(posExtraidas);
                }
            }
            // Complejidad del material (diferencia media entre crudos
            // consecutivos, muestreada): se mide una vez por segmento y
            // FPS y queda en la caché para los demás niveles/intentos,
            // también si los crudos no cupieron en el presupuesto (antes
            // solo se guardaba con los crudos retenidos y en tandas en
            // paralelo se remedia en cada intento).
            double complejidad = cache != null
                    && cache.complejidadFps == fps
                    ? cache.complejidad : -1;
            if (complejidad < 0) {
                complejidad = medirComplejidad(crudos);
                if (cache != null) {
                    cache.complejidad = complejidad;
                    cache.complejidadFps = fps;
                }
            }
            options.complejidadMedida = complejidad;
            if (options.bitratePredictor != null) {
                int predicho = options.bitratePredictor.predecir(
                        complejidad, fps, options.scale, options.paletteBits);
                if (predicho > 0) options.bitrate = predicho;
            }
            // El codificador se crea ahora, ya con el bitrate predicho.
            MediaFormat format = MediaFormat.createVideoFormat(
                    "video/x-vnd.on2.vp8", SIZE, SIZE);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, choice.colorFormat);
            format.setInteger(MediaFormat.KEY_BIT_RATE, options.bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, Math.max(5, fps));
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0);
            if (choice.vbr) {
                format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            } else if (choice.cbr) {
                format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            }
            encoder = MediaCodec.createByCodecName(choice.name);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            // Procesados (escala/paleta) cacheados por perfil: un
            // reintento de bitrate del mismo nivel reutiliza los YUV ya
            // reescalados/cuantizados en vez de repetir procesar() por
            // fotograma, en 5/10/20/30 s por igual. La clave es
            // FPS+cuenta+escala+paleta del segmento (la caché es por
            // segmento), no que los crudos sigan retenidos: en tandas
            // en paralelo los crudos pueden no caber y aun así los
            // procesados —completos o en forma compacta reducida— sí.
            // Si nada cabe, se procesa como antes; la caché nunca
            // aborta la creación. El perfil identidad (512/8, niveles
            // iniciales de 5/10 s) no se cachea: procesar es un no-op
            // y guardar referencias a los crudos retenía decenas de
            // MiB sin contabilizar en el presupuesto.
            List<byte[]> procesados = null;
            boolean[] repetidosCache = null;
            boolean claveValida = cache != null && cache.claveProcesados(
                    fps, crudos.size(), options.scale, options.paletteBits);
            if (claveValida && options.dropSimilarFrames
                    && cache.repetidos != null
                    && cache.umbralRepetidos == options.similarThreshold
                    && cache.repetidos.length == crudos.size()) {
                repetidosCache = cache.repetidos;
            }
            if (claveValida && cache.procesados != null
                    && cache.procesados.size() == crudos.size()) {
                procesados = cache.procesados;
            } else if (claveValida && cache.compactos != null
                    && cache.compactos.size() == crudos.size()
                    && options.scale > 0 && options.scale < SIZE) {
                // Hit compacto: solo ampliar+cuantizar (salida idéntica).
                procesados = new ArrayList<>(crudos.size());
                for (byte[] compacto : cache.compactos) {
                    byte[] yuv = ampliar(compacto, options.scale);
                    if (options.paletteBits > 0
                            && options.paletteBits < 8) {
                        yuv = cuantizar(yuv, options.paletteBits);
                    }
                    procesados.add(yuv);
                }
            } else {
                procesados = new ArrayList<>(crudos.size());
                boolean conEscala = options.scale > 0
                        && options.scale < SIZE;
                List<byte[]> compactos = conEscala
                        ? new ArrayList<>(crudos.size()) : null;
                long bytesProcesados = 0;
                long bytesCompactos = 0;
                for (byte[] crudo : crudos) {
                    byte[] yuv;
                    if (conEscala) {
                        byte[] reducido = reducir(crudo, options.scale);
                        compactos.add(reducido);
                        bytesCompactos += reducido.length;
                        yuv = ampliar(reducido, options.scale);
                        if (options.paletteBits > 0
                                && options.paletteBits < 8) {
                            yuv = cuantizar(yuv, options.paletteBits);
                        }
                    } else {
                        yuv = procesar(crudo, options);
                    }
                    procesados.add(yuv);
                    if (yuv != crudo) bytesProcesados += yuv.length;
                }
                if (cache != null && bytesProcesados > 0) {
                    if (cache.reservarProcesados(bytesProcesados)) {
                        cache.procesados = procesados;
                        cache.compactos = null;
                        cache.fijarClaveProcesados(fps, crudos.size(),
                                options.scale, options.paletteBits);
                        cache.repetidos = null;
                        cache.umbralRepetidos = -1;
                    } else if (compactos != null
                            && cache.reservarProcesados(bytesCompactos)) {
                        // La forma completa no cupo (tandas en
                        // paralelo): la compacta sí y el reintento
                        // ahorra la reducción, que es ~la mitad del
                        // coste de procesar medido en Termux.
                        cache.procesados = null;
                        cache.compactos = compactos;
                        cache.fijarClaveProcesados(fps, crudos.size(),
                                options.scale, options.paletteBits);
                        cache.repetidos = null;
                        cache.umbralRepetidos = -1;
                    }
                }
            }
            boolean[] repetidosNuevos = options.dropSimilarFrames
                    && repetidosCache == null
                    ? new boolean[crudos.size()] : null;
            for (int i = 0; i < crudos.size(); i++) {
                long relUs = iniciosCrudos.get(i);
                byte[] yuv = procesados.get(i);
                boolean repetido;
                if (!options.dropSimilarFrames) {
                    repetido = false;
                } else if (repetidosCache != null) {
                    repetido = repetidosCache[i];
                } else {
                    repetido = anterior != null
                            && diferenciaMedia(anterior, yuv)
                                    < options.similarThreshold;
                    repetidosNuevos[i] = repetido;
                }
                if (!repetido) {
                    feedEncoder(encoder, yuv, relUs, encInfo);
                    drainEncoder(encoder, frames, encInfo);
                    frameStartsUs.add(relUs);
                    anterior = yuv;
                }
                if (listener != null) {
                    listener.onProgress(
                            48 + (int) Math.min(48, (i + 1) * 48
                                    / Math.max(1, crudos.size())),
                            "Creando animación…");
                }
            }
            if (repetidosNuevos != null && cache != null
                    && cache.claveProcesados(fps, crudos.size(),
                            options.scale, options.paletteBits)
                    && (cache.procesados != null
                            || cache.compactos != null)) {
                cache.repetidos = repetidosNuevos;
                cache.umbralRepetidos = options.similarThreshold;
            }
            int inIndex;
            long limiteMs = System.currentTimeMillis() + 60_000L;
            while ((inIndex = encoder.dequeueInputBuffer(10_000)) < 0) {
                if (System.currentTimeMillis() > limiteMs) {
                    throw new IllegalStateException(
                            "Codificador VP8 sin búfer libre en 60 s");
                }
                drainEncoder(encoder, frames, encInfo);
            }
            encoder.queueInputBuffer(inIndex, 0, 0, segmentDurationUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            long limiteEos = System.currentTimeMillis() + 60_000L;
            while (!drainEncooderUntilEos(encoder, frames, encInfo)) {
                if (System.currentTimeMillis() > limiteEos) {
                    throw new IllegalStateException(
                            "Codificador VP8 sin EOS en 60 s");
                }
            }
            if (frames.isEmpty()) {
                throw new IOException("El codificador VP8 no generó ningún fotograma");
            }
            int n = Math.min(frames.size(), frameStartsUs.size());
            // Duración exacta: fronteras acumuladas redondeadas a ms. El
            // truncamiento por fotograma acortaba el sticker (15 FPS:
            // 75 x 66 = 4950 ms en vez de 5000). Con fronteras la suma es
            // exactamente el segmento nominal a cualquier FPS y también
            // con fotogramas descartados por similitud.
            long objetivoMs = Math.round(segmentDurationUs / 1000.0);
            int[] duraciones = new int[n];
            long fronteraAnterior = 0L;
            for (int i = 0; i < n; i++) {
                long frontera = i + 1 < n
                        ? Math.round(frameStartsUs.get(i + 1) / 1000.0)
                        : objetivoMs;
                duraciones[i] = (int) Math.max(1L,
                        Math.min(16_777_215L, frontera - fronteraAnterior));
                fronteraAnterior = frontera;
            }
            long durationMs = 0;
            for (int d : duraciones) durationMs += d;
            byte[] webp = WebpMuxer.build(frames.subList(0, n), SIZE, duraciones);
            if (webp.length > options.maxBytes) {
                throw new IOException("El WebP animado ocupa " + webp.length
                        + " bytes y el objetivo es " + options.maxBytes);
            }
            try (FileOutputStream stream = new FileOutputStream(outFile)) {
                stream.write(webp);
            }
            if (options.qualitySink != null && !referencias.isEmpty()) {
                for (int i = 0; i < referencias.size(); i++) {
                    int indice = Math.min(n - 1, Math.max(0,
                            Math.round(posiciones.get(i) * (n - 1))));
                    byte[] simple = WebpMuxer.buildStatic(frames.get(indice), SIZE);
                    Bitmap codificada = BitmapFactoryShim.decode(simple);
                    if (codificada != null) {
                        options.qualitySink.onPair(i, referencias.get(i), codificada);
                        codificada.recycle();
                    }
                }
            }
            if (listener != null) listener.onProgress(100, "WebP animado listo");
            return durationMs;
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
            if (encoder != null) {
                try { encoder.stop(); } catch (RuntimeException ignored) { }
                encoder.release();
            }
        }
    }

    private static final ThreadLocal<int[]> PIXELES =
            ThreadLocal.withInitial(() -> new int[SIZE * SIZE]);

    private static byte[] bitmapToYuv(Bitmap bmp, int targetFormat) {
        // Bufer reutilizado por hilo: antes se asignaban 262144 enteros
        // por fotograma y por intento.
        int[] pixeles = PIXELES.get();
        bmp.getPixels(pixeles, 0, SIZE, 0, 0, SIZE, SIZE);
        int ySize = SIZE * SIZE;
        int uvSize = (SIZE / 2) * (SIZE / 2);
        byte[] out = new byte[ySize + uvSize * 2];
        boolean semi = targetFormat
                == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int px = pixeles[y * SIZE + x];
                int r = (px >> 16) & 0xFF;
                int g = (px >> 8) & 0xFF;
                int b = px & 0xFF;
                int yy = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                out[y * SIZE + x] = (byte) clamp(yy);
                if ((y & 1) == 0 && (x & 1) == 0) {
                    int uu = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                    int vv = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                    int idx = (y / 2) * (SIZE / 2) + (x / 2);
                    if (semi) {
                        out[ySize + idx * 2] = (byte) clamp(uu);
                        out[ySize + idx * 2 + 1] = (byte) clamp(vv);
                    } else {
                        out[ySize + idx] = (byte) clamp(uu);
                        out[ySize + uvSize + idx] = (byte) clamp(vv);
                    }
                }
            }
        }
        return out;
    }

    private static final class Vp8Encoder {
        String name;
        int colorFormat;
        boolean cbr;
        boolean vbr;
    }

    private static Vp8Encoder findVp8Encoder() throws IOException {
        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (!info.isEncoder()) continue;
            for (String type : info.getSupportedTypes()) {
                if (!"video/x-vnd.on2.vp8".equalsIgnoreCase(type)) continue;
                MediaCodecInfo.CodecCapabilities capabilities =
                        info.getCapabilitiesForType(type);
                int chosen = -1;
                for (int color : capabilities.colorFormats) {
                    if (color == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) {
                        chosen = color;
                        break;
                    }
                }
                if (chosen < 0) {
                    for (int color : capabilities.colorFormats) {
                        if (color == MediaCodecInfo.CodecCapabilities
                                .COLOR_FormatYUV420Flexible) {
                            chosen = color;
                            break;
                        }
                    }
                }
                if (chosen < 0) {
                    for (int color : capabilities.colorFormats) {
                        if (color == MediaCodecInfo.CodecCapabilities
                                .COLOR_FormatYUV420SemiPlanar) {
                            chosen = color;
                            break;
                        }
                    }
                }
                if (chosen < 0) continue;
                Vp8Encoder encoder = new Vp8Encoder();
                encoder.name = info.getName();
                encoder.colorFormat = chosen;
                try {
                    MediaCodecInfo.EncoderCapabilities modes =
                            capabilities.getEncoderCapabilities();
                    encoder.cbr = modes.isBitrateModeSupported(
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
                    encoder.vbr = modes.isBitrateModeSupported(
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
                } catch (RuntimeException ignored) {
                }
                return encoder;
            }
        }
        throw new IOException("Este dispositivo no tiene codificador VP8");
    }

    private static byte[] toYuv(Image image, int targetFormat) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        if (width != SIZE || height != SIZE) {
            throw new IOException("El vídeo interno no es 512×512 (" + width + "×" + height + ")");
        }
        Image.Plane[] planes = image.getPlanes();
        int ySize = width * height;
        int uvWidth = width / 2;
        int uvHeight = height / 2;
        int uvSize = uvWidth * uvHeight;
        byte[] out = new byte[ySize + uvSize * 2];

        copyPlane(planes[0], width, height, out, 0, width);

        boolean semi = targetFormat == MediaCodecInfo.CodecCapabilities
                .COLOR_FormatYUV420SemiPlanar;
        Image.Plane u = planes[1];
        Image.Plane v = planes[2];
        ByteBuffer uBuffer = u.getBuffer();
        ByteBuffer vBuffer = v.getBuffer();
        int uRow = u.getRowStride();
        int uPixel = u.getPixelStride();
        int vRow = v.getRowStride();
        int vPixel = v.getPixelStride();
        uBuffer.position(0);
        vBuffer.position(0);
        for (int y = 0; y < uvHeight; y++) {
            int rowU = y * uRow;
            int rowV = y * vRow;
            for (int x = 0; x < uvWidth; x++) {
                byte uu = uBuffer.get(rowU + x * uPixel);
                byte vv = vBuffer.get(rowV + x * vPixel);
                if (semi) {
                    int dst = ySize + (y * uvWidth + x) * 2;
                    out[dst] = uu;
                    out[dst + 1] = vv;
                } else {
                    out[ySize + y * uvWidth + x] = uu;
                    out[ySize + uvSize + y * uvWidth + x] = vv;
                }
            }
        }
        return out;
    }

    private static void copyPlane(Image.Plane plane, int width, int height,
                                  byte[] out, int offset, int outRowStride) {
        ByteBuffer buffer = plane.getBuffer();
        buffer.position(0);
        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();
        for (int y = 0; y < height; y++) {
            int src = y * rowStride;
            int dst = offset + y * outRowStride;
            for (int x = 0; x < width; x++) {
                out[dst + x] = buffer.get(src + x * pixelStride);
            }
        }
    }

    /** Aplica resolución interna (con vuelta a 512) y cuantización de paleta. */
    static byte[] procesar(byte[] yuv, EncodeOptions options) {
        byte[] salida = yuv;
        if (options.scale > 0 && options.scale < SIZE) {
            salida = ampliar(reducir(salida, options.scale), options.scale);
        }
        if (options.paletteBits > 0 && options.paletteBits < 8) {
            salida = cuantizar(salida, options.paletteBits);
        }
        return salida;
    }

    /**
     * Tablas por escala interna: rangos de promediado al reducir e
     * índices/pesos bilineales al ampliar. Antes cada píxel repetía
     * divisiones e índices (262 144 por fotograma); con tablas el
     * resultado es byte a byte idéntico (verificado con material
     * sintético aleatorio en todas las escalas 48-448) y procesar
     * cuesta un 20-30 % menos en Termux, en el primer intento y en
     * 5/10/20/30 s por igual.
     */
    private static final class TablaEscala {
        final int lado;
        final int uvLado;
        final int[] ini;
        final int[] fin;
        final int[] uvIni;
        final int[] uvFin;
        final int[] amp0;
        final int[] amp1;
        final double[] ampPeso;
        final int[] ampUv0;
        final int[] ampUv1;
        final double[] ampUvPeso;

        TablaEscala(int ladoPedido) {
            // Lado real del perfil (96/64/48 incluidos): el mínimo de
            // 128 hacía que esos perfiles no redujeran lo anunciado.
            lado = Math.max(16, Math.min(SIZE, ladoPedido));
            uvLado = Math.max(8, lado / 2);
            ini = new int[lado];
            fin = new int[lado];
            for (int d = 0; d < lado; d++) {
                ini[d] = d * SIZE / lado;
                fin[d] = Math.max(ini[d] + 1, (d + 1) * SIZE / lado);
            }
            uvIni = new int[uvLado];
            uvFin = new int[uvLado];
            for (int d = 0; d < uvLado; d++) {
                uvIni[d] = d * (SIZE / 2) / uvLado;
                uvFin[d] = Math.max(uvIni[d] + 1,
                        (d + 1) * (SIZE / 2) / uvLado);
            }
            amp0 = new int[SIZE];
            amp1 = new int[SIZE];
            ampPeso = new double[SIZE];
            for (int d = 0; d < SIZE; d++) {
                double f = d * (lado - 1.0) / (SIZE - 1.0);
                int i = (int) f;
                amp0[d] = i;
                amp1[d] = Math.min(lado - 1, i + 1);
                ampPeso[d] = f - i;
            }
            ampUv0 = new int[SIZE / 2];
            ampUv1 = new int[SIZE / 2];
            ampUvPeso = new double[SIZE / 2];
            for (int d = 0; d < SIZE / 2; d++) {
                double f = d * (uvLado - 1.0) / (SIZE / 2 - 1.0);
                int i = (int) f;
                ampUv0[d] = i;
                ampUv1[d] = Math.min(uvLado - 1, i + 1);
                ampUvPeso[d] = f - i;
            }
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Integer,
            TablaEscala> TABLAS_ESCALA =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static TablaEscala tablaEscala(int interno) {
        int lado = Math.max(16, Math.min(SIZE, interno));
        return TABLAS_ESCALA.computeIfAbsent(lado, TablaEscala::new);
    }

    /** Bytes de la forma compacta de un fotograma a esta escala. */
    static int bytesCompactos(int interno) {
        TablaEscala tabla = tablaEscala(interno);
        return tabla.lado * tabla.lado
                + tabla.uvLado * tabla.uvLado * 2;
    }

    /**
     * Reduce 512×512 a la escala interna promediando (Y a lado×lado,
     * U/V a uvLado×uvLado en el mismo array). Es la forma compacta que
     * cachea FrameCache cuando la completa no cabe.
     */
    static byte[] reducir(byte[] yuv, int interno) {
        TablaEscala tabla = tablaEscala(interno);
        int lado = tabla.lado;
        int uvLado = tabla.uvLado;
        int ySize = SIZE * SIZE;
        int uvSize = (SIZE / 2) * (SIZE / 2);
        byte[] reducido = new byte[lado * lado + uvLado * uvLado * 2];
        for (int dy = 0; dy < lado; dy++) {
            int sy0 = tabla.ini[dy];
            int sy1 = tabla.fin[dy];
            for (int dx = 0; dx < lado; dx++) {
                int sx0 = tabla.ini[dx];
                int sx1 = tabla.fin[dx];
                long suma = 0;
                for (int sy = sy0; sy < sy1; sy++) {
                    int fila = sy * SIZE;
                    for (int sx = sx0; sx < sx1; sx++) {
                        suma += yuv[fila + sx] & 0xFF;
                    }
                }
                reducido[dy * lado + dx] = (byte) (suma
                        / ((sy1 - sy0) * (sx1 - sx0)));
            }
        }
        // Crominancia: los planos U/V de origen miden 256x256 y se
        // indexan con paso 256 (antes se usaba paso uvLado sobre el
        // plano completo, leyendo una zona desplazada y corrompiendo
        // el color al bajar la resolución interna).
        for (int plano = 0; plano < 2; plano++) {
            int origen = ySize + plano * uvSize;
            int destino = lado * lado + plano * uvLado * uvLado;
            for (int dy = 0; dy < uvLado; dy++) {
                int sy0 = tabla.uvIni[dy];
                int sy1 = tabla.uvFin[dy];
                for (int dx = 0; dx < uvLado; dx++) {
                    int sx0 = tabla.uvIni[dx];
                    int sx1 = tabla.uvFin[dx];
                    long suma = 0;
                    for (int sy = sy0; sy < sy1; sy++) {
                        int fila = origen + sy * (SIZE / 2);
                        for (int sx = sx0; sx < sx1; sx++) {
                            suma += yuv[fila + sx] & 0xFF;
                        }
                    }
                    reducido[destino + dy * uvLado + dx] = (byte) (suma
                            / ((sy1 - sy0) * (sx1 - sx0)));
                }
            }
        }
        return reducido;
    }

    /** Vuelve de la escala interna a 512×512 con interpolación bilineal. */
    static byte[] ampliar(byte[] reducido, int interno) {
        TablaEscala tabla = tablaEscala(interno);
        int lado = tabla.lado;
        int uvLado = tabla.uvLado;
        int ySize = SIZE * SIZE;
        int uvSize = (SIZE / 2) * (SIZE / 2);
        byte[] salida = new byte[ySize + uvSize * 2];
        for (int dy = 0; dy < SIZE; dy++) {
            int fila0 = tabla.amp0[dy] * lado;
            int fila1 = tabla.amp1[dy] * lado;
            double wy = tabla.ampPeso[dy];
            int fila = dy * SIZE;
            for (int dx = 0; dx < SIZE; dx++) {
                int x0 = tabla.amp0[dx];
                int x1 = tabla.amp1[dx];
                double wx = tabla.ampPeso[dx];
                double v = (reducido[fila0 + x0] & 0xFF) * (1 - wx) * (1 - wy)
                        + (reducido[fila0 + x1] & 0xFF) * wx * (1 - wy)
                        + (reducido[fila1 + x0] & 0xFF) * (1 - wx) * wy
                        + (reducido[fila1 + x1] & 0xFF) * wx * wy;
                salida[fila + dx] = (byte) Math.max(0,
                        Math.min(255, Math.round(v)));
            }
        }
        for (int plano = 0; plano < 2; plano++) {
            int origen = lado * lado + plano * uvLado * uvLado;
            int destino = ySize + plano * uvSize;
            for (int dy = 0; dy < SIZE / 2; dy++) {
                int fila0 = origen + tabla.ampUv0[dy] * uvLado;
                int fila1 = origen + tabla.ampUv1[dy] * uvLado;
                double wy = tabla.ampUvPeso[dy];
                int fila = destino + dy * (SIZE / 2);
                for (int dx = 0; dx < SIZE / 2; dx++) {
                    int x0 = tabla.ampUv0[dx];
                    int x1 = tabla.ampUv1[dx];
                    double wx = tabla.ampUvPeso[dx];
                    double v = (reducido[fila0 + x0] & 0xFF)
                            * (1 - wx) * (1 - wy)
                            + (reducido[fila0 + x1] & 0xFF) * wx * (1 - wy)
                            + (reducido[fila1 + x0] & 0xFF) * (1 - wx) * wy
                            + (reducido[fila1 + x1] & 0xFF) * wx * wy;
                    salida[fila + dx] = (byte) Math.max(0,
                            Math.min(255, Math.round(v)));
                }
            }
        }
        return salida;
    }

    static byte[] cuantizar(byte[] yuv, int bits) {
        int niveles = (1 << bits) - 1;
        byte[] lut = new byte[256];
        for (int v = 0; v < 256; v++) {
            int q = (v * niveles + 127) / 255;
            lut[v] = (byte) (q * 255 / niveles);
        }
        byte[] salida = new byte[yuv.length];
        for (int i = 0; i < yuv.length; i++) {
            salida[i] = lut[yuv[i] & 0xFF];
        }
        return salida;
    }

    /**
     * Complejidad temporal del segmento: diferencia media absoluta
     * entre fotogramas crudos consecutivos, muestreando como máximo
     * 24 pares repartidos. Material casi estático ≈ 0; movimiento
     * continuo complejo supera 6 y ruido continuo pasa de 20
     * (medido con material sintético y el asset de centrado).
     */
    static double medirComplejidad(List<byte[]> crudos) {
        if (crudos == null || crudos.size() < 2) return 0;
        int pares = crudos.size() - 1;
        int paso = Math.max(1, pares / 24);
        double suma = 0;
        int cuenta = 0;
        for (int i = 0; i < pares; i += paso) {
            suma += diferenciaMedia(crudos.get(i), crudos.get(i + 1));
            cuenta++;
        }
        return cuenta == 0 ? 0 : suma / cuenta;
    }

    /** Diferencia media absoluta entre dos fotogramas YUV; sirve para omitir
     * cuadros casi idénticos y alargar el anterior sin acelerar la animación. */
    private static double diferenciaMedia(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return 999;
        long suma = 0;
        int n = Math.min(a.length, SIZE * SIZE);
        for (int i = 0; i < n; i += 7) {
            suma += Math.abs((a[i] & 0xFF) - (b[i] & 0xFF));
        }
        return suma / (double) Math.max(1, (n + 6) / 7);
    }

    /** Convierte un Image YUV_420_888 en un Bitmap ARGB para medir calidad. */
    private static Bitmap toBitmap(Image image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixeles = new int[width * height];
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer yb = planes[0].getBuffer();
        ByteBuffer ub = planes[1].getBuffer();
        ByteBuffer vb = planes[2].getBuffer();
        int yRow = planes[0].getRowStride();
        int yPix = planes[0].getPixelStride();
        int uRow = planes[1].getRowStride();
        int uPix = planes[1].getPixelStride();
        int vRow = planes[2].getRowStride();
        int vPix = planes[2].getPixelStride();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int yy = yb.get(y * yRow + x * yPix) & 0xFF;
                int uu = ub.get((y / 2) * uRow + (x / 2) * uPix) & 0xFF;
                int vv = vb.get((y / 2) * vRow + (x / 2) * vPix) & 0xFF;
                int c = yy - 16;
                int d = uu - 128;
                int e = vv - 128;
                int r = clamp((298 * c + 409 * e + 128) >> 8);
                int g = clamp((298 * c - 100 * d - 208 * e + 128) >> 8);
                int b = clamp((298 * c + 516 * d + 128) >> 8);
                pixeles[y * width + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return Bitmap.createBitmap(pixeles, width, height, Bitmap.Config.ARGB_8888);
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    private static void feedEncoder(MediaCodec encoder, byte[] yuv, long ptsUs,
                                    MediaCodec.BufferInfo info) throws IOException {
        int index;
        long limiteMs = System.currentTimeMillis() + 20_000L;
        while ((index = encoder.dequeueInputBuffer(10_000)) < 0) {
            if (System.currentTimeMillis() > limiteMs) {
                throw new IllegalStateException(
                        "Codificador VP8 sin búfer libre en 20 s");
            }
            drainEncoder(encoder, null, info);
        }
        ByteBuffer buffer = encoder.getInputBuffer(index);
        if (buffer == null || buffer.capacity() < yuv.length) {
            throw new IOException("Búfer del codificador VP8 insuficiente");
        }
        buffer.clear();
        buffer.put(yuv);
        encoder.queueInputBuffer(index, 0, yuv.length, ptsUs, 0);
    }

    private static void drainEncoder(MediaCodec encoder, List<byte[]> frames,
                                     MediaCodec.BufferInfo info) {
        while (true) {
            int index = encoder.dequeueOutputBuffer(info, 0);
            if (index < 0) return;
            if (info.size > 0 && frames != null
                    && (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                    && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                ByteBuffer buffer = encoder.getOutputBuffer(index);
                if (buffer != null) {
                    buffer.position(info.offset);
                    buffer.limit(info.offset + info.size);
                    byte[] data = new byte[info.size];
                    buffer.get(data);
                    frames.add(normalizeVp8(data));
                }
            }
            encoder.releaseOutputBuffer(index, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
        }
    }

    private static boolean drainEncooderUntilEos(MediaCodec encoder, List<byte[]> frames,
                                                 MediaCodec.BufferInfo info) {
        int index = encoder.dequeueOutputBuffer(info, 10_000);
        if (index < 0) return false;
        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
            ByteBuffer buffer = encoder.getOutputBuffer(index);
            if (buffer != null) {
                buffer.position(info.offset);
                buffer.limit(info.offset + info.size);
                byte[] data = new byte[info.size];
                buffer.get(data);
                frames.add(normalizeVp8(data));
            }
        }
        encoder.releaseOutputBuffer(index, false);
        return (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
    }

    private static byte[] normalizeVp8(byte[] data) {
        // MediaCodec entrega el frame VP8 completo (frame tag + start code).
        // No hay que recortar nada: quitar el frame tag rompe el WebP.
        return data;
    }

    /** Decodifica un WebP estático de un solo fotograma sin exponer BitmapFactory. */
    private static final class BitmapFactoryShim {
        static Bitmap decode(byte[] data) {
            try {
                return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    /** Muxer mínimo de WebP animado (RIFF + VP8X + ANIM + ANMF/VP8). */
    static final class WebpMuxer {

        static byte[] build(List<byte[]> frames, int size, int frameDurationMs) {
            int[] duraciones = new int[frames.size()];
            Arrays.fill(duraciones, frameDurationMs);
            return build(frames, size, duraciones);
        }

        static byte[] build(List<byte[]> frames, int size, int[] duraciones) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            // VP8X
            ByteArrayOutputStream vp8x = new ByteArrayOutputStream();
            vp8x.write(0x02); // animación
            vp8x.write(0);
            vp8x.write(0);
            vp8x.write(0);
            le24(vp8x, size - 1);
            le24(vp8x, size - 1);
            chunk(body, "VP8X", vp8x.toByteArray());
            // ANIM
            ByteArrayOutputStream anim = new ByteArrayOutputStream();
            le32(anim, 0);
            le16(anim, 0);
            chunk(body, "ANIM", anim.toByteArray());

            for (int i = 0; i < frames.size(); i++) {
                ByteArrayOutputStream anmf = new ByteArrayOutputStream();
                le24(anmf, 0); // x/2
                le24(anmf, 0); // y/2
                le24(anmf, size - 1);
                le24(anmf, size - 1);
                int duracion = duraciones != null && i < duraciones.length
                        ? duraciones[i] : 67;
                le24(anmf, Math.max(10, duracion));
                anmf.write(0); // sin mezcla, sin dispose
                chunk(anmf, "VP8 ", frames.get(i));
                chunk(body, "ANMF", anmf.toByteArray());
            }

            byte[] chunks = body.toByteArray();
            ByteArrayOutputStream out = new ByteArrayOutputStream(chunks.length + 12);
            out.write('R');
            out.write('I');
            out.write('F');
            out.write('F');
            le32(out, chunks.length + 4);
            out.write('W');
            out.write('E');
            out.write('B');
            out.write('P');
            out.write(chunks, 0, chunks.length);
            return out.toByteArray();
        }

        /** WebP estático mínimo para decodificar un fotograma VP8 suelto. */
        static byte[] buildStatic(byte[] frame, int size) {
            if (size <= 0) return new byte[0];
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            chunk(body, "VP8 ", frame);
            byte[] chunks = body.toByteArray();
            ByteArrayOutputStream out = new ByteArrayOutputStream(chunks.length + 12);
            out.write('R');
            out.write('I');
            out.write('F');
            out.write('F');
            le32(out, chunks.length + 4);
            out.write('W');
            out.write('E');
            out.write('B');
            out.write('P');
            out.write(chunks, 0, chunks.length);
            return out.toByteArray();
        }

        private static void chunk(ByteArrayOutputStream out, String tag, byte[] data) {
            out.write(tag.charAt(0));
            out.write(tag.charAt(1));
            out.write(tag.charAt(2));
            out.write(tag.charAt(3));
            le32(out, data.length);
            out.write(data, 0, data.length);
            if ((data.length & 1) != 0) out.write(0);
        }

        private static void le16(ByteArrayOutputStream out, int value) {
            out.write(value & 0xff);
            out.write((value >> 8) & 0xff);
        }

        private static void le24(ByteArrayOutputStream out, int value) {
            out.write(value & 0xff);
            out.write((value >> 8) & 0xff);
            out.write((value >> 16) & 0xff);
        }

        private static void le32(ByteArrayOutputStream out, int value) {
            out.write(value & 0xff);
            out.write((value >> 8) & 0xff);
            out.write((value >> 16) & 0xff);
            out.write((value >> 24) & 0xff);
        }
    }
}
