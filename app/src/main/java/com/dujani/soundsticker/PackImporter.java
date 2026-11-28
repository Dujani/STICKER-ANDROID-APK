package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Importa un pack .wastickers desde una URL pública o desde un archivo/URI. */
public final class PackImporter {

    private static final long MAX_BYTES = 20L * 1024 * 1024;

    private PackImporter() {
    }

    public static StickerPackBuilder.Pack importFromUrl(Context context, String url)
            throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return importFromUrlOnce(context, url);
            } catch (Exception e) {
                last = e;
                try {
                    Thread.sleep(1500L * (attempt + 1));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw last == null ? new IOException("No se pudo descargar el pack") : last;
    }

    private static StickerPackBuilder.Pack importFromUrlOnce(Context context, String url)
            throws Exception {
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("https")
                || scheme.equalsIgnoreCase("http"))) {
            throw new IOException("El enlace no es http/https");
        }
        File temp = new File(context.getCacheDir(),
                "import_" + System.currentTimeMillis() + ".wastickers");
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36");
        connection.setRequestProperty("Accept-Encoding", "identity");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            long declared = connection.getContentLengthLong();
            if (declared > MAX_BYTES) throw new IOException("Archivo demasiado grande");
            long total = 0;
            try (InputStream in = connection.getInputStream();
                 FileOutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[32 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    total += read;
                    if (total > MAX_BYTES) throw new IOException("Archivo demasiado grande");
                    out.write(buffer, 0, read);
                }
            }
            if (total == 0) {
                throw new IOException("El servidor devolvió un archivo vacío");
            }
            try {
                return importZip(context, temp, url);
            } finally {
                temp.delete();
            }
        } finally {
            connection.disconnect();
        }
    }

    public static StickerPackBuilder.Pack importFromUri(Context context, Uri uri)
            throws Exception {
        File temp = new File(context.getCacheDir(),
                "import_" + System.currentTimeMillis() + ".wastickers");
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(temp)) {
            if (in == null) throw new IOException("No se pudo abrir el archivo");
            byte[] buffer = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > MAX_BYTES) throw new IOException("Archivo demasiado grande");
                out.write(buffer, 0, read);
            }
        }
        try {
            return importZip(context, temp, uri.toString());
        } finally {
            temp.delete();
        }
    }

    public static StickerPackBuilder.Pack importZip(Context context, File zip,
                                                    String sourceUrl) throws Exception {
        if (zip == null || !zip.isFile()) throw new IOException("Archivo no encontrado");
        try (ZipFile zipFile = new ZipFile(zip)) {
            ZipEntry manifestEntry = zipFile.getEntry("manifest.json");
            if (manifestEntry == null) throw new IOException("Falta manifest.json");
            JSONObject manifest = new JSONObject(readEntry(zipFile, manifestEntry));

            String identifier = sanitize(manifest.optString("identifier", ""));
            if (identifier.isEmpty()) {
                identifier = "com.dujani.soundsticker.import." + System.currentTimeMillis();
            }
            String name = manifest.optString("name", "Pack importado").trim();
            if (name.isEmpty()) name = "Pack importado";
            String publisher = manifest.optString("publisher", "Stickers para WhatsApp");
            String trayName = baseName(manifest.optString("tray_image_file", "tray.png"));
            boolean animated = manifest.optBoolean("animated_sticker_pack", false);

            StickerPackBuilder.Pack pack = new StickerPackBuilder.Pack();
            pack.id = identifier;
            pack.name = name.length() > 120 ? name.substring(0, 120) : name;
            pack.publisher = publisher;
            pack.trayFile = "tray.png";
            pack.animated = animated;
            pack.imageDataVersion = 1;
            pack.sourcePath = sourceUrl;
            pack.sourceKey = sourceUrl;
            pack.publicUrl = sourceUrl;
            pack.createdAt = System.currentTimeMillis();

            File dir = StickerPackBuilder.dir(context, identifier);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("No se pudo crear la carpeta del pack");
            }

            ZipEntry tray = zipFile.getEntry(trayName);
            if (tray == null) tray = zipFile.getEntry("tray.png");
            if (tray == null) throw new IOException("Falta la portada del pack");
            File trayFile = new File(dir, "tray.png");
            extract(zipFile, tray, trayFile);
            normalizeTray(trayFile);

            JSONArray stickers = manifest.optJSONArray("stickers");
            if (stickers == null || stickers.length() == 0) {
                throw new IOException("El pack no contiene stickers");
            }
            if (stickers.length() < PackValidator.MIN_STICKERS
                    || stickers.length() > PackValidator.MAX_STICKERS) {
                throw new IOException("WhatsApp exige entre " + PackValidator.MIN_STICKERS
                        + " y " + PackValidator.MAX_STICKERS + " stickers; el pack tiene "
                        + stickers.length());
            }
            int animatedCount = 0;
            for (int i = 0; i < stickers.length(); i++) {
                JSONObject item = stickers.getJSONObject(i);
                String imageFile = baseName(item.optString("image_file", ""));
                if (imageFile.isEmpty() || imageFile.equals("tray.png")) continue;
                ZipEntry entry = zipFile.getEntry(imageFile);
                if (entry == null) continue;
                File out = new File(dir, imageFile);
                extract(zipFile, entry, out);
                boolean stickerAnimated = PackValidator.isAnimatedWebp(out);
                if (stickerAnimated) animatedCount++;
                long max = stickerAnimated ? PackValidator.ANIMATED_MAX_BYTES
                        : PackValidator.STATIC_MAX_BYTES;
                if (out.length() > max) {
                    throw new IOException("«" + imageFile + "» ocupa " + (out.length() / 1024)
                            + " KB y el límite es " + (max / 1024) + " KB");
                }
                validateWebp(out);
                String emoji = "🎬";
                JSONArray emojis = item.optJSONArray("emojis");
                if (emojis != null && emojis.length() > 0) emoji = emojis.optString(0, emoji);
                String accessibility = item.optString("accessibility_text",
                        "Sticker importado");
                pack.stickers.add(new StickerPackBuilder.StickerFile(imageFile, emoji,
                        accessibility));
            }
            if (pack.stickers.isEmpty()) throw new IOException("Sin stickers válidos");
            if (animatedCount != 0 && animatedCount != pack.stickers.size()) {
                throw new IOException("El pack mezcla stickers estáticos y animados");
            }
            pack.animated = animatedCount > 0;
            StickerPackBuilder.save(context, pack);
            return pack;
        }
    }

    private static void normalizeTray(File tray) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(tray.getAbsolutePath(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw new IOException("La portada no es una imagen válida");
        }
        if (options.outWidth == 96 && options.outHeight == 96
                && tray.length() <= PackValidator.TRAY_MAX_BYTES) {
            return;
        }
        Bitmap bitmap = BitmapFactory.decodeFile(tray.getAbsolutePath());
        if (bitmap == null) throw new IOException("No se pudo leer la portada");
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true);
        if (scaled != bitmap) bitmap.recycle();
        try (FileOutputStream out = new FileOutputStream(tray)) {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        scaled.recycle();
        if (tray.length() > PackValidator.TRAY_MAX_BYTES) {
            throw new IOException("La portada supera 50 KB incluso a 96×96");
        }
    }

    private static void validateWebp(File file) throws IOException {
        if (!file.isFile() || file.length() == 0 || file.length() > 500_000) {
            throw new IOException("WebP inválido o mayor de 500 KB: " + file.getName());
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (options.outWidth != 512 || options.outHeight != 512) {
            throw new IOException("El WebP no es 512×512: " + file.getName());
        }
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] data = in.readNBytes(1024 * 1024 + 1);
            if (data.length > 1024 * 1024) throw new IOException("manifest.json demasiado grande");
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private static void extract(ZipFile zip, ZipEntry entry, File destination)
            throws IOException {
        try (InputStream in = zip.getInputStream(entry);
             FileOutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > 1024 * 1024) {
                    throw new IOException("Entrada del ZIP demasiado grande: "
                            + entry.getName());
                }
                out.write(buffer, 0, read);
            }
        }
    }

    private static String baseName(String value) {
        if (value == null) return "";
        String clean = value.replace('\\', '/');
        int slash = clean.lastIndexOf('/');
        if (slash >= 0) clean = clean.substring(slash + 1);
        clean = clean.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.equals("..") || clean.equals(".")) return "";
        return clean.length() > 120 ? clean.substring(0, 120) : clean;
    }

    private static String sanitize(String value) {
        if (value == null) return "";
        String clean = value.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.equals("..") || clean.equals(".")) return "";
        return clean.length() > 120 ? clean.substring(0, 120) : clean;
    }
}
