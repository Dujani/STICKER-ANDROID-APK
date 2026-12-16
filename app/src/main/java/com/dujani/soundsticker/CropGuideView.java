/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

/** Guía 512×512 sobre el vídeo de ENTREGA para comprobar el encuadre. */
public final class CropGuideView extends View {

    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int videoWidth;
    private int videoHeight;
    private CropSettings crop = CropSettings.center();

    public CropGuideView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        ThemeManager.Palette palette = ThemeManager.load(context);
        mask.setColor((0x99 << 24) | (palette.bg & 0x00FFFFFF));
        border.setStyle(Paint.Style.STROKE);
        // Grosor global en dp convertido a píxeles, igual que el editor.
        border.setStrokeWidth(dp(OutlineIntensity.ancho(2f)));
        border.setColor(OutlineIntensity.color(palette.accent));
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        grid.setColor(OutlineIntensity.color(palette.stroke, 0x55));
    }

    public void setVideoSize(int width, int height) {
        this.videoWidth = width;
        this.videoHeight = height;
        invalidate();
    }

    public void setCrop(CropSettings crop) {
        this.crop = crop == null ? CropSettings.center() : crop;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (videoWidth <= 0 || videoHeight <= 0 || crop == null) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float scale = Math.min(w / (float) videoWidth, h / (float) videoHeight);
        float shownW = videoWidth * scale;
        float shownH = videoHeight * scale;
        float offsetX = (w - shownW) / 2f;
        float offsetY = (h - shownH) / 2f;
        Rect src = crop.sourceRect(videoWidth, videoHeight);
        float left = offsetX + src.left * scale;
        float top = offsetY + src.top * scale;
        float right = offsetX + src.right * scale;
        float bottom = offsetY + src.bottom * scale;

        // Oscurece lo que quedará fuera del sticker.
        canvas.drawRect(0, 0, w, top, mask);
        canvas.drawRect(0, bottom, w, h, mask);
        canvas.drawRect(0, top, left, bottom, mask);
        canvas.drawRect(right, top, w, bottom, mask);

        canvas.drawRect(left, top, right, bottom, border);
        float thirdX = (right - left) / 3f;
        float thirdY = (bottom - top) / 3f;
        for (int i = 1; i <= 2; i++) {
            canvas.drawLine(left + thirdX * i, top, left + thirdX * i, bottom, grid);
            canvas.drawLine(left, top + thirdY * i, right, top + thirdY * i, grid);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
