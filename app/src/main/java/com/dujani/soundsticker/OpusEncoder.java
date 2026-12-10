package com.dujani.soundsticker;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Extrae el audio de un MP4/M4A y lo convierte a Ogg/Opus 48 kHz mono, el
 * formato que usa WhatsApp para los sound stickers. Es la parte de audio del
 * par WebP + Ogg; el WebP lleva el hash en EXIF (tag 0x5741).
 */
public final class OpusEncoder {

    private static final int TIMEOUT_US = 10_000;
    private static final int RATE = 48_000;
    private static final int BITRATE = 64_000;

    private OpusEncoder() {
    }

    public static boolean encode(File input, File output, long maxUs) {
        return encode(input, output, 0L, maxUs);
    }

    /**
     * Extrae el audio desde [startUs] durante [maxUs] microsegundos y lo
     * codifica como Ogg/Opus 48 kHz mono. Cada sticker de un lote usa su
     * propio tramo, de modo que su audio queda sincronizado con su animación.
     */
    public static boolean encode(File input, File output, long startUs, long maxUs) {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        MediaMuxer muxer = null;
        try {
            extractor.setDataSource(input.getAbsolutePath());
            int track = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    break;
                }
            }
            if (track < 0) return false;
            MediaFormat format = extractor.getTrackFormat(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            int srcRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : RATE;
            int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            if (srcRate <= 0) srcRate = RATE;
            if (channels <= 0) channels = 1;

            extractor.selectTrack(track);
            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            }
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(format, null, null, 0);
            decoder.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            ShortSink pcm = new ShortSink(RATE * 12);
            boolean inputDone = false;
            boolean outputDone = false;
            final long firstPts = Math.max(0L, startUs);
            final long endPts = firstPts + Math.max(0L, maxUs);
            int pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT;

            while (!outputDone) {
                if (!inputDone) {
                    int inIndex = decoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(inIndex);
                        int size = buffer == null ? -1 : extractor.readSampleData(buffer, 0);
                        long pts = extractor.getSampleTime();
                        // Se alimenta el decodificador desde el fotograma clave
                        // anterior al corte (seekTo CLOSEST_SYNC) y se descarta
                        // el PCM anterior a startUs en la salida. Descartar los
                        // paquetes de entrada dejaría al decodificador sin su
                        // fotograma de referencia y rompería el audio.
                        if (size < 0 || (pts >= 0 && pts >= endPts)) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, pts, 0);
                            extractor.advance();
                        }
                    }
                }
                int outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat out = decoder.getOutputFormat();
                    if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = out.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        int value = out.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (value > 0) srcRate = value;
                    }
                    if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        int value = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (value > 0) channels = value;
                    }
                    continue;
                }
                if (outIndex >= 0) {
                    boolean fin = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0 && info.presentationTimeUs >= firstPts
                            && !fin) {
                        ByteBuffer buffer = decoder.getOutputBuffer(outIndex);
                        if (buffer != null) {
                            appendPcm(buffer, info, pcmEncoding, channels, pcm);
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false);
                    if (fin) outputDone = true;
                }
            }
            if (pcm.size == 0) return false;

            short[] mono = resample(pcm.data, pcm.size, srcRate, RATE,
                    (int) Math.min(maxUs * RATE / 1_000_000L, pcm.size * (long) RATE / srcRate));
            if (mono.length == 0) return false;
            // Política explícita de desajuste de duración: el audio se recorta
            // si es más largo y se completa con silencio si termina antes que
            // la animación. Así cada par WebP+Ogg dura lo mismo sin inventar
            // audio donde la fuente no tiene ninguno (pcm.size == 0 => fallo).
            int objetivo = (int) Math.max(0L, maxUs * RATE / 1_000_000L);
            if (objetivo > mono.length) {
                short[] completado = new short[objetivo];
                System.arraycopy(mono, 0, completado, 0, mono.length);
                mono = completado;
            }

            MediaFormat opusFormat = MediaFormat.createAudioFormat("audio/opus", RATE, 1);
            opusFormat.setInteger(MediaFormat.KEY_BIT_RATE, BITRATE);
            opusFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            MediaCodec encoder = MediaCodec.createEncoderByType("audio/opus");
            encoder.configure(opusFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            muxer = new MediaMuxer(output.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG);
            int muxTrack = -1;
            boolean muxStarted = false;
            MediaCodec.BufferInfo outInfo = new MediaCodec.BufferInfo();
            final int frame = 960;
            int offset = 0;
            boolean eosQueued = false;

            while (true) {
                if (!eosQueued) {
                    int inIndex = encoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = encoder.getInputBuffer(inIndex);
                        if (buffer != null) {
                            buffer.clear();
                            int count = Math.min(frame, mono.length - offset);
                            for (int i = 0; i < count; i++) {
                                buffer.putShort(mono[offset + i]);
                            }
                            if (count <= 0) {
                                encoder.queueInputBuffer(inIndex, 0, 0,
                                        (long) offset * 1_000_000L / RATE,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                eosQueued = true;
                            } else {
                                encoder.queueInputBuffer(inIndex, 0, count * 2,
                                        (long) offset * 1_000_000L / RATE, 0);
                                offset += count;
                            }
                        }
                    }
                }

                int outIndex = encoder.dequeueOutputBuffer(outInfo, TIMEOUT_US);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxTrack = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    muxStarted = true;
                    continue;
                }
                if (outIndex >= 0) {
                    boolean eos = (outInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (outInfo.size > 0 && muxStarted
                            && (outInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer data = encoder.getOutputBuffer(outIndex);
                        if (data != null) {
                            data.position(outInfo.offset);
                            data.limit(outInfo.offset + outInfo.size);
                            muxer.writeSampleData(muxTrack, data, outInfo);
                        }
                    }
                    encoder.releaseOutputBuffer(outIndex, false);
                    if (eos) break;
                }
                if (eosQueued && outIndex < 0 && offset >= mono.length) {
                    // Keep draining until the encoder emits EOS.
                }
            }
            encoder.stop();
            encoder.release();
            return output.isFile() && output.length() > 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (muxer != null) {
                try {
                    muxer.stop();
                } catch (Exception ignored) {
                }
                try {
                    muxer.release();
                } catch (Exception ignored) {
                }
            }
            if (decoder != null) {
                try {
                    decoder.stop();
                } catch (Exception ignored) {
                }
                try {
                    decoder.release();
                } catch (Exception ignored) {
                }
            }
            extractor.release();
        }
    }

    private static void appendPcm(ByteBuffer buffer, MediaCodec.BufferInfo info,
                                  int encoding, int channels, ShortSink sink) {
        buffer.position(info.offset);
        buffer.limit(info.offset + info.size);
        if (channels < 1) channels = 1;
        int frames = info.size / (2 * channels);
        if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
            java.nio.FloatBuffer fb = buffer.asFloatBuffer();
            int available = fb.remaining() / channels;
            for (int i = 0; i < available; i++) {
                float sum = 0f;
                for (int c = 0; c < channels; c++) sum += fb.get();
                sink.add((short) Math.max(-32768, Math.min(32767,
                        (sum / channels) * 32767f)));
            }
        } else {
            java.nio.ShortBuffer sb = buffer.asShortBuffer();
            int available = Math.min(frames, sb.remaining() / channels);
            for (int i = 0; i < available; i++) {
                int sum = 0;
                for (int c = 0; c < channels; c++) sum += sb.get();
                sink.add((short) (sum / channels));
            }
        }
    }

    private static short[] resample(short[] input, int inputSize, int srcRate, int dstRate,
                                    int maxFrames) {
        int frames = Math.min(maxFrames, (int) ((long) inputSize * dstRate / srcRate));
        if (frames <= 0) return new short[0];
        short[] out = new short[frames];
        double step = srcRate / (double) dstRate;
        double pos = 0;
        for (int i = 0; i < frames; i++) {
            int index = (int) pos;
            double frac = pos - index;
            short a = input[Math.min(index, inputSize - 1)];
            short b = input[Math.min(index + 1, inputSize - 1)];
            out[i] = (short) (a + (b - a) * frac);
            pos += step;
        }
        return out;
    }

    private static final class ShortSink {
        short[] data;
        int size;

        ShortSink(int capacity) {
            data = new short[Math.max(1024, capacity)];
        }

        void add(short value) {
            if (size == data.length) {
                short[] bigger = new short[data.length * 2];
                System.arraycopy(data, 0, bigger, 0, size);
                data = bigger;
            }
            data[size++] = value;
        }
    }
}
