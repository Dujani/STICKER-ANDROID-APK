package com.dujani.soundsticker;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/**
 * Contrato público de packs de stickers de WhatsApp, tal como lo documenta
 * https://github.com/WhatsApp/stickers (Android/README.md).
 *
 * No se inventan autoridades, columnas ni extras: se usan los nombres
 * oficiales. La consulta de whitelist es el único mecanismo público que
 * permite comprobar si WhatsApp incorporó realmente un pack.
 */
public final class WhatsAppStickerApi {

    public static final String ACTION_ENABLE_STICKER_PACK =
            "com.whatsapp.intent.action.ENABLE_STICKER_PACK";
    public static final String EXTRA_PACK_ID = "sticker_pack_id";
    public static final String EXTRA_PACK_AUTHORITY = "sticker_pack_authority";
    public static final String EXTRA_PACK_NAME = "sticker_pack_name";

    public static final String CONSUMER_PACKAGE = "com.whatsapp";
    public static final String BUSINESS_PACKAGE = "com.whatsapp.w4b";

    private static final String WHITELIST_PROVIDER_SUFFIX =
            ".provider.sticker_whitelist_check";
    private static final String WHITELIST_PATH = "is_whitelisted";
    private static final String WHITELIST_AUTHORITY_PARAM = "authority";
    private static final String WHITELIST_IDENTIFIER_PARAM = "identifier";
    private static final String WHITELIST_RESULT_COLUMN = "result";

    /** Resultado de la consulta pública de whitelist. */
    public static final int WHITELIST_UNKNOWN = -1;
    public static final int WHITELIST_NOT_ADDED = 0;
    public static final int WHITELIST_ADDED = 1;

    public static final class Target {
        public final String packageName;
        public final String label;
        public final String versionName;
        public final boolean installed;
        public final boolean enabled;
        public final boolean addIntent;
        public final boolean whitelistProvider;

        Target(String packageName, String label, String versionName,
               boolean installed, boolean enabled, boolean addIntent,
               boolean whitelistProvider) {
            this.packageName = packageName;
            this.label = label;
            this.versionName = versionName;
            this.installed = installed;
            this.enabled = enabled;
            this.addIntent = addIntent;
            this.whitelistProvider = whitelistProvider;
        }
    }

    private WhatsAppStickerApi() {
    }

    public static List<Target> targets(Context context) {
        List<Target> result = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        addTarget(context, pm, CONSUMER_PACKAGE, "WhatsApp Messenger", result);
        addTarget(context, pm, BUSINESS_PACKAGE, "WhatsApp Business", result);
        return result;
    }

    private static void addTarget(Context context, PackageManager pm, String pkg,
                                  String fallbackLabel, List<Target> out) {
        boolean installed = false;
        boolean enabled = false;
        String label = fallbackLabel;
        String version = "N/D";
        try {
            android.content.pm.PackageInfo info = pm.getPackageInfo(pkg, 0);
            installed = true;
            enabled = info.applicationInfo != null && info.applicationInfo.enabled;
            if (info.applicationInfo != null) {
                label = pm.getApplicationLabel(info.applicationInfo).toString();
            }
            if (info.versionName != null) version = info.versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        } catch (RuntimeException ignored) {
        }
        boolean addIntent = false;
        boolean whitelist = false;
        if (installed) {
            try {
                Intent intent = new Intent(ACTION_ENABLE_STICKER_PACK).setPackage(pkg);
                addIntent = pm.queryIntentActivities(intent, 0).size() > 0;
            } catch (RuntimeException ignored) {
            }
            try {
                ProviderInfo provider = pm.resolveContentProvider(
                        pkg + WHITELIST_PROVIDER_SUFFIX, PackageManager.GET_META_DATA);
                whitelist = provider != null;
            } catch (RuntimeException ignored) {
            }
        }
        out.add(new Target(pkg, label, version, installed, enabled, addIntent, whitelist));
    }

    public static Intent buildAddIntent(String packageName, StickerPackBuilder.Pack pack) {
        Intent intent = new Intent(ACTION_ENABLE_STICKER_PACK);
        if (packageName != null) intent.setPackage(packageName);
        intent.putExtra(EXTRA_PACK_ID, pack.id);
        intent.putExtra(EXTRA_PACK_AUTHORITY, StickerPackBuilder.AUTHORITY);
        intent.putExtra(EXTRA_PACK_NAME, pack.name);
        return intent;
    }

    /**
     * Consulta el provider público de WhatsApp. Devuelve WHITELIST_UNKNOWN si
     * la versión instalada no expone el provider o la consulta falla.
     */
    public static int queryWhitelist(Context context, String packageName, String packId) {
        if (packageName == null || packId == null) return WHITELIST_UNKNOWN;
        try {
            ProviderInfo provider = context.getPackageManager().resolveContentProvider(
                    packageName + WHITELIST_PROVIDER_SUFFIX, PackageManager.GET_META_DATA);
            if (provider == null) return WHITELIST_UNKNOWN;
            Uri uri = new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT)
                    .authority(packageName + WHITELIST_PROVIDER_SUFFIX)
                    .appendPath(WHITELIST_PATH)
                    .appendQueryParameter(WHITELIST_AUTHORITY_PARAM,
                            StickerPackBuilder.AUTHORITY)
                    .appendQueryParameter(WHITELIST_IDENTIFIER_PARAM, packId)
                    .build();
            try (Cursor cursor = context.getContentResolver().query(
                    uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(WHITELIST_RESULT_COLUMN);
                    if (index < 0) return WHITELIST_UNKNOWN;
                    return cursor.getInt(index) == 1
                            ? WHITELIST_ADDED : WHITELIST_NOT_ADDED;
                }
            }
        } catch (RuntimeException e) {
            android.util.Log.w("WAStickerApi", "whitelist " + packageName
                    + " id=" + packId + ": " + e.getClass().getSimpleName()
                    + " " + e.getMessage());
        }
        return WHITELIST_UNKNOWN;
    }

    public static String statusLabel(int value) {
        if (value == WHITELIST_ADDED) return "AÑADIDO Y VERIFICADO";
        if (value == WHITELIST_NOT_ADDED) return "NO AÑADIDO";
        return "SIN VERIFICACIÓN PÚBLICA";
    }

    public static String describe(Context context) {
        StringBuilder text = new StringBuilder();
        for (Target target : targets(context)) {
            if (text.length() > 0) text.append('\n');
            text.append(target.label).append(' ').append(target.versionName);
            if (!target.installed) {
                text.append(" · no instalado");
                continue;
            }
            text.append(target.enabled ? " · activo" : " · deshabilitado");
            text.append(target.addIntent ? " · acepta packs" : " · no acepta packs");
            text.append(target.whitelistProvider
                    ? " · verificación disponible" : " · sin verificación");
        }
        return text.toString();
    }
}
