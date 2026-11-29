package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;

import com.dujani.soundsticker.ThemeManager;

/** Paleta y utilidades visuales del StickerTech Dashboard. */
public final class DashboardTheme {

    public static final int BG_TOP = 0xFF071214;
    public static final int BG_BOTTOM = 0xFF0A191E;
    public static final int GLASS = 0xB30E1C21;
    public static final int GLASS_STRONG = 0xD912242A;
    public static final int GLASS_LIGHT = 0x3319C6B4;
    public static final int STROKE = 0x662DD4BF;
    public static final int STROKE_SOFT = 0x332DD4BF;
    public static final int TEXT = 0xFFE6F7F5;
    public static final int MUTED = 0xFF7FA6A4;
    public static final int TEAL = 0xFF2DD4BF;
    public static final int CYAN = 0xFF22D3EE;
    public static final int GREEN = 0xFF10B981;
    public static final int AMBER = 0xFFF59E0B;
    public static final int RED = 0xFFEF4444;
    public static final int GOLD = 0xFFFBBF24;
    public static final int NAVY = 0xFF0F2A44;

    private DashboardTheme() {
    }

    public static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                value, context.getResources().getDisplayMetrics()));
    }

    public static float sp(Context context, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                value, context.getResources().getDisplayMetrics());
    }

    public static int statusColor(WhatsAppInfo.Status status) {
        if (status == null) return MUTED;
        switch (status) {
            case LISTO: return GREEN;
            case INCOMPATIBLE: return AMBER;
            case NO_INSTALADO:
            case ERROR:
            default: return RED;
        }
    }

    public static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    /** Radio efectivo según el ajuste CONTORNOS de la app. */
    public static float cornerDp(Context context, float baseDp) {
        float base = baseDp;
        if (ThemeManager.getUiStyle(context) == ThemeManager.STYLE_MIUIX) {
            base += 4f;
        }
        return base * ThemeManager.cornerScale(context);
    }

    public static int cornerPx(Context context, float baseDp) {
        return dp(context, cornerDp(context, baseDp));
    }

    public static GradientDrawable glass(Context context, float radiusDp, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{GLASS_STRONG, GLASS});
        drawable.setCornerRadius(cornerPx(context, radiusDp));
        drawable.setStroke(dp(context, 1f), strokeColor);
        return drawable;
    }

    public static GradientDrawable pill(Context context, int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(withAlpha(color, 0x26));
        drawable.setCornerRadius(cornerPx(context, 16f));
        drawable.setStroke(1, withAlpha(color, 0x88));
        return drawable;
    }

    public static GradientDrawable rounded(int color, float radiusDp, Context context) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(cornerPx(context, radiusDp));
        return drawable;
    }

    public static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static Typeface bold() {
        return Typeface.create("sans-serif", Typeface.BOLD);
    }

    public static Typeface mono() {
        return Typeface.MONOSPACE;
    }

    public static boolean animationsEnabled(Context context) {
        try {
            float animator = Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            float transition = Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
            return animator > 0f && transition > 0f;
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static int blend(int color, int target, float amount) {
        float a = Math.max(0f, Math.min(1f, amount));
        int r = (int) (Color.red(color) + (Color.red(target) - Color.red(color)) * a);
        int g = (int) (Color.green(color) + (Color.green(target) - Color.green(color)) * a);
        int b = (int) (Color.blue(color) + (Color.blue(target) - Color.blue(color)) * a);
        return Color.rgb(r, g, b);
    }
}
