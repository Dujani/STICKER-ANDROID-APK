/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import android.content.Context;

import java.util.List;

/** Recopila el estado real del dispositivo y de WhatsApp. */
public final class DashboardRepository {

    private DashboardRepository() {
    }

    public static DashboardState collect(Context context) {
        try {
            DeviceSnapshot device = DeviceSnapshot.collect(context);
            AppVersionInfo app = AppVersionInfo.collect(context);
            List<WhatsAppInfo> whatsApps = WhatsAppDetector.detect(context);
            CompatibilityResult compatibility =
                    CompatibilityValidator.validate(context, whatsApps);
            String error = app == null ? "No se pudo leer la versión de la app" : null;
            return new DashboardState(device, app, whatsApps, compatibility,
                    System.currentTimeMillis(), error);
        } catch (Exception e) {
            String message = e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage());
            return DashboardState.error(message);
        }
    }
}
