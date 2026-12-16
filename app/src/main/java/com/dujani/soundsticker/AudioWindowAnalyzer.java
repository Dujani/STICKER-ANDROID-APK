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
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Análisis previo del audio por ventanas de 250 ms para planificar
 * segmentos: duración real de la pista, primer/último instante audible y
 * segmentos parcial o totalmente mudos de origen, antes de generar.
 */
public final class AudioWindowAnalyzer {

    public static final int WINDOW_MS = 250;
    public static final double SILENCE_DBFS = -50.0;

    public static final class Analysis {
        public long trackDurationMs;
        public long firstAudibleMs = -1;
        public long lastAudibleMs = -1;
        public double[] windowRmsDbfs = new double[0];
        public long trimStartMs;
        public String error = "";

        /** RMS de un intervalo absoluto del origen, ponderado por ventanas. */
        public double rmsDbfs(long startMs, long endMs) {
            if (windowRmsDbfs.length == 0 || endMs <= startMs) return -120.0;
            double sum = 0;
            long total = 0;
            for (int i = 0; i < windowRmsDbfs.length; i++) {
                long wStart = trimStartMs + (long) i * WINDOW_MS;
                long wEnd = wStart + WINDOW_MS;
                long overlap = Math.min(endMs, wEnd) - Math.max(startMs, wStart);
                if (overlap <= 0) continue;
                double rms = Math.pow(10.0, windowRmsDbfs[i] / 20.0);
                sum += rms * rms * overlap;
                total += overlap;
            }
            if (total == 0) return -120.0;
            double rms = Math.sqrt(sum / total);
            return rms <= 0 ? -120.0 : 20.0 * Math.log10(rms);
        }

        /** Fracción (0..1) del intervalo con ventanas silenciosas. */
        public double silentFraction(long startMs, long endMs) {
            if (windowRmsDbfs.length == 0 || endMs <= startMs) return 1.0;
            long silent = 0;
            long total = 0;
            for (int i = 0; i < windowRmsDbfs.length; i++) {
                long wStart = trimStartMs + (long) i * WINDOW_MS;
                long wEnd = wStart + WINDOW_MS;
                long overlap = Math.min(endMs, wEnd) - Math.max(startMs, wStart);
                if (overlap <= 0) continue;
                total += overlap;
                if (windowRmsDbfs[i] < SILENCE_DBFS) silent += overlap;
            }
            return total == 0 ? 1.0 : (double) silent / total;
        }

        /** Avisos por segmento del plan, en español, para la vista previa. */
        public List<String> warningsFor(StickerPlan plan) {
            List<String> warnings = new ArrayList<>();
            if (plan == null || windowRmsDbfs.length == 0) return warnings;
            for (StickerPlan.Segment segment : plan.segments) {
                double silent = silentFraction(segment.startMs, segment.endMs);
                double rms = rmsDbfs(segment.startMs, segment.endMs);
                if (silent >= 0.95) {
                    warnings.add("Sticker " + segment.index
                            + ": con silencio de origen (RMS "
                            + String.format(Locale.US, "%.1f", rms) + " dBFS)");
                } else if (silent >= 0.25) {
                    warnings.add("Sticker " + segment.index
                            + ": silencio parcial de origen ("
                            + Math.round(silent * 100) + "% del tramo)");
                }
            }
            return warnings;
        }
    }

    private AudioWindowAnalyzer() {
    }

    public static Analysis analyze(Context context, Uri input,
                                   long trimStartMs, long trimEndMs) {
        Analysis analysis = new Analysis();
        analysis.trimStartMs = Math.max(0, trimStartMs);
        long durationMs = Math.max(0, trimEndMs - trimStartMs);
        int windows = (int) Math.max(1, (durationMs + WINDOW_MS - 1) / WINDOW_MS);
        double[] sums = new double[windows];
        long[] counts = new long[windows];
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            extractor.setDataSource(context, input, null);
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
                analysis.error = "sin pista de audio";
                return analysis;
            }
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                analysis.trackDurationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L;
            }
            int rate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 48_000;
            int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            extractor.selectTrack(track);
            if (trimStartMs > 0) {
                extractor.seekTo(trimStartMs * 1000L,
                        MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            decoder = MediaCodec.createDecoderByType(
                    format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format, null, null, 0);
            decoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int encoding = android.media.AudioFormat.ENCODING_PCM_16BIT;
            boolean inputDone = false;
            boolean outputDone = false;
            long endUs = trimEndMs * 1000L;
            long deadline = System.currentTimeMillis() + 120_000L;
            while (!outputDone) {
                if (System.currentTimeMillis() > deadline) {
                    analysis.error = "análisis de audio sin terminar en 120 s";
                    return analysis;
                }
                if (!inputDone) {
                    int inIndex = decoder.dequeueInputBuffer(10_000);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(inIndex);
                        int size = buffer == null ? -1
                                : extractor.readSampleData(buffer, 0);
                        long pts = extractor.getSampleTime();
                        if (size < 0 || (pts >= 0 && pts >= endUs)) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, pts, 0);
                            extractor.advance();
                        }
                    }
                }
                int outIndex = decoder.dequeueOutputBuffer(info, 10_000);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat out = decoder.getOutputFormat();
                    if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = out.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        int value = out.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (value > 0) rate = value;
                    }
                    if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        int value = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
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
                            long frameUs = 1_000_000L / Math.max(1, rate);
                            if (encoding
                                    == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
                                java.nio.FloatBuffer fb = buffer.asFloatBuffer();
                                int frame = 0;
                                while (fb.remaining() >= ch) {
                                    float sum = 0f;
                                    for (int c = 0; c < ch; c++) sum += fb.get();
                                    accumulate(analysis, sums, counts,
                                            info.presentationTimeUs + frame * frameUs,
                                            sum / ch);
                                    frame++;
                                }
                            } else {
                                java.nio.ShortBuffer sb = buffer.asShortBuffer();
                                int frame = 0;
                                while (sb.remaining() >= ch) {
                                    int sum = 0;
                                    for (int c = 0; c < ch; c++) sum += sb.get();
                                    accumulate(analysis, sums, counts,
                                            info.presentationTimeUs + frame * frameUs,
                                            sum / (float) (ch * 32768f));
                                    frame++;
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false);
                    if (eos) outputDone = true;
                }
            }
            analysis.windowRmsDbfs = new double[windows];
            for (int i = 0; i < windows; i++) {
                double rms = counts[i] == 0 ? 0 : Math.sqrt(sums[i] / counts[i]);
                analysis.windowRmsDbfs[i] = rms <= 0 ? -120.0
                        : 20.0 * Math.log10(rms);
                if (analysis.windowRmsDbfs[i] >= SILENCE_DBFS) {
                    long wStart = analysis.trimStartMs + (long) i * WINDOW_MS;
                    if (analysis.firstAudibleMs < 0) {
                        analysis.firstAudibleMs = wStart;
                    }
                    analysis.lastAudibleMs = wStart + WINDOW_MS;
                }
            }
            return analysis;
        } catch (Exception e) {
            analysis.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return analysis;
        } finally {
            if (decoder != null) {
                try { decoder.stop(); } catch (Exception ignored) { }
                try { decoder.release(); } catch (Exception ignored) { }
            }
            try { extractor.release(); } catch (Exception ignored) { }
        }
    }

    private static void accumulate(Analysis analysis, double[] sums, long[] counts,
                                   long ptsUs, float value) {
        long relativeMs = ptsUs / 1000L - analysis.trimStartMs;
        if (relativeMs < 0) return;
        int window = (int) (relativeMs / WINDOW_MS);
        if (window < 0 || window >= sums.length) return;
        sums[window] += (double) value * value;
        counts[window]++;
    }
}
