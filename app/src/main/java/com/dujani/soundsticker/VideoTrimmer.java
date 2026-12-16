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
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Corta un fragmento sin recodificar, conservando los tracks originales. */
public final class VideoTrimmer {

    private VideoTrimmer() {
    }

    public static void trim(Context context, Uri input, File output,
                            long startUs, long endUs) throws IOException {
        if (endUs <= startUs) throw new IOException("Fragmento inválido");
        MediaExtractor videoEx = new MediaExtractor();
        MediaExtractor audioEx = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            videoEx.setDataSource(context, input, null);
            audioEx.setDataSource(context, input, null);
            int videoTrack = find(videoEx, "video/");
            int audioTrack = find(audioEx, "audio/");
            if (videoTrack < 0) throw new IOException("El vídeo no tiene pista de vídeo");

            muxer = new MediaMuxer(output.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int muxVideo = muxer.addTrack(videoEx.getTrackFormat(videoTrack));
            int muxAudio = -1;
            if (audioTrack >= 0) {
                muxAudio = muxer.addTrack(audioEx.getTrackFormat(audioTrack));
            }
            videoEx.selectTrack(videoTrack);
            if (audioTrack >= 0) audioEx.selectTrack(audioTrack);
            videoEx.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            if (audioTrack >= 0) {
                audioEx.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            muxer.start();

            ByteBuffer videoBuffer = ByteBuffer.allocateDirect(8 * 1024 * 1024);
            ByteBuffer audioBuffer = ByteBuffer.allocateDirect(2 * 1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long videoPts = nextPts(videoEx, videoBuffer);
            long audioPts = audioTrack >= 0 ? nextPts(audioEx, audioBuffer) : -1;
            long firstPts = -1;
            long written = 0;
            int videoWritten = 0;

            while (videoPts >= 0 || audioPts >= 0) {
                boolean useVideo;
                if (videoPts < 0) useVideo = false;
                else if (audioPts < 0) useVideo = true;
                else useVideo = videoPts <= audioPts;

                long pts = useVideo ? videoPts : audioPts;
                if (pts < 0 || pts >= endUs) {
                    if (useVideo) videoPts = -1; else audioPts = -1;
                    continue;
                }
                if (pts < startUs) {
                    if (useVideo) videoPts = nextPts(videoEx, videoBuffer);
                    else audioPts = nextPts(audioEx, audioBuffer);
                    continue;
                }
                if (firstPts < 0) firstPts = pts;
                int size = useVideo ? videoBuffer.limit() : audioBuffer.limit();
                if (size <= 0) {
                    if (useVideo) videoPts = nextPts(videoEx, videoBuffer);
                    else audioPts = nextPts(audioEx, audioBuffer);
                    continue;
                }
                // Las banderas del extractor no son las del muxer: se
                // traduce solo el fotograma clave (lint WrongConstant).
                int banderasExtractor = useVideo
                        ? videoEx.getSampleFlags()
                        : audioEx.getSampleFlags();
                int banderasMuxer = (banderasExtractor
                        & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                info.set(0, size, Math.max(0, pts - firstPts), banderasMuxer);
                muxer.writeSampleData(useVideo ? muxVideo : muxAudio,
                        useVideo ? videoBuffer : audioBuffer, info);
                written++;
                if (useVideo) {
                    videoWritten++;
                    videoPts = nextPts(videoEx, videoBuffer);
                }
                else audioPts = nextPts(audioEx, audioBuffer);
            }
            if (firstPts < 0 || written == 0 || videoWritten == 0) {
                throw new IOException("El corte no contiene vídeo");
            }
            muxer.stop();
            muxer.release();
            muxer = null;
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
            videoEx.release();
            audioEx.release();
        }
    }

    private static int find(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat format = extractor.getTrackFormat(i);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    private static long nextPts(MediaExtractor extractor, ByteBuffer buffer) {
        buffer.clear();
        int size = extractor.readSampleData(buffer, 0);
        if (size < 0) return -1;
        buffer.position(0);
        buffer.limit(size);
        long pts = extractor.getSampleTime();
        extractor.advance();
        return pts;
    }
}
