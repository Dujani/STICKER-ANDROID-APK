/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.util.List;

/**
 * Compatibilidad calculada con datos reales.
 *
 * Reglas:
 *  - La app funciona si deviceSdk >= minSdk.
 *  - targetSdk no es una versión máxima: si es superior al dispositivo solo
 *    indica que la app se compiló para un API más nuevo, no que sea incompatible.
 *  - WhatsApp solo cuenta como listo si está instalado, habilitado y responde
 *    al Intent ENABLE_STICKER_PACK.
 */
public final class CompatibilityValidator {

    private CompatibilityValidator() {
    }

    public static CompatibilityResult validate(Context context,
                                               List<WhatsAppInfo> whatsApps) {
        int minSdk = 0;
        int targetSdk = 0;
        String error = null;
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            ApplicationInfo ai = info.applicationInfo;
            if (ai != null) {
                minSdk = ai.minSdkVersion;
                targetSdk = ai.targetSdkVersion;
            }
        } catch (Exception e) {
            error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        int deviceSdk = Build.VERSION.SDK_INT;
        boolean compatible = minSdk > 0 && deviceSdk >= minSdk;
        boolean targetAboveDevice = targetSdk > 0 && targetSdk > deviceSdk;
        boolean whatsAppReady = false;
        if (whatsApps != null) {
            for (WhatsAppInfo info : whatsApps) {
                if (info != null && info.status == WhatsAppInfo.Status.LISTO) {
                    whatsAppReady = true;
                    break;
                }
            }
        }
        return new CompatibilityResult(minSdk, targetSdk, deviceSdk,
                compatible, targetAboveDevice, whatsAppReady, error);
    }
}
