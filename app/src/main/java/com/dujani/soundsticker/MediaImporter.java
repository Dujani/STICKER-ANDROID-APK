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

/** Importa archivos individuales (WebP, imagen, MP4, ZIP) compartidos con la app. */
public final class MediaImporter {

    private static final long MAX_BYTES = 50L * 1024 * 1024;

    private MediaImporter() {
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
