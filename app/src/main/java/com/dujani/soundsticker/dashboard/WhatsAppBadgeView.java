package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Insignia circular verde con la inicial de WhatsApp. */
public final class WhatsAppBadgeView extends View {

    private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

    public WhatsAppBadgeView(Context context) {
        super(context);
        circle.setStyle(Paint.Style.FILL);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(DashboardTheme.dp(context, 1.5f));
        ring.setColor(DashboardTheme.withAlpha(DashboardTheme.GREEN, 0x88));
        text.setColor(0xFFFFFFFF);
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        circle.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xFF25D366, DashboardTheme.GREEN, 0xFF047857},
                null, Shader.TileMode.CLAMP));
        text.setTextSize(w * 0.46f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(getWidth(), getHeight()) / 2f - DashboardTheme.dp(getContext(), 2f);
        canvas.drawCircle(cx, cy, radius, circle);
        canvas.drawCircle(cx, cy, radius, ring);
        Paint.FontMetrics metrics = text.getFontMetrics();
        float baseline = cy - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText("W", cx, baseline, text);
    }
}
