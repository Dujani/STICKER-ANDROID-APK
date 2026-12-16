/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

/** Estado de una instalación de WhatsApp detectada localmente. */
public final class WhatsAppInfo {

    public enum Status {
        LISTO,
        NO_INSTALADO,
        INCOMPATIBLE,
        ERROR
    }

    public final String packageName;
    public final String label;
    public final boolean installed;
    public final boolean enabled;
    public final boolean intentCompatible;
    public final String versionName;
    public final long versionCode;
    public final int minSdk;
    public final int targetSdk;
    public final Status status;
    public final String detail;

    public WhatsAppInfo(String packageName, String label, boolean installed,
                        boolean enabled, boolean intentCompatible,
                        String versionName, long versionCode, int minSdk,
                        int targetSdk, Status status, String detail) {
        this.packageName = packageName;
        this.label = label;
        this.installed = installed;
        this.enabled = enabled;
        this.intentCompatible = intentCompatible;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.minSdk = minSdk;
        this.targetSdk = targetSdk;
        this.status = status;
        this.detail = detail;
    }

    public static WhatsAppInfo notInstalled(String packageName, String label) {
        return new WhatsAppInfo(packageName, label, false, false, false,
                "N/D", 0, 0, 0, Status.NO_INSTALADO,
                "No se encontró el paquete instalado.");
    }

    public static WhatsAppInfo error(String packageName, String label, String detail) {
        return new WhatsAppInfo(packageName, label, false, false, false,
                "N/D", 0, 0, 0, Status.ERROR, detail);
    }

    public String statusLabel() {
        switch (status) {
            case LISTO: return "LISTO";
            case NO_INSTALADO: return "NO INSTALADO";
            case INCOMPATIBLE: return "INCOMPATIBLE";
            default: return "ERROR";
        }
    }
}
