/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Referencia persistente al último sticker creado correctamente.
 *
 * Guarda el pack, el archivo WebP real y, si existe, su par Ogg/Opus. La
 * referencia solo se escribe después de validar el archivo; al resolverla se
 * vuelve a comprobar que todo siga existiendo y pueda abrirse. Si la
 * referencia guardada ya no sirve, se reconstruye desde el último pack válido
 * para no perder el reenvío tras reiniciar o actualizar la app.
 */
public final class LastStickerStore {

    private static final String PREFS = "last_sticker_store";
    private static final String KEY = "ultimo";

    public static final String KIND_STATIC = "static";
    public static final String KIND_ANIMATED = "animated";
    public static final String KIND_AUDIO = "audio";

    public static final class Registro {
        public String packId;
        public String stickerFile;
        public String webpPath;
        public String oggFile;
        public String oggPath;
        public String mediaPath;
        public String kind;
        public long savedAt;
    }

    public static final class Resuelto {
        public StickerPackBuilder.Pack pack;
        public StickerPackBuilder.StickerFile sticker;
        public SoundStickerWriter.SoundSticker sound;
        public File media;
        public String kind;
        public long savedAt;

        public File webp(Context context) {
            if (sticker == null || context == null) return null;
            return new File(StickerPackBuilder.dir(context, pack.id), sticker.fileName);
        }

        public boolean conAudio() {
            return sound != null && sound.webp != null && sound.webp.isFile()
                    && sound.ogg != null && sound.ogg.isFile();
        }
    }

    private LastStickerStore() {
    }

    /**
     * Guarda el último sticker validado. `ogg` debe ser el Ogg/Opus que
     * acompaña al WebP; si está fuera del directorio del pack se copia allí
     * para que la referencia no dependa de archivos temporales o compartidos.
     */
    public static void record(Context context, StickerPackBuilder.Pack pack,
                              String stickerFile, File ogg, File media, String kind) {
        if (context == null || pack == null || pack.id == null
                || stickerFile == null || stickerFile.trim().isEmpty()) {
            return;
        }
        File dir = StickerPackBuilder.dir(context, pack.id);
        File webp = new File(dir, stickerFile);
        if (!webpValido(webp)) return;
        // Un registro declarado con audio sin su Ogg no se guarda como
        // sticker silencioso: se conserva el último válido anterior.
        if (KIND_AUDIO.equals(kind)
                && (ogg == null || !ogg.isFile() || ogg.length() <= 0)) {
            return;
        }

        File oggFinal = null;
        if (ogg != null && ogg.isFile() && ogg.length() > 0) {
            // Validar el par COMPLETO antes de tocar el destino: antes se
            // copiaba encima y un Ogg inválido destruía el anterior bueno.
            if (!oggValido(webp, ogg)) return;
            oggFinal = new File(dir, ogg.getName());
            if (!oggFinal.equals(ogg)) {
                File temporal = new File(dir,
                        ogg.getName() + ".tmp-" + System.nanoTime());
                try {
                    copiar(ogg, temporal);
                    if (!oggValido(webp, temporal)) {
                        temporal.delete();
                        return;
                    }
                    if (!temporal.renameTo(oggFinal)) {
                        temporal.delete();
                        return;
                    }
                } catch (Exception e) {
                    temporal.delete();
                    return;
                }
            }
            if (!oggValido(webp, oggFinal)) return;
        }

        Registro registro = new Registro();
        registro.packId = pack.id;
        registro.stickerFile = webp.getName();
        registro.webpPath = webp.getAbsolutePath();
        registro.oggFile = oggFinal == null ? null : oggFinal.getName();
        registro.oggPath = oggFinal == null ? null : oggFinal.getAbsolutePath();
        registro.mediaPath = media != null && media.isFile()
                ? media.getAbsolutePath() : null;
        registro.kind = kind == null || kind.isEmpty()
                ? (oggFinal == null
                ? (pack.animated ? KIND_ANIMATED : KIND_STATIC)
                : KIND_AUDIO) : kind;
        registro.savedAt = System.currentTimeMillis();
        // «Reenviable» debe sobrevivir a la muerte del proceso: el
        // registro se escribe en archivo temporal, se sincroniza a disco
        // y se renombra atómicamente; las preferencias quedan de espejo.
        String json = toJson(registro).toString();
        escribirRegistroDurable(context, json);
        prefs(context).edit().putString(KEY, json).apply();
    }

    public static void clear(Context context) {
        archivoRegistro(context).delete();
        prefs(context).edit().remove(KEY).apply();
    }

    private static File archivoRegistro(Context context) {
        return new File(context.getFilesDir(), "last_sticker_store.json");
    }

    private static void escribirRegistroDurable(Context context, String json) {
        File destino = archivoRegistro(context);
        File temporal = new File(context.getFilesDir(),
                "last_sticker_store.json.tmp-" + System.nanoTime());
        try (FileOutputStream out = new FileOutputStream(temporal)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
        } catch (Exception e) {
            temporal.delete();
            return;
        }
        if (!temporal.renameTo(destino)) {
            temporal.delete();
        }
    }

    private static String leerRegistroDurable(Context context) {
        File archivo = archivoRegistro(context);
        if (!archivo.isFile() || archivo.length() <= 0
                || archivo.length() > 64 * 1024) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(archivo)) {
            byte[] datos = new byte[(int) archivo.length()];
            int leidos = 0;
            while (leidos < datos.length) {
                int n = in.read(datos, leidos, datos.length - leidos);
                if (n < 0) break;
                leidos += n;
            }
            return new String(datos, 0, leidos, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Devuelve exactamente el último sticker registrado. Si hay registro y
     * ya no valida, devuelve null: jamás se sustituye por otro sticker
     * anterior ni se degrada a mudo. El escaneo del último pack solo se usa
     * cuando nunca hubo registro (instalaciones anteriores).
     */
    public static Resuelto resolve(Context context) {
        if (context == null) return null;
        Registro registro = load(context);
        if (registro != null) return validar(context, registro);
        return escanearUltimoPack(context);
    }

    /** Motivo legible si el último registrado ya no puede reenviarse. */
    public static String motivoNoDisponible(Context context) {
        Registro registro = load(context);
        if (registro == null) {
            return "Todavía no hay ningún sticker creado para reenviar.";
        }
        if (KIND_AUDIO.equals(registro.kind)) {
            return "El último sticker (" + registro.stickerFile + ") ya no "
                    + "tiene su par WebP+Ogg íntegro. No se enviará otro "
                    + "sticker en su lugar ni una versión muda; vuelve a "
                    + "crear el pack con audio.";
        }
        return "El último sticker (" + registro.stickerFile + ") ya no "
                + "existe o no valida. No se enviará otro en su lugar.";
    }

    public static Registro load(Context context) {
        Registro registro = parsear(leerRegistroDurable(context));
        if (registro != null) return registro;
        // Migración (instalaciones anteriores guardaban solo en prefs) y
        // respaldo: si el archivo durable quedó corrupto o truncado, el
        // espejo en preferencias sigue siendo el último registro válido;
        // sin esto se caía al escaneo del pack y un par con audio podía
        // degradarse a un WebP silencioso.
        return parsear(prefs(context).getString(KEY, null));
    }

    private static Registro parsear(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject object = new JSONObject(json);
            Registro registro = new Registro();
            registro.packId = object.optString("pack", "");
            registro.stickerFile = object.optString("sticker", "");
            registro.webpPath = object.optString("webp", "");
            registro.oggFile = object.optString("ogg", "");
            registro.oggPath = object.optString("oggPath", "");
            registro.mediaPath = object.optString("media", "");
            registro.kind = object.optString("kind", "");
            registro.savedAt = object.optLong("savedAt", 0L);
            if (registro.packId.isEmpty() || registro.stickerFile.isEmpty()) return null;
            return registro;
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject toJson(Registro registro) {
        JSONObject object = new JSONObject();
        try {
            object.put("pack", registro.packId);
            object.put("sticker", registro.stickerFile);
            object.put("webp", registro.webpPath == null ? "" : registro.webpPath);
            object.put("ogg", registro.oggFile == null ? "" : registro.oggFile);
            object.put("oggPath", registro.oggPath == null ? "" : registro.oggPath);
            object.put("media", registro.mediaPath == null ? "" : registro.mediaPath);
            object.put("kind", registro.kind);
            object.put("savedAt", registro.savedAt);
        } catch (Exception ignored) {
        }
        return object;
    }

    private static Resuelto validar(Context context, Registro registro) {
        if (registro == null) return null;
        StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, registro.packId);
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) return null;
        File dir = StickerPackBuilder.dir(context, pack.id);
        if (!dir.isDirectory()) return null;

        File webp = registro.webpPath != null && !registro.webpPath.isEmpty()
                ? new File(registro.webpPath)
                : new File(dir, registro.stickerFile);
        if (!webpValido(webp)) return null;

        StickerPackBuilder.StickerFile sticker = buscarSticker(pack, webp.getName());
        if (sticker == null) {
            // Los pares de audio usan nombres propios (sound_sticker_N.webp)
            // que no forman parte del manifiesto del pack.
            sticker = new StickerPackBuilder.StickerFile(
                    webp.getName(), "🔊", pack.name);
        }

        SoundStickerWriter.SoundSticker sound = null;
        if (registro.oggFile != null && !registro.oggFile.isEmpty()) {
            File ogg = registro.oggPath != null && !registro.oggPath.isEmpty()
                    ? new File(registro.oggPath)
                    : new File(dir, registro.oggFile);
            if (!oggValido(webp, ogg)) return null;
            sound = sound(webp, ogg, pack);
            // Sin par construible no hay reenvío: jamás el WebP mudo.
            if (sound == null) return null;
        } else if (KIND_AUDIO.equals(registro.kind)) {
            // Declarado con audio pero sin Ogg registrado: no se degrada
            // a silencioso devolviendo solo el WebP.
            return null;
        }

        Resuelto resuelto = new Resuelto();
        resuelto.pack = pack;
        resuelto.sticker = sticker;
        resuelto.sound = sound;
        resuelto.media = primerArchivo(registro.mediaPath, pack.sourcePath);
        resuelto.kind = registro.kind == null || registro.kind.isEmpty()
                ? (sound != null ? KIND_AUDIO
                : (pack.animated ? KIND_ANIMATED : KIND_STATIC))
                : registro.kind;
        resuelto.savedAt = registro.savedAt;
        return resuelto;
    }

    /**
     * Recuperación sin referencia guardada (instalaciones anteriores o
     * preferencias borradas): usa el último pack real y valida sus archivos.
     */
    private static Resuelto escanearUltimoPack(Context context) {
        StickerPackBuilder.Pack pack = StickerPackBuilder.lastPack(context);
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) return null;
        File dir = StickerPackBuilder.dir(context, pack.id);
        if (!dir.isDirectory()) return null;

        // Si hay pares de audio, solo se acepta uno completo y verificado:
        // nunca se degrada silenciosamente a un WebP sin audio.
        SoundStickerWriter.SoundSticker sound = mejorParDeAudio(dir, pack);
        if (sound != null) {
            Resuelto resuelto = new Resuelto();
            resuelto.pack = pack;
            resuelto.sticker = new StickerPackBuilder.StickerFile(
                    sound.webp.getName(), "🔊", pack.name);
            resuelto.sound = sound;
            resuelto.media = primerArchivo(pack.sourcePath);
            resuelto.kind = KIND_AUDIO;
            resuelto.savedAt = pack.createdAt;
            return resuelto;
        }
        if (contieneParesDeAudio(dir)) return null;

        for (int i = pack.stickers.size() - 1; i >= 0; i--) {
            StickerPackBuilder.StickerFile sticker = pack.stickers.get(i);
            File webp = new File(dir, sticker.fileName);
            if (!webpValido(webp)) continue;
            Resuelto resuelto = new Resuelto();
            resuelto.pack = pack;
            resuelto.sticker = sticker;
            resuelto.media = primerArchivo(pack.sourcePath);
            resuelto.kind = pack.animated ? KIND_ANIMATED : KIND_STATIC;
            resuelto.savedAt = pack.createdAt;
            return resuelto;
        }
        return null;
    }

    private static SoundStickerWriter.SoundSticker mejorParDeAudio(
            File dir, StickerPackBuilder.Pack pack) {
        File[] archivos = dir.listFiles();
        if (archivos == null) return null;
        SoundStickerWriter.SoundSticker mejor = null;
        int mejorNumero = -1;
        for (File webp : archivos) {
            String nombre = webp.getName();
            if (!nombre.startsWith("sound_sticker_") || !nombre.endsWith(".webp")) continue;
            int numero = numeroDePar(nombre);
            if (numero < mejorNumero) continue;
            File ogg = new File(dir, nombre.substring(0, nombre.length() - 5) + ".ogg");
            if (!webpValido(webp) || !oggValido(webp, ogg)) continue;
            mejor = sound(webp, ogg, pack);
            mejorNumero = numero;
        }
        return mejor;
    }

    private static boolean contieneParesDeAudio(File dir) {
        File[] archivos = dir.listFiles();
        if (archivos == null) return false;
        for (File archivo : archivos) {
            if (archivo.getName().startsWith("sound_sticker_")
                    && archivo.getName().endsWith(".webp")) return true;
        }
        return false;
    }

    private static int numeroDePar(String nombre) {
        int inicio = nombre.indexOf("sound_sticker_");
        if (inicio < 0) return -1;
        inicio += "sound_sticker_".length();
        int fin = nombre.indexOf('.', inicio);
        if (fin <= inicio) return -1;
        try {
            return Integer.parseInt(nombre.substring(inicio, fin));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static StickerPackBuilder.StickerFile buscarSticker(
            StickerPackBuilder.Pack pack, String fileName) {
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            if (sticker.fileName.equals(fileName)) return sticker;
        }
        return null;
    }

    private static SoundStickerWriter.SoundSticker sound(
            File webp, File ogg, StickerPackBuilder.Pack pack) {
        try {
            SoundStickerWriter.SoundSticker sound = new SoundStickerWriter.SoundSticker();
            sound.webp = webp;
            sound.ogg = ogg;
            sound.name = pack.name;
            sound.sha256 = SoundStickerWriter.sha256Declarado(webp);
            sound.stickerSha256 = SoundStickerWriter.sha256Base64(webp);
            sound.audioBytes = ogg.length();
            return sound.sha256 == null ? null : sound;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean webpValido(File file) {
        // Formato real completo: firma, 512×512 y límite de WhatsApp,
        // no solo cabecera y dimensiones cualesquiera.
        if (file == null || !file.isFile() || file.length() <= 0) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] header = new byte[12];
            raf.readFully(header);
            if (!fourCC(header, 0, "RIFF") || !fourCC(header, 8, "WEBP")) return false;
        } catch (Exception e) {
            return false;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth != 512 || bounds.outHeight != 512) return false;
        long max = PackValidator.isAnimatedWebp(file)
                ? PackValidator.ANIMATED_MAX_BYTES
                : PackValidator.STATIC_MAX_BYTES;
        if (file.length() > max) return false;
        if (PackValidator.isAnimatedWebp(file)
                && PackValidator.animationDurationMs(file) <= 0) return false;
        return true;
    }

    private static boolean oggValido(File webp, File ogg) {
        // Validación completa del par (hash, duraciones iguales, Ogg íntegro
        // y decodificación PCM), no solo cabecera OggS + hash.
        return SoundStickerWriter.validarPar(webp, ogg) == null;
    }

    private static boolean fourCC(byte[] data, int offset, String text) {
        if (data == null || offset < 0 || offset + 4 > data.length) return false;
        byte[] esperado = text.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < 4; i++) {
            if (data[offset + i] != esperado[i]) return false;
        }
        return true;
    }

    private static File primerArchivo(String... rutas) {
        if (rutas == null) return null;
        for (String ruta : rutas) {
            if (ruta == null || ruta.isEmpty()) continue;
            File file = new File(ruta);
            if (file.isFile() && file.length() > 0) return file;
        }
        return null;
    }

    private static void copiar(File origen, File destino) throws Exception {
        File padre = destino.getParentFile();
        if (padre != null && !padre.isDirectory() && !padre.mkdirs()) {
            throw new java.io.IOException("No se pudo crear " + padre);
        }
        try (InputStream in = new FileInputStream(origen);
             OutputStream out = new FileOutputStream(destino)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            out.flush();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
