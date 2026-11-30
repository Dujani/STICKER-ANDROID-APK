package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.widget.FrameLayout;

import com.dujani.soundsticker.ThemeManager;

/** Tarjeta de cristal translúcido con borde luminoso y shimmer opcional. */
public final class GlassCardView extends FrameLayout {

    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shimmer = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DashboardTheme.Scheme scheme;
    private final float radius;
    private final boolean animationsEnabled;
    private final boolean shimmerEnabled;
    private long start;
    private boolean running;
    private float width;
    private float height;

    public GlassCardView(Context context) {
        this(context, true);
    }

    public GlassCardView(Context context, boolean shimmerEnabled) {
        super(context);
        this.scheme = DashboardTheme.scheme(context);
        this.radius = scheme.cornerPx(context, 20f);
        this.animationsEnabled = DashboardTheme.animationsEnabled(context);
        this.shimmerEnabled = shimmerEnabled;
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        setElevation(DashboardTheme.dp(context, 5f));
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(DashboardTheme.dp(context, 1f));
        stroke.setColor(scheme.stroke);
        highlight.setStyle(Paint.Style.FILL);
        shimmer.setStyle(Paint.Style.FILL);
        start = SystemClock.uptimeMillis();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        width = w;
        height = h;
        // Superficie sólida, igual que las tarjetas de MainActivity.
        glass.setColor(scheme.glassStrong);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        float inset = stroke.getStrokeWidth() / 2f;
        canvas.drawRoundRect(inset, inset, width - inset, height - inset,
                radius, radius, glass);
        canvas.drawRoundRect(inset, inset, width - inset, height - inset,
                radius, radius, stroke);
        super.dispatchDraw(canvas);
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
