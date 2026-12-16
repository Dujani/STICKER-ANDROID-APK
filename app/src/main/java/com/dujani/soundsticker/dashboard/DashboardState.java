/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import java.util.Collections;
import java.util.List;

/** Estado inmutable del dashboard. */
public final class DashboardState {

    public final DeviceSnapshot device;
    public final AppVersionInfo app;
    public final List<WhatsAppInfo> whatsApps;
    public final CompatibilityResult compatibility;
    public final long updatedAt;
    public final String error;

    public DashboardState(DeviceSnapshot device, AppVersionInfo app,
                          List<WhatsAppInfo> whatsApps,
                          CompatibilityResult compatibility,
                          long updatedAt, String error) {
        this.device = device;
        this.app = app;
        this.whatsApps = whatsApps == null ? Collections.emptyList() : whatsApps;
        this.compatibility = compatibility;
        this.updatedAt = updatedAt;
        this.error = error;
    }

    public static DashboardState error(String message) {
        DeviceSnapshot device = null;
        AppVersionInfo app = null;
        CompatibilityResult compatibility = null;
        return new DashboardState(device, app, Collections.emptyList(),
                compatibility, System.currentTimeMillis(), message);
    }
}
