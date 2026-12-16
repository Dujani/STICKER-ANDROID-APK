/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Detección local de WhatsApp Messenger y WhatsApp Business mediante
 * PackageManager. No usa User-Agent ni heurísticas de nombre comercial.
 */
public final class WhatsAppDetector {

    public static final String PACKAGE_MESSENGER = "com.whatsapp";
    public static final String PACKAGE_BUSINESS = "com.whatsapp.w4b";
    public static final String ACTION_STICKER_PACK =
            "com.whatsapp.intent.action.ENABLE_STICKER_PACK";

    private WhatsAppDetector() {
    }

    public static List<WhatsAppInfo> detect(Context context) {
        List<WhatsAppInfo> result = new ArrayList<>();
        result.add(detectOne(context, PACKAGE_MESSENGER, "WhatsApp Messenger"));
        result.add(detectOne(context, PACKAGE_BUSINESS, "WhatsApp Business"));
        return result;
    }

    private static WhatsAppInfo detectOne(Context context, String pkg, String fallbackLabel) {
        PackageManager pm = context.getPackageManager();
        try {
            PackageInfo info = pm.getPackageInfo(pkg, 0);
            ApplicationInfo ai = info.applicationInfo;
            if (ai == null) {
                return WhatsAppInfo.error(pkg, fallbackLabel,
                        "PackageInfo sin ApplicationInfo");
            }
            String label = fallbackLabel;
            try {
                CharSequence appLabel = pm.getApplicationLabel(ai);
                if (appLabel != null && appLabel.length() > 0) {
                    label = appLabel.toString();
                }
            } catch (RuntimeException ignored) {
            }

            boolean enabled = ai.enabled;
            try {
                int setting = pm.getApplicationEnabledSetting(pkg);
                if (setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        || setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                        || setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED) {
                    enabled = false;
                }
            } catch (RuntimeException ignored) {
            }

            boolean intentCompatible = false;
            try {
                Intent intent = new Intent(ACTION_STICKER_PACK);
                intent.setPackage(pkg);
                List<ResolveInfo> resolvers = pm.queryIntentActivities(intent, 0);
                intentCompatible = resolvers != null && !resolvers.isEmpty();
            } catch (RuntimeException ignored) {
            }

            long code = info.getLongVersionCode();
            String version = info.versionName == null ? "N/D" : info.versionName;
            WhatsAppInfo.Status status = enabled && intentCompatible
                    ? WhatsAppInfo.Status.LISTO : WhatsAppInfo.Status.INCOMPATIBLE;
            String detail;
            if (status == WhatsAppInfo.Status.LISTO) {
                detail = "Instalada, habilitada y responde a ENABLE_STICKER_PACK.";
            } else if (!enabled) {
                detail = "Instalada pero deshabilitada por el usuario o el sistema.";
            } else {
                detail = "Instalada, pero no responde al Intent de packs de stickers.";
            }
            int minSdk = ai.minSdkVersion;
            int targetSdk = ai.targetSdkVersion;
            return new WhatsAppInfo(pkg, label, true, enabled, intentCompatible,
                    version, code, minSdk, targetSdk, status, detail);
        } catch (PackageManager.NameNotFoundException e) {
            return WhatsAppInfo.notInstalled(pkg, fallbackLabel);
        } catch (Exception e) {
            return WhatsAppInfo.error(pkg, fallbackLabel,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
