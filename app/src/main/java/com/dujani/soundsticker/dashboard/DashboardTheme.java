/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import com.dujani.soundsticker.OutlineIntensity;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;

import com.dujani.soundsticker.ThemeManager;

/**
 * Paleta y utilidades visuales del StickerTech Dashboard.
 *
 * El Scheme se construye desde ThemeManager: cualquier tema personalizado,
 * AMOLED, Material You, claro u oscuro, y cualquier estilo (M3, Glass, MIUIx)
 * se refleja en el dashboard completo.
 */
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

    /** Colores y geometría resueltos desde el tema activo de la app. */
    public static final class Scheme {
        public final int bgTop;
        public final int bgBottom;
        public final int glass;
        public final int glassStrong;
        public final int glassLight;
        public final int stroke;
        public final int strokeSoft;
        public final int text;
        public final int muted;
        public final int accent;
        public final int cyan;
        public final int green;
        public final int amber;
        public final int red;
        public final int gold;
        public final int navy;
        public final int cardOpacity;
        public final int uiStyle;
        public final float cornerScale;
        public final String signature;

        Scheme(int bgTop, int bgBottom, int glass, int glassStrong, int glassLight,
               int stroke, int strokeSoft, int text, int muted, int accent, int cyan,
               int green, int amber, int red, int gold, int navy, int cardOpacity,
               int uiStyle, float cornerScale, String signature) {
            this.bgTop = bgTop;
            this.bgBottom = bgBottom;
            this.glass = glass;
            this.glassStrong = glassStrong;
            this.glassLight = glassLight;
            this.stroke = stroke;
            this.strokeSoft = strokeSoft;
            this.text = text;
            this.muted = muted;
            this.accent = accent;
            this.cyan = cyan;
            this.green = green;
            this.amber = amber;
            this.red = red;
            this.gold = gold;
            this.navy = navy;
            this.cardOpacity = cardOpacity;
            this.uiStyle = uiStyle;
            this.cornerScale = cornerScale;
            this.signature = signature;
        }

        public int statusColor(WhatsAppInfo.Status status) {
            if (status == null) return muted;
            switch (status) {
                case LISTO: return green;
                case INCOMPATIBLE: return amber;
                case NO_INSTALADO:
                case ERROR:
                default: return red;
            }
        }

        public float cornerDp(float baseDp) {
            float base = baseDp;
            if (uiStyle == ThemeManager.STYLE_MIUIX) base += 4f;
            return base * cornerScale;
        }

        public int cornerPx(Context context, float baseDp) {
            return dp(context, cornerDp(baseDp));
        }
    }

    public static Scheme scheme(Context context) {
        ThemeManager.Palette palette = ThemeManager.load(context);
        boolean light = luminance(palette.bg) > 0.55f;
        int bgTop = light ? palette.bg : blend(palette.bg, Color.BLACK, 0.35f);
        int bgBottom = light ? blend(palette.bg, palette.accent, 0.10f)
                : blend(palette.bg, palette.card, 0.55f);
        int uiStyle = ThemeManager.getUiStyle(context);
        // La opacidad elegida se respeta tal cual en los tres estilos: antes
        // Material la forzaba a opaca y MIUIX la subía a un mínimo de 210.
        int cardOpacity = clamp(ThemeManager.getCardOpacity(context), 30, 255);
        int glassStrong = withAlpha(palette.card, cardOpacity);
        int glass = withAlpha(palette.card, Math.max(24, cardOpacity - 22));
        int glassLight = withAlpha(palette.accent, light ? 0x14 : 0x22);
        int stroke = withAlpha(palette.accent, light ? 0x55 : 0x77);
        int strokeSoft = withAlpha(palette.stroke, light ? 0x88 : 0x66);
        int navy = blend(palette.card, palette.accent, 0.30f);
        String signature = palette.bg + ":" + palette.card + ":" + palette.accent
                + ":" + palette.text + ":" + palette.muted + ":" + palette.green
                + ":" + palette.amber + ":" + palette.red + ":" + cardOpacity
                + ":" + ThemeManager.getUiStyle(context) + ":"
                + ThemeManager.getCornerPercent(context) + ":"
                + com.dujani.soundsticker.StyleConfigStore.INSTANCE.signature(context)
                + ":" + ThemeManager.getGlassBlur(context)
                + ":" + ThemeManager.getBottomStyle(context);
        return new Scheme(bgTop, bgBottom, glass, glassStrong, glassLight,
                stroke, strokeSoft, palette.text, palette.muted, palette.accent,
                palette.accent, palette.green, palette.amber, palette.red,
                palette.amber, navy, cardOpacity, uiStyle,
                ThemeManager.cornerScale(context), signature);
    }

    public static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                value, context.getResources().getDisplayMetrics()));
    }

    public static float sp(Context context, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                value, context.getResources().getDisplayMetrics());
    }

    public static int cornerPx(Context context, float baseDp) {
        return scheme(context).cornerPx(context, baseDp);
    }

    public static float cornerDp(Context context, float baseDp) {
        return scheme(context).cornerDp(baseDp);
    }

    public static int statusColor(Context context, WhatsAppInfo.Status status) {
        return scheme(context).statusColor(status);
    }

    public static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    public static GradientDrawable glass(Context context, float radiusDp, int strokeColor) {
        Scheme s = scheme(context);
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{s.glassStrong, s.glass});
        drawable.setCornerRadius(s.cornerPx(context, radiusDp));
        drawable.setStroke(dp(context, OutlineIntensity.ancho(1f)),
                OutlineIntensity.color(strokeColor));
        return drawable;
    }

    public static GradientDrawable pill(Context context, int color) {
        Scheme s = scheme(context);
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(withAlpha(color, 0x26));
        drawable.setCornerRadius(s.cornerPx(context, 16f));
        drawable.setStroke(dp(context, OutlineIntensity.ancho(1f)),
                OutlineIntensity.color(withAlpha(color, 0x88), 0x88));
        return drawable;
    }

    public static GradientDrawable rounded(int color, float radiusDp, Context context) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(scheme(context).cornerPx(context, radiusDp));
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

    public static float luminance(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return (float) (0.2126 * r + 0.7152 * g + 0.0722 * b);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
