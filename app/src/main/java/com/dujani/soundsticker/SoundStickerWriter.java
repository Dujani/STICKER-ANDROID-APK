package com.dujani.soundsticker;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Crea el par que usa WhatsApp para los sound stickers:
 *  - Un WebP (idealmente animado) con EXIF TIFF big-endian, tag 0x5741 "WA"
 *    y JSON con "sound-sha256".
 *  - Un Ogg/Opus 48 kHz mono con el audio.
 *
 * WhatsApp los envía como dos adjuntos enlazados por un protobuf privado
 * (audioStickerMessage, campo 134). Una app externa no puede enviar ese
 * mensaje nativo, pero el ZIP conserva el par oficial y la app puede
 * reproducirlo, guardarlo y ofrecer el creador de WhatsApp.
 */
public final class SoundStickerWriter {

    public static final class SoundSticker {
        public File webp;
        public File ogg;
        public String name;
        public String sha256;
        public String stickerSha256;
        public long audioBytes;
    }

    private SoundStickerWriter() {
    }

    public static SoundSticker create(Context context, File animatedWebp, File ogg,
                                      String packId, String packName, String publisher)
            throws Exception {
        if (animatedWebp == null || !animatedWebp.isFile()) {
            throw new IOException("Falta el WebP animado");
        }
        if (ogg == null || !ogg.isFile()) {
            throw new IOException("Falta el audio Ogg/Opus");
        }
        String sha = sha256Base64(ogg);
        JSONObject meta = new JSONObject();
        meta.put("sticker-pack-id", packId);
        meta.put("sticker-pack-name", packName == null ? "Laboratorio de Stickers" : packName);
        meta.put("sticker-pack-publisher",
                publisher == null ? "Laboratorio de Stickers" : publisher);
        meta.put("emojis", new JSONArray().put("🔊"));
        meta.put("sound-sha256", sha);

        byte[] exif = buildExif(meta.toString().getBytes(StandardCharsets.UTF_8));
        File dir = new File(context.getFilesDir(), "shared");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta compartida");
        }
        File outWebp = new File(dir, "sound_sticker.webp");
        injectExif(animatedWebp, outWebp, exif);
        File outOgg = new File(dir, "sound_sticker.ogg");
        copy(ogg, outOgg);

        SoundSticker sticker = new SoundSticker();
        sticker.webp = outWebp;
        sticker.ogg = outOgg;
        sticker.name = packName;
        sticker.sha256 = sha;
        sticker.stickerSha256 = sha256Base64(outWebp);
        sticker.audioBytes = outOgg.length();
        return sticker;
    }

    public static String sha256Base64(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
        }
        return Base64.encodeToString(digest.digest(), Base64.NO_WRAP);
    }

    private static byte[] buildExif(byte[] json) {
        byte[] header = new byte[26];
        header[0] = 0x4d;
        header[1] = 0x4d;
        header[2] = 0x00;
        header[3] = 0x2a;
        putIntBE(header, 4, 8);
        putShortBE(header, 8, 1);
        putShortBE(header, 10, 0x5741);
        putShortBE(header, 12, 7);
        putIntBE(header, 14, json.length);
        putIntBE(header, 18, 26);
        putIntBE(header, 22, 0);
        byte[] out = new byte[header.length + json.length];
        System.arraycopy(header, 0, out, 0, header.length);
        System.arraycopy(json, 0, out, header.length, json.length);
        return out;
    }

    private static void injectExif(File source, File destination, byte[] exif)
            throws IOException {
        byte[] data = readAll(source);
        if (data.length < 12 || data[0] != 'R' || data[1] != 'I'
                || data[2] != 'F' || data[3] != 'F'
                || data[8] != 'W' || data[9] != 'E' || data[10] != 'B' || data[11] != 'P') {
            throw new IOException("El archivo no es un WebP RIFF válido");
        }
        List<byte[]> chunks = new ArrayList<>();
        int offset = 12;
        int insertAt = -1;
        while (offset + 8 <= data.length) {
            int size = getInt(data, offset + 4);
            if (size < 0 || offset + 8 + size > data.length) {
                throw new IOException("WebP truncado");
            }
            String id = new String(data, offset, 4, StandardCharsets.US_ASCII);
            if ("EXIF".equals(id)) {
                // Se reemplaza el EXIF existente.
            } else {
                byte[] chunk = new byte[8 + size + (size & 1)];
                System.arraycopy(data, offset, chunk, 0, 8 + size);
                chunks.add(chunk);
                if ("VP8X".equals(id)) insertAt = chunks.size();
            }
            offset += 8 + size + (size & 1);
        }
        byte[] exifChunk = new byte[8 + exif.length + (exif.length & 1)];
        exifChunk[0] = 'E';
        exifChunk[1] = 'X';
        exifChunk[2] = 'I';
        exifChunk[3] = 'F';
        putInt(exifChunk, 4, exif.length);
        System.arraycopy(exif, 0, exifChunk, 8, exif.length);
        if (insertAt < 0) insertAt = 0;
        chunks.add(insertAt, exifChunk);

        int total = 12;
        for (byte[] chunk : chunks) total += chunk.length;
        byte[] out = new byte[total];
        out[0] = 'R';
        out[1] = 'I';
        out[2] = 'F';
        out[3] = 'F';
        putInt(out, 4, total - 8);
        out[8] = 'W';
        out[9] = 'E';
        out[10] = 'B';
        out[11] = 'P';
        int position = 12;
        for (byte[] chunk : chunks) {
            System.arraycopy(chunk, 0, out, position, chunk.length);
            position += chunk.length;
        }
        try (FileOutputStream stream = new FileOutputStream(destination)) {
            stream.write(out);
        }
    }

    private static byte[] readAll(File file) throws IOException {
        if (file.length() > 2 * 1024 * 1024) throw new IOException("WebP demasiado grande");
        try (InputStream in = new FileInputStream(file)) {
            return in.readAllBytes();
        }
    }

    private static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
    }

    private static int getInt(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    private static void putInt(byte[] data, int offset, int value) {
        data[offset] = (byte) (value & 0xFF);
        data[offset + 1] = (byte) ((value >> 8) & 0xFF);
        data[offset + 2] = (byte) ((value >> 16) & 0xFF);
        data[offset + 3] = (byte) ((value >> 24) & 0xFF);
    }

    private static void putShort(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 8) & 0xFF);
        data[offset + 1] = (byte) (value & 0xFF);
    }

    private static void putIntBE(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 24) & 0xFF);
        data[offset + 1] = (byte) ((value >> 16) & 0xFF);
        data[offset + 2] = (byte) ((value >> 8) & 0xFF);
        data[offset + 3] = (byte) (value & 0xFF);
    }

    private static void putShortBE(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 8) & 0xFF);
        data[offset + 1] = (byte) (value & 0xFF);
    }
}
