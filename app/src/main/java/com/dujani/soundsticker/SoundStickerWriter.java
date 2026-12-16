/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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

    /** Nombre visible en WhatsApp; nunca se usa como identificador interno. */
    public static final String AUTOR_VISIBLE = "Laboratorio de stickers";

    public static final class SoundSticker {
        public File webp;
        public File ogg;
        public String name;
        public String sha256;
        public String stickerSha256;
        public long audioBytes;
    }

    private static final java.util.concurrent.atomic.AtomicLong SECUENCIA =
            new java.util.concurrent.atomic.AtomicLong();

    private SoundStickerWriter() {
    }

    /** Borra subcarpetas de generaciones de hace más de 24 h. */
    private static void podarSonidosAntiguos(File shared) {
        File[] hijos = shared.listFiles();
        if (hijos == null) return;
        long limite = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
        for (File hijo : hijos) {
            if (hijo.isDirectory() && hijo.getName().startsWith("sonido-")
                    && hijo.lastModified() < limite) {
                File[] dentro = hijo.listFiles();
                if (dentro != null) {
                    for (File f : dentro) f.delete();
                }
                hijo.delete();
            }
        }
    }

    public static SoundSticker create(Context context, File animatedWebp, File ogg,
                                      String packId, String packName, String publisher)
            throws Exception {
        return create(context, animatedWebp, ogg, packId, packName, publisher,
                "sound_sticker");
    }

    /**
     * Igual que [create] pero con nombres propios. En un lote cada sticker
     * recibe su par completo (`sound_sticker_1.webp/.ogg`, ...) sin pisar al
     * anterior; el hash EXIF siempre corresponde a su propio Ogg.
     */
    public static SoundSticker create(Context context, File animatedWebp, File ogg,
                                      String packId, String packName, String publisher,
                                      String baseName)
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
        meta.put("sticker-pack-name", packName == null ? AUTOR_VISIBLE : packName);
        meta.put("sticker-pack-publisher",
                publisher == null ? AUTOR_VISIBLE : publisher);
        meta.put("emojis", new JSONArray().put("🔊"));
        meta.put("sound-sha256", sha);

        byte[] exif = buildExif(meta.toString().getBytes(StandardCharsets.UTF_8));
        File shared = new File(context.getFilesDir(), "shared");
        if (!shared.isDirectory() && !shared.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta compartida");
        }
        podarSonidosAntiguos(shared);
        // Subcarpeta única por generación: con nombres fijos en shared/,
        // dos generaciones concurrentes se pisaban el par antes de
        // copiarlo al pack y un sticker podía llevar el audio de otro.
        File dir = new File(shared, "sonido-" + System.nanoTime() + "-"
                + SECUENCIA.incrementAndGet());
        if (!dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del sticker con audio");
        }
        String base = baseName == null || baseName.trim().isEmpty()
                ? "sound_sticker" : baseName.trim();
        File outWebp = new File(dir, base + ".webp");
        injectExif(animatedWebp, outWebp, exif);
        File outOgg = new File(dir, base + ".ogg");
        // Copia atómica: temporal + rename, para que una interrupción no
        // deje un Ogg truncado con el hash del archivo bueno.
        File tmpOgg = new File(dir, base + ".ogg.tmp-" + System.nanoTime());
        copy(ogg, tmpOgg);
        if (outOgg.exists() && !outOgg.delete()) {
            tmpOgg.delete();
            throw new IOException("No se pudo reemplazar el audio anterior");
        }
        if (!tmpOgg.renameTo(outOgg)) {
            tmpOgg.delete();
            throw new IOException("No se pudo guardar el audio del sticker");
        }
        // Hash sobre el archivo ya copiado, no sobre el origen.
        sha = sha256Base64(outOgg);

        SoundSticker sticker = new SoundSticker();
        sticker.webp = outWebp;
        sticker.ogg = outOgg;
        sticker.name = packName;
        sticker.sha256 = sha;
        sticker.stickerSha256 = sha256Base64(outWebp);
        sticker.audioBytes = outOgg.length();
        return sticker;
    }

    /** Nombre visible que WhatsApp leerá del EXIF del WebP. */
    public static String nombreDeclarado(File webp) {
        JSONObject meta = leerMeta(webp);
        return meta == null ? null
                : meta.optString("sticker-pack-name", "").trim();
    }

    /** Editor visible que WhatsApp leerá del EXIF del WebP. */
    public static String autorDeclarado(File webp) {
        JSONObject meta = leerMeta(webp);
        return meta == null ? null
                : meta.optString("sticker-pack-publisher", "").trim();
    }

    /**
     * Lee el valor `sound-sha256` que realmente quedó escrito en el EXIF
     * 0x5741 del WebP. Devuelve null si falta el bloque o el campo.
     */
    public static String sha256Declarado(File webp) {
        if (webp == null || !webp.isFile()) return null;
        try {
            byte[] data = readAll(webp);
            String texto = new String(data, StandardCharsets.ISO_8859_1);
            // El JSON real puede escapar «/» como «\/» (org.json lo hace con
            // los hashes Base64). Se parsea el objeto completo en vez de
            // recortar la cadena cruda para no comparar texto escapado con el
            // hash binario real.
            int claveMeta = texto.indexOf("\"sticker-pack-id\"");
            if (claveMeta < 0) return null;
            int inicioObj = texto.lastIndexOf('{', claveMeta);
            int finObj = texto.lastIndexOf('}');
            if (inicioObj < 0 || finObj <= inicioObj) return null;
            JSONObject meta = new JSONObject(texto.substring(inicioObj, finObj + 1));
            return meta.optString("sound-sha256", null);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Lee el JSON completo del EXIF 0x5741. Devuelve null si el WebP no lo
     * tiene. Se usa para cambiar solo el nombre visible sin tocar el hash del
     * audio ni la identidad del pack.
     */
    public static JSONObject leerMeta(File webp) {
        if (webp == null || !webp.isFile()) return null;
        try {
            byte[] data = readAll(webp);
            if (data.length < 20 || data[0] != 'R' || data[1] != 'I'
                    || data[2] != 'F' || data[3] != 'F'
                    || data[8] != 'W' || data[9] != 'E' || data[10] != 'B'
                    || data[11] != 'P') {
                return null;
            }
            int offset = 12;
            while (offset + 8 <= data.length) {
                int size = getInt(data, offset + 4);
                if (size < 0 || offset + 8 + size > data.length) return null;
                String id = new String(data, offset, 4, StandardCharsets.US_ASCII);
                if ("EXIF".equals(id)) {
                    int desde = offset + 8;
                    if (size >= 26) desde += 26; // cabecera TIFF big-endian
                    String texto = new String(data, desde,
                            offset + 8 + size - desde, StandardCharsets.UTF_8);
                    int inicioObj = texto.indexOf('{');
                    int finObj = texto.lastIndexOf('}');
                    if (inicioObj < 0 || finObj <= inicioObj) return null;
                    return new JSONObject(texto.substring(inicioObj, finObj + 1));
                }
                offset += 8 + size + (size & 1);
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Reescribe el EXIF del WebP para que WhatsApp muestre [nombre] como
     * nombre del sticker y [Laboratorio de stickers] como autor. Conserva
     * `sticker-pack-id`, emojis y `sound-sha256`; no toca el Ogg ni la
     * animación. El archivo se reemplaza de forma atómica para que un corte
     * no deje un WebP a medias.
     */
    public static void aplicarNombre(File webp, String nombre, String publisher)
            throws Exception {
        aplicarNombre(webp, nombre, publisher, null);
    }

    /**
     * Igual que [aplicarNombre] pero crea el EXIF de WhatsApp si el WebP no lo
     * tenía (stickers estáticos). El `sticker-pack-id` se conserva o se usa el
     * del pack; nunca se deriva del nombre visible.
     */
    public static void aplicarNombre(File webp, String nombre, String publisher,
                                     String packId) throws Exception {
        if (webp == null || !webp.isFile()) {
            throw new IOException("Falta el WebP del sticker");
        }
        String limpio = limpiarNombre(nombre);
        if (limpio.isEmpty()) {
            throw new IOException("El nombre del sticker está vacío");
        }
        JSONObject meta = leerMeta(webp);
        if (meta == null) {
            meta = new JSONObject();
            meta.put("sticker-pack-id", packId == null || packId.trim().isEmpty()
                    ? "com.dujani.soundsticker" : packId.trim());
            meta.put("emojis", new JSONArray().put("🔊"));
        }
        meta.put("sticker-pack-name", limpio);
        meta.put("sticker-pack-publisher",
                publisher == null || publisher.trim().isEmpty()
                        ? AUTOR_VISIBLE : publisher.trim());
        byte[] exif = buildExif(meta.toString().getBytes(StandardCharsets.UTF_8));
        File temporal = new File(webp.getParentFile(),
                webp.getName() + ".nombre.tmp");
        injectExif(webp, temporal, exif);
        if (!temporal.renameTo(webp)) {
            copy(temporal, webp);
            temporal.delete();
        }
    }

    /**
     * Aplica nombres a varios WebP como una transacción: respaldo de cada
     * original, aplicación sobre copias de trabajo y sustitución solo si
     * todos salen bien. Si algo falla a mitad, rollback completo: ningún
     * sticker queda renombrado a medias. Debe llamarse fuera del hilo UI.
     */
    public static void aplicarNombresTransaccional(
            java.util.List<File> archivos, java.util.List<String> nombres,
            String publisher, String packId) throws Exception {
        if (archivos == null || nombres == null
                || archivos.size() != nombres.size()) {
            throw new IOException("Lista de nombres incompleta");
        }
        String sello = System.nanoTime() + "";
        java.util.List<File> respaldos = new ArrayList<>();
        java.util.List<File> trabajos = new ArrayList<>();
        try {
            for (int i = 0; i < archivos.size(); i++) {
                File original = archivos.get(i);
                if (original == null || !original.isFile()) {
                    throw new IOException("Falta el WebP del sticker " + (i + 1));
                }
                File respaldo = new File(original.getParentFile(),
                        original.getName() + ".respaldo-nombre-" + sello);
                copy(original, respaldo);
                respaldos.add(respaldo);
                File trabajo = new File(original.getParentFile(),
                        original.getName() + ".trabajo-nombre-" + sello);
                copy(original, trabajo);
                trabajos.add(trabajo);
                aplicarNombre(trabajo, nombres.get(i), publisher, packId);
            }
            // Todos preparados: sustitución de cada original por su trabajo.
            for (int i = 0; i < archivos.size(); i++) {
                File original = archivos.get(i);
                File trabajo = trabajos.get(i);
                if (!trabajo.renameTo(original)) {
                    copy(trabajo, original);
                    trabajo.delete();
                }
            }
            for (File respaldo : respaldos) respaldo.delete();
        } catch (Exception e) {
            // Rollback: restaurar cada original desde su respaldo.
            for (int i = 0; i < respaldos.size(); i++) {
                try {
                    File original = archivos.get(i);
                    File respaldo = respaldos.get(i);
                    if (respaldo.isFile()) {
                        copy(respaldo, original);
                        respaldo.delete();
                    }
                } catch (Exception ignored) {
                    // El respaldo queda junto al sticker para recuperación.
                }
            }
            for (File trabajo : trabajos) trabajo.delete();
            throw e;
        }
    }

    /** Nombre visible: sin controles, sin saltos y con un máximo razonable. */
    public static String limpiarNombre(String nombre) {
        if (nombre == null) return "";
        String limpio = nombre
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('\t', ' ')
                .replaceAll("[\\p{Cntrl}]", "")
                .trim()
                .replaceAll("\\s{2,}", " ");
        if (limpio.length() > 60) limpio = limpio.substring(0, 60).trim();
        return limpio;
    }

    /**
     * Duración real de la animación WebP sumando los tiempos de cada ANMF.
     * El audio se alinea a este valor, no al solicitado, para que ambos
     * componentes terminen exactamente a la vez.
     */
    public static long duracionMs(File webp) {
        if (webp == null || !webp.isFile()) return 0L;
        try {
            byte[] data = readAll(webp);
            if (data.length < 12) return 0L;
            long total = 0L;
            int offset = 12;
            while (offset + 8 <= data.length) {
                String id = new String(data, offset, 4, StandardCharsets.US_ASCII);
                int size = getInt(data, offset + 4);
                if (size < 0 || offset + 8 + size > data.length) break;
                if ("ANMF".equals(id) && size >= 16) {
                    int p = offset + 8 + 12;
                    total += (data[p] & 0xFF)
                            | ((data[p + 1] & 0xFF) << 8)
                            | ((data[p + 2] & 0xFF) << 16);
                }
                offset += 8 + size + (size & 1);
            }
            return total;
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * Tolerancia histórica entre sticker y audio. La validación del par
     * exige ahora igualdad exacta (0 ms): lo generado por la app suma
     * exactamente el segmento seleccionado en WebP y en Ogg.
     */
    public static final long TOLERANCIA_DURACION_MS = 60L;

    /**
     * Valida un par completo antes de enviarlo o empaquetarlo: WebP animado
     * dentro del límite de WhatsApp, Ogg/Opus íntegro, hash EXIF igual al
     * SHA-256 real de SU Ogg y duración del audio igual a la del sticker.
     * Devuelve null si el par es válido o el motivo del rechazo. Sin esta
     * comprobación un par roto viajaba en silencio y el sticker llegaba mudo.
     */
    public static String validarPar(File webp, File ogg) {
        return validarPar(webp, ogg, true);
    }

    /**
     * Igual que {@link #validarPar(File, File)}. Con
     * {@code decodificarCompleto=false} se omite la decodificación PCM
     * completa: solo es seguro cuando ese mismo Ogg ya fue decodificado y
     * comparado en esta operación (encodeReport) y el hash EXIF prueba que
     * el archivo final es byte a byte el ya decodificado. Para pares leídos
     * de disco se usa siempre la validación completa.
     */
    public static String validarPar(File webp, File ogg,
                                    boolean decodificarCompleto) {
        if (webp == null || !webp.isFile() || webp.length() == 0) {
            return "falta el WebP del sticker";
        }
        if (ogg == null || !ogg.isFile() || ogg.length() == 0) {
            return "falta el audio Ogg del sticker";
        }
        if (webp.length() > AnimatedWebpEncoder.MAX_BYTES) {
            return "el WebP supera los " + AnimatedWebpEncoder.MAX_BYTES + " bytes de WhatsApp ("
                    + webp.length() + ")";
        }
        if (!esAnimado(webp)) return "el WebP no es animado";
        OggOpusValidator.Result oggValido = OggOpusValidator.validar(ogg);
        if (!oggValido.valido) return "Ogg/Opus rechazado: " + oggValido.motivo;
        try {
            String declarado = sha256Declarado(webp);
            if (declarado == null || !declarado.equals(sha256Base64(ogg))) {
                return "el EXIF no declara el hash de su audio";
            }
        } catch (Exception e) {
            return "no se pudo verificar el hash del audio";
        }
        long duracionWebp = duracionMs(webp);
        if (duracionWebp <= 0) return "no se pudo leer la duración del sticker";
        if (oggValido.durationMs != duracionWebp) {
            return "duración del audio (" + oggValido.durationMs
                    + " ms) distinta de la del sticker (" + duracionWebp + " ms)";
        }
        if (!decodificarCompleto) return null;
        // Decodificación completa: la estructura puede ser perfecta con el
        // audio mudo o truncado; solo el PCM decodificado lo demuestra.
        AudioProbe.Decoded decoded = AudioProbe.decodificarCompleto(ogg);
        long expectedSamples = duracionWebp * 48L;
        if (!decoded.ok || Math.abs(decoded.samples - expectedSamples) > 960L) {
            return "el audio no decodifica completo: " + decoded.samples
                    + " muestras de " + expectedSamples + " " + decoded.error;
        }
        return null;
    }

    /** Confirma que el WebP contiene animación (chunks ANIM/ANMF). */
    public static boolean esAnimado(File webp) {
        if (webp == null || !webp.isFile()) return false;
        try {
            byte[] data = readAll(webp);
            String texto = new String(data, StandardCharsets.ISO_8859_1);
            return texto.contains("ANIM") && texto.contains("ANMF");
        } catch (Exception e) {
            return false;
        }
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
        boolean tieneVp8x = false;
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
                if ("VP8X".equals(id)) {
                    tieneVp8x = true;
                    if (size >= 4) {
                        // Bit EXIF del VP8X: sin él los lectores pueden ignorar
                        // el bloque EXIF y WhatsApp muestra el sticker mudo.
                        chunk[8] = (byte) (chunk[8] | 0x08);
                    }
                }
                chunks.add(chunk);
            }
            offset += 8 + size + (size & 1);
        }
        if (!tieneVp8x) {
            // Los stickers estáticos suelen ser WebP simples. Se les añade un
            // VP8X válido (solo con el bit EXIF) para que WhatsApp lea el
            // nombre y el editor sin recodificar la imagen.
            int[] medidas = medidasWebp(chunks);
            if (medidas == null) {
                throw new IOException("El WebP no declara tamaño de imagen");
            }
            byte[] vp8x = new byte[18];
            vp8x[0] = 'V';
            vp8x[1] = 'P';
            vp8x[2] = '8';
            vp8x[3] = 'X';
            putInt(vp8x, 4, 10);
            vp8x[8] = 0x08; // EXIF
            put24(vp8x, 9, medidas[0] - 1);
            put24(vp8x, 12, medidas[1] - 1);
            chunks.add(0, vp8x);
        }
        byte[] exifChunk = new byte[8 + exif.length + (exif.length & 1)];
        exifChunk[0] = 'E';
        exifChunk[1] = 'X';
        exifChunk[2] = 'I';
        exifChunk[3] = 'F';
        putInt(exifChunk, 4, exif.length);
        System.arraycopy(exif, 0, exifChunk, 8, exif.length);
        // El orden recomendado por el contenedor WebP deja EXIF al final,
        // después de ANIM/ANMF; es el mismo orden que usa WhatsApp.
        chunks.add(exifChunk);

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
            return LecturaLimitada.leerHasta(in, 2 * 1024 * 1024);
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

    /** Tamaño real de un WebP simple (VP8 con pérdida o VP8L sin pérdida). */
    private static int[] medidasWebp(List<byte[]> chunks) {
        for (byte[] chunk : chunks) {
            String id = new String(chunk, 0, 4, StandardCharsets.US_ASCII);
            if (chunk.length < 20) continue;
            int inicio = 8;
            if ("VP8 ".equals(id) && chunk.length >= inicio + 10) {
                int ancho = (chunk[inicio + 6] & 0xFF)
                        | ((chunk[inicio + 7] & 0xFF) << 8);
                int alto = (chunk[inicio + 8] & 0xFF)
                        | ((chunk[inicio + 9] & 0xFF) << 8);
                return new int[]{ancho & 0x3FFF, alto & 0x3FFF};
            }
            if ("VP8L".equals(id) && chunk.length >= inicio + 5) {
                int bits = (chunk[inicio + 1] & 0xFF)
                        | ((chunk[inicio + 2] & 0xFF) << 8)
                        | ((chunk[inicio + 3] & 0xFF) << 16)
                        | ((chunk[inicio + 4] & 0xFF) << 24);
                return new int[]{(bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1};
            }
        }
        return null;
    }

    private static void put24(byte[] data, int offset, int value) {
        data[offset] = (byte) (value & 0xFF);
        data[offset + 1] = (byte) ((value >> 8) & 0xFF);
        data[offset + 2] = (byte) ((value >> 16) & 0xFF);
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
