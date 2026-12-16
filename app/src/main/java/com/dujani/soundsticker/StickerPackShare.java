/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.net.Uri;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.zip.Deflater;

/**
 * Empaqueta un pack en el formato .wastickers (ZIP con manifest.json, tray.png
 * y los WebP). Es el formato que entienden WhatsApp Sticker Maker y apps
 * compatibles para "Añadir a tus stickers".
 */
public final class StickerPackShare {

    public static final String MIME = "application/wastickers";

    private StickerPackShare() {
    }

    public static File write(Context context, StickerPackBuilder.Pack pack) throws IOException {
        return writeInternal(context, pack, pack.stickers, "");
    }

    /**
     * Igual que write(), pero incluye solo los stickers indicados. Se usa para
     * enviar una selección a WhatsApp como un único archivo .wastickers, porque
     * WhatsApp rechaza ACTION_SEND_MULTIPLE con «No se puede compartir más de 1
     * archivo».
     */
    public static File writeSubset(Context context, StickerPackBuilder.Pack pack,
                                   java.util.List<StickerPackBuilder.StickerFile> stickers)
            throws IOException {
        if (stickers == null || stickers.isEmpty()) {
            throw new IOException("La selección no tiene stickers");
        }
        return writeInternal(context, pack, stickers, "-sel" + stickers.size());
    }

    private static File writeInternal(Context context, StickerPackBuilder.Pack pack,
                                      java.util.List<StickerPackBuilder.StickerFile> stickers,
                                      String suffix) throws IOException {
        File dir = new File(context.getFilesDir(), "shared");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta para compartir");
        }
        // Contrato completo antes de empaquetar: 3–30, mismo tipo, tray y
        // límites. Un subconjunto de menos de 3 no es un pack válido.
        if (stickers.isEmpty()
                || stickers.size() > PackValidator.MAX_STICKERS) {
            throw new IOException("WhatsApp exige entre "
                    + PackValidator.MIN_STICKERS + " y "
                    + PackValidator.MAX_STICKERS + " stickers; la selección "
                    + "tiene " + stickers.size());
        }
        // Menos de 3: se repiten los elegidos hasta el mínimo, como en
        // el pack individual, en vez de entregar un .wastickers inválido.
        int originales = stickers.size();
        java.util.List<StickerPackBuilder.StickerFile> efectivos =
                new java.util.ArrayList<>(stickers);
        int repetido = 0;
        while (efectivos.size() < PackValidator.MIN_STICKERS) {
            efectivos.add(stickers.get(repetido % stickers.size()));
            repetido++;
        }
        stickers = efectivos;
        // Duplicados reales (fuera del relleno a 3) no se aceptan.
        java.util.Set<String> vistos = new java.util.HashSet<>();
        for (StickerPackBuilder.StickerFile sticker : stickers) {
            vistos.add(sticker.fileName);
        }
        if (originales >= PackValidator.MIN_STICKERS
                && vistos.size() != stickers.size()) {
            throw new IOException("Hay stickers repetidos en la selección");
        }
        PackValidator.Result validacion = PackValidator.validate(context, pack);
        if (!validacion.ok) {
            throw new IOException("Pack no válido para .wastickers: "
                    + validacion.message);
        }
        String safe = pack.name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (safe.isEmpty()) safe = "pack";
        if (safe.length() > 70) safe = safe.substring(0, 70);
        // Archivo único por compartido: nunca sobrescribe el anterior
        // (que otra app puede estar leyendo todavía).
        File out = new File(dir, safe + suffix + "-"
                + System.currentTimeMillis() + "-"
                + (System.nanoTime() & 0xFFFFFFL) + ".wastickers");
        if (!out.createNewFile()) {
            throw new IOException("No se pudo crear un archivo único del pack");
        }

        boolean subset = !suffix.isEmpty();
        JSONObject manifest = new JSONObject();
        try {
            manifest.put("identifier", subset
                    ? pack.id + ".sel." + System.currentTimeMillis() : pack.id);
            manifest.put("name", subset ? pack.name + " (selección)" : pack.name);
            manifest.put("publisher", pack.publisher);
            manifest.put("tray_image_file", "tray.png");
            manifest.put("image_data_version", String.valueOf(pack.imageDataVersion));
            manifest.put("avoid_cache", false);
            manifest.put("animated_sticker_pack", pack.animated);
            manifest.put("android_play_store_link", "");
            manifest.put("ios_app_download_link", "");
            JSONArray items = new JSONArray();
            int numero = 1;
            for (StickerPackBuilder.StickerFile sticker : stickers) {
                JSONObject item = new JSONObject();
                item.put("image_file", "sticker_" + numero + ".webp");
                numero++;
                item.put("emojis", new JSONArray().put(sticker.emoji));
                item.put("accessibility_text", sticker.accessibility);
                items.put(item);
            }
            manifest.put("stickers", items);
        } catch (Exception e) {
            throw new IOException("No se pudo crear manifest.json", e);
        }

        File packDir = StickerPackBuilder.dir(context, pack.id);
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
            zip.setLevel(Deflater.NO_COMPRESSION);
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            addFile(zip, new File(packDir,
                    pack.trayFile == null ? "tray.png" : pack.trayFile),
                    "tray.png");
            int numero = 1;
            for (StickerPackBuilder.StickerFile sticker : stickers) {
                addFile(zip, new File(packDir, sticker.fileName),
                        "sticker_" + numero + ".webp");
                numero++;
            }
        } catch (IOException | RuntimeException e) {
            out.delete();
            throw e;
        }
        if (!out.isFile() || out.length() == 0) {
            out.delete();
            throw new IOException("El .wastickers quedó vacío");
        }
        return out;
    }

    private static void addFile(ZipOutputStream zip, File file, String name)
            throws IOException {
        if (!file.isFile()) throw new IOException("Falta " + name);
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) zip.write(buffer, 0, read);
        }
        zip.closeEntry();
    }

    public static Uri stickerUris(Context context, StickerPackBuilder.Pack pack,
                                  StickerPackBuilder.StickerFile sticker) {
        return uriFor(context, new File(StickerPackBuilder.dir(context, pack.id),
                sticker.fileName));
    }

    public static java.util.List<Uri> stickerUris(Context context,
                                                  StickerPackBuilder.Pack pack) {
        java.util.List<Uri> uris = new java.util.ArrayList<>();
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            uris.add(stickerUris(context, pack, sticker));
        }
        return uris;
    }

    /** URI content:// de FileProvider; si el archivo está fuera de las rutas
     *  permitidas, se copia a files/shared y se devuelve la copia. */
    public static Uri uriFor(Context context, File file) {
        if (file == null || !file.isFile()) {
            throw new IllegalArgumentException("El archivo no existe: " + file);
        }
        if (file.length() <= 0) {
            throw new IllegalArgumentException("El archivo está vacío: " + file.getName());
        }
        try {
            return FileProvider.getUriForFile(context,
                    SharedFileProvider.AUTHORITY, file);
        } catch (IllegalArgumentException outsideRoots) {
            try {
                return FileProvider.getUriForFile(context,
                        SharedFileProvider.AUTHORITY, copyToShared(context, file));
            } catch (IOException e) {
                throw new IllegalArgumentException(
                        "No se pudo preparar el archivo para compartir: " + e.getMessage(), e);
            }
        }
    }

    private static File copyToShared(Context context, File source) throws IOException {
        File dir = new File(context.getFilesDir(), "shared");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta para compartir");
        }
        String base = safeFileName(source.getName());
        File dest = new File(dir, base);
        if (dest.isFile() && dest.length() == source.length()
                && dest.lastModified() == source.lastModified()) {
            return dest;
        }
        if (dest.exists()) {
            dest = new File(dir, System.currentTimeMillis() + "_" + base);
        }
        try (InputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            out.flush();
        }
        if (!dest.isFile() || dest.length() != source.length()) {
            dest.delete();
            throw new IOException("La copia quedó incompleta");
        }
        dest.setLastModified(source.lastModified());
        return dest;
    }

    /**
     * MIME por extensión. La tabla real vive en {@link MediaMime}; este método
     * se conserva para no romper a los llamadores existentes.
     */
    public static String mimeFor(File file) {
        return MediaMime.forFile(file);
    }

    public static String safeFileName(String name) {
        String cleaned = name == null ? "archivo" : name
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (cleaned.isEmpty()) cleaned = "archivo";
        if (cleaned.length() > 140) {
            int dot = cleaned.lastIndexOf('.');
            String ext = dot > 0 && cleaned.length() - dot <= 12
                    ? cleaned.substring(dot) : "";
            cleaned = cleaned.substring(0, 140 - ext.length()) + ext;
        }
        return cleaned;
    }
}
