package com.dujani.soundsticker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Provider del contrato de packs de stickers de WhatsApp. WhatsApp consulta
 * estas URIs cuando se lanza ENABLE_STICKER_PACK y descarga los WebP y el
 * icono del pack.
 */
public class StickerPackProvider extends ContentProvider {

    private static final String AUTHORITY = StickerPackBuilder.AUTHORITY;

    private static final int METADATA_ALL = 1;
    private static final int METADATA_ONE = 2;
    private static final int STICKERS = 3;
    private static final int STICKER_ASSET = 4;

    private static final String ANDROID_APP_DOWNLOAD_LINK =
            "https://play.google.com/store/apps/details?id=com.dujani.soundsticker";
    private static final String IOS_APP_DOWNLOAD_LINK =
            "https://apps.apple.com/app/sound-sticker-studio/id0000000000";

    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        MATCHER.addURI(AUTHORITY, "metadata", METADATA_ALL);
        MATCHER.addURI(AUTHORITY, "metadata/*", METADATA_ONE);
        MATCHER.addURI(AUTHORITY, "stickers/*", STICKERS);
        MATCHER.addURI(AUTHORITY, "stickers_asset/*/*", STICKER_ASSET);
    }

    @Override
    public boolean onCreate() {
        if (getContext() == null) return false;
        if (!AUTHORITY.startsWith(getContext().getPackageName())) {
            throw new IllegalStateException("La autoridad del provider debe empezar por "
                    + getContext().getPackageName());
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        int code = MATCHER.match(uri);
        if (code == METADATA_ALL) {
            return metadataCursor(uri, StickerPackBuilder.all(getContext()));
        }
        if (code == METADATA_ONE) {
            StickerPackBuilder.Pack pack =
                    StickerPackBuilder.load(getContext(), uri.getLastPathSegment());
            if (pack == null) {
                throw new IllegalArgumentException("Pack desconocido: " + uri);
            }
            return metadataCursor(uri, java.util.Collections.singletonList(pack));
        }
        if (code == STICKERS) {
            StickerPackBuilder.Pack pack =
                    StickerPackBuilder.load(getContext(), uri.getLastPathSegment());
            if (pack == null) {
                throw new IllegalArgumentException("Pack desconocido: " + uri);
            }
            MatrixCursor cursor = new MatrixCursor(new String[]{
                    "sticker_file_name", "sticker_emoji", "is_animated_sticker",
                    "sticker_accessibility_text"});
            for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                cursor.addRow(new Object[]{sticker.fileName, sticker.emoji,
                        pack.animated ? 1 : 0, sticker.accessibility});
            }
            return cursor;
        }
        throw new IllegalArgumentException("URI desconocida: " + uri);
    }

    private Cursor metadataCursor(Uri uri, java.util.List<StickerPackBuilder.Pack> packs) {
        MatrixCursor cursor = new MatrixCursor(new String[]{
                "sticker_pack_identifier",
                "sticker_pack_name",
                "sticker_pack_publisher",
                "sticker_pack_icon",
                "android_play_store_link",
                "ios_app_download_link",
                "sticker_pack_publisher_email",
                "sticker_pack_publisher_website",
                "sticker_pack_privacy_policy_website",
                "sticker_pack_license_agreement_website",
                "image_data_version",
                "whatsapp_will_not_cache_stickers",
                "animated_sticker_pack"});
        for (StickerPackBuilder.Pack pack : packs) {
            cursor.addRow(new Object[]{
                    pack.id,
                    pack.name,
                    pack.publisher,
                    pack.trayFile,
                    ANDROID_APP_DOWNLOAD_LINK,
                    IOS_APP_DOWNLOAD_LINK,
                    "",
                    "",
                    "",
                    "",
                    pack.imageDataVersion,
                    0,
                    pack.animated ? 1 : 0});
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        int code = MATCHER.match(uri);
        if (code == METADATA_ALL) {
            return "vnd.android.cursor.dir/vnd." + AUTHORITY + ".metadata";
        }
        if (code == METADATA_ONE) {
            return "vnd.android.cursor.item/vnd." + AUTHORITY + ".metadata";
        }
        if (code == STICKERS) {
            return "vnd.android.cursor.dir/vnd." + AUTHORITY + ".stickers";
        }
        if (code == STICKER_ASSET) {
            String name = uri.getLastPathSegment();
            return name != null && name.endsWith(".png") ? "image/png" : "image/webp";
        }
        throw new IllegalArgumentException("URI desconocida: " + uri);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (MATCHER.match(uri) != STICKER_ASSET) {
            throw new FileNotFoundException("URI no soportada: " + uri);
        }
        java.util.List<String> segments = uri.getPathSegments();
        if (segments.size() != 3) throw new FileNotFoundException("URI inválida: " + uri);
        String id = segments.get(1);
        String fileName = segments.get(2);
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw new FileNotFoundException("Nombre de archivo inválido");
        }
        File file = new File(StickerPackBuilder.dir(getContext(), id), fileName);
        if (!file.isFile()) throw new FileNotFoundException(file.getAbsolutePath());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("No soportado");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("No soportado");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("No soportado");
    }
}
