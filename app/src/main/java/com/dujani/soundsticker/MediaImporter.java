package com.dujani.soundsticker;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Importa archivos individuales (WebP, imagen, MP4, ZIP) compartidos con la app. */
public final class MediaImporter {

    private static final long MAX_BYTES = 50L * 1024 * 1024;

    public static final class Result {
        public StickerPackBuilder.Pack pack;
        public UniversalZip.Content zip;
        public MediaItem media;
    }

    private MediaImporter() {
    }

    public static Result importFromUrl(Context context, String url) throws Exception {
        File temp = download(context, url);
        try {
            return importUnknown(context, Uri.fromFile(temp), "enlace");
        } finally {
            temp.delete();
        }
    }

    private static File download(Context context, String url) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            File temp = new File(context.getCacheDir(),
                    "link_" + System.currentTimeMillis() + ".bin");
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(60000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36");
                connection.setRequestProperty("Accept-Encoding", "identity");
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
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
                if (total == 0) throw new IOException("El servidor devolvió un archivo vacío");
                return temp;
            } catch (IOException e) {
                last = e;
                temp.delete();
                try {
                    Thread.sleep(1500L * (attempt + 1));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw last == null ? new IOException("No se pudo descargar el archivo") : last;
    }

    /** Detecta el contenido real por los bytes, sin depender del nombre/MIME. */
    public static Result importUnknown(Context context, Uri uri, String name) throws Exception {
        File temp = copyToCache(context, uri, "unknown", ".bin");
        try {
            byte[] header = new byte[16];
            int read;
            try (InputStream in = new java.io.FileInputStream(temp)) {
                read = in.read(header);
            }
            Result result = new Result();
            if (read >= 4 && header[0] == 'P' && header[1] == 'K') {
                result.zip = UniversalZip.read(context, temp, uri.toString());
            } else if (read >= 12 && header[0] == 'R' && header[1] == 'I'
                    && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B'
                    && header[11] == 'P') {
                result.pack = importWebp(context, Uri.fromFile(temp), name);
            } else if (read >= 12 && header[4] == 'f' && header[5] == 't'
                    && header[6] == 'y' && header[7] == 'p') {
                result.media = importVideo(context, Uri.fromFile(temp), name);
            } else if (read >= 3 && (header[0] & 0xFF) == 0x89 && header[1] == 'P'
                    && header[2] == 'N') {
                result.pack = importImage(context, Uri.fromFile(temp), name);
            } else if (read >= 3 && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8) {
                result.pack = importImage(context, Uri.fromFile(temp), name);
            } else {
                // Último intento: si es un ZIP con otra firma o una imagen decodificable.
                try {
                    result.zip = UniversalZip.read(context, temp, uri.toString());
                } catch (Exception zipError) {
                    result.pack = importImage(context, Uri.fromFile(temp), name);
                }
            }
            if (result.pack == null && result.zip == null && result.media == null) {
                throw new IOException("Formato no reconocido");
            }
            return result;
        } finally {
            temp.delete();
        }
    }

    public static StickerPackBuilder.Pack importWebp(Context context, Uri uri, String name)
            throws Exception {
        File temp = copyToCache(context, uri, "import", ".webp");
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temp.getAbsolutePath(), options);
            if (options.outWidth != 512 || options.outHeight != 512) {
                throw new IOException("El WebP debe ser 512×512 ("
                        + options.outWidth + "×" + options.outHeight + ")");
            }
            boolean animated = PackValidator.isAnimatedWebp(temp);
            long max = animated ? PackValidator.ANIMATED_MAX_BYTES
                    : PackValidator.STATIC_MAX_BYTES;
            if (temp.length() > max) {
                throw new IOException("El WebP ocupa " + (temp.length() / 1024)
                        + " KB; el límite es " + (max / 1024) + " KB");
            }
            return StickerPackBuilder.buildFromWebpFile(context, temp, name);
        } finally {
            temp.delete();
        }
    }

    public static StickerPackBuilder.Pack importImage(Context context, Uri uri, String name)
            throws Exception {
        File temp = copyToCache(context, uri, "import", ".img");
        try {
            Bitmap bitmap = BitmapFactory.decodeFile(temp.getAbsolutePath());
            if (bitmap == null) throw new IOException("La imagen no se pudo decodificar");
            try {
                return StickerPackBuilder.buildFromBitmap(context, bitmap, name);
            } finally {
                bitmap.recycle();
            }
        } finally {
            temp.delete();
        }
    }

    public static MediaItem importVideo(Context context, Uri uri, String name)
            throws Exception {
        File dir = new File(context.getFilesDir(),
                "imported_media/video_" + System.currentTimeMillis());
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del vídeo");
        }
        String safe = name == null || name.trim().isEmpty() ? "video" : name.trim();
        safe = safe.replaceAll("[^A-Za-z0-9._ -]", "_");
        if (!safe.toLowerCase(java.util.Locale.US).endsWith(".mp4")) safe += ".mp4";
        File out = new File(dir, safe);
        copyToFile(context, uri, out);
        return mediaItem(out, safe);
    }

    public static UniversalZip.Content importZip(Context context, Uri uri) throws Exception {
        File temp = copyToCache(context, uri, "import", ".zip");
        try {
            return UniversalZip.read(context, temp, uri.toString());
        } finally {
            temp.delete();
        }
    }

    public static File copyToCache(Context context, Uri uri, String prefix, String suffix)
            throws IOException {
        File temp = new File(context.getCacheDir(),
                prefix + "_" + System.currentTimeMillis() + suffix);
        copyToFile(context, uri, temp);
        return temp;
    }

    public static void copyToFile(Context context, Uri uri, File out) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream stream = new FileOutputStream(out)) {
            if (in == null) throw new IOException("No se pudo abrir el archivo");
            byte[] buffer = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > MAX_BYTES) throw new IOException("Archivo demasiado grande");
                stream.write(buffer, 0, read);
            }
        }
    }

    public static Uri saveFileToDownloads(Context context, File file, String mime)
            throws IOException {
        if (file == null || !file.isFile()) throw new IOException("El archivo no existe");
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, file.getName());
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/StickerWhatsApp");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("MediaStore rechazó el archivo");
        try (InputStream in = new java.io.FileInputStream(file);
             OutputStream out = resolver.openOutputStream(uri)) {
            if (out == null) throw new IOException("No se pudo abrir Descargas");
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
        values.clear();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return uri;
    }

    public static Uri saveToGallery(Context context, MediaItem item) throws IOException {
        if (item == null || item.file == null || !item.file.isFile()) {
            throw new IOException("El vídeo no existe");
        }
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, item.file.getName());
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH,
                Environment.DIRECTORY_MOVIES + "/SoundStickerStudio");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("MediaStore rechazó el vídeo");
        try (InputStream in = new java.io.FileInputStream(item.file);
             OutputStream out = resolver.openOutputStream(uri)) {
            if (out == null) throw new IOException("No se pudo abrir la galería");
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
        values.clear();
        values.put(MediaStore.Video.Media.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return uri;
    }

    private static MediaItem mediaItem(File file, String name) {
        long duration = 0;
        boolean hasAudio = false;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String value = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (value != null) duration = Long.parseLong(value);
            String hasAudioFlag = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            hasAudio = "yes".equalsIgnoreCase(hasAudioFlag);
        } catch (Exception ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        return new MediaItem(file, name, "video/mp4", duration, hasAudio);
    }
}
