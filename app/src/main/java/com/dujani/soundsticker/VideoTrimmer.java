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
import java.util.ArrayList;
import java.util.List;

/** Corta un fragmento sin recodificar, conservando la calidad original. */
public final class VideoTrimmer {

    private VideoTrimmer() {
    }

    public static void trim(Context context, Uri input, File output,
                            long startUs, long endUs) throws IOException {
        if (endUs <= startUs) throw new IOException("Fragmento inválido");
        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            extractor.setDataSource(context, input, null);
            int videoTrack = -1;
            int audioTrack = -1;
            List<Integer> tracks = new ArrayList<>();
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = i;
                    tracks.add(i);
                } else if (mime.startsWith("audio/") && audioTrack < 0) {
                    audioTrack = i;
                    tracks.add(i);
                }
            }
            if (videoTrack < 0) throw new IOException("El vídeo no tiene pista de vídeo");

            muxer = new MediaMuxer(output.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] muxTracks = new int[extractor.getTrackCount()];
            java.util.Arrays.fill(muxTracks, -1);
            for (int track : tracks) {
                muxTracks[track] = muxer.addTrack(extractor.getTrackFormat(track));
                extractor.selectTrack(track);
            }
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            muxer.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            ByteBuffer buffer = ByteBuffer.allocateDirect(8 * 1024 * 1024);
            long firstPts = -1;
            while (true) {
                int track = extractor.getSampleTrackIndex();
                if (track < 0) break;
                if (muxTracks[track] < 0) {
                    extractor.advance();
                    continue;
                }
                long pts = extractor.getSampleTime();
                if (pts < 0 || pts >= endUs) break;
                buffer.clear();
                int size = extractor.readSampleData(buffer, 0);
                if (size < 0) break;
                if (firstPts < 0) firstPts = pts;
                long outPts = Math.max(0, pts - firstPts);
                info.set(0, size, outPts, extractor.getSampleFlags());
                muxer.writeSampleData(muxTracks[track], buffer, info);
                extractor.advance();
            }
            if (firstPts < 0) throw new IOException("No se pudo cortar el fragmento");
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
            extractor.release();
        }
    }
}
