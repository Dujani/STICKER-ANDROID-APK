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
        glass.setShader(new LinearGradient(0, 0, w, h,
                new int[]{scheme.glassStrong, scheme.glass,
                        DashboardTheme.withAlpha(scheme.bgTop, 0xC0)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        highlight.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x1AFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        shimmer.setShader(new LinearGradient(0, 0, Math.max(1f, w * 0.45f), 0,
                new int[]{0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        float inset = stroke.getStrokeWidth() / 2f;
        canvas.drawRoundRect(inset, inset, width - inset, height - inset,
                radius, radius, glass);
        // Reflejo superior.
        canvas.drawRoundRect(inset, inset, width - inset, height * 0.46f,
                radius, radius, highlight);
        canvas.drawRoundRect(inset, inset, width - inset, height - inset,
                radius, radius, stroke);

        if (shimmerEnabled && scheme.uiStyle != ThemeManager.STYLE_M3
                && animationsEnabled && running && width > 0) {
            float period = 5.2f;
            float t = ((SystemClock.uptimeMillis() - start) / 1000f) % period;
            float progress = t / period;
            float sweepWidth = width * 0.45f;
            float x = -sweepWidth + progress * (width + sweepWidth * 2f);
            canvas.save();
            canvas.clipRect(inset, inset, width - inset, height - inset);
            canvas.translate(x, 0);
            canvas.drawRect(0, 0, sweepWidth, height, shimmer);
            canvas.restore();
        }
        super.dispatchDraw(canvas);
        if (shimmerEnabled && scheme.uiStyle != ThemeManager.STYLE_M3
                && animationsEnabled && running) postInvalidateOnAnimation();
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
