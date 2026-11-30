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
        String safe = pack.name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (safe.isEmpty()) safe = "pack";
        if (safe.length() > 70) safe = safe.substring(0, 70);
        File out = new File(dir, safe + suffix + ".wastickers");
        if (out.exists() && !out.delete()) {
            throw new IOException("No se pudo sobrescribir el archivo del pack");
        }

        boolean subset = !suffix.isEmpty();
        JSONObject manifest = new JSONObject();
        try {
            manifest.put("identifier", subset
                    ? pack.id + ".sel." + System.currentTimeMillis() : pack.id);
            manifest.put("name", subset ? pack.name + " (selección)" : pack.name);
            manifest.put("publisher", pack.publisher);
            manifest.put("tray_image_file", pack.trayFile);
            manifest.put("image_data_version", String.valueOf(pack.imageDataVersion));
            manifest.put("avoid_cache", false);
            manifest.put("animated_sticker_pack", pack.animated);
            manifest.put("android_play_store_link", "");
            manifest.put("ios_app_download_link", "");
            JSONArray items = new JSONArray();
            for (StickerPackBuilder.StickerFile sticker : stickers) {
                JSONObject item = new JSONObject();
                item.put("image_file", sticker.fileName);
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

            addFile(zip, new File(packDir, pack.trayFile), pack.trayFile);
            for (StickerPackBuilder.StickerFile sticker : stickers) {
                addFile(zip, new File(packDir, sticker.fileName), sticker.fileName);
            }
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

    public static String mimeFor(File file) {
        if (file == null) return "application/octet-stream";
        String name = file.getName() == null ? "" : file.getName().toLowerCase(java.util.Locale.US);
        if (name.endsWith(".wastickers")) return MIME;
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".zip")) return "application/zip";
        if (name.endsWith(".stk")) return "application/x-sticker-whatsapp";
        if (name.endsWith(".mp4")) return "video/mp4";
        if (name.endsWith(".ogg") || name.endsWith(".opus")) return "audio/ogg";
        if (name.endsWith(".m4a")) return "audio/mp4";
        return "application/octet-stream";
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
