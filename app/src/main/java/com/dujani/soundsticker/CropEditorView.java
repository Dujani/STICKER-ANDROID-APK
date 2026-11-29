package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;

/**
 * Editor táctil de encuadre: se arrastra la imagen para centrarla y se ajusta
 * el zoom. El cuadrado visible es exactamente el sticker 512×512.
 */
public final class CropEditorView extends View {

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap bitmap;
    private CropSettings crop = CropSettings.center();
    private float lastX;
    private float lastY;

    public CropEditorView(Context context) {
        super(context);
        setBackgroundColor(0xFF05090C);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(dp(2));
        border.setColor(0xFF2DD4BF);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        grid.setColor(0x66FFFFFF);
    }

    public void setBitmap(Bitmap bitmap) {
        this.bitmap = bitmap;
        invalidate();
    }

    public void setCrop(CropSettings crop) {
        this.crop = crop == null ? CropSettings.center() : crop;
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
        Rect src = crop.sourceRect(bitmap.getWidth(), bitmap.getHeight());
        canvas.drawBitmap(bitmap, src, new Rect(0, 0, w, h), paint);
        canvas.drawRect(dp(1), dp(1), w - dp(1), h - dp(1), border);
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
                Rect src = crop.sourceRect(bitmap.getWidth(), bitmap.getHeight());
                crop.centerX -= dx / Math.max(1f, getWidth())
                        * (src.width() / (float) bitmap.getWidth());
                crop.centerY -= dy / Math.max(1f, getHeight())
                        * (src.height() / (float) bitmap.getHeight());
                crop.clampFor(bitmap.getWidth(), bitmap.getHeight());
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
