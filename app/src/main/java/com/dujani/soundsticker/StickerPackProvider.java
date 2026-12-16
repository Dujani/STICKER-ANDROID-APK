/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Collections;
import java.util.List;

/**
 * Provider del contrato oficial de packs de stickers de WhatsApp.
 *
 * Contrato: https://github.com/WhatsApp/stickers (Android/README.md)
 *   <authority>/metadata
 *   <authority>/metadata/<identifier>
 *   <authority>/stickers/<identifier>
 *   <authority>/stickers_asset/<identifier>/<file>
 *
 * WhatsApp consulta estas URIs tras ENABLE_STICKER_PACK y descarga los WebP y
 * la portada. Los nombres de columnas y extras son los oficiales; no se
 * inventan campos.
 */
public class StickerPackProvider extends ContentProvider {

    private static final String AUTHORITY = StickerPackBuilder.AUTHORITY;

    // Columnas oficiales del contrato.
    public static final String COL_PACK_IDENTIFIER = "sticker_pack_identifier";
    public static final String COL_PACK_NAME = "sticker_pack_name";
    public static final String COL_PACK_PUBLISHER = "sticker_pack_publisher";
    public static final String COL_PACK_ICON = "sticker_pack_icon";
    public static final String COL_ANDROID_LINK = "android_play_store_link";
    public static final String COL_IOS_LINK = "ios_app_download_link";
    public static final String COL_PUBLISHER_EMAIL = "sticker_pack_publisher_email";
    public static final String COL_PUBLISHER_WEBSITE = "sticker_pack_publisher_website";
    public static final String COL_PRIVACY = "sticker_pack_privacy_policy_website";
    public static final String COL_LICENSE = "sticker_pack_license_agreement_website";
    public static final String COL_IMAGE_DATA_VERSION = "image_data_version";
    public static final String COL_AVOID_CACHE = "whatsapp_will_not_cache_stickers";
    public static final String COL_ANIMATED = "animated_sticker_pack";
    public static final String COL_STICKER_FILE = "sticker_file_name";
    public static final String COL_STICKER_EMOJI = "sticker_emoji";
    public static final String COL_STICKER_ACCESSIBILITY = "sticker_accessibility_text";

    private static final String ANDROID_APP_DOWNLOAD_LINK =
            "https://play.google.com/store/apps/details?id=com.dujani.soundsticker";

    // Provider exportado porque el contrato de packs lo exige, con
    // protección equilibrada:
    //  - WhatsApp oficial, Business y esta app: acceso completo de
    //    lectura (incluida la enumeración de packs).
    //  - Clientes no oficiales conocidos (GB/FM/Yo/OG/Aero WhatsApp y
    //    similares): pueden añadir packs, pero solo el pack concreto
    //    que pidan por identificador; no pueden enumerar todos los
    //    packs. Además deben declarar el permiso de lectura del
    //    contrato cuando el sistema permite comprobarlo.
    //  - Cualquier otra app: rechazada.
    // Todo es solo lectura, con allowlist de archivos declarados,
    // límites de resultados y límite de ritmo por llamante.
    private static final java.util.Set<String> LLAMANTES_OFICIALES =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "com.whatsapp",
                    "com.whatsapp.w4b",
                    BuildConfig.APPLICATION_ID));
    private static final java.util.Set<String> CLIENTES_NO_OFICIALES =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "com.gbwhatsapp",
                    "com.fmwhatsapp",
                    "com.yowhatsapp",
                    "com.ogwhatsapp",
                    "com.aerowhatsapp",
                    "com.whatsapp.plus",
                    "com.hello.whatsapp",
                    "com.ryosoftware.whatsapp"));
    private static final String PERMISO_LECTURA = "com.whatsapp.sticker.READ";
    private static final int MAX_PACKS = 100;
    private static final int MAX_STICKERS_POR_PACK = 30;
    private static final int MAX_PETICIONES_POR_MINUTO = 600;
    private final java.util.Map<String, long[]> ritmoPorLlamante =
            new java.util.HashMap<>();

    private synchronized void limitarRitmo(String llamante) {
        long ahora = System.currentTimeMillis();
        long[] ventana = ritmoPorLlamante.get(llamante);
        if (ventana == null || ahora - ventana[0] >= 60_000L) {
            ritmoPorLlamante.put(llamante, new long[]{ahora, 1});
            return;
        }
        if (++ventana[1] > MAX_PETICIONES_POR_MINUTO) {
            throw new SecurityException(
                    "Demasiadas peticiones de packs; inténtalo en un minuto");
        }
    }

    private boolean declaraPermisoLectura(String llamante) {
        if (getContext() == null) return false;
        try {
            android.content.pm.PackageInfo info = getContext()
                    .getPackageManager().getPackageInfo(llamante,
                            android.content.pm.PackageManager.GET_PERMISSIONS);
            if (info.requestedPermissions == null) return false;
            for (String permiso : info.requestedPermissions) {
                if (PERMISO_LECTURA.equals(permiso)) return true;
            }
            return false;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            // Visibilidad de paquetes: un cliente conocido puede no ser
            // visible para PackageManager aunque sea quien llama. En ese
            // caso manda la lista de clientes conocidos + pack concreto
            // + solo lectura + límites; no se abre a paquetes arbitrarios.
            return true;
        }
    }

    private void verificarLlamante(int codigoUri) {
        String llamante = getCallingPackage();
        if (llamante == null) {
            throw new SecurityException(
                    "Llamante no autorizado para los packs de stickers");
        }
        if (LLAMANTES_OFICIALES.contains(llamante)) {
            limitarRitmo(llamante);
            return;
        }
        if (CLIENTES_NO_OFICIALES.contains(llamante)
                && codigoUri != METADATA_ALL
                && declaraPermisoLectura(llamante)) {
            limitarRitmo(llamante);
            return;
        }
        throw new SecurityException(
                "Llamante no autorizado para los packs de stickers");
    }

    private static final int METADATA_ALL = 1;
    private static final int METADATA_ONE = 2;
    private static final int STICKERS = 3;
    private static final int STICKER_ASSET = 4;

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
        verificarLlamante(code);
        if (code == METADATA_ALL) {
            return metadataCursor(uri, StickerPackBuilder.all(getContext()));
        }
        if (code == METADATA_ONE) {
            StickerPackBuilder.Pack pack =
                    StickerPackBuilder.load(getContext(), packId(uri));
            return metadataCursor(uri, pack == null
                    ? Collections.<StickerPackBuilder.Pack>emptyList()
                    : Collections.singletonList(pack));
        }
        if (code == STICKERS) {
            StickerPackBuilder.Pack pack =
                    StickerPackBuilder.load(getContext(), packId(uri));
            MatrixCursor cursor = new MatrixCursor(new String[]{
                    COL_STICKER_FILE, COL_STICKER_EMOJI, COL_ANIMATED,
                    COL_STICKER_ACCESSIBILITY});
            if (pack != null) {
                int emitidos = 0;
                for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                    if (emitidos++ >= MAX_STICKERS_POR_PACK) break;
                    cursor.addRow(new Object[]{sticker.fileName, sticker.emoji,
                            pack.animated ? 1 : 0, sticker.accessibility});
                }
            }
            return cursor;
        }
        throw new IllegalArgumentException("URI desconocida: " + uri);
    }

    private String packId(Uri uri) {
        String id = uri.getLastPathSegment();
        if (id == null || !id.matches("[A-Za-z0-9._-]+") || id.contains("..")) {
            return "";
        }
        return id;
    }

    private Cursor metadataCursor(Uri uri, List<StickerPackBuilder.Pack> packs) {
        MatrixCursor cursor = new MatrixCursor(new String[]{
                COL_PACK_IDENTIFIER,
                COL_PACK_NAME,
                COL_PACK_PUBLISHER,
                COL_PACK_ICON,
                COL_ANDROID_LINK,
                COL_IOS_LINK,
                COL_PUBLISHER_EMAIL,
                COL_PUBLISHER_WEBSITE,
                COL_PRIVACY,
                COL_LICENSE,
                COL_IMAGE_DATA_VERSION,
                COL_AVOID_CACHE,
                COL_ANIMATED});
        int emitidos = 0;
        for (StickerPackBuilder.Pack pack : packs) {
            if (emitidos++ >= MAX_PACKS) break;
            cursor.addRow(new Object[]{
                    pack.id,
                    pack.name,
                    pack.publisher,
                    pack.trayFile,
                    ANDROID_APP_DOWNLOAD_LINK,
                    "",
                    "",
                    "",
                    "",
                    "",
                    String.valueOf(pack.imageDataVersion),
                    0,
                    pack.animated ? 1 : 0});
        }
        if (getContext() != null) {
            cursor.setNotificationUri(getContext().getContentResolver(), uri);
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        int code = MATCHER.match(uri);
        verificarLlamante(code);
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
            return name != null && name.toLowerCase(java.util.Locale.US).endsWith(".png")
                    ? "image/png" : "image/webp";
        }
        throw new IllegalArgumentException("URI desconocida: " + uri);
    }

    private File assetFile(Uri uri) throws FileNotFoundException {
        if (MATCHER.match(uri) != STICKER_ASSET) {
            throw new FileNotFoundException("URI no soportada: " + uri);
        }
        List<String> segments = uri.getPathSegments();
        if (segments.size() != 3) throw new FileNotFoundException("URI inválida: " + uri);
        String id = segments.get(1);
        String fileName = segments.get(2);
        // Id y nombre estrictos, sin traversal en ninguno de los dos.
        if (id == null || !id.matches("[A-Za-z0-9._-]+") || id.contains("..")
                || fileName == null || !fileName.matches("[A-Za-z0-9._-]+")
                || fileName.contains("..")) {
            throw new FileNotFoundException("Identificador o archivo inválido");
        }
        // Allowlist exacta del manifiesto: solo la portada y los stickers
        // declarados del pack. Ogg/JSON u otros archivos del directorio
        // nunca salen por el provider oficial.
        StickerPackBuilder.Pack pack = StickerPackBuilder.load(getContext(), id);
        if (pack == null) throw new FileNotFoundException("Pack no encontrado");
        boolean permitido = fileName.equals(pack.trayFile);
        if (!permitido && pack.stickers != null) {
            for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                if (fileName.equals(sticker.fileName)) {
                    permitido = true;
                    break;
                }
            }
        }
        if (!permitido) {
            throw new FileNotFoundException(
                    "Archivo no declarado en el manifiesto del pack");
        }
        try {
            File dir = StickerPackBuilder.dir(getContext(), id).getCanonicalFile();
            File file = new File(dir, fileName).getCanonicalFile();
            if (!file.getPath().startsWith(dir.getPath() + File.separator)) {
                throw new FileNotFoundException("Ruta fuera del pack");
            }
            if (!file.isFile()) throw new FileNotFoundException(fileName);
            return file;
        } catch (java.io.IOException e) {
            throw new FileNotFoundException("No se pudo resolver el archivo del pack");
        }
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        verificarLlamante(MATCHER.match(uri));
        if (mode != null && !mode.startsWith("r")) {
            throw new FileNotFoundException("Solo lectura");
        }
        return ParcelFileDescriptor.open(assetFile(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /**
     * WhatsApp usa openAssetFileDescriptor; el contrato oficial devuelve un
     * AssetFileDescriptor. Se implementa explícitamente para máxima
     * compatibilidad con Messenger, Business y versiones antiguas.
     */
    @Override
    public AssetFileDescriptor openAssetFile(Uri uri, String mode)
            throws FileNotFoundException {
        verificarLlamante(MATCHER.match(uri));
        if (mode != null && !mode.startsWith("r")) {
            throw new FileNotFoundException("Solo lectura");
        }
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(assetFile(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
        return new AssetFileDescriptor(fd, 0, AssetFileDescriptor.UNKNOWN_LENGTH);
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
