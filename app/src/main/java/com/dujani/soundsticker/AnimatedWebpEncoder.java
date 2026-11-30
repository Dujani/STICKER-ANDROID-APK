package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.ImageFormat;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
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
    public static final int MAX_BYTES = 500_000;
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

    private AnimatedWebpEncoder() {
    }

    /** @return duración real del WebP en milisegundos. */
    public static long encode(Context context, File source, long startUs, long endUs,
                              File outFile, Listener listener) throws IOException {
        return encode(context, source, startUs, endUs, outFile, BITRATE, listener);
    }

    public static long encode(Context context, File source, long startUs, long endUs,
                              File outFile, int bitrate, Listener listener) throws IOException {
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
            format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0);
            if (choice.cbr) {
                format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            }
            encoder = MediaCodec.createByCodecName(choice.name);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            List<byte[]> frames = new ArrayList<>();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            boolean segmentDone = false;
            long basePtsUs = Long.MIN_VALUE;
            long segmentDurationUs = endUs - startUs;
            long nextRelUs = 0;
            int fed = 0;
            int maxFrames = (int) (segmentDurationUs / FRAME_US) + 2;

            while (!outputDone) {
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
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0) {
                        long ptsUs = info.presentationTimeUs;
                        if (basePtsUs == Long.MIN_VALUE && ptsUs >= startUs) {
                            basePtsUs = ptsUs;
                        }
                        if (basePtsUs != Long.MIN_VALUE) {
                            long relUs = ptsUs - basePtsUs;
                            if (relUs >= segmentDurationUs) {
                                segmentDone = true;
                            } else if (fed < maxFrames && relUs >= nextRelUs) {
                                Image image = decoder.getOutputImage(outIndex);
                                if (image != null) {
                                    byte[] yuv = toYuv(image, choice.colorFormat);
                                    image.close();
                                    feedEncoder(encoder, yuv, fed * FRAME_US, info);
                                    drainEncoder(encoder, frames, info);
                                    fed++;
                                    nextRelUs += FRAME_US;
                                    if (listener != null) {
                                        int percent = (int) Math.min(96,
                                                relUs * 100 / Math.max(1, segmentDurationUs));
                                        listener.onProgress(percent,
                                                "Codificando WebP animado…");
                                    }
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false);
                    if (eos) outputDone = true;
                    if (segmentDone) break;
                }
            }

            int inIndex;
            while ((inIndex = encoder.dequeueInputBuffer(10_000)) < 0) {
                drainEncoder(encoder, frames, info);
            }
            encoder.queueInputBuffer(inIndex, 0, 0, fed * FRAME_US,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            while (!drainEncooderUntilEos(encoder, frames, info)) {
                // seguir drenando
            }

            if (frames.isEmpty()) {
                throw new IOException("El codificador VP8 no generó ningún fotograma");
            }

            long durationMs = (long) frames.size() * FRAME_DURATION_MS;
            byte[] webp = WebpMuxer.build(frames, SIZE, FRAME_DURATION_MS);
            if (webp.length > MAX_BYTES) {
                throw new IOException("El WebP animado ocupa " + webp.length
                        + " bytes y WhatsApp admite " + MAX_BYTES);
            }
            try (FileOutputStream stream = new FileOutputStream(outFile)) {
                stream.write(webp);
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

    private static final class Vp8Encoder {
        String name;
        int colorFormat;
        boolean cbr;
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
                    encoder.cbr = capabilities.getEncoderCapabilities()
                            .isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities
                                    .BITRATE_MODE_CBR);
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

    private static void feedEncoder(MediaCodec encoder, byte[] yuv, long ptsUs,
                                    MediaCodec.BufferInfo info) throws IOException {
        int index;
        while ((index = encoder.dequeueInputBuffer(10_000)) < 0) {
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

    /** Muxer mínimo de WebP animado (RIFF + VP8X + ANIM + ANMF/VP8). */
    static final class WebpMuxer {

        static byte[] build(List<byte[]> frames, int size, int frameDurationMs) {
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

            for (byte[] frame : frames) {
                ByteArrayOutputStream anmf = new ByteArrayOutputStream();
                le24(anmf, 0); // x/2
                le24(anmf, 0); // y/2
                le24(anmf, size - 1);
                le24(anmf, size - 1);
                le24(anmf, frameDurationMs);
                anmf.write(0); // sin mezcla, sin dispose
                chunk(anmf, "VP8 ", frame);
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
