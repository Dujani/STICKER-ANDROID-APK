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
import android.content.pm.PackageManager;

/** Versión real de la app instalada (PackageInfo; no BuildConfig manual). */
public final class AppVersionInfo {

    public final String label;
    public final String packageName;
    public final String versionName;
    public final long versionCode;
    public final String buildType;
    public final String error;

    private AppVersionInfo(String label, String packageName, String versionName,
                           long versionCode, String buildType, String error) {
        this.label = label;
        this.packageName = packageName;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.buildType = buildType;
        this.error = error;
    }

    public static AppVersionInfo collect(Context context) {
        PackageManager pm = context.getPackageManager();
        String pkg = context.getPackageName();
        try {
            PackageInfo info = pm.getPackageInfo(pkg, 0);
            ApplicationInfo ai = info.applicationInfo;
            String label = ai == null ? pkg : pm.getApplicationLabel(ai).toString();
            long code = info.getLongVersionCode();
            String buildType = "N/D";
            if (ai != null) {
                buildType = (ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0
                        ? "DEBUG" : "RELEASE";
            }
            return new AppVersionInfo(label, pkg,
                    emptyToNd(info.versionName), code, buildType, null);
        } catch (Exception e) {
            return new AppVersionInfo(pkg, pkg, "N/D", 0, "N/D",
                    e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private static String emptyToNd(String value) {
        return value == null || value.trim().isEmpty() ? "N/D" : value.trim();
    }
}
