/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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
            File temp = archivoUnico(context.getCacheDir(), "link_", ".bin");
            HttpURLConnection connection = null;
            try {
                // Solo HTTPS a host público, redirecciones validadas a
                // mano: un enlace no descarga de localhost/LAN ni en claro.
                connection = PackImporter.abrirConexionPublica(url);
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
            // Límite de píxeles antes de decodificar: una imagen enorme
            // (bomba de descompresión) no debe agotar la memoria.
            BitmapFactory.Options limites = new BitmapFactory.Options();
            limites.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temp.getAbsolutePath(), limites);
            long pixeles = (long) limites.outWidth * limites.outHeight;
            if (limites.outWidth <= 0 || limites.outHeight <= 0
                    || pixeles > 64L * 1024 * 1024) {
                throw new IOException("Imagen demasiado grande: "
                        + limites.outWidth + "×" + limites.outHeight
                        + " (máximo 64 megapíxeles)");
            }
            BitmapFactory.Options opciones = new BitmapFactory.Options();
            opciones.inSampleSize = muestraPara(
                    limites.outWidth, limites.outHeight);
            Bitmap bitmap = BitmapFactory.decodeFile(
                    temp.getAbsolutePath(), opciones);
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

    /**
     * Muestreo por el lado mayor (A8): una imagen extrema
     * (p. ej. 65536×1024) no se decodifica casi entera solo porque
     * el lado menor permitía poca muestra. Tras muestrear, el lado
     * mayor queda ≤2048 y los píxeles ≤8 MP; el sticker final es
     * 512×512, así que sobra resolución.
     */
    static int muestraPara(int ancho, int alto) {
        int muestra = 1;
        while (Math.max(ancho, alto) / (muestra * 2) >= 1024
                || (long) (ancho / (muestra * 2))
                        * (alto / (muestra * 2)) > 8L * 1024 * 1024) {
            muestra *= 2;
            if (muestra > 1024) break;
        }
        return muestra;
    }

    public static MediaItem importVideo(Context context, Uri uri, String name)
            throws Exception {
        File base = new File(context.getFilesDir(), "imported_media");
        if (!base.isDirectory() && !base.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del vídeo");
        }
        File dir = new File(base, "video_" + System.currentTimeMillis()
                + "-" + (System.nanoTime() & 0xFFFFFFL));
        if (!dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del vídeo");
        }
        String safe = name == null || name.trim().isEmpty() ? "video" : name.trim();
        safe = safe.replaceAll("[^A-Za-z0-9._ -]", "_");
        if (!safe.toLowerCase(java.util.Locale.US).endsWith(".mp4")) safe += ".mp4";
        File out = new File(dir, safe);
        File staging = new File(dir, safe + ".tmp");
        try {
            copyToFile(context, uri, staging);
            if (!staging.renameTo(out)) {
                throw new IOException("No se pudo guardar el vídeo importado");
            }
        } catch (IOException | RuntimeException e) {
            staging.delete();
            out.delete();
            dir.delete();
            throw e;
        }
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

    /** Archivo nuevo único (createNewFile en bucle), sin colisiones. */
    private static File archivoUnico(File dir, String prefix, String suffix)
            throws IOException {
        for (int intento = 0; intento < 100; intento++) {
            File candidato = new File(dir, prefix + System.currentTimeMillis()
                    + "-" + (System.nanoTime() & 0xFFFFFFL) + suffix);
            if (candidato.createNewFile()) return candidato;
        }
        throw new IOException("No se pudo crear un archivo temporal único");
    }

    public static File copyToCache(Context context, Uri uri, String prefix, String suffix)
            throws IOException {
        File temp = archivoUnico(context.getCacheDir(), prefix + "_", suffix);
        try {
            copyToFile(context, uri, temp);
        } catch (IOException | RuntimeException e) {
            temp.delete();
            throw e;
        }
        return temp;
    }

    public static void copyToFile(Context context, Uri uri, File out) throws IOException {
        // Staging + rename: un parcial de más de 50 MB o una copia cortada
        // nunca queda como si fuera el archivo bueno.
        File staging = new File(out.getParentFile(),
                out.getName() + ".tmp-" + (System.nanoTime() & 0xFFFFFFL));
        try {
            long total = 0;
            try (InputStream in = context.getContentResolver().openInputStream(uri);
                 FileOutputStream stream = new FileOutputStream(staging)) {
                if (in == null) throw new IOException("No se pudo abrir el archivo");
                byte[] buffer = new byte[32 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    total += read;
                    if (total > MAX_BYTES) {
                        throw new IOException("Archivo demasiado grande (máximo 50 MB)");
                    }
                    stream.write(buffer, 0, read);
                }
                stream.flush();
            }
            if (total == 0) throw new IOException("El archivo está vacío");
            if (out.exists() && !out.delete()) {
                throw new IOException("No se pudo sustituir " + out.getName());
            }
            if (!staging.renameTo(out)) {
                throw new IOException("No se pudo guardar " + out.getName());
            }
        } catch (IOException | RuntimeException e) {
            staging.delete();
            throw e;
        }
    }

    public static Uri saveFileToDownloads(Context context, File file, String mime)
            throws IOException {
        if (file == null || !file.isFile()) throw new IOException("El archivo no existe");
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME,
                nombreUnicoMedia(file.getName()));
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/StickerWhatsApp");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("MediaStore rechazó el archivo");
        try {
            long escritos = 0;
            try (InputStream in = new java.io.FileInputStream(file);
                 OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("No se pudo abrir Descargas");
                byte[] buffer = new byte[32 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                    escritos += read;
                }
            }
            if (escritos != file.length()) {
                throw new IOException("La copia en Descargas quedó incompleta");
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) <= 0) {
                throw new IOException("No se pudo publicar el archivo en Descargas");
            }
            return uri;
        } catch (IOException | RuntimeException e) {
            // Rollback: nada colgado en IS_PENDING.
            try { resolver.delete(uri, null, null); } catch (RuntimeException ignored) { }
            throw e;
        }
    }

    public static Uri saveToGallery(Context context, MediaItem item) throws IOException {
        if (item == null || item.file == null || !item.file.isFile()) {
            throw new IOException("El vídeo no existe");
        }
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME,
                nombreUnicoMedia(item.file.getName()));
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH,
                Environment.DIRECTORY_MOVIES + "/SoundStickerStudio");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("MediaStore rechazó el vídeo");
        try {
            long escritos = 0;
            try (InputStream in = new java.io.FileInputStream(item.file);
                 OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("No se pudo abrir la galería");
                byte[] buffer = new byte[32 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                    escritos += read;
                }
            }
            if (escritos != item.file.length()) {
                throw new IOException("La copia en la galería quedó incompleta");
            }
            values.clear();
            values.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) <= 0) {
                throw new IOException("No se pudo publicar el vídeo en la galería");
            }
            return uri;
        } catch (IOException | RuntimeException e) {
            try { resolver.delete(uri, null, null); } catch (RuntimeException ignored) { }
            throw e;
        }
    }

    /** Nombre con sello único: guardar dos veces no colisiona ni pisa. */
    private static String nombreUnicoMedia(String nombre) {
        int punto = nombre.lastIndexOf('.');
        String base = punto > 0 ? nombre.substring(0, punto) : nombre;
        String ext = punto > 0 ? nombre.substring(punto) : "";
        return base + "-" + System.currentTimeMillis() + ext;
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
