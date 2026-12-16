/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLExt;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLES11Ext;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Convierte cualquier vídeo en el MP4 que espera el editor de stickers de
 * WhatsApp: cuadrado de 512×512, H.264 + AAC. La app permite hasta 30 s;
 * el creador nativo de WhatsApp puede limitar el sticker final a 10 s.
 *
 * El vídeo se decodifica con MediaCodec, se escala/recorta en la GPU
 * (EGL + OpenGL ES) y se vuelve a codificar; el audio se decodifica a PCM,
 * se mezcla a mono 48 kHz y se codifica en AAC. Nada sale del dispositivo.
 */
public final class StickerTranscoder {

    public static final int SIZE = 512;
    /** Hasta 30 s para el MP4; el creador de WhatsApp puede recortarlo a 10 s. */
    public static final long MAX_DURATION_US = 29_950_000L;

    private static final int TIMEOUT_US = 10_000;
    private static final int VIDEO_BITRATE = 2_500_000;
    private static final int VIDEO_FPS = 30;
    private static final int AUDIO_BITRATE = 96_000;
    private static final int AUDIO_RATE = 48_000;

    public interface Listener {
        void onProgress(int percent, String stage);

        default void onDebug(String message) {
        }
    }

    public static final class Result {
        public final long durationUs;
        public final int width;
        public final int height;
        /** Pico del audio normalizado (0..1); 0 significa silencio. */
        public final float audioPeak;
        public double audioRmsDbfs = -120.0;
        public long audioMissingMs;

        Result(long durationUs, int width, int height, float audioPeak) {
            this.durationUs = durationUs;
            this.width = width;
            this.height = height;
            this.audioPeak = audioPeak;
        }
    }

    private StickerTranscoder() {
    }

    public static Result transcode(Context context, Uri input, File output, boolean loopToFill,
                                   Listener listener) throws IOException {
        return transcode(context, input, output, loopToFill, MAX_DURATION_US, listener);
    }

    /** @param maxDurationUs duración máxima del clip (para el pack de 30 s: 30 s). */
    public static Result transcode(Context context, Uri input, File output, boolean loopToFill,
                                   long maxDurationUs, Listener listener) throws IOException {
        return transcode(context, input, output, loopToFill, maxDurationUs, 0L, listener);
    }

    /** @param startUs punto de inicio dentro del vídeo de origen (puede ser largo). */
    public static Result transcode(Context context, Uri input, File output, boolean loopToFill,
                                   long maxDurationUs, long startUs,
                                   Listener listener) throws IOException {
        return transcode(context, input, output, loopToFill, maxDurationUs, startUs,
                CropSettings.center(), listener);
    }

    /** @param crop centro/zoom del recorte 512×512. */
    public static Result transcode(Context context, Uri input, File output, boolean loopToFill,
                                   long maxDurationUs, long startUs, CropSettings crop,
                                   Listener listener) throws IOException {
        return transcode(context, input, output, loopToFill, maxDurationUs, startUs,
                null, crop, listener);
    }

    /**
     * Transcodifica a MP4 512×512 aplicando la transformación compartida
     * (centrado/zoom/claves del vídeo) antes de codificar cada fotograma.
     * El audio AAC se conserva sincronizado: solo cambia el encuadre.
     */
    public static Result transcode(Context context, Uri input, File output,
                                   boolean loopToFill, long maxDurationUs,
                                   long startUs, StickerTransformConfig transform,
                                   Listener listener) throws IOException {
        StickerTransformConfig config = transform == null
                ? StickerTransformConfig.centro() : transform;
        return transcode(context, input, output, loopToFill, maxDurationUs,
                startUs, config.videoTrack, config.videoCrop, listener);
    }

    /**
     * Igual que la variante con transformación. Con {@code conAudio=false}
     * (sticker animado sin audio) no se decodifica ni codifica audio ni se
     * exige pista de audio: antes se hacía todo ese trabajo y el intermedio
     * se borraba después.
     */
    public static Result transcode(Context context, Uri input, File output,
                                   boolean loopToFill, long maxDurationUs,
                                   long startUs, StickerTransformConfig transform,
                                   boolean conAudio, Listener listener)
            throws IOException {
        StickerTransformConfig config = transform == null
                ? StickerTransformConfig.centro() : transform;
        return transcode(context, input, output, loopToFill, maxDurationUs,
                startUs, config.videoTrack, config.videoCrop, conAudio,
                0L, listener);
    }

    /**
     * Con {@code loopPeriodUs > 0} el bucle repite exactamente el fragmento
     * [startUs, startUs+loopPeriodUs) hasta llenar maxDurationUs, en vídeo y
     * en audio, sin silencio inventado: el audio repetido es el PCM real del
     * fragmento y el vídeo vuelve a INICIO, no al principio del archivo ni
     * continúa más allá de FINAL.
     */
    public static Result transcode(Context context, Uri input, File output,
                                   boolean loopToFill, long maxDurationUs,
                                   long startUs, StickerTransformConfig transform,
                                   boolean conAudio, long loopPeriodUs,
                                   Listener listener) throws IOException {
        StickerTransformConfig config = transform == null
                ? StickerTransformConfig.centro() : transform;
        return transcode(context, input, output, loopToFill, maxDurationUs,
                startUs, config.videoTrack, config.videoCrop, conAudio,
                loopPeriodUs, listener);
    }

    /**
     * @param track seguimiento por fotogramas clave; si es null se usa [crop]
     *              para todo el clip. El tiempo de cada clave está en
     *              milisegundos del vídeo original.
     */
    public static Result transcode(Context context, Uri input, File output, boolean loopToFill,
                                   long maxDurationUs, long startUs, MotionTrack track,
                                   CropSettings crop, Listener listener) throws IOException {
        return transcode(context, input, output, loopToFill, maxDurationUs,
                startUs, track, crop, true, 0L, listener);
    }

    public static Result transcode(Context context, Uri input, File output, boolean loopToFill,
                                   long maxDurationUs, long startUs, MotionTrack track,
                                   CropSettings crop, boolean conAudio,
                                   long loopPeriodUs,
                                   Listener listener) throws IOException {
        final String operation = MediaTrace.newOperation("TX");
        MediaTrace.log(context, operation, "start input=" + input + " output=" + output
                + " loop=" + loopToFill + " startUs=" + startUs
                + " maxUs=" + maxDurationUs + " crop="
                + (crop == null ? "center" : crop.centerX + "," + crop.centerY
                + "," + crop.zoom)
                + " track=" + (track == null ? "sin claves" : track.summary()));
        MediaExtractor videoExtractor = new MediaExtractor();
        MediaExtractor audioExtractor = new MediaExtractor();
        try {
            videoExtractor.setDataSource(context, input, null);
            audioExtractor.setDataSource(context, input, null);

            int videoTrack = findTrack(videoExtractor, "video/");
            if (videoTrack < 0) {
                throw new IOException("El archivo no tiene una pista de vídeo compatible");
            }
            int audioTrack = findTrack(audioExtractor, "audio/");
            if (conAudio && audioTrack < 0) {
                throw new IOException("El vídeo no tiene audio. Un sticker con sonido "
                        + "necesita una pista de audio.");
            }
            if (startUs > 0) {
                // El seek debe repetirse después de selectTrack dentro de cada
                // codificador: selectTrack reposiciona el extractor al inicio.
                MediaTrace.log(context, operation, "seek solicitado startUs=" + startUs);
            }

            // Audio y vídeo en paralelo: extractores y códecs independientes.
            // Antes eran dos fases secuenciales completas.
            java.util.concurrent.Future<AudioData> futuroAudio = null;
            java.util.concurrent.ExecutorService poolAudio = null;
            if (conAudio) {
                progress(listener, 2, "Preparando audio…");
                poolAudio = java.util.concurrent.Executors
                        .newSingleThreadExecutor();
                final int pistaAudio = audioTrack;
                futuroAudio = poolAudio.submit(() -> encodeAudio(audioExtractor,
                        pistaAudio, loopToFill, maxDurationUs, startUs,
                        loopPeriodUs, listener));
            }

            progress(listener, 25, "Procesando vídeo…");
            VideoData video;
            AudioData audio = null;
            try {
                video = encodeVideo(videoExtractor, videoTrack, loopToFill,
                        maxDurationUs, startUs, loopPeriodUs, track, crop,
                        listener);
                if (futuroAudio != null) {
                    try {
                        audio = futuroAudio.get();
                    } catch (Exception e) {
                        Throwable causa = e.getCause() == null ? e : e.getCause();
                        if (causa instanceof IOException) {
                            throw (IOException) causa;
                        }
                        throw new IOException("No se pudo procesar el audio: "
                                + causa.getMessage(), causa);
                    }
                }
            } finally {
                if (poolAudio != null) poolAudio.shutdown();
            }
            if (audio != null) {
                MediaTrace.log(context, operation, "audio samples="
                        + audio.samples.size() + " format=" + audio.format
                        + " peak=" + audio.peak);
            }
            MediaTrace.log(context, operation, "video samples=" + video.samples.size()
                    + " lastPtsUs=" + video.lastPtsUs + " format=" + video.format);

            progress(listener, 92, "Empaquetando MP4…");
            if (listener != null) {
                listener.onDebug("vídeo: " + video.samples.size() + " muestras, "
                        + video.lastPtsUs / 1000 + " ms; audio: "
                        + (audio == null ? 0 : audio.samples.size())
                        + " muestras");
            }
            long duration = mux(output, video, audio);
            MediaTrace.log(context, operation, "mux durationUs=" + duration
                    + " bytes=" + output.length());
            verify(output, context, operation, duration, conAudio);
            MediaTrace.log(context, operation, "verify OK output=" + output
                    + " bytes=" + output.length());

            progress(listener, 100, "Sticker listo");
            Result result = new Result(duration, SIZE, SIZE,
                    audio == null ? 0f : audio.peak);
            result.audioRmsDbfs = audio == null ? -120.0 : audio.rmsDbfs;
            result.audioMissingMs = audio == null ? 0L : audio.missingMs;
            return result;
        } finally {
            videoExtractor.release();
            audioExtractor.release();
        }
    }

    private static void progress(Listener listener, int percent, String stage) {
        if (listener != null) listener.onProgress(percent, stage);
    }

    private static int findTrack(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ audio

    private static final class AudioData {
        MediaFormat format;
        final List<Sample> samples = new ArrayList<>();
        float peak;
        double rmsDbfs = -120.0;
        long missingMs;
    }

    private static final class Sample {
        int track;
        ByteBuffer data;
        MediaCodec.BufferInfo info;
        long ptsUs;
    }

    private static AudioData encodeAudio(MediaExtractor extractor, int track, boolean loopToFill,
                                         long maxUs, long startUs, long loopPeriodUs,
                                         Listener listener)
            throws IOException {
        MediaFormat inputFormat = extractor.getTrackFormat(track);
        String mime = inputFormat.getString(MediaFormat.KEY_MIME);
        int srcRate = inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                ? inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) : AUDIO_RATE;
        int srcChannels = inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                ? inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
        if (srcRate <= 0) srcRate = AUDIO_RATE;
        if (srcChannels <= 0) srcChannels = 1;

        extractor.selectTrack(track);
        if (startUs > 0) {
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        }
        if (listener != null) {
            listener.onDebug("audio seek startUs=" + startUs
                    + " sampleTime=" + extractor.getSampleTime());
        }

        MediaCodec decoder = null;
        try {
            decoder = MediaCodec.createDecoderByType(mime);
            try {
                inputFormat.setInteger(MediaFormat.KEY_PCM_ENCODING,
                        android.media.AudioFormat.ENCODING_PCM_16BIT);
            } catch (RuntimeException ignored) {
            }
            decoder.configure(inputFormat, null, null, 0);
            decoder.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int targetSamples = (int) Math.max(1L, maxUs * AUDIO_RATE / 1_000_000L);
            PcmTimeline timeline = new PcmTimeline(targetSamples);
            boolean inputDone = false;
            boolean outputDone = false;
            int pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT;
            // Con bucle de fragmento solo se lee el fragmento una vez; el
            // resto se repite desde el PCM real ya decodificado.
            long endPts = startUs + (loopToFill && loopPeriodUs > 0
                    ? Math.min(maxUs, loopPeriodUs) : maxUs);
            long lastProgressMs = System.currentTimeMillis();

            while (!outputDone) {
                if (System.currentTimeMillis() - lastProgressMs > 30_000L) {
                    throw new IOException("Decodificador de audio sin progreso durante 30 s");
                }
                if (!inputDone) {
                    int inIndex = decoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(inIndex);
                        int size = buffer == null ? -1 : extractor.readSampleData(buffer, 0);
                        long pts = extractor.getSampleTime();
                        if (size < 0 || (pts >= 0 && pts >= endPts)) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, pts, 0);
                            extractor.advance();
                            lastProgressMs = System.currentTimeMillis();
                        }
                    }
                }

                int outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat = decoder.getOutputFormat();
                    if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        int rate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (rate > 0) srcRate = rate;
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        int count = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (count > 0) srcChannels = count;
                    }
                    continue;
                }
                if (outIndex >= 0) {
                    if (info.size > 0) {
                        ByteBuffer buffer = decoder.getOutputBuffer(outIndex);
                        if (buffer != null) {
                            float[] chunk = extractMono(buffer, info, pcmEncoding,
                                    srcChannels);
                            // Posición por PTS real: HE-AAC declara la
                            // frecuencia del núcleo (mitad) en el formato de
                            // entrada y el decodificador entrega el doble;
                            // limitar frames con la frecuencia inicial
                            // truncaba el audio a la mitad y el resto se
                            // rellenaba con silencio (stickers mudos desde
                            // el quinto segmento de 5 s).
                            timeline.addFloat(chunk, chunk.length, srcRate,
                                    info.presentationTimeUs - startUs);
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false);
                    lastProgressMs = System.currentTimeMillis();
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                }
            }

            if (timeline.missingSamples() >= timeline.length()) {
                throw new IOException("No se pudo decodificar el audio del vídeo");
            }
            short[] mono = timeline.samples();
            if (loopToFill && timeline.missingSamples() > 0) {
                // Solo para el modo bucle explícito: repetir el fragmento
                // real decodificado con su periodo exacto, nunca silencio
                // inventado ni un periodo deducido del último sample no
                // nulo (un final en silencio acortaba el periodo).
                int period = loopPeriodUs > 0
                        ? (int) Math.min(mono.length,
                                Math.round(loopPeriodUs * (double) AUDIO_RATE
                                        / 1_000_000.0))
                        : mono.length - timeline.missingSamples();
                if (period <= 0 || period >= mono.length
                        || timeline.missingInRange(0, period)
                                > AUDIO_RATE * 150 / 1000) {
                    throw new IOException("Audio incompleto en el fragmento "
                            + "que se repite: faltan "
                            + timeline.missingMs() + " ms; no se rellena "
                            + "con silencio");
                }
                for (int i = period; i < mono.length; i++) {
                    mono[i] = mono[i % period];
                }
            } else if (!loopToFill
                    && timeline.missingSamples() > AUDIO_RATE * 150 / 1000) {
                throw new IOException("Audio incompleto en el intermedio: faltan "
                        + timeline.missingMs() + " ms de " + (maxUs / 1000)
                        + " ms; no se rellena con silencio");
            }

            AudioData encoded = encodePcmToAac(mono, listener);
            int peak = 0;
            for (short value : mono) {
                int abs = Math.abs(value);
                if (abs > peak) peak = abs;
            }
            encoded.peak = peak / 32768f;
            encoded.rmsDbfs = timeline.rmsDbfs();
            encoded.missingMs = timeline.missingMs();
            return encoded;
        } finally {
            if (decoder != null) {
                try {
                    decoder.stop();
                } catch (RuntimeException ignored) {
                }
                decoder.release();
            }
        }
    }

    /** Extrae un buffer decodificado a mono flotante (-1..1). */
    private static float[] extractMono(ByteBuffer buffer, MediaCodec.BufferInfo info,
                                       int encoding, int channels) {
        buffer.position(info.offset);
        buffer.limit(info.offset + info.size);
        if (channels < 1) channels = 1;
        if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
            java.nio.FloatBuffer fb = buffer.asFloatBuffer();
            int frames = fb.remaining() / channels;
            float[] out = new float[frames];
            for (int i = 0; i < frames; i++) {
                float sum = 0f;
                for (int c = 0; c < channels; c++) sum += fb.get();
                out[i] = sum / channels;
            }
            return out;
        }
        java.nio.ShortBuffer sb = buffer.asShortBuffer();
        int frames = sb.remaining() / channels;
        float[] out = new float[frames];
        for (int i = 0; i < frames; i++) {
            int sum = 0;
            for (int c = 0; c < channels; c++) sum += sb.get();
            out[i] = sum / (float) (channels * 32768f);
        }
        return out;
    }

    private static AudioData encodePcmToAac(short[] pcm, Listener listener) throws IOException {
        AudioData result = new AudioData();
        MediaCodec encoder = null;
        try {
            MediaFormat format = MediaFormat.createAudioFormat("audio/mp4a-latm",
                    AUDIO_RATE, 1);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

            encoder = MediaCodec.createEncoderByType("audio/mp4a-latm");
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            final int frameSamples = 1024;
            final int totalFrames = (pcm.length + frameSamples - 1) / frameSamples;
            int frame = 0;
            byte[] bytes = new byte[frameSamples * 2];

            long plazoPcm = System.currentTimeMillis() + 120_000L;
            while (true) {
                if (System.currentTimeMillis() > plazoPcm
                        || Thread.currentThread().isInterrupted()) {
                    throw new IOException(
                            "Codificación AAC cancelada o fuera de "
                                    + "plazo (120 s)");
                }
                if (frame < totalFrames) {
                    int inIndex = encoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inIndex >= 0) {
                        int offset = frame * frameSamples;
                        int count = Math.min(frameSamples, pcm.length - offset);
                        ByteBuffer buffer = encoder.getInputBuffer(inIndex);
                        buffer.clear();
                        int byteCount = 0;
                        for (int i = 0; i < count; i++) {
                            short s = pcm[offset + i];
                            bytes[byteCount++] = (byte) (s & 0xff);
                            bytes[byteCount++] = (byte) ((s >> 8) & 0xff);
                        }
                        buffer.put(bytes, 0, byteCount);
                        long pts = (long) offset * 1_000_000L / AUDIO_RATE;
                        encoder.queueInputBuffer(inIndex, 0, byteCount, pts, 0);
                        frame++;
                        if (listener != null && frame % 40 == 0) {
                            progress(listener, 25 * frame / Math.max(totalFrames, 1),
                                    "Codificando audio…");
                        }
                    }
                } else {
                    break;
                }
                drainAudioEncoder(encoder, info, result, false);
            }

            long eosDeadline = System.currentTimeMillis() + 30_000L;
            boolean eosQueued = false;
            while (!eosQueued) {
                if (System.currentTimeMillis() > eosDeadline) {
                    throw new IOException("Codificador AAC sin aceptar EOS en 30 s");
                }
                int inIndex = encoder.dequeueInputBuffer(TIMEOUT_US);
                if (inIndex >= 0) {
                    encoder.queueInputBuffer(inIndex, 0, 0,
                            (long) pcm.length * 1_000_000L / AUDIO_RATE,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    eosQueued = true;
                }
                drainAudioEncoder(encoder, info, result, false);
            }
            // Plazo propio para el drenaje, proporcional a la
            // duración: compartir el plazo de 30 s de la cola EOS
            // dejaba sin margen a audios largos en codificadores
            // por software lentos (emulador: 60 s de audio agotaban
            // los 30 s y la transcodificación fallaba aunque el
            // codificador avanzaba).
            long duracionMs = (long) pcm.length * 1000L / AUDIO_RATE;
            long plazoDrenaje = System.currentTimeMillis()
                    + Math.max(30_000L, duracionMs * 2L);
            while (true) {
                if (System.currentTimeMillis() > plazoDrenaje) {
                    throw new IOException("Codificador AAC sin terminar"
                            + " en " + (Math.max(30_000L, duracionMs * 2L)
                            / 1000L) + " s");
                }
                if (drainAudioEncoder(encoder, info, result, true)) break;
            }

            if (result.format == null) {
                throw new IOException("El codificador AAC no devolvió formato");
            }
            return result;
        } finally {
            if (encoder != null) {
                try {
                    encoder.stop();
                } catch (RuntimeException ignored) {
                }
                encoder.release();
            }
        }
    }

    /** @return true si se alcanzó el final del stream. */
    private static boolean drainAudioEncoder(MediaCodec encoder, MediaCodec.BufferInfo info,
                                             AudioData out, boolean untilEos) {
        while (true) {
            int index = encoder.dequeueOutputBuffer(info, untilEos ? TIMEOUT_US : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return false;
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                out.format = encoder.getOutputFormat();
                continue;
            }
            if (index < 0) continue;
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (info.size > 0 && out.format != null) {
                ByteBuffer buffer = encoder.getOutputBuffer(index);
                if (buffer != null) {
                    ByteBuffer copy = ByteBuffer.allocate(info.size);
                    buffer.position(info.offset);
                    buffer.limit(info.offset + info.size);
                    copy.put(buffer);
                    copy.flip();
                    Sample sample = new Sample();
                    sample.data = copy;
                    sample.info = new MediaCodec.BufferInfo();
                    sample.info.set(0, copy.limit(), info.presentationTimeUs, info.flags);
                    sample.ptsUs = info.presentationTimeUs;
                    out.samples.add(sample);
                }
            }
            encoder.releaseOutputBuffer(index, false);
            if (eos) return true;
        }
    }

    // ------------------------------------------------------------------ video

    private static final class VideoData {
        MediaFormat format;
        final List<Sample> samples = new ArrayList<>();
        long lastPtsUs;
    }

    private static VideoData encodeVideo(MediaExtractor extractor, int track, boolean loopToFill,
                                         long maxUs, long startUs, long loopPeriodUs,
                                         MotionTrack motionTrack,
                                         CropSettings crop, Listener listener)
            throws IOException {
                // Un seguimiento sin claves NO debe tapar el centrado uniforme del
        // vídeo: cropAt() de un track vacío devuelve el centro y el
        // encuadre configurado se perdía en la exportación real.
        if (motionTrack != null && motionTrack.isEmpty()) {
            motionTrack = null;
        }
        MediaFormat inputFormat = extractor.getTrackFormat(track);
        String mime = inputFormat.getString(MediaFormat.KEY_MIME);
        int srcWidth = inputFormat.getInteger(MediaFormat.KEY_WIDTH);
        int srcHeight = inputFormat.getInteger(MediaFormat.KEY_HEIGHT);
        int rotation = 0;
        if (inputFormat.containsKey(MediaFormat.KEY_ROTATION)) {
            try {
                rotation = inputFormat.getInteger(MediaFormat.KEY_ROTATION);
            } catch (RuntimeException ignored) {
            }
        }
        extractor.selectTrack(track);
        if (startUs > 0) {
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        }
        if (listener != null) {
            listener.onDebug("video seek startUs=" + startUs
                    + " sampleTime=" + extractor.getSampleTime());
        }
        progress(listener, 25, "Vídeo " + srcWidth + "x" + srcHeight
                + " · giro " + rotation + "°");

        VideoData result = new VideoData();
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        GlRenderer gl = null;
        Surface inputSurface = null;
        Surface decoderSurface = null;
        HandlerThread waiterThread = null;

        try {
            MediaFormat encoderFormat = MediaFormat.createVideoFormat("video/avc", SIZE, SIZE);
            encoderFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            encoderFormat.setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE);
            encoderFormat.setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS);
            encoderFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

            encoder = MediaCodec.createEncoderByType("video/avc");
            encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            inputSurface = encoder.createInputSurface();
            encoder.start();

            gl = new GlRenderer(inputSurface, srcWidth, srcHeight, rotation,
                    motionTrack == null ? crop : motionTrack.cropAt(0), listener);

            waiterThread = new HandlerThread("sticker-frame-waiter");
            waiterThread.start();
            FrameWaiter waiter = new FrameWaiter();
            gl.surfaceTexture.setOnFrameAvailableListener(waiter,
                    new Handler(waiterThread.getLooper()));

            decoder = MediaCodec.createDecoderByType(mime);
            decoderSurface = gl.createDecoderSurface();
            decoder.configure(inputFormat, decoderSurface, null, 0);
            decoder.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            long firstPts = Long.MIN_VALUE;
            long lastRenderedPts = Long.MIN_VALUE;
            long lastRawPts = Long.MIN_VALUE;
            long loopOffsetUs = 0;
            int loops = 0;
            int inIndexPendiente = -1;
            long inputDurationUs = 0;
            if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                try {
                    inputDurationUs = inputFormat.getLong(MediaFormat.KEY_DURATION);
                } catch (RuntimeException ignored) {
                }
            }

            long plazoVideo = System.currentTimeMillis() + 180_000L;
            while (!outputDone) {
                if (System.currentTimeMillis() > plazoVideo
                        || Thread.currentThread().isInterrupted()) {
                    throw new IOException(
                            "Transcodificación de vídeo cancelada o "
                                    + "fuera de plazo (180 s)");
                }
                if (!inputDone) {
                    int inIndex = inIndexPendiente >= 0 ? inIndexPendiente
                            : decoder.dequeueInputBuffer(TIMEOUT_US);
                    inIndexPendiente = -1;
                    if (inIndex >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(inIndex);
                        int size = buffer == null ? -1 : extractor.readSampleData(buffer, 0);
                        long rawPts = extractor.getSampleTime();
                        // Fin del fragmento repetible: no se lee más allá
                        // de FINAL; se vuelve a INICIO con el periodo
                        // exacto para que imagen y audio repitan lo mismo.
                        boolean finFragmento = loopToFill && loopPeriodUs > 0
                                && size >= 0
                                && rawPts >= startUs + loopPeriodUs;
                        if (size >= 0 && !finFragmento) {
                            if (firstPts == Long.MIN_VALUE) firstPts = rawPts;
                            long pts = rawPts + loopOffsetUs;
                            // Corte por INICIO exacto, no por el fotograma
                            // clave anterior: la presentación es pts-startUs.
                            if (pts - startUs >= maxUs) {
                                decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                lastRawPts = rawPts;
                                decoder.queueInputBuffer(inIndex, 0, size, pts, 0);
                                extractor.advance();
                            }
                        } else {
                            // Fin de una pasada (EOF o FINAL del fragmento):
                            // si REPETIR VÍDEO está activo se repite el
                            // fragmento hasta llenar la duración elegida.
                            long passUs = loopPeriodUs > 0 ? loopPeriodUs
                                    : (inputDurationUs > startUs
                                            ? inputDurationUs - startUs : 0);
                            if (passUs <= 0 && lastRawPts != Long.MIN_VALUE) {
                                passUs = lastRawPts - startUs + 33_000L;
                            }
                            if (loopToFill && passUs > 20_000L && loops < 200
                                    && loopOffsetUs + passUs < maxUs) {
                                loopOffsetUs += passUs;
                                loops++;
                                extractor.seekTo(startUs,
                                        MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                                // El búfer de entrada queda pendiente y se
                                // rellena en la siguiente vuelta ya con la
                                // nueva pasada; no se encola vacío.
                                inIndexPendiente = inIndex;
                            } else {
                                decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            }
                        }
                    }
                }

                int outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    continue;
                }
                if (outIndex >= 0) {
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    // Sincronía exacta: la presentación es PTS-INICIO.
                    // Los fotogramas del fotograma clave anterior a INICIO
                    // se decodifican (hacen falta como referencia) pero no
                    // se renderizan: antes salían como segundo 0 y el
                    // sticker empezaba antes que el audio, perdiendo el
                    // final. El primer fotograma válido se alinea a 0 si
                    // cae dentro de un intervalo de fotograma, para que
                    // imagen y audio empiecen a la vez.
                    long presentationUs = info.presentationTimeUs - startUs;
                    boolean render = info.size > 0 && presentationUs >= 0
                            && presentationUs < maxUs;
                    if (render && lastRenderedPts == Long.MIN_VALUE
                            && presentationUs <= 100_000L) {
                        presentationUs = 0;
                    }
                    if (render) {
                        // Limita a ~30 fps aunque el origen tenga más.
                        if (lastRenderedPts != Long.MIN_VALUE
                                && presentationUs - lastRenderedPts < 33_000L) {
                            render = false;
                        } else {
                            lastRenderedPts = presentationUs;
                        }
                    }

                    decoder.releaseOutputBuffer(outIndex, render);
                    if (render) {
                        waiter.await();
                        if (motionTrack != null) {
                            // Tiempo absoluto dentro del vídeo original (sin el
                            // desplazamiento de los bucles) para interpolar las
                            // claves de seguimiento.
                            long sourceUs = Math.max(0,
                                    info.presentationTimeUs - loopOffsetUs);
                            gl.setCrop(motionTrack.cropAt(sourceUs / 1000L));
                        }
                        gl.drawFrame();
                        // El timestamp de la superficie debe empezar en 0 para que
                        // el MP4 no empiece en el segundo del recorte y el audio
                        // quede desfasado. Usa el tiempo relativo al primer frame.
                        EGLExt.eglPresentationTimeANDROID(gl.display, gl.windowSurface,
                                presentationUs * 1000L);
                        if (!EGL14.eglSwapBuffers(gl.display, gl.windowSurface)) {
                            throw new IOException("eglSwapBuffers falló (0x"
                                    + Integer.toHexString(EGL14.eglGetError()) + ")");
                        }
                        drainVideoEncoder(encoder, result, false);
                        result.lastPtsUs = presentationUs;
                        if (listener != null && result.lastPtsUs > 0) {
                            progress(listener, 25 + (int) (65 *
                                    Math.min(1.0, result.lastPtsUs / (double) maxUs)),
                                    "Procesando vídeo…");
                        }
                    }
                    if (eos) outputDone = true;
                }
            }

            encoder.signalEndOfInputStream();
            while (true) {
                if (drainVideoEncoder(encoder, result, true)) break;
            }

            if (result.format == null) {
                throw new IOException("El codificador H.264 no devolvió formato");
            }
            if (result.samples.isEmpty()) {
                throw new IOException("No se pudo generar ningún fotograma del sticker");
            }
            return result;
        } finally {
            if (decoder != null) {
                try {
                    decoder.stop();
                } catch (RuntimeException ignored) {
                }
                decoder.release();
            }
            if (gl != null) gl.release();
            if (decoderSurface != null) decoderSurface.release();
            if (encoder != null) {
                try {
                    encoder.stop();
                } catch (RuntimeException ignored) {
                }
                encoder.release();
            }
            if (inputSurface != null) inputSurface.release();
            if (waiterThread != null) {
                waiterThread.quitSafely();
            }
        }
    }

    /** @return true si se alcanzó el final del stream. */
    private static boolean drainVideoEncoder(MediaCodec encoder, VideoData out,
                                             boolean untilEos) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int index = encoder.dequeueOutputBuffer(info, untilEos ? TIMEOUT_US : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return false;
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                out.format = encoder.getOutputFormat();
                continue;
            }
            if (index < 0) continue;
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (info.size > 0 && out.format != null
                    && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                ByteBuffer buffer = encoder.getOutputBuffer(index);
                if (buffer != null) {
                    ByteBuffer copy = ByteBuffer.allocate(info.size);
                    buffer.position(info.offset);
                    buffer.limit(info.offset + info.size);
                    copy.put(buffer);
                    copy.flip();
                    Sample sample = new Sample();
                    sample.data = copy;
                    sample.info = new MediaCodec.BufferInfo();
                    sample.info.set(0, copy.limit(), info.presentationTimeUs,
                            info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME);
                    sample.ptsUs = info.presentationTimeUs;
                    out.samples.add(sample);
                }
            }
            encoder.releaseOutputBuffer(index, false);
            if (eos) return true;
        }
    }

    private static final class FrameWaiter
            implements android.graphics.SurfaceTexture.OnFrameAvailableListener {
        private boolean available;

        @Override
        public synchronized void onFrameAvailable(android.graphics.SurfaceTexture st) {
            available = true;
            notifyAll();
        }

        synchronized void await() throws IOException {
            long deadline = System.currentTimeMillis() + 5000;
            while (!available) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    throw new IOException("Tiempo de espera agotado esperando un fotograma");
                }
                try {
                    wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Procesamiento interrumpido", e);
                }
            }
            available = false;
        }
    }

    // -------------------------------------------------------------------- GL

    private static final class GlRenderer {
        private static final String VERTEX_SHADER =
                "attribute vec4 aPosition;\n"
                        + "attribute vec2 aTexCoord;\n"
                        + "uniform mat4 uTexMatrix;\n"
                        + "uniform mat4 uRotation;\n"
                        + "varying vec2 vTexCoord;\n"
                        + "void main() {\n"
                        + "  gl_Position = uRotation * aPosition;\n"
                        + "  vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;\n"
                        + "}\n";

        private static final String FRAGMENT_SHADER =
                "#extension GL_OES_EGL_image_external : require\n"
                        + "precision mediump float;\n"
                        + "varying vec2 vTexCoord;\n"
                        + "uniform samplerExternalOES uTexture;\n"
                        + "void main() {\n"
                        + "  gl_FragColor = texture2D(uTexture, vTexCoord);\n"
                        + "}\n";

        final EGLDisplay display;
        final EGLSurface windowSurface;
        private final EGLContext context;
        private final EGLConfig config;
        final android.graphics.SurfaceTexture surfaceTexture;

        private final int program;
        private final int textureId;
        private final int aPosition;
        private final int aTexCoord;
        private final int uTexMatrix;
        private final int uRotation;
        private final FloatBuffer quad;
        private final float[] texMatrix = new float[16];
        private final float[] rotationMatrix = new float[16];
        private final Listener listener;
        private final int rotationDegrees;
        private final int visibleWidth;
        private final int visibleHeight;
        private CropSettings crop;
        private boolean loggedFirstFrame;
        private boolean rotationDecided;

        GlRenderer(Surface encoderSurface, int srcWidth, int srcHeight, int rotation,
                   CropSettings crop, Listener listener) throws IOException {
            this.listener = listener;
            this.crop = crop == null ? CropSettings.center() : crop;
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (display == EGL14.EGL_NO_DISPLAY) throw new IOException("Sin display EGL");
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                throw new IOException("eglInitialize falló");
            }

            int[] configAttribs = {
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1,
                    numConfigs, 0) || numConfigs[0] == 0) {
                throw new IOException("eglChooseConfig falló");
            }
            config = configs[0];

            int[] contextAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                    contextAttribs, 0);
            if (context == EGL14.EGL_NO_CONTEXT) throw new IOException("eglCreateContext falló");

            int[] surfaceAttribs = {EGL14.EGL_NONE};
            windowSurface = EGL14.eglCreateWindowSurface(display, config, encoderSurface,
                    surfaceAttribs, 0);
            if (windowSurface == EGL14.EGL_NO_SURFACE) {
                throw new IOException("eglCreateWindowSurface falló");
            }
            if (!EGL14.eglMakeCurrent(display, windowSurface, windowSurface, context)) {
                throw new IOException("eglMakeCurrent falló");
            }

            program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER);
            aPosition = GLES20.glGetAttribLocation(program, "aPosition");
            aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord");
            uTexMatrix = GLES20.glGetUniformLocation(program, "uTexMatrix");
            uRotation = GLES20.glGetUniformLocation(program, "uRotation");

            int[] textures = new int[1];
            GLES20.glGenTextures(1, textures, 0);
            textureId = textures[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

            surfaceTexture = new android.graphics.SurfaceTexture(textureId);
            surfaceTexture.setDefaultBufferSize(srcWidth, srcHeight);

            quad = ByteBuffer.allocateDirect(4 * 4 * Float.BYTES)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            quad.put(new float[]{
                    -1f, -1f, 0f, 0f,
                    1f, -1f, 1f, 0f,
                    -1f, 1f, 0f, 1f,
                    1f, 1f, 1f, 1f
            });
            quad.position(0);

            rotationDegrees = rotation;
            Matrix.setIdentityM(rotationMatrix, 0);

            // El viewport conserva la relación de aspecto y aplica centro/zoom.
            boolean swapped = rotation == 90 || rotation == 270;
            visibleWidth = swapped ? srcHeight : srcWidth;
            visibleHeight = swapped ? srcWidth : srcHeight;
            applyViewport();
            GLES20.glClearColor(0f, 0f, 0f, 1f);

            if (listener != null) {
                listener.onDebug("GL src=" + srcWidth + "x" + srcHeight + " rot=" + rotation
                        + " crop=" + this.crop.centerX + "," + this.crop.centerY
                        + " zoom=" + this.crop.zoom);
            }
        }

        /**
         * Cambia el encuadre de un fotograma concreto. El viewport se recalcula
         * para cada muestra; el coste es un glViewport, no una recodificación.
         */
        void setCrop(CropSettings value) {
            this.crop = value == null ? CropSettings.center() : value.copy();
            applyViewport();
        }

        private void applyViewport() {
            float zoom = Math.max(1f, Math.min(3f, crop.zoom));
            float scale = SIZE * zoom / (float) Math.min(visibleWidth, visibleHeight);
            int viewWidth = Math.round(visibleWidth * scale);
            int viewHeight = Math.round(visibleHeight * scale);
            int viewX = Math.round(SIZE / 2f - crop.centerX * viewWidth);
            // glViewport mide Y desde abajo y centerY desde arriba: sin el
            // complemento (1 - centerY) el encuadre vertical salía invertido
            // (elegir la parte superior exportaba la inferior).
            int viewY = Math.round(SIZE / 2f - (1f - crop.centerY) * viewHeight);
            viewX = Math.min(0, Math.max(SIZE - viewWidth, viewX));
            viewY = Math.min(0, Math.max(SIZE - viewHeight, viewY));
            GLES20.glViewport(viewX, viewY, viewWidth, viewHeight);
        }

        Surface createDecoderSurface() {
            return new Surface(surfaceTexture);
        }

        void drawFrame() {
            surfaceTexture.updateTexImage();
            surfaceTexture.getTransformMatrix(texMatrix);

            if (!rotationDecided) {
                rotationDecided = true;
                // Algunos decodificadores ya aplican la rotación del contenedor
                // en la textura (la matriz de SurfaceTexture deja de ser un
                // simple volteo vertical). Sólo giramos el quad cuando la
                // matriz sigue siendo el volteo estándar; si giramos otra vez
                // el sticker saldría de lado o al revés.
                boolean plainFlip = Math.abs(texMatrix[0] - 1f) < 0.1f
                        && Math.abs(texMatrix[5] + 1f) < 0.1f
                        && Math.abs(texMatrix[1]) < 0.1f
                        && Math.abs(texMatrix[4]) < 0.1f;
                if (plainFlip && rotationDegrees != 0) {
                    Matrix.setRotateM(rotationMatrix, 0, -rotationDegrees, 0f, 0f, 1f);
                }
                if (listener != null) {
                    loggedFirstFrame = true;
                    listener.onDebug("texM=" + java.util.Arrays.toString(texMatrix)
                            + " plainFlip=" + plainFlip
                            + " manual=" + (plainFlip && rotationDegrees != 0));
                }
            }

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glUseProgram(program);

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0);
            GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0);
            GLES20.glUniformMatrix4fv(uRotation, 1, false, rotationMatrix, 0);

            quad.position(0);
            GLES20.glEnableVertexAttribArray(aPosition);
            GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 16, quad);
            quad.position(2);
            GLES20.glEnableVertexAttribArray(aTexCoord);
            GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 16, quad);

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(aPosition);
            GLES20.glDisableVertexAttribArray(aTexCoord);
        }

        private static int buildProgram(String vertexSource, String fragmentSource)
                throws IOException {
            int vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource);
            int fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vertex);
            GLES20.glAttachShader(program, fragment);
            GLES20.glLinkProgram(program);
            int[] status = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] != GLES20.GL_TRUE) {
                String log = GLES20.glGetProgramInfoLog(program);
                GLES20.glDeleteProgram(program);
                throw new IOException("No se pudo enlazar el shader: " + log);
            }
            GLES20.glDeleteShader(vertex);
            GLES20.glDeleteShader(fragment);
            return program;
        }

        private static int compileShader(int type, String source) throws IOException {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] != GLES20.GL_TRUE) {
                String log = GLES20.glGetShaderInfoLog(shader);
                GLES20.glDeleteShader(shader);
                throw new IOException("No se pudo compilar el shader: " + log);
            }
            return shader;
        }

        void release() {
            try {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                EGL14.eglDestroySurface(display, windowSurface);
                EGL14.eglDestroyContext(display, context);
                EGL14.eglTerminate(display);
            } catch (RuntimeException ignored) {
            }
            surfaceTexture.release();
        }
    }

    /** Comprueba que el MP4 final tenga vídeo y audio reales. */
    private static void verify(File file, Context context, String operation,
                               long expectedDurationUs, boolean conAudio)
            throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            boolean hasVideo = false;
            boolean hasAudio = false;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (mime.startsWith("video/")) {
                    hasVideo = true;
                    MediaTrace.log(context, operation, "verify video track#" + i
                            + " " + format);
                }
                if (mime.startsWith("audio/")) {
                    extractor.selectTrack(i);
                    ByteBuffer buffer = ByteBuffer.allocate(128 * 1024);
                    int size = extractor.readSampleData(buffer, 0);
                    extractor.unselectTrack(i);
                    MediaTrace.log(context, operation, "verify audio track#" + i
                            + " firstSample=" + size + " " + format);
                    if (size <= 0) {
                        throw new IOException("El MP4 se generó sin muestras de audio");
                    }
                    hasAudio = true;
                }
            }
            if (!hasVideo) throw new IOException("El MP4 se generó sin pista de vídeo");
            if (!conAudio) return;
            if (!hasAudio) throw new IOException("El MP4 se generó sin pista de audio");
            // Decodificación completa del intermedio: una primera muestra
            // no prueba que el audio llegue al final.
            AudioProbe.Decoded decoded = AudioProbe.decodificarCompleto(file);
            long expectedSamples = expectedDurationUs * AUDIO_RATE / 1_000_000L;
            MediaTrace.log(context, operation, "verify decoded samples="
                    + decoded.samples + " expected=" + expectedSamples
                    + " rmsDbfs=" + decoded.rmsDbfs + " peak=" + decoded.peak);
            if (!decoded.ok || decoded.samples < expectedSamples
                    - AUDIO_RATE * 150L / 1000L) {
                throw new IOException("El MP4 intermedio no decodifica completo: "
                        + decoded.samples + " muestras de " + expectedSamples
                        + " " + decoded.error);
            }
        } finally {
            extractor.release();
        }
    }

    // ------------------------------------------------------------------- mux

    private static long mux(File output, VideoData video, AudioData audio) throws IOException {
        MediaMuxer muxer = null;
        try {
            muxer = new MediaMuxer(output.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int videoTrack = muxer.addTrack(video.format);
            int audioTrack = audio == null ? -1 : muxer.addTrack(audio.format);
            muxer.setOrientationHint(0);
            muxer.start();

            List<Sample> merged = new ArrayList<>(video.samples.size()
                    + (audio == null ? 0 : audio.samples.size()));
            for (Sample sample : video.samples) {
                sample.track = videoTrack;
                merged.add(sample);
            }
            if (audio != null) {
                for (Sample sample : audio.samples) {
                    sample.track = audioTrack;
                    merged.add(sample);
                }
            }
            merged.sort(Comparator.comparingLong(sample -> sample.ptsUs));

            for (Sample sample : merged) {
                muxer.writeSampleData(sample.track, sample.data, sample.info);
            }
            muxer.stop();
            muxer = null;

            if (!output.isFile() || output.length() == 0) {
                throw new IOException("El MP4 resultante está vacío");
            }
            return video.lastPtsUs;
        } finally {
            if (muxer != null) {
                try {
                    muxer.stop();
                } catch (RuntimeException ignored) {
                }
                muxer.release();
            }
        }
    }
}
