package com.dujani.soundsticker;

import android.graphics.Rect;

/**
 * Centro y zoom de recorte para fotogramas y vídeo.
 *
 * centerX / centerY están normalizados (0..1) dentro del fotograma original.
 * zoom = 1 usa el cuadrado más grande posible; zoom > 1 acerca la imagen.
 */
public final class CropSettings {

    public float centerX;
    public float centerY;
    public float zoom;

    public CropSettings(float centerX, float centerY, float zoom) {
        this.centerX = centerX;
        this.centerY = centerY;
        this.zoom = zoom;
        clamp();
    }

    public static CropSettings center() {
        return new CropSettings(0.5f, 0.5f, 1f);
    }

    public CropSettings copy() {
        return new CropSettings(centerX, centerY, zoom);
    }

    public boolean isDefault() {
        return Math.abs(centerX - 0.5f) < 0.001f
                && Math.abs(centerY - 0.5f) < 0.001f
                && Math.abs(zoom - 1f) < 0.001f;
    }

    public CropSettings clampFor(int width, int height) {
        if (width <= 0 || height <= 0) return this;
        float side = Math.min(width, height) / Math.max(1f, zoom);
        float halfX = side / 2f / width;
        float halfY = side / 2f / height;
        centerX = Math.max(halfX, Math.min(1f - halfX, centerX));
        centerY = Math.max(halfY, Math.min(1f - halfY, centerY));
        return this;
    }

    public Rect sourceRect(int width, int height) {
        CropSettings c = copy().clampFor(width, height);
        float side = Math.min(width, height) / Math.max(1f, c.zoom);
        int left = Math.round(c.centerX * width - side / 2f);
        int top = Math.round(c.centerY * height - side / 2f);
        left = Math.max(0, Math.min(width - Math.round(side), left));
        top = Math.max(0, Math.min(height - Math.round(side), top));
        int right = Math.min(width, left + Math.round(side));
        int bottom = Math.min(height, top + Math.round(side));
        return new Rect(left, top, right, bottom);
    }

    private void clamp() {
        zoom = Math.max(1f, Math.min(3f, zoom));
        if (Float.isNaN(centerX)) centerX = 0.5f;
        if (Float.isNaN(centerY)) centerY = 0.5f;
        centerX = Math.max(0f, Math.min(1f, centerX));
        centerY = Math.max(0f, Math.min(1f, centerY));
    }
}
