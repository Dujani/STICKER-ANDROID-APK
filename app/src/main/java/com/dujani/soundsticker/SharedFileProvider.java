package com.dujani.soundsticker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Sirve el archivo .wastickers con permiso temporal de lectura para compartirlo. */
public class SharedFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.dujani.soundsticker.files";
    private static final int FILE = 1;
    private static final int PACK_FILE = 2;
    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        MATCHER.addURI(AUTHORITY, "*", FILE);
        MATCHER.addURI(AUTHORITY, "pack/*/*", PACK_FILE);
    }

    @Override
    public boolean onCreate() {
        return getContext() != null;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        int code = MATCHER.match(uri);
        if (code != FILE && code != PACK_FILE) throw new FileNotFoundException(uri.toString());
        File file;
        if (code == PACK_FILE) {
            java.util.List<String> segments = uri.getPathSegments();
            if (segments.size() != 3) throw new FileNotFoundException("URI inválida");
            String id = segments.get(1);
            String name = segments.get(2);
            if (name.contains("..") || name.contains("/") || name.contains("\\")) {
                throw new FileNotFoundException("Nombre inválido");
            }
            file = new File(StickerPackBuilder.dir(getContext(), id), name);
        } else {
            String name = uri.getLastPathSegment();
            if (name == null || name.contains("..") || name.contains("/")
                    || name.contains("\\")) {
                throw new FileNotFoundException("Nombre inválido");
            }
            file = new File(new File(getContext().getFilesDir(), "shared"), name);
        }
        if (!file.isFile()) throw new FileNotFoundException(file.getAbsolutePath());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        if (name.endsWith(".wastickers")) return StickerPackShare.MIME;
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
