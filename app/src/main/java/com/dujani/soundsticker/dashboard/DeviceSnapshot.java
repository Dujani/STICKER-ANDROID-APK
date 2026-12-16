/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import java.util.Locale;

/** Datos reales del dispositivo, sin valores inventados. */
public final class DeviceSnapshot {

    public final String manufacturer;
    public final String model;
    public final String brand;
    public final String device;
    public final String androidRelease;
    public final int sdkInt;
    public final boolean darkTheme;

    private DeviceSnapshot(String manufacturer, String model, String brand, String device,
                           String androidRelease, int sdkInt, boolean darkTheme) {
        this.manufacturer = manufacturer;
        this.model = model;
        this.brand = brand;
        this.device = device;
        this.androidRelease = androidRelease;
        this.sdkInt = sdkInt;
        this.darkTheme = darkTheme;
    }

    public static DeviceSnapshot collect(Context context) {
        String manufacturer = safe(Build.MANUFACTURER);
        String model = safe(Build.MODEL);
        String brand = safe(Build.BRAND);
        String device = safe(Build.DEVICE);
        String release = safe(Build.VERSION.RELEASE);
        boolean dark = false;
        try {
            Configuration configuration = context.getResources().getConfiguration();
            dark = (configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        } catch (RuntimeException ignored) {
        }
        return new DeviceSnapshot(manufacturer, model, brand, device, release,
                Build.VERSION.SDK_INT, dark);
    }

    public String modelDisplay() {
        if ("N/D".equals(model)) return model;
        String manufacturerLower = manufacturer.toLowerCase(Locale.US);
        String modelLower = model.toLowerCase(Locale.US);
        if (!"N/D".equals(manufacturer) && modelLower.startsWith(manufacturerLower)) {
            String trimmed = model.substring(manufacturer.length()).trim();
            if (!trimmed.isEmpty()) return trimmed;
        }
        return model;
    }

    public String deviceLine() {
        String modelText = modelDisplay();
        if ("N/D".equals(manufacturer) || "N/D".equals(modelText)) {
            return "N/D".equals(modelText) ? manufacturer : modelText;
        }
        return manufacturer + " " + modelText;
    }

    private static String safe(String value) {
        if (value == null) return "N/D";
        String trimmed = value.trim();
        return trimmed.isEmpty() ? "N/D" : trimmed;
    }
}
