/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Exportador de packs y stickers.
 *
 * ZIP: contenedor estándar con manifest.json, tray.png y los WebP.
 * STK: contenedor propio comprimido, con stk.json + manifest.json. No es un
 *      ZIP renombrado: stk.json identifica el formato, la versión y si es un
 *      paquete ("package") o un sticker individual ("single").
 *
 * El lector acepta también .stk antiguos (ZIP renombrado) para no romper
 * archivos ya compartidos.
 */
public final class UniversalZip {

    public static final String MIME = "application/zip";
    public static final String FORMAT = "sticker-whatsapp-android";
    public static final String STK_FORMAT = "sticker-whatsapp-android-stk";
    public static final int VERSION = 1;
    public static final int STK_VERSION = 1;
    private static final long MAX_MEDIA_BYTES = 50L * 1024 * 1024;

    public static final class Content {
        public StickerPackBuilder.Pack pack;
        public final List<MediaItem> media = new ArrayList<>();
        public String stkType;
    }

    private static final class ExportSticker {
        final String name;
        final String emoji;
        final String accessibility;
        final File source;

        ExportSticker(String name, String emoji, String accessibility, File source) {
            this.name = name;
            this.emoji = emoji;
            this.accessibility = accessibility;
            this.source = source;
        }
    }

    private UniversalZip() {
    }

    // ------------------------------------------------------------------ ZIP

    public static File write(Context context, StickerPackBuilder.Pack pack, File media,
                             String mediaName) throws IOException {
        return writeZip(context, pack, pack == null ? null : pack.stickers,
                media, mediaName, null);
    }

    public static File write(Context context, StickerPackBuilder.Pack pack, File media,
                             String mediaName,
                             SoundStickerWriter.SoundSticker sound) throws IOException {
        return write(context, pack, media, mediaName,
                sound == null ? new ArrayList<>() : Collections.singletonList(sound));
    }

    /**
     * ZIP con un par WebP+Ogg por sticker. Cada par conserva su propio hash
     * EXIF y su propio audio; el manifiesto declara todos en `sound_stickers`.
     */
    public static File write(Context context, StickerPackBuilder.Pack pack, File media,
                             String mediaName,
                             List<SoundStickerWriter.SoundSticker> sounds) throws IOException {
        return writeZip(context, pack, pack == null ? null : pack.stickers,
                media, mediaName, sounds);
    }

    // El contenido (WebP, Ogg/Opus, MP4, PNG) ya está comprimido: deflatar
    // a nivel por defecto era CPU casi pura sin reducir tamaño (medido en
    // Termux: 0,36 s frente a 0,03 s para 7 MB incompresibles, mismo
    // tamaño). NO_COMPRESSION mantiene el método DEFLATED, compatible con
    // cualquier lector ZIP/STK.
    public static File writeZip(Context context, StickerPackBuilder.Pack pack,
                                List<StickerPackBuilder.StickerFile> stickers,
                                File media, String mediaName,
                                List<SoundStickerWriter.SoundSticker> sounds)
            throws IOException {
        File dir = sharedDir(context);
        FileNaming.Reservation reservation = FileNaming.reserve(
                context, FileNaming.Category.ZIP, dir);
        return writeArchive(context, pack, stickers, media, mediaName,
                sounds == null ? new ArrayList<>() : sounds,
                reservation, null, Deflater.NO_COMPRESSION, false);
    }

    /**
     * ZIP cuyos pares ya pasaron {@link #paresCompletosDelPack} en esta
     * misma operación: no se vuelven a escanear ni a validar (la validación
     * completa decodifica cada Ogg; repetirla tres veces por apertura del
     * menú lo hacía tardar mucho). Solo debe usarse con pares recién
     * validados por paresCompletosDelPack.
     */
    public static File writeConParesValidados(Context context,
            StickerPackBuilder.Pack pack, File media, String mediaName,
            List<SoundStickerWriter.SoundSticker> sounds) throws IOException {
        File dir = sharedDir(context);
        FileNaming.Reservation reservation = FileNaming.reserve(
                context, FileNaming.Category.ZIP, dir);
        return writeArchive(context, pack,
                pack == null ? null : pack.stickers, media, mediaName,
                sounds == null ? new ArrayList<>() : sounds,
                reservation, null, Deflater.NO_COMPRESSION, true);
    }

    // ------------------------------------------------------------------ STK

    public static File writeStkPackage(Context context, StickerPackBuilder.Pack pack,
                                       File media, String mediaName,
                                       SoundStickerWriter.SoundSticker sound)
            throws IOException {
        return writeStkPackage(context, pack,
                pack == null ? null : pack.stickers, media, mediaName, sound);
    }

    public static File writeStkPackage(Context context, StickerPackBuilder.Pack pack,
                                       List<StickerPackBuilder.StickerFile> stickers,
                                       File media, String mediaName,
                                       SoundStickerWriter.SoundSticker sound)
            throws IOException {
        File dir = sharedDir(context);
        FileNaming.Reservation reservation = FileNaming.reserve(
                context, FileNaming.Category.STK_PACKAGE, dir);
        return writeArchive(context, pack, stickers,
                media, mediaName,
                sound == null ? new ArrayList<>() : Collections.singletonList(sound),
                reservation, "package", Deflater.NO_COMPRESSION, false);
    }

    /** .stk con un único sticker, sin agruparlo con el resto del pack. */
    public static File writeStkSingle(Context context, StickerPackBuilder.Pack pack,
                                      StickerPackBuilder.StickerFile sticker,
                                      File media, String mediaName,
                                      SoundStickerWriter.SoundSticker sound)
            throws IOException {
        if (sticker == null) throw new IOException("No hay sticker para exportar");
        List<StickerPackBuilder.StickerFile> one = new ArrayList<>();
        one.add(sticker);
        File dir = sharedDir(context);
        FileNaming.Reservation reservation = FileNaming.reserve(
                context, FileNaming.Category.STK_SINGLE, dir);
        return writeArchive(context, pack, one, media, mediaName,
                sound == null ? new ArrayList<>() : Collections.singletonList(sound),
                reservation, "single", Deflater.NO_COMPRESSION, false);
    }

    /** Compatibilidad con llamadas antiguas: ahora genera un STK real. */
    public static File writeStk(Context context, StickerPackBuilder.Pack pack, File media,
                                String mediaName,
                                SoundStickerWriter.SoundSticker sound) throws IOException {
        return writeStkPackage(context, pack, media, mediaName, sound);
    }

    // ------------------------------------------------------------------ WEBP

    /** Copia un WebP individual sin recodificar, con nombre STK-...webp. */
    public static File writeWebpSingle(Context context, StickerPackBuilder.Pack pack,
                                       StickerPackBuilder.StickerFile sticker)
            throws IOException {
        if (pack == null || sticker == null) {
            throw new IOException("No hay sticker para exportar");
        }
        File source = new File(StickerPackBuilder.dir(context, pack.id), sticker.fileName);
        if (!source.isFile() || source.length() == 0) {
            throw new IOException("El sticker no existe o está vacío");
        }
        File dir = sharedDir(context);
        FileNaming.Reservation reservation = FileNaming.reserve(
                context, FileNaming.Category.WEBP_SINGLE, dir);
        try {
            copyFile(source, reservation.file);
            validateWebp(reservation.file);
            reservation.commit();
            return reservation.file;
        } catch (IOException | RuntimeException e) {
            reservation.rollback();
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------- internos

    private static File writeArchive(Context context, StickerPackBuilder.Pack pack,
                                     List<StickerPackBuilder.StickerFile> stickers,
                                     File media, String mediaName,
                                     List<SoundStickerWriter.SoundSticker> sounds,
                                     FileNaming.Reservation reservation,
                                     String stkType, int compression,
                                     boolean paresValidados) throws IOException {
        File trayTemp = null;
        try {
            List<ExportSticker> entries = collectEntries(context, pack, stickers,
                    !"single".equals(stkType));
            if (entries.isEmpty()) throw new IOException("No hay stickers para exportar");
            // Un paquete incluye TODOS los pares con audio guardados junto
            // al pack, no solo el primero que pasara el llamador: antes el
            // ZIP/STK llevaba un único par y el resto quedaba mudo.
            if (!paresValidados && !"single".equals(stkType) && pack != null) {
                // Los pares pasados explícitamente desde fuera del pack
                // (p. ej. la carpeta de staging de una regeneración) son
                // autoritativos: sustituirlos por los viejos del pack
                // metería audio anterior en el ZIP nuevo. Solo se completa
                // desde el pack si no se pasó ninguno o si el pasado ya es
                // un par del propio pack (representante único).
                File dirPack = StickerPackBuilder.dir(context, pack.id);
                boolean pasadosDelPack = !sounds.isEmpty();
                for (SoundStickerWriter.SoundSticker sound : sounds) {
                    if (!dirPack.equals(sound.webp.getParentFile())
                            || !dirPack.equals(sound.ogg.getParentFile())) {
                        pasadosDelPack = false;
                        break;
                    }
                }
                if (sounds.isEmpty() || pasadosDelPack) {
                    List<SoundStickerWriter.SoundSticker> completos =
                            paresCompletosDelPack(context, pack);
                    if (completos.size() > sounds.size()) sounds = completos;
                }
            }
            // Todos los pares se validan antes de empaquetar, también los
            // pasados explícitamente: duración de audio exactamente igual
            // a la del sticker, hash y límite incluidos.
            for (SoundStickerWriter.SoundSticker sound : paresValidados
                    ? java.util.Collections.<SoundStickerWriter.SoundSticker>emptyList()
                    : sounds) {
                String motivoPar = SoundStickerWriter.validarPar(
                        sound.webp, sound.ogg);
                if (motivoPar != null) {
                    throw new IOException("Par con audio no válido ("
                            + sound.webp.getName() + "): " + motivoPar);
                }
            }
            // Correspondencia exacta: si hay pares, uno por sticker elegido
            // (el relleno a 3 no inventa pares ni deja elegidos mudos).
            int elegidos = stickers == null || stickers.isEmpty()
                    ? entries.size() : stickers.size();
            if (!sounds.isEmpty() && sounds.size() != elegidos
                    && !"single".equals(stkType)) {
                throw new IOException("Hay " + sounds.size()
                        + " pares con audio para " + elegidos
                        + " stickers; no se exporta un pack con mudos");
            }
            trayTemp = ensureTray(context, pack, entries.get(0).source);
            File tray = trayTemp;
            JSONObject manifest = buildManifest(pack, entries, stkType, sounds,
                    media);
            JSONObject stk = stkType == null ? null
                    : buildStkJson(pack, entries, media, sounds, stkType);

            try (ZipOutputStream zip = new ZipOutputStream(
                    new FileOutputStream(reservation.file))) {
                zip.setLevel(compression);
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();

                if (stk != null) {
                    zip.putNextEntry(new ZipEntry("stk.json"));
                    zip.write(stk.toString().getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }

                java.util.Set<String> nombresZip = new java.util.HashSet<>();
                nombresZip.add("manifest.json");
                if (stk != null) nombresZip.add("stk.json");
                addFileUnico(zip, tray, "tray.png", nombresZip);
                for (ExportSticker entry : entries) {
                    addFileUnico(zip, entry.source, entry.name, nombresZip);
                }
                if (media != null && media.isFile()) {
                    addFileUnico(zip, media, "video_1.mp4", nombresZip);
                }
                if (!sounds.isEmpty()) {
                    int numeroPar = 1;
                    for (SoundStickerWriter.SoundSticker sound : sounds) {
                        // Nombres internos generados y únicos por posición.
                        addFileUnico(zip, sound.webp,
                                "sound_sticker_" + numeroPar + ".webp",
                                nombresZip);
                        addFileUnico(zip, sound.ogg,
                                "sound_sticker_" + numeroPar + ".ogg",
                                nombresZip);
                        numeroPar++;
                    }
                    zip.putNextEntry(new ZipEntry("sound_sticker.json"));
                    zip.write(soundJson(sounds).getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                    zip.putNextEntry(new ZipEntry("sound_sticker.proto"));
                    zip.write(SOUND_PROTO.getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }

                zip.putNextEntry(new ZipEntry("README.txt"));
                zip.write(readme(pack, media, stkType).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            if (!reservation.file.isFile() || reservation.file.length() == 0) {
                throw new IOException("El archivo exportado quedó vacío");
            }
            if (stkType != null && !hasZipEntry(reservation.file, "stk.json")) {
                throw new IOException("El STK no contiene stk.json");
            }
            reservation.commit();
            return reservation.file;
        } catch (IOException | RuntimeException e) {
            reservation.rollback();
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e.getMessage(), e);
        } finally {
            // Solo se borra la portada temporal generada en caché; si
            // ensureTray devolvió el tray.png real del pack, borrarlo dejaba
            // el pack sin portada tras cada exportación.
            if (trayTemp != null && context.getCacheDir().equals(trayTemp.getParentFile())) {
                trayTemp.delete();
            }
        }
    }

    /**
     * Pares sound_sticker_N.webp/.ogg íntegros guardados junto al pack, en
     * orden numérico. Si existe algún par pero no cubre todos los stickers
     * del pack, se rechaza la exportación en vez de empaquetar mudos.
     */
    public static List<SoundStickerWriter.SoundSticker> paresCompletosDelPack(
            Context context, StickerPackBuilder.Pack pack) throws IOException {
        List<SoundStickerWriter.SoundSticker> pares = new ArrayList<>();
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) {
            return pares;
        }
        File dir = StickerPackBuilder.dir(context, pack.id);
        File[] archivos = dir.listFiles();
        if (archivos == null) return pares;
        java.util.TreeMap<Integer, File> porNumero = new java.util.TreeMap<>();
        for (File archivo : archivos) {
            String nombre = archivo.getName();
            if (!nombre.startsWith("sound_sticker_") || !nombre.endsWith(".webp")) {
                continue;
            }
            try {
                int numero = Integer.parseInt(nombre.substring(
                        "sound_sticker_".length(), nombre.length() - 5));
                porNumero.put(numero, archivo);
            } catch (NumberFormatException ignored) {
            }
        }
        if (porNumero.isEmpty()) return pares;
        if (porNumero.size() != pack.stickers.size()) {
            throw new IOException("El pack tiene " + pack.stickers.size()
                    + " stickers pero solo " + porNumero.size()
                    + " pares con audio; vuelve a crear el pack con audio");
        }
        for (int i = 1; i <= pack.stickers.size(); i++) {
            File webp = porNumero.get(i);
            if (webp == null) {
                throw new IOException("Falta el par con audio del sticker " + i);
            }
            File ogg = new File(dir, "sound_sticker_" + i + ".ogg");
            String error = SoundStickerWriter.validarPar(webp, ogg);
            if (error != null) {
                throw new IOException("Sticker " + i + " sin audio íntegro: " + error);
            }
            SoundStickerWriter.SoundSticker sound =
                    new SoundStickerWriter.SoundSticker();
            sound.webp = webp;
            sound.ogg = ogg;
            sound.name = pack.name;
            try {
                sound.sha256 = SoundStickerWriter.sha256Base64(ogg);
            } catch (Exception e) {
                throw new IOException("No se pudo verificar el audio del sticker " + i, e);
            }
            sound.audioBytes = ogg.length();
            pares.add(sound);
        }
        return pares;
    }

    private static List<ExportSticker> collectEntries(Context context,
                                                      StickerPackBuilder.Pack pack,
                                                      List<StickerPackBuilder.StickerFile> selected,
                                                      boolean padToThree)
            throws IOException {
        List<ExportSticker> entries = new ArrayList<>();
        List<StickerPackBuilder.StickerFile> source = new ArrayList<>();
        if (selected != null && !selected.isEmpty()) source.addAll(selected);
        else if (pack != null) source.addAll(pack.stickers);
        if (source.isEmpty()) throw new IOException("No hay stickers para exportar");

        File packDir = pack == null ? null : StickerPackBuilder.dir(context, pack.id);
        int numero = 1;
        for (StickerPackBuilder.StickerFile sticker : source) {
            File file = packDir == null ? null : new File(packDir, sticker.fileName);
            if (file == null || !file.isFile()) {
                throw new IOException("Falta el sticker " + sticker.fileName);
            }
            // Nombre interno generado: nunca el del pack, que podía
            // duplicarse o chocar con tray.png/manifest.json/sound_*.
            entries.add(new ExportSticker("sticker_" + numero + ".webp",
                    sticker.emoji, sticker.accessibility, file));
            numero++;
        }
        // WhatsApp exige mínimo 3. Para un paquete con 1-2 se añaden copias;
        // el sticker individual STK/WEBP no se rellena.
        if (padToThree && entries.size() < 3) {
            int original = entries.size();
            int index = 0;
            while (entries.size() < 3) {
                ExportSticker base = entries.get(index % original);
                entries.add(new ExportSticker(
                        "sticker_" + (entries.size() + 1) + ".webp",
                        base.emoji, base.accessibility, base.source));
                index++;
            }
        }
        return entries;
    }

    private static JSONObject buildManifest(StickerPackBuilder.Pack pack,
                                            List<ExportSticker> entries,
                                            String stkType,
                                            List<SoundStickerWriter.SoundSticker> sounds,
                                            File media)
            throws IOException {
        JSONObject manifest = new JSONObject();
        try {
            if (pack != null) {
                manifest.put("identifier", pack.id);
                manifest.put("name", pack.name);
                manifest.put("publisher", pack.publisher);
                manifest.put("tray_image_file", "tray.png");
                manifest.put("image_data_version", String.valueOf(pack.imageDataVersion));
                manifest.put("avoid_cache", false);
                manifest.put("animated_sticker_pack",
                        stkType != null && "single".equals(stkType)
                                ? entries.size() == 1
                                && PackValidator.isAnimatedWebp(entries.get(0).source)
                                : pack.animated);
                manifest.put("android_play_store_link", "");
                manifest.put("ios_app_download_link", "");
            } else {
                manifest.put("identifier",
                        "com.dujani.soundsticker.export." + System.currentTimeMillis());
                manifest.put("name", "Stickers exportados");
                manifest.put("publisher", "Laboratorio de stickers");
                manifest.put("tray_image_file", "tray.png");
                manifest.put("image_data_version", "1");
                manifest.put("avoid_cache", false);
                manifest.put("animated_sticker_pack", false);
            }
            JSONArray stickers = new JSONArray();
            for (ExportSticker entry : entries) {
                JSONObject item = new JSONObject();
                item.put("image_file", entry.name);
                item.put("emojis", new JSONArray().put(entry.emoji));
                item.put("accessibility_text", entry.accessibility);
                stickers.put(item);
            }
            manifest.put("stickers", stickers);
            if (media != null && media.isFile()) {
                // Media declarada también en el ZIP (antes solo en stk.json
                // y el MP4 se perdía al reimportar el ZIP).
                JSONArray medios = new JSONArray();
                JSONObject medio = new JSONObject();
                medio.put("file", "video_1.mp4");
                medio.put("name", media.getName());
                medio.put("mime", "video/mp4");
                medio.put("duration_ms", durationMs(media));
                medio.put("has_audio", true);
                medios.put(medio);
                manifest.put("media", medios);
            }
            if (sounds != null && !sounds.isEmpty()) {
                JSONArray sonidos = new JSONArray();
                int numeroPar = 1;
                for (SoundStickerWriter.SoundSticker sound : sounds) {
                    JSONObject item = new JSONObject();
                    item.put("webp", "sound_sticker_" + numeroPar + ".webp");
                    item.put("audio", "sound_sticker_" + numeroPar + ".ogg");
                    item.put("name", sound.name == null ? "Sticker con audio" : sound.name);
                    item.put("has_audio", true);
                    sonidos.put(item);
                    numeroPar++;
                }
                manifest.put("sound_stickers", sonidos);
            }
        } catch (Exception e) {
            throw new IOException("No se pudo crear manifest.json", e);
        }
        return manifest;
    }

    private static JSONObject buildStkJson(StickerPackBuilder.Pack pack,
                                           List<ExportSticker> entries, File media,
                                           List<SoundStickerWriter.SoundSticker> sounds,
                                           String stkType) throws IOException {
        JSONObject stk = new JSONObject();
        try {
            stk.put("format", STK_FORMAT);
            stk.put("stk_version", STK_VERSION);
            stk.put("type", stkType);
            stk.put("created", FileNaming.currentDate());
            stk.put("compression", "deflate");
            stk.put("app", "Sticker Whatsapp Android");
            stk.put("sticker_count", entries.size());
            if (pack != null) {
                stk.put("pack_id", pack.id);
                stk.put("name", pack.name);
                stk.put("publisher", pack.publisher);
                stk.put("animated", pack.animated);
            }
            JSONArray stickers = new JSONArray();
            for (ExportSticker entry : entries) {
                JSONObject item = new JSONObject();
                item.put("file", entry.name);
                item.put("emoji", entry.emoji);
                item.put("accessibility", entry.accessibility);
                stickers.put(item);
            }
            stk.put("stickers", stickers);
            if (media != null && media.isFile()) {
                stk.put("media", "video_1.mp4");
                stk.put("media_name", media.getName());
            }
            if (sounds != null && !sounds.isEmpty()) {
                // Todos los pares, no solo el primero: declarar uno solo
                // hacía que el resto se perdiera al reimportar (mudos).
                JSONArray pares = new JSONArray();
                int numeroPar = 1;
                for (SoundStickerWriter.SoundSticker sound : sounds) {
                    JSONObject par = new JSONObject();
                    par.put("webp", "sound_sticker_" + numeroPar + ".webp");
                    par.put("audio", "sound_sticker_" + numeroPar + ".ogg");
                    par.put("sha256", sound.sha256 == null ? "" : sound.sha256);
                    par.put("has_audio", true);
                    pares.put(par);
                    numeroPar++;
                }
                stk.put("sound_stickers", pares);
                SoundStickerWriter.SoundSticker primero = sounds.get(0);
                stk.put("sound_webp", "sound_sticker_1.webp");
                stk.put("sound_ogg", "sound_sticker_1.ogg");
                stk.put("sound_sha256", primero.sha256 == null ? "" : primero.sha256);
            }
        } catch (Exception e) {
            throw new IOException("No se pudo crear stk.json", e);
        }
        return stk;
    }

    private static File sharedDir(Context context) throws IOException {
        File dir = new File(context.getFilesDir(), "shared");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta para compartir");
        }
        return dir;
    }

    private static File ensureTray(Context context, StickerPackBuilder.Pack pack,
                                   File fallbackSticker) throws IOException {
        if (pack != null && pack.trayFile != null) {
            File tray = new File(StickerPackBuilder.dir(context, pack.id), pack.trayFile);
            if (tray.isFile() && tray.length() > 0) return tray;
        }
        Bitmap source = BitmapFactory.decodeFile(fallbackSticker.getAbsolutePath());
        if (source == null) throw new IOException("No se pudo leer el sticker para la portada");
        Bitmap scaled = Bitmap.createScaledBitmap(source, 96, 96, true);
        if (scaled != source) source.recycle();
        File temp = new File(context.getCacheDir(),
                "stk_tray_" + System.nanoTime() + ".png");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IOException("No se pudo crear la portada");
            }
        } finally {
            scaled.recycle();
        }
        return temp;
    }

    private static void validateWebp(File file) throws IOException {
        if (!file.isFile() || file.length() == 0) {
            throw new IOException("El WebP quedó vacío");
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] header = new byte[12];
            if (in.read(header) != header.length
                    || !"RIFF".equals(new String(header, 0, 4, StandardCharsets.US_ASCII))
                    || !"WEBP".equals(new String(header, 8, 4, StandardCharsets.US_ASCII))) {
                throw new IOException("El archivo no es un WebP válido");
            }
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (options.outWidth != 512 || options.outHeight != 512) {
            throw new IOException("El WebP no es 512×512");
        }
        long max = PackValidator.isAnimatedWebp(file)
                ? PackValidator.ANIMATED_MAX_BYTES : PackValidator.STATIC_MAX_BYTES;
        if (file.length() > max) {
            throw new IOException("El WebP supera el límite de " + (max / 1024) + " KB");
        }
    }

    private static boolean hasZipEntry(File file, String name) {
        try (ZipFile zip = new ZipFile(file)) {
            return zip.getEntry(name) != null;
        } catch (IOException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- LECTOR

    public static Content read(Context context, File zipFile, String source) throws Exception {
        Content content = new Content();
        File baseImportados = new File(context.getFilesDir(), "imported_media");
        podarImportadosAntiguos(baseImportados);
        File mediaDir = new File(baseImportados,
                "zip_" + System.nanoTime());
        try {
            return readInternal(context, zipFile, source, content, mediaDir);
        } catch (Exception e) {
            // Nada a medias: la carpeta de medios de esta importación se
            // borra entera si algo no valida.
            deleteRecursive(mediaDir);
            throw e;
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursive(child);
        }
        file.delete();
    }

    private static Content readInternal(Context context, File zipFile, String source,
                                        Content content, File mediaDir) throws Exception {
        try (ZipFile zip = new ZipFile(zipFile)) {
            // Límites totales antes de extraer nada: entradas, duplicados y
            // tamaño descomprimido declarado. Un ZIP malicioso no llena el
            // disco ni sobrescribe media con nombres repetidos.
            java.util.Enumeration<? extends ZipEntry> todas = zip.entries();
            java.util.Set<String> nombres = new java.util.HashSet<>();
            int totalEntradas = 0;
            long totalDescomprimido = 0;
            while (todas.hasMoreElements()) {
                ZipEntry entrada = todas.nextElement();
                totalEntradas++;
                if (totalEntradas > 200) {
                    throw new IOException("El ZIP tiene demasiadas entradas");
                }
                if (!nombres.add(entrada.getName())) {
                    throw new IOException("El ZIP contiene entradas duplicadas: "
                            + entrada.getName());
                }
                long tamano = entrada.getSize();
                if (tamano > 0) {
                    totalDescomprimido += tamano;
                    if (totalDescomprimido > 128L * 1024 * 1024) {
                        throw new IOException(
                                "El ZIP descomprimido supera el límite de 128 MB");
                    }
                }
            }
            ZipEntry stkEntry = zip.getEntry("stk.json");
            if (stkEntry != null) {
                JSONObject stk = new JSONObject(readEntry(zip, stkEntry));
                if (!STK_FORMAT.equals(stk.optString("format", ""))) {
                    throw new IOException("stk.json no pertenece a este formato");
                }
                if (stk.optInt("stk_version", STK_VERSION) > STK_VERSION) {
                    throw new IOException("Versión STK no compatible");
                }
                content.stkType = stk.optString("type", "package");
                if (!"package".equals(content.stkType)
                        && !"single".equals(content.stkType)) {
                    throw new IOException("Tipo STK desconocido");
                }
            }

            ZipEntry manifestEntry = zip.getEntry("manifest.json");
            if (manifestEntry == null) throw new IOException("Falta manifest.json");
            JSONObject manifest = new JSONObject(readEntry(zip, manifestEntry));
            // Espacio de nombres único para todo lo extraído a la
            // misma carpeta (medios, pares con audio y vídeo suelto)
            // y cuota total de bytes extraídos en esta importación.
            java.util.Set<String> nombresExtraidos =
                    new java.util.HashSet<>();
            long[] cuotaExtraida = {0L};
            JSONArray media = manifest.optJSONArray("media");
            if (media != null) {
                if (media.length() > 10) {
                    throw new IOException("El ZIP declara demasiados medios");
                }
                java.util.Set<String> mediaVistos = nombresExtraidos;
                for (int i = 0; i < media.length(); i++) {
                    JSONObject item = media.getJSONObject(i);
                    String name = baseName(item.optString("file", ""));
                    if (name.isEmpty() || !mediaVistos.add(name)) {
                        throw new IOException("Medio declarado sin nombre o repetido: " + name);
                    }
                    ZipEntry entry = zip.getEntry(name);
                    if (entry == null) {
                        throw new IOException("Falta en el ZIP el medio declarado: " + name);
                    }
                    if (!mediaDir.isDirectory() && !mediaDir.mkdirs()) {
                        throw new IOException("No se pudo crear la carpeta de medios");
                    }
                    // Metadatos del manifiesto no se creen: MIME por
                    // extensión permitida y duración medida del
                    // archivo real, nombre acotado.
                    String mimeReal = mimePermitido(name);
                    if (mimeReal == null) {
                        throw new IOException(
                                "Medio fuera de la lista permitida: " + name);
                    }
                    File out = new File(mediaDir, name);
                    cuotaExtraida[0] += extract(
                            zip, entry, out, MAX_MEDIA_BYTES);
                    if (cuotaExtraida[0] > 128L * 1024 * 1024) {
                        throw new IOException(
                                "La importación supera la cuota de 128 MB");
                    }
                    content.media.add(new MediaItem(out,
                            nombreAcotado(item.optString(
                                    "name", out.getName())),
                            mimeReal,
                            durationMs(out),
                            item.optBoolean("has_audio", true)));
                }
            }
            // ZIP antiguos: el MP4 viajaba sin declarar en manifest.json.
            if (content.media.isEmpty() && zip.getEntry("video_1.mp4") != null
                    && nombresExtraidos.add("video_1.mp4")) {
                if (!mediaDir.isDirectory() && !mediaDir.mkdirs()) {
                    throw new IOException("No se pudo crear la carpeta de medios");
                }
                File out = new File(mediaDir, "video_1.mp4");
                cuotaExtraida[0] += extract(
                        zip, zip.getEntry("video_1.mp4"), out,
                        MAX_MEDIA_BYTES);
                content.media.add(new MediaItem(out, "video_1.mp4",
                        "video/mp4", durationMs(out), true));
            }
            JSONArray sounds = manifest.optJSONArray("sound_stickers");
            if (sounds != null) {
                if (sounds.length() > 10000) {
                    throw new IOException("El ZIP declara demasiados stickers con audio");
                }
                java.util.Set<String> paresVistos = nombresExtraidos;
                for (int i = 0; i < sounds.length(); i++) {
                    JSONObject item = sounds.getJSONObject(i);
                    String webpName = baseName(item.optString("webp", "sound_sticker.webp"));
                    String audioName = baseName(item.optString("audio", "sound_sticker.ogg"));
                    if (!paresVistos.add(webpName) || !paresVistos.add(audioName)) {
                        throw new IOException("Par con audio repetido en el manifiesto: "
                                + webpName);
                    }
                    ZipEntry webpEntry = zip.getEntry(webpName);
                    ZipEntry audioEntry = zip.getEntry(audioName);
                    if (webpEntry == null || audioEntry == null) {
                        throw new IOException("El ZIP declara el par con audio "
                                + webpName + " + " + audioName
                                + " pero falta en el archivo; no se importa mudo");
                    }
                    if (!mediaDir.isDirectory() && !mediaDir.mkdirs()) {
                        throw new IOException("No se pudo crear la carpeta de medios");
                    }
                    File webp = new File(mediaDir, webpName);
                    File audio = new File(mediaDir, audioName);
                    if (!webpName.toLowerCase(java.util.Locale.US)
                                    .endsWith(".webp")
                            || !audioName.toLowerCase(java.util.Locale.US)
                                    .endsWith(".ogg")) {
                        throw new IOException(
                                "Par con audio fuera de la lista "
                                        + "permitida (.webp + .ogg): "
                                        + webpName + " / " + audioName);
                    }
                    cuotaExtraida[0] += extract(
                            zip, webpEntry, webp, 2L * 1024 * 1024);
                    cuotaExtraida[0] += extract(
                            zip, audioEntry, audio, 2L * 1024 * 1024);
                    if (cuotaExtraida[0] > 128L * 1024 * 1024) {
                        throw new IOException(
                                "La importación supera la cuota de 128 MB");
                    }
                    // Par completo validado (hash EXIF, duraciones iguales,
                    // 512×512, límite): nunca se importa un sticker mudo.
                    String errorPar = SoundStickerWriter.validarPar(webp, audio);
                    if (errorPar != null) {
                        throw new IOException("Par con audio inválido ("
                                + webpName + "): " + errorPar);
                    }
                    content.media.add(new MediaItem(webp, audio,
                            nombreAcotado(item.optString(
                                    "name", "Sticker con audio")),
                            10_000));
                }
            }
            JSONArray stickers = manifest.optJSONArray("stickers");
            if (stickers != null && stickers.length() > 0) {
                if (stickers.length() > 10000) {
                    throw new IOException("El ZIP declara demasiados stickers");
                }
                if (stickers.length() >= PackValidator.MIN_STICKERS) {
                    content.pack = PackImporter.importZip(context, zipFile, source);
                } else if (stickers.length() == 1) {
                    JSONObject first = stickers.getJSONObject(0);
                    String name = baseName(first.optString("image_file", ""));
                    ZipEntry entry = name.isEmpty() ? null : zip.getEntry(name);
                    if (entry != null) {
                        File temp = new File(context.getCacheDir(),
                                "single_" + System.nanoTime() + ".webp");
                        extract(zip, entry, temp, 2L * 1024 * 1024);
                        try {
                            content.pack = StickerPackBuilder.buildFromWebpFile(
                                    context, temp, manifest.optString("name", "ZIP"));
                        } finally {
                            temp.delete();
                        }
                    } else {
                        throw new IOException("Falta el sticker declarado en el ZIP");
                    }
                } else {
                    throw new IOException("El ZIP declara " + stickers.length()
                            + " stickers; un pack exige entre "
                            + PackValidator.MIN_STICKERS + " y "
                            + PackValidator.MAX_STICKERS);
                }
            }
        }
        if (content.pack == null && content.media.isEmpty()) {
            throw new IOException("El ZIP/STK no contiene stickers ni vídeos compatibles");
        }
        return content;
    }

    private static String soundJson(List<SoundStickerWriter.SoundSticker> sounds) {
        JSONObject json = new JSONObject();
        try {
            SoundStickerWriter.SoundSticker sound = sounds.get(0);
            json.put("format", "whatsapp-sound-sticker");
            json.put("field", 134);
            json.put("message", "audioStickerMessage");
            JSONObject sticker = new JSONObject();
            sticker.put("file", sound.webp.getName());
            sticker.put("mimetype", "image/webp");
            sticker.put("sha256", sound.stickerSha256 == null ? "" : sound.stickerSha256);
            json.put("sticker", sticker);
            JSONObject audio = new JSONObject();
            audio.put("file", sound.ogg.getName());
            audio.put("mimetype", "audio/ogg; codecs=opus");
            audio.put("sha256", sound.sha256 == null ? "" : sound.sha256);
            audio.put("bytes", sound.audioBytes);
            json.put("audio", audio);
            JSONArray pares = new JSONArray();
            int numeroPar = 1;
            for (SoundStickerWriter.SoundSticker par : sounds) {
                JSONObject item = new JSONObject();
                item.put("webp", "sound_sticker_" + numeroPar + ".webp");
                item.put("audio", "sound_sticker_" + numeroPar + ".ogg");
                numeroPar++;
                item.put("sha256", par.sha256 == null ? "" : par.sha256);
                item.put("sticker_sha256",
                        par.stickerSha256 == null ? "" : par.stickerSha256);
                item.put("bytes", par.audioBytes);
                item.put("has_audio", true);
                pares.put(item);
            }
            json.put("sound_stickers", pares);
            json.put("emojis", new JSONArray().put("🔊"));
            json.put("note", "El mensaje nativo audioStickerMessage (campo 134) se envía "
                    + "desde la app con «AÑADIR AUDIO (BAILEYS)», sin comandos ni números.");
        } catch (Exception ignored) {
        }
        return json.toString();
    }

    private static final String SOUND_PROTO = "syntax = \"proto2\";\n"
            + "// Esquema de referencia del mensaje nativo de sound sticker.\n"
            + "message Message {\n"
            + "  optional AudioStickerMessage audioStickerMessage = 134;\n"
            + "}\n"
            + "message AudioStickerMessage {\n"
            + "  optional FutureProofMessage message = 1;\n"
            + "}\n"
            + "message FutureProofMessage {\n"
            + "  optional InnerMessage message = 1;\n"
            + "}\n"
            + "message InnerMessage {\n"
            + "  optional StickerMessage stickerMessage = 26;\n"
            + "}\n"
            + "message StickerMessage {\n"
            + "  // campos 1..22: mediaKey, fileSha256, fileEncSha256, url, directPath...\n"
            + "  optional uint32 premium = 24;\n"
            + "  optional string emojis = 25;\n"
            + "  optional AudioMessage audioMessage = 26;\n"
            + "}\n"
            + "message AudioMessage {\n"
            + "  optional string mimetype = 1;\n"
            + "  optional bytes fileSha256 = 2;\n"
            + "  optional uint64 fileLength = 3;\n"
            + "  optional uint32 seconds = 4;\n"
            + "  optional bool ptt = 5;\n"
            + "}\n";

    private static String readme(StickerPackBuilder.Pack pack, File media, String stkType) {
        StringBuilder text = new StringBuilder();
        text.append("STICKER WHATSAPP ANDROID\n\n");
        if (stkType != null) {
            text.append("Formato STK ").append(STK_VERSION)
                    .append(" (").append(stkType).append(")\n");
            text.append("stk.json identifica el paquete y su estructura.\n\n");
        }
        text.append("Abre este archivo con la app Sticker Whatsapp Android.\n\n");
        if (pack != null) {
            text.append("Pack: ").append(pack.name).append("\n");
            text.append("Stickers: ").append(pack.stickers.size()).append("\n");
            text.append("Tipo: ").append(pack.animated ? "movimiento (WebP animado)"
                    : "imágenes (WebP)").append("\n\n");
            text.append("En la app pulsa AÑADIR A MI BANDEJA DE WHATSAPP para instalarlo.\n\n");
        }
        if (media != null) {
            text.append("Vídeo con audio: ").append(media.getName()).append("\n\n");
            text.append("WhatsApp no permite audio dentro de un pack nativo. La app puede "
                    + "guardar el MP4 en la galería, enviarlo como vídeo o abrir el creador "
                    + "de stickers de WhatsApp para que le añadas el audio allí.\n");
        }
        text.append("\nLos packs WebP son 512×512: estáticos ≤100 KB, animados ≤500 KB, "
                + "máximo 10 s, 3–30 stickers y portada PNG 96×96.\n");
        return text.toString();
    }

    private static long durationMs(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String value = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            return value == null ? 0 : Long.parseLong(value);
        } catch (Exception e) {
            return 0;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] data = LecturaLimitada.leerHasta(in, 1024 * 1024 + 1);
            if (data.length > 1024 * 1024) throw new IOException("manifest.json demasiado grande");
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    /** ¿Contiene el ZIP/STK esa entrada? Para textos según contenido real. */
    public static boolean contieneEntrada(File file, String name) {
        if (file == null || !file.isFile()) return false;
        try (ZipFile zip = new ZipFile(file)) {
            return zip.getEntry(name) != null;
        } catch (IOException e) {
            return false;
        }
    }

    private static void addFileUnico(ZipOutputStream zip, File file, String name,
                                     java.util.Set<String> usados)
            throws IOException {
        if (!usados.add(name)) {
            throw new IOException("Entrada ZIP duplicada: " + name);
        }
        addFile(zip, file, name);
    }

    private static void addFile(ZipOutputStream zip, File file, String name) throws IOException {
        if (!file.isFile()) throw new IOException("Falta " + name);
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) zip.write(buffer, 0, read);
        }
        zip.closeEntry();
    }

    private static void copyFile(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            out.flush();
        }
        if (!to.isFile() || to.length() != from.length()) {
            to.delete();
            throw new IOException("La copia quedó incompleta");
        }
    }

    /**
     * Retención de importaciones: fuera carpetas de más de 7 días y
     * como mucho las 20 más recientes; importar no llena el disco
     * para siempre.
     */
    private static void podarImportadosAntiguos(File base) {
        File[] carpetas = base.listFiles(File::isDirectory);
        if (carpetas == null) return;
        long limite = System.currentTimeMillis() - 7L * 24 * 3600 * 1000;
        java.util.Arrays.sort(carpetas,
                (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 0; i < carpetas.length; i++) {
            if (i >= 20 || carpetas[i].lastModified() < limite) {
                deleteRecursive(carpetas[i]);
            }
        }
    }

    /** MIME permitido según extensión; null si no está en la lista. */
    static String mimePermitido(String nombre) {
        String n = nombre.toLowerCase(java.util.Locale.US);
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".webm")) return "video/webm";
        if (n.endsWith(".mov")) return "video/quicktime";
        if (n.endsWith(".3gp")) return "video/3gpp";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".ogg")) return "audio/ogg";
        return null;
    }

    static String nombreAcotado(String nombre) {
        String limpio = nombre == null ? "" : nombre.trim();
        if (limpio.length() > 120) limpio = limpio.substring(0, 120);
        return limpio.isEmpty() ? "Medio importado" : limpio;
    }

    /** Extrae con límite y devuelve los bytes escritos (cuota). */
    private static long extract(ZipFile zip, ZipEntry entry, File destination, long max)
            throws IOException {
        try (InputStream in = zip.getInputStream(entry);
             FileOutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > max) {
                    out.close();
                    destination.delete();
                    throw new IOException("Archivo del ZIP demasiado grande");
                }
                out.write(buffer, 0, read);
            }
            return total;
        } catch (IOException e) {
            destination.delete();
            throw e;
        }
    }

    private static String baseName(String value) {
        if (value == null) return "";
        String clean = value.replace('\\', '/');
        int slash = clean.lastIndexOf('/');
        if (slash >= 0) clean = clean.substring(slash + 1);
        clean = clean.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.equals("..") || clean.equals(".")) return "";
        return clean;
    }
}
