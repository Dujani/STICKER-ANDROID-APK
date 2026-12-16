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

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Extrae el audio de un MP4/M4A y lo convierte a Ogg/Opus 48 kHz mono, el
 * formato que usa WhatsApp para los sound stickers. Es la parte de audio del
 * par WebP + Ogg; el WebP lleva el hash en EXIF (tag 0x5741).
 */
public final class OpusEncoder {

    private static final int TIMEOUT_US = 10_000;
    private static final int RATE = 48_000;
    // La implementación de referencia que reproduce WhatsApp usa 32 kbps
    // mono; mantener el mismo régimen reduce el tamaño y evita diferencias
    // de paquetización con el decodificador del receptor.
    private static final int BITRATE = 32_000;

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
    /** Resultado detallado: permite distinguir silencio de origen de fallo. */
    public static final class Report {
        public boolean ok;
        public double rmsDbfs = -120.0;
        public int peak;
        public boolean silencioOrigen;
        public long muestras;
        public long faltanMs;
        public double rmsDecodificadoDbfs = -120.0;
        public long muestrasDecodificadas;
        /** Duración exacta del Ogg ya validado (granule), en ms. */
        public long duracionOggMs = -1L;
        public String motivo = "";
    }

    public static boolean encode(File input, File output, long startUs, long maxUs) {
        return encodeReport(input, output, startUs, maxUs).ok;
    }

    public static Report encodeReport(File input, File output, long startUs, long maxUs) {
        Report report = new Report();
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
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
            if (track < 0) { report.motivo = "sin pista de audio"; return report; }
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
            int objetivoMuestras = (int) Math.max(1L, maxUs * RATE / 1_000_000L);
            PcmTimeline pcm = new PcmTimeline(objetivoMuestras);
            boolean inputDone = false;
            boolean outputDone = false;
            final long firstPts = Math.max(0L, startUs);
            final long endPts = firstPts + Math.max(0L, maxUs);
            int pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT;

            long lastProgressMs = System.currentTimeMillis();
            while (!outputDone) {
                if (System.currentTimeMillis() - lastProgressMs > 30_000L) {
                    report.motivo = "decodificador sin progreso durante 30 s";
                    return report;
                }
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
                            lastProgressMs = System.currentTimeMillis();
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
                    if (info.size > 0) {
                        // Recorte exacto por PTS: un buffer puede cruzar el
                        // inicio o el fin del segmento. Antes se aceptaba o
                        // descartaba entero según su PTS inicial y el buffer
                        // EOS con datos se tiraba: eso desplazaba el audio y
                        // cortaba el final de cada segmento.
                        long bufferStartUs = info.presentationTimeUs;
                        int bytesPerFrame = (pcmEncoding
                                == android.media.AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2)
                                * Math.max(1, channels);
                        int bufferFrames = info.size / Math.max(1, bytesPerFrame);
                        long bufferEndUs = bufferStartUs
                                + bufferFrames * 1_000_000L / Math.max(1, srcRate);
                        if (bufferEndUs > firstPts && bufferStartUs < endPts) {
                            int skip = (int) Math.max(0L,
                                    (firstPts - bufferStartUs) * srcRate / 1_000_000L);
                            int take = (int) Math.min(bufferFrames - skip,
                                    Math.max(0L, (endPts - Math.max(firstPts, bufferStartUs))
                                            * srcRate / 1_000_000L));
                            ByteBuffer buffer = decoder.getOutputBuffer(outIndex);
                            if (buffer != null && take > 0) {
                                float[] chunk = extractMono(buffer, info, pcmEncoding,
                                        channels, skip, take);
                                long chunkStartUs = Math.max(firstPts, bufferStartUs)
                                        - firstPts;
                                pcm.addFloat(chunk, chunk.length, srcRate, chunkStartUs);
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false);
                    lastProgressMs = System.currentTimeMillis();
                    if (fin) outputDone = true;
                }
            }
            report.faltanMs = pcm.missingMs();
            if (pcm.missingSamples() >= pcm.length()) {
                report.motivo = "sin PCM decodificado en el tramo";
                return report;
            }
            // Sin relleno inventado: si la línea de tiempo tiene huecos
            // mayores que el priming (150 ms), el tramo no tiene cobertura
            // completa y se informa en vez de entregar silencio cortado.
            if (pcm.missingSamples() > RATE * 150 / 1000) {
                report.motivo = "cobertura de audio insuficiente: faltan "
                        + report.faltanMs + " ms en la línea de tiempo";
                return report;
            }
            short[] mono = pcm.samples();
            if (mono.length == 0) { report.motivo = "PCM vacío"; return report; }
            {
                double suma = 0;
                int pico = 0;
                for (short v : mono) {
                    suma += (double) v * v;
                    pico = Math.max(pico, Math.abs((int) v));
                }
                double rms = mono.length == 0 ? 0 : Math.sqrt(suma / mono.length);
                report.peak = pico;
                report.muestras = mono.length;
                report.rmsDbfs = rms <= 0 ? -120.0
                        : 20.0 * Math.log10(rms / 32768.0);
                // Silencio de origen: el tramo existe pero no suena. No es
                // un fallo de integración y no debe declararse «audio
                // validado» sin avisar: es la causa de stickers «mudos»
                // cuando el vídeo deja de sonar a mitad de la selección.
                report.silencioOrigen = pico < 300 || report.rmsDbfs < -50.0;
            }
            MediaFormat opusFormat = MediaFormat.createAudioFormat("audio/opus", RATE, 1);
            opusFormat.setInteger(MediaFormat.KEY_BIT_RATE, BITRATE);
            opusFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            MediaCodec encoder = null;
            OggOpusWriter writer = null;
            try {
                encoder = MediaCodec.createEncoderByType("audio/opus");
                encoder.configure(opusFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                encoder.start();

                if (output.exists() && !output.delete()) { report.motivo = "no se pudo limpiar el temporal"; return report; }

                MediaCodec.BufferInfo outInfo = new MediaCodec.BufferInfo();
                final int frame = 960;
                // Última trama completa: el granule final recorta el relleno.
                int paddedLength = ((mono.length + frame - 1) / frame) * frame;
                int offset = 0;
                boolean eosQueued = false;
                int preSkip = 312;
                java.util.List<byte[]> packets = new java.util.ArrayList<>();
                long tocSamples = 0;
                long encoderDeadline = System.currentTimeMillis() + 60_000L;

                while (true) {
                    if (System.currentTimeMillis() > encoderDeadline) {
                        report.motivo = "codificador Opus sin terminar en 60 s";
                        return report;
                    }
                    if (!eosQueued) {
                        int inIndex = encoder.dequeueInputBuffer(TIMEOUT_US);
                        if (inIndex >= 0) {
                            ByteBuffer buffer = encoder.getInputBuffer(inIndex);
                            if (buffer != null) {
                                buffer.clear();
                                int count = Math.min(frame, paddedLength - offset);
                                for (int i = 0; i < count; i++) {
                                    buffer.putShort(offset + i < mono.length
                                            ? mono[offset + i] : (short) 0);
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
                        int parsed = preSkipFromFormat(encoder.getOutputFormat());
                        if (parsed >= 0) preSkip = parsed;
                        continue;
                    }
                    if (outIndex >= 0) {
                        boolean eos = (outInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        if (outInfo.size > 0) {
                            ByteBuffer data = encoder.getOutputBuffer(outIndex);
                            if (data != null) {
                                data.position(outInfo.offset);
                                data.limit(outInfo.offset + outInfo.size);
                                byte[] packet = new byte[outInfo.size];
                                data.get(packet);
                                if ((outInfo.flags
                                        & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    int parsed = preSkipFromOpusHead(packet);
                                    if (parsed >= 0) preSkip = parsed;
                                } else {
                                    int samples = OpusPacket.durationSamples(
                                            packet, 0, packet.length);
                                    if (samples <= 0) {
                                        report.motivo = "paquete Opus con TOC inválido";
                                        return report;
                                    }
                                    tocSamples += samples;
                                    packets.add(packet);
                                }
                            }
                        }
                        encoder.releaseOutputBuffer(outIndex, false);
                        if (eos) break;
                    }
                }
                if (packets.isEmpty()) { report.motivo = "codificador Opus sin paquetes"; return report; }
                if (tocSamples < mono.length) {
                    report.motivo = "codificador Opus entregó " + tocSamples
                            + " muestras para " + mono.length + " de entrada";
                    return report;
                }
                writer = new OggOpusWriter(output, RATE, 1,
                        (int) (output.getName().hashCode() ^ System.nanoTime()), preSkip);
                writer.begin();
                long granule = preSkip;
                for (byte[] packet : packets) {
                    granule += OpusPacket.durationSamples(packet, 0, packet.length);
                    writer.writePacket(packet, granule);
                }
                // Granule final RFC 7845: pre-skip + muestras reproducibles.
                writer.finish((long) preSkip + mono.length);
                writer.close();
                writer = null;

                OggOpusValidator.Result valido = OggOpusValidator.validar(output);
                report.duracionOggMs = valido.durationMs;
                if (!valido.valido) {
                    output.delete();
                    report.motivo = "Ogg/Opus rechazado: " + valido.motivo;
                    return report;
                }
                AudioProbe.Decoded decoded = AudioProbe.decodificarCompleto(output);
                report.muestrasDecodificadas = decoded.samples;
                report.rmsDecodificadoDbfs = decoded.rmsDbfs;
                if (!decoded.ok
                        || Math.abs(decoded.samples - mono.length) > 960L) {
                    output.delete();
                    report.motivo = "decodificación completa no coincide: "
                            + decoded.samples + " muestras vs " + mono.length
                            + " " + decoded.error;
                    return report;
                }
                if (!report.silencioOrigen
                        && Math.abs(decoded.rmsDbfs - report.rmsDbfs) > 3.0) {
                    output.delete();
                    report.motivo = "nivel decodificado distinto del original: "
                            + decoded.rmsDbfs + " vs " + report.rmsDbfs + " dBFS";
                    return report;
                }
                report.ok = output.isFile() && output.length() > 0;
                if (!report.ok) report.motivo = "archivo de salida vacío";
                return report;
            } finally {
                if (writer != null) {
                    writer.close();
                }
                if (encoder != null) {
                    try {
                        encoder.stop();
                    } catch (Exception ignored) {
                    }
                    try {
                        encoder.release();
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception e) {
            report.motivo = e.getClass().getSimpleName() + ": " + e.getMessage();
            return report;
        } finally {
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

    private static int preSkipFromFormat(MediaFormat format) {
        if (format == null || !format.containsKey("csd-0")) return -1;
        ByteBuffer csd = format.getByteBuffer("csd-0");
        if (csd == null) return -1;
        byte[] bytes = new byte[csd.remaining()];
        csd.duplicate().get(bytes);
        return preSkipFromOpusHead(bytes);
    }

    private static int preSkipFromOpusHead(byte[] packet) {
        if (packet == null || packet.length < 12) return -1;
        String magic = new String(packet, 0, 8, java.nio.charset.StandardCharsets.US_ASCII);
        if (!"OpusHead".equals(magic)) return -1;
        return (packet[10] & 0xff) | ((packet[11] & 0xff) << 8);
    }

    /** Extrae un buffer decodificado a mono flotante, con recorte exacto. */
    private static float[] extractMono(ByteBuffer buffer, MediaCodec.BufferInfo info,
                                       int encoding, int channels,
                                       int skipFrames, int takeFrames) {
        buffer.position(info.offset);
        buffer.limit(info.offset + info.size);
        if (channels < 1) channels = 1;
        if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
            java.nio.FloatBuffer fb = buffer.asFloatBuffer();
            int available = Math.max(0,
                    Math.min(takeFrames, fb.remaining() / channels - skipFrames));
            float[] out = new float[available];
            for (int i = 0; i < skipFrames * channels && fb.hasRemaining(); i++) fb.get();
            for (int i = 0; i < available; i++) {
                float sum = 0f;
                for (int c = 0; c < channels; c++) sum += fb.get();
                out[i] = sum / channels;
            }
            return out;
        }
        java.nio.ShortBuffer sb = buffer.asShortBuffer();
        int available = Math.max(0,
                Math.min(takeFrames, sb.remaining() / channels - skipFrames));
        float[] out = new float[available];
        for (int i = 0; i < skipFrames * channels && sb.hasRemaining(); i++) sb.get();
        for (int i = 0; i < available; i++) {
            int sum = 0;
            for (int c = 0; c < channels; c++) sum += sb.get();
            out[i] = sum / (float) (channels * 32768f);
        }
        return out;
    }
}
