/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

/** Resultado del análisis real de compatibilidad de la app con el dispositivo. */
public final class CompatibilityResult {

    public final int minSdk;
    public final int targetSdk;
    public final int deviceSdk;
    public final String minSdkName;
    public final String targetSdkName;
    public final String deviceName;
    public final boolean compatible;
    public final boolean targetAboveDevice;
    public final boolean whatsAppReady;
    public final String error;

    public CompatibilityResult(int minSdk, int targetSdk, int deviceSdk,
                               boolean compatible, boolean targetAboveDevice,
                               boolean whatsAppReady, String error) {
        this.minSdk = minSdk;
        this.targetSdk = targetSdk;
        this.deviceSdk = deviceSdk;
        this.minSdkName = minSdk > 0 ? AndroidVersionMapper.name(minSdk) : "N/D";
        this.targetSdkName = targetSdk > 0 ? AndroidVersionMapper.name(targetSdk) : "N/D";
        this.deviceName = AndroidVersionMapper.name(deviceSdk);
        this.compatible = compatible;
        this.targetAboveDevice = targetAboveDevice;
        this.whatsAppReady = whatsAppReady;
        this.error = error;
    }
}
