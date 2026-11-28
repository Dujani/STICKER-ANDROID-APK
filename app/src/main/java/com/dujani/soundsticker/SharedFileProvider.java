package com.dujani.soundsticker;

import android.net.Uri;

import androidx.core.content.FileProvider;

import java.util.Locale;

/**
 * FileProvider de AndroidX para compartir cualquier archivo generado por la
 * app con aplicaciones externas.
 *
 * Los archivos viven en files/ o cache/ (ver res/xml/file_paths.xml). Las URI
 * content:// solo se entregan con permiso temporal de lectura mediante
 * FLAG_GRANT_READ_URI_PERMISSION + ClipData, como exige Android 11+ / 16.
 */
public class SharedFileProvider extends FileProvider {

    public static final String AUTHORITY = "com.dujani.soundsticker.files";

    @Override
    public String getType(Uri uri) {
        String name = uri == null ? null : uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".wastickers")) return StickerPackShare.MIME;
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".zip")) return "application/zip";
        if (lower.endsWith(".stk")) return "application/x-sticker-whatsapp";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".m4a")) return "audio/mp4";
        if (lower.endsWith(".ogg") || lower.endsWith(".opus")) return "audio/ogg";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".txt")) return "text/plain";
        return "application/octet-stream";
    }
}
