/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.net.Uri;

import androidx.core.content.FileProvider;

/**
 * FileProvider de AndroidX para compartir cualquier archivo generado por la
 * app con aplicaciones externas.
 *
 * Los archivos viven en files/ o cache/ (ver res/xml/file_paths.xml). Las URI
 * content:// solo se entregan con permiso temporal de lectura mediante
 * FLAG_GRANT_READ_URI_PERMISSION + ClipData, como exige Android 11+ / 16.
 */
public class SharedFileProvider extends FileProvider {

    public static final String AUTHORITY =
            BuildConfig.APPLICATION_ID + ".files";

    @Override
    public String getType(Uri uri) {
        String name = uri == null ? null : uri.getLastPathSegment();
        return MediaMime.forName(name);
    }
}
