package com.dujani.soundsticker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Sirve los archivos compartidos (WebP, .wastickers, ZIP, MP4, OGG) con
 * permiso temporal de lectura. También informa nombre y tamaño para que
 * WhatsApp conserve la extensión .zip y no lo muestre como binario.
 */
public class SharedFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.dujani.soundsticker.files";
    private static final int FILE = 1;
    private static final int PACK_FILE = 2;
    private static final android.content.UriMatcher MATCHER =
            new android.content.UriMatcher(android.content.UriMatcher.NO_MATCH);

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
        File file = resolve(uri);
        if (!file.isFile()) throw new FileNotFoundException(file.getAbsolutePath());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        int code = MATCHER.match(uri);
        if (code != FILE && code != PACK_FILE) throw new FileNotFoundException(uri.toString());
        if (code == PACK_FILE) {
            java.util.List<String> segments = uri.getPathSegments();
            if (segments.size() != 3) throw new FileNotFoundException("URI inválida");
            String id = segments.get(1);
            String name = segments.get(2);
            if (name.contains("..") || name.contains("/") || name.contains("\\")) {
                throw new FileNotFoundException("Nombre inválido");
            }
            return new File(StickerPackBuilder.dir(getContext(), id), name);
        }
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("..") || name.contains("/")
                || name.contains("\\")) {
            throw new FileNotFoundException("Nombre inválido");
        }
        return new File(new File(getContext().getFilesDir(), "shared"), name);
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        String lower = name.toLowerCase(java.util.Locale.US);
        if (lower.endsWith(".wastickers")) return StickerPackShare.MIME;
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".zip")) return "application/zip";
        if (lower.endsWith(".stk")) return "application/x-sticker-whatsapp";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File file;
        try {
            file = resolve(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) {
                row[i] = file.getName();
            } else if (OpenableColumns.SIZE.equals(columns[i])) {
                row[i] = file.length();
            } else {
                row[i] = null;
            }
        }
        cursor.addRow(row);
        return cursor;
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
