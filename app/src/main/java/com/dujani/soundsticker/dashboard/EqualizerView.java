package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Icono de cinco barras tipo ecualizador con punto dorado en la cuarta. */
public final class EqualizerView extends View {

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final DashboardTheme.Scheme scheme;
    private final boolean animationsEnabled;
    private long start;
    private boolean running;

    public EqualizerView(Context context) {
        super(context);
        scheme = DashboardTheme.scheme(context);
        animationsEnabled = DashboardTheme.animationsEnabled(context);
        barPaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(scheme.gold);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        barPaint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{scheme.accent, scheme.cyan},
                null, Shader.TileMode.CLAMP));
        glowPaint.setColor(DashboardTheme.withAlpha(scheme.cyan, 0x22));
        start = SystemClock.uptimeMillis();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float t = animationsEnabled ? (SystemClock.uptimeMillis() - start) / 1000f : 0f;
        int bars = 5;
        float gap = w * 0.055f;
        float barWidth = (w - gap * (bars + 1)) / bars;
        float radius = barWidth / 2f;
        float[] base = {0.34f, 0.55f, 0.74f, 0.92f, 0.62f};
        float[] speed = {1.7f, 2.3f, 1.9f, 2.7f, 2.1f};
        for (int i = 0; i < bars; i++) {
            float wave = 0.5f + 0.5f * (float) Math.sin(t * speed[i] + i * 1.3f);
            float factor = 0.35f + 0.65f * wave;
            float barHeight = Math.max(h * 0.16f,
                    h * (base[i] * 0.65f + base[i] * 0.35f * factor));
            float left = gap + i * (barWidth + gap);
            float top = h - barHeight;
            rect.set(left, top, left + barWidth, h);
            // Halo suave detrás de la barra.
            rect.inset(-barWidth * 0.28f, -h * 0.02f);
            canvas.drawRoundRect(rect, radius * 1.5f, radius * 1.5f, glowPaint);
            rect.set(left, top, left + barWidth, h);
            canvas.drawRoundRect(rect, radius, radius, barPaint);
        }
        // Punto dorado pulsante sobre la cuarta barra.
        float pulse = 0.65f + 0.35f * (0.5f + 0.5f
                * (float) Math.sin(t * (2f * (float) Math.PI / 2.5f)));
        float dotRadius = Math.max(2.2f, barWidth * 0.24f) * pulse;
        float dotX = gap + 3 * (barWidth + gap) + barWidth / 2f;
        float dotY = h * 0.20f;
        dotPaint.setAlpha((int) (0xCC * pulse));
        canvas.drawCircle(dotX, dotY, dotRadius * 2.2f,
                glowPaint);
        canvas.drawCircle(dotX, dotY, dotRadius, dotPaint);
        if (animationsEnabled && running) postInvalidateOnAnimation();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        start = SystemClock.uptimeMillis();
        if (animationsEnabled) postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        super.onDetachedFromWindow();
    }
}
