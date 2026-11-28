package com.dujani.soundsticker;

import android.content.Context;
import android.net.Uri;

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
        File dir = new File(context.getFilesDir(), "shared");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta para compartir");
        }
        String safe = pack.name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (safe.isEmpty()) safe = "pack";
        if (safe.length() > 70) safe = safe.substring(0, 70);
        File out = new File(dir, safe + ".wastickers");
        if (out.exists() && !out.delete()) {
            throw new IOException("No se pudo sobrescribir el archivo del pack");
        }

        JSONObject manifest = new JSONObject();
        try {
            manifest.put("identifier", pack.id);
            manifest.put("name", pack.name);
            manifest.put("publisher", pack.publisher);
            manifest.put("tray_image_file", pack.trayFile);
            manifest.put("image_data_version", String.valueOf(pack.imageDataVersion));
            manifest.put("avoid_cache", false);
            manifest.put("animated_sticker_pack", pack.animated);
            manifest.put("android_play_store_link", "");
            manifest.put("ios_app_download_link", "");
            JSONArray stickers = new JSONArray();
            for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                JSONObject item = new JSONObject();
                item.put("image_file", sticker.fileName);
                item.put("emojis", new JSONArray().put(sticker.emoji));
                item.put("accessibility_text", sticker.accessibility);
                stickers.put(item);
            }
            manifest.put("stickers", stickers);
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
            for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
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

    public static Uri stickerUris(StickerPackBuilder.Pack pack,
                                  StickerPackBuilder.StickerFile sticker) {
        return new Uri.Builder()
                .scheme("content")
                .authority(SharedFileProvider.AUTHORITY)
                .appendPath("pack")
                .appendPath(pack.id)
                .appendPath(sticker.fileName)
                .build();
    }

    public static java.util.List<Uri> stickerUris(StickerPackBuilder.Pack pack) {
        java.util.List<Uri> uris = new java.util.ArrayList<>();
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            uris.add(new Uri.Builder()
                    .scheme("content")
                    .authority(SharedFileProvider.AUTHORITY)
                    .appendPath("pack")
                    .appendPath(pack.id)
                    .appendPath(sticker.fileName)
                    .build());
        }
        return uris;
    }

    public static Uri uriFor(File file) {
        return new Uri.Builder()
                .scheme("content")
                .authority(SharedFileProvider.AUTHORITY)
                .appendPath(file.getName())
                .build();
    }
}
