/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * Fuente única del tipo MIME real de los archivos que comparte la app.
 *
 * No basta con mirar la extensión: un MP4 renombrado a .webp o un archivo de
 * texto renombrado a .mp4 no deben anunciarse con un MIME que WhatsApp no
 * pueda reproducir. Para los formatos multimedia conocidos se comprueba la
 * firma binaria antes de compartir.
 *
 * El valor desconocido sigue siendo application/octet-stream, pero solo
 * cuando el formato realmente no se puede identificar; nunca para MP3, WebP,
 * OGG, MP4 ni ZIP.
 */
public final class MediaMime {

    public static final String UNKNOWN = "application/octet-stream";
    public static final String WASTICKERS = "application/wastickers";
    public static final String STK = "application/x-sticker-whatsapp";
    public static final String ZIP = "application/zip";
    public static final String WEBP = "image/webp";
    public static final String PNG = "image/png";
    public static final String JPEG = "image/jpeg";
    public static final String GIF = "image/gif";
    public static final String MP4 = "video/mp4";
    public static final String WEBM = "video/webm";
    public static final String MATROSKA = "video/x-matroska";
    public static final String OGG = "audio/ogg";
    public static final String MP3 = "audio/mpeg";
    public static final String M4A = "audio/mp4";
    public static final String WAV = "audio/wav";
    public static final String AAC = "audio/aac";
    public static final String FLAC = "audio/flac";
    public static final String PDF = "application/pdf";
    public static final String JSON = "application/json";
    public static final String TEXT = "text/plain";

    private MediaMime() {
    }

    /** MIME por extensión, sin tocar el disco. */
    public static String forName(String name) {
        if (name == null) return UNKNOWN;
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".wastickers")) return WASTICKERS;
        if (lower.endsWith(".stk")) return STK;
        if (lower.endsWith(".webp")) return WEBP;
        if (lower.endsWith(".png")) return PNG;
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return JPEG;
        if (lower.endsWith(".gif")) return GIF;
        if (lower.endsWith(".mp4")) return MP4;
        if (lower.endsWith(".webm")) return WEBM;
        if (lower.endsWith(".mkv")) return MATROSKA;
        if (lower.endsWith(".ogg") || lower.endsWith(".opus")) return OGG;
        if (lower.endsWith(".mp3")) return MP3;
        if (lower.endsWith(".m4a")) return M4A;
        if (lower.endsWith(".wav")) return WAV;
        if (lower.endsWith(".aac")) return AAC;
        if (lower.endsWith(".flac")) return FLAC;
        if (lower.endsWith(".zip")) return ZIP;
        if (lower.endsWith(".pdf")) return PDF;
        if (lower.endsWith(".json")) return JSON;
        if (lower.endsWith(".txt") || lower.endsWith(".md")) return TEXT;
        return UNKNOWN;
    }

    public static String forFile(File file) {
        return file == null ? UNKNOWN : forName(file.getName());
    }

    /**
     * Devuelve el MIME deducido de los primeros bytes, o null si el contenido
     * no corresponde a ningún formato multimedia/contenedor conocido.
     */
    public static String sniff(File file) {
        if (file == null || !file.isFile() || file.length() < 8) return null;
        byte[] h = new byte[16];
        int n;
        try (FileInputStream in = new FileInputStream(file)) {
            n = in.read(h);
        } catch (IOException e) {
            return null;
        }
        if (n < 8) return null;

        if (startsWith(h, n, 0, "RIFF") && startsWith(h, n, 8, "WEBP")) return WEBP;
        if (startsWith(h, n, 0, "RIFF") && startsWith(h, n, 8, "WAVE")) return WAV;
        if (startsWith(h, n, 0, "OggS")) return OGG;
        if (startsWith(h, n, 0, "fLaC")) return FLAC;
        if (startsWith(h, n, 0, "GIF8")) return GIF;
        if (h[0] == (byte) 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G'
                && h[4] == 0x0D && h[5] == 0x0A && h[6] == 0x1A && h[7] == 0x0A) {
            return PNG;
        }
        if (h[0] == (byte) 0xFF && h[1] == (byte) 0xD8 && h[2] == (byte) 0xFF) {
            return JPEG;
        }
        if (h[0] == 'P' && h[1] == 'K'
                && (h[2] == 3 || h[2] == 5 || h[2] == 7)) {
            return ZIP;
        }
        if (n >= 12 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') {
            String brand = new String(h, 8, 4, java.nio.charset.StandardCharsets.US_ASCII)
                    .toUpperCase(Locale.US);
            if (brand.startsWith("M4A") || brand.startsWith("F4A")) return M4A;
            return MP4;
        }
        if (h[0] == 0x1A && h[1] == 0x45 && h[2] == (byte) 0xDF && h[3] == (byte) 0xA3) {
            return WEBM;
        }
        if (startsWith(h, n, 0, "ID3")) return MP3;
        if (h[0] == (byte) 0xFF && (h[1] & 0xF6) == 0xF0) return AAC;
        if (h[0] == (byte) 0xFF && (h[1] & 0xE0) == 0xE0) return MP3;
        if (startsWith(h, n, 0, "%PDF-")) return PDF;
        return null;
    }

    /**
     * Resuelve y valida el MIME que se va a anunciar al compartir.
     *
     * Si el archivo declara un tipo multimedia y la firma binaria pertenece a
     * otra familia, se rechaza con un mensaje claro en lugar de enviar un
     * archivo que WhatsApp mostrará como BIN o que no podrá reproducir.
     */
    public static String validated(File file, String requested) {
        if (file == null || !file.isFile()) {
            throw new IllegalArgumentException("El archivo no existe");
        }
        if (file.length() <= 0L) {
            throw new IllegalArgumentException("El archivo está vacío");
        }
        String declared = requested == null ? "" : requested.trim();
        if (declared.isEmpty() || declared.equals("*/*") || declared.equals(UNKNOWN)) {
            String byName = forFile(file);
            declared = byName.equals(UNKNOWN) ? UNKNOWN : byName;
        }

        String real = sniff(file);
        if (real == null) {
            if (isMedia(declared)) {
                throw new IllegalArgumentException(
                        "El archivo no tiene una firma válida para " + declared
                                + "; no se enviará como BIN.");
            }
            return declared;
        }
        if (declared.equals(UNKNOWN)) return real;

        String familyDeclared = family(declared);
        String familyReal = family(real);
        if (familyDeclared != null && familyReal != null
                && !familyDeclared.equals(familyReal)) {
            throw new IllegalArgumentException(
                    "El contenido real es " + real + ", no " + declared
                            + ". Corrige la conversión antes de compartir.");
        }
        if (isContainerOrMedia(declared) && !sameFormat(declared, real)) {
            throw new IllegalArgumentException(
                    "El archivo se llama " + file.getName() + " pero contiene "
                            + real + "; no se anunciará como " + declared + ".");
        }
        return declared;
    }

    private static boolean sameFormat(String declared, String real) {
        if (declared.equals(ZIP) || declared.equals(STK) || declared.equals(WASTICKERS)) {
            return real.equals(ZIP);
        }
        if (declared.equals(WEBP)) return real.equals(WEBP);
        if (declared.equals(PNG)) return real.equals(PNG);
        if (declared.equals(JPEG)) return real.equals(JPEG);
        if (declared.equals(GIF)) return real.equals(GIF);
        if (declared.equals(MP3)) return real.equals(MP3);
        if (declared.equals(OGG)) return real.equals(OGG);
        if (declared.equals(M4A)) return real.equals(M4A) || real.equals(MP4);
        if (declared.equals(MP4)) return real.equals(MP4);
        if (declared.equals(WEBM)) return real.equals(WEBM);
        if (declared.equals(MATROSKA)) return real.equals(WEBM) || real.equals(MATROSKA);
        if (declared.equals(WAV)) return real.equals(WAV);
        if (declared.equals(AAC)) return real.equals(AAC);
        if (declared.equals(FLAC)) return real.equals(FLAC);
        return true;
    }

    private static boolean isContainerOrMedia(String mime) {
        return isMedia(mime)
                || mime.equals(ZIP) || mime.equals(STK) || mime.equals(WASTICKERS);
    }

    private static boolean isMedia(String mime) {
        return mime.startsWith("image/")
                || mime.startsWith("video/")
                || mime.startsWith("audio/");
    }

    private static String family(String mime) {
        int slash = mime == null ? -1 : mime.indexOf('/');
        return slash > 0 ? mime.substring(0, slash) : null;
    }

    private static boolean startsWith(byte[] data, int length, int offset, String text) {
        if (offset + text.length() > length) return false;
        for (int i = 0; i < text.length(); i++) {
            if (data[offset + i] != (byte) text.charAt(i)) return false;
        }
        return true;
    }
}
