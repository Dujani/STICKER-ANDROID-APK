package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Punto luminoso con pulso de 2.5 s. */
public final class PulseDotView extends View {

    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean animationsEnabled;
    private int color;
    private long start;
    private boolean running;

    public PulseDotView(Context context) {
        super(context);
        color = DashboardTheme.scheme(context).green;
        animationsEnabled = DashboardTheme.animationsEnabled(context);
        core.setStyle(Paint.Style.FILL);
        halo.setStyle(Paint.Style.FILL);
        start = SystemClock.uptimeMillis();
    }

    public void setColor(int color) {
        this.color = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float t = animationsEnabled ? (SystemClock.uptimeMillis() - start) / 1000f : 0f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * (2f * (float) Math.PI / 2.5f));
        float base = Math.min(getWidth(), getHeight()) * 0.22f;
        halo.setColor(DashboardTheme.withAlpha(color, (int) (0x22 + 0x44 * pulse)));
        canvas.drawCircle(cx, cy, base * (1.8f + 1.6f * pulse), halo);
        core.setColor(color);
        canvas.drawCircle(cx, cy, Math.max(2f, base), core);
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
