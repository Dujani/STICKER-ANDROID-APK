/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * Editor táctil de encuadre: se arrastra la imagen para centrarla y se ajusta
 * el zoom. El cuadrado visible es exactamente el sticker 512×512.
 */
public final class CropEditorView extends View {

    /** Avisa del encuadre mientras se arrastra y al terminar la edición. */
    public interface OnCropChangeListener {
        void onCropChanged(CropSettings crop);

        void onEditFinished(CropSettings crop);
    }

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap bitmap;
    private CropSettings crop = CropSettings.center();
    private OnCropChangeListener changeListener;
    private boolean fullFramePreview;
    private float lastX;
    private float lastY;
    private final ScaleGestureDetector detectorPinza;
    // Rectángulos reutilizados en onDraw: nada de asignar por fotograma.
    private final Rect rectCompleto = new Rect();
    private final Rect rectDestino = new Rect();
    private final Rect rectRecorte = new Rect();
    private final Rect rectOrigen = new Rect();

    public CropEditorView(Context context) {
        super(context);
        // El recorte forma parte del tema: fondo, rejilla y borde salen del
        // tema activo y respetan la intensidad global de contornos.
        ThemeManager.Palette palette = ThemeManager.load(context);
        setBackgroundColor(palette.bg);
        border.setStyle(Paint.Style.STROKE);
        // Grosor global en dp convertido a píxeles; así todos los trazos
        // miden lo mismo en cualquier densidad de pantalla.
        border.setStrokeWidth(dp(OutlineIntensity.ancho(2f)));
        border.setColor(OutlineIntensity.color(palette.accent));
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        grid.setColor(OutlineIntensity.color(palette.stroke, 0x66));
        mask.setColor((0xAA << 24) | (palette.bg & 0x00FFFFFF));
        // Zoom con pinza además del deslizador: antes solo se podía
        // arrastrar y el zoom exigía soltar la imagen para el slider.
        detectorPinza = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        if (bitmap == null || bitmap.isRecycled()) return false;
                        setZoom(crop.zoom * detector.getScaleFactor());
                        return true;
                    }
                });
    }

    public void setBitmap(Bitmap bitmap) {
        this.bitmap = bitmap;
        invalidate();
    }

    /** Muestra el fotograma completo y oscurece lo que queda fuera del sticker. */
    public void setFullFramePreview(boolean fullFrame) {
        this.fullFramePreview = fullFrame;
        invalidate();
    }

    public void setOnCropChangeListener(OnCropChangeListener listener) {
        this.changeListener = listener;
    }

    public void setCrop(CropSettings crop) {
        // Copia interna siempre: arrastrar/zoom en el editor nunca muta el
        // encuadre guardado, así CANCELAR de verdad no cambia nada.
        this.crop = crop == null ? CropSettings.center() : crop.copy();
        if (bitmap != null) this.crop.clampFor(bitmap.getWidth(), bitmap.getHeight());
        invalidate();
    }

    public CropSettings getCrop() {
        return crop.copy();
    }

    public void setZoom(float zoom) {
        crop.zoom = Math.max(1f, Math.min(3f, zoom));
        if (bitmap != null) crop.clampFor(bitmap.getWidth(), bitmap.getHeight());
        invalidate();
        if (changeListener != null) changeListener.onCropChanged(crop.copy());
    }

    /**
     * Rectángulo real del sticker 512×512 dentro de la vista, en coordenadas
     * locales. Es el mismo cuadrado que se dibuja y se exporta, de modo que la
     * interfaz y las pruebas comparten una única referencia.
     */
    public Rect stickerRect() {
        Rect result = new Rect();
        stickerRectInto(result);
        return result;
    }

    /** Igual que {@link #stickerRect()} sin asignar: para onDraw. */
    private void stickerRectInto(Rect out) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || bitmap == null || bitmap.isRecycled()) {
            out.set(0, 0, Math.max(0, w), Math.max(0, h));
            return;
        }
        if (!fullFramePreview) {
            out.set(0, 0, w, h);
            return;
        }
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        crop.sourceRectInto(bw, bh, rectOrigen);
        Rect src = rectOrigen;
        float scale = Math.min(w / (float) bw, h / (float) bh);
        float shownW = bw * scale;
        float shownH = bh * scale;
        float offsetX = (w - shownW) / 2f;
        float offsetY = (h - shownH) / 2f;
        // Un solo lado entero: así el recuadro es exactamente cuadrado y no
        // aparece una diferencia de 1 px al redondear ancho y alto por separado.
        int side = Math.round(Math.min(src.width(), src.height()) * scale);
        int left = Math.round(offsetX + src.left * scale);
        int top = Math.round(offsetY + src.top * scale);
        out.set(left, top, left + side, top + side);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        crop.sourceRectInto(bw, bh, rectOrigen);
        Rect src = rectOrigen;
        if (!fullFramePreview) {
            rectCompleto.set(0, 0, w, h);
            canvas.drawBitmap(bitmap, src, rectCompleto, paint);
            canvas.drawRect(dp(1), dp(1), w - dp(1), h - dp(1), border);
        } else {
            // El fotograma completo se ve dentro del editor; el cuadrado
            // brillante marca exactamente los límites del sticker 512×512.
            float scale = Math.min(w / (float) bw, h / (float) bh);
            float shownW = bw * scale;
            float shownH = bh * scale;
            float offsetX = (w - shownW) / 2f;
            float offsetY = (h - shownH) / 2f;
            rectDestino.set(
                    Math.round(offsetX), Math.round(offsetY),
                    Math.round(offsetX + shownW), Math.round(offsetY + shownH));
            canvas.drawBitmap(bitmap, null, rectDestino, paint);
            stickerRectInto(rectRecorte);
            Rect cropRect = rectRecorte;
            canvas.drawRect(0, 0, w, cropRect.top, mask);
            canvas.drawRect(0, cropRect.bottom, w, h, mask);
            canvas.drawRect(0, cropRect.top, cropRect.left, cropRect.bottom, mask);
            canvas.drawRect(cropRect.right, cropRect.top, w, cropRect.bottom, mask);
            canvas.drawRect(cropRect, border);
        }
        float thirdX = w / 3f;
        float thirdY = h / 3f;
        for (int i = 1; i <= 2; i++) {
            canvas.drawLine(thirdX * i, 0, thirdX * i, h, grid);
            canvas.drawLine(0, thirdY * i, w, thirdY * i, grid);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (bitmap == null || bitmap.isRecycled()) return false;
        detectorPinza.onTouchEvent(event);
        if (detectorPinza.isInProgress()) {
            // Durante la pinza no se arrastra: el centro no salta.
            lastX = event.getX();
            lastY = event.getY();
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - lastX;
                float dy = event.getY() - lastY;
                lastX = event.getX();
                lastY = event.getY();
                if (fullFramePreview) {
                    int bw = bitmap.getWidth();
                    int bh = bitmap.getHeight();
                    float scale = Math.min(getWidth() / (float) bw, getHeight() / (float) bh);
                    float shownW = Math.max(1f, bw * scale);
                    float shownH = Math.max(1f, bh * scale);
                    // El recuadro debe seguir al dedo en el mismo sentido:
                    // dedo a la derecha → recuadro a la derecha (centerX
                    // aumenta). El signo negativo anterior movía la imagen y
                    // producía una inversión horizontal y vertical.
                    crop.centerX += dx / shownW;
                    crop.centerY += dy / shownH;
                } else {
                    crop.sourceRectInto(bitmap.getWidth(), bitmap.getHeight(), rectOrigen);
        Rect src = rectOrigen;
                    crop.centerX -= dx / Math.max(1f, getWidth())
                            * (src.width() / (float) bitmap.getWidth());
                    crop.centerY -= dy / Math.max(1f, getHeight())
                            * (src.height() / (float) bitmap.getHeight());
                }
                crop.clampFor(bitmap.getWidth(), bitmap.getHeight());
                invalidate();
                if (changeListener != null) changeListener.onCropChanged(crop.copy());
                return true;
            case MotionEvent.ACTION_UP:
                performClick();
                // fallthrough
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (changeListener != null) changeListener.onEditFinished(crop.copy());
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
