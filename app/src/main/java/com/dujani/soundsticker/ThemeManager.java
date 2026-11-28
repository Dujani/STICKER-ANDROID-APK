package com.dujani.soundsticker;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;

import java.util.Random;

/** Temas de la app: personalizado, Material AMOLED y Material You. */
public final class ThemeManager {

    public static final int MODE_CUSTOM = 0;
    public static final int MODE_AMOLED = 1;
    public static final int MODE_YOU = 2;
    public static final int MODE_LIGHT = 3;
    public static final int MODE_DARK = 4;

    public static final int STYLE_M3 = 0;
    public static final int STYLE_GLASS = 1;
    public static final int STYLE_MIUIX = 2;
    public static final int BOTTOM_GLASS = 0;
    public static final int BOTTOM_SOLID = 1;
    public static final int BOTTOM_MINIMAL = 2;

    public static final int OPTION_SOLID = 0;
    public static final int OPTION_GRADIENT = 1;
    public static final int OPTION_OUTLINE = 2;
    public static final int OPTION_TRANSPARENT = 3;

    public static final int COLOR_1 = 0;
    public static final int COLOR_2 = 1;
    public static final int COLOR_BORDER = 2;

    public static final String[][] OPTIONS = {
            {"pick", "ELEGIR VÍDEO"},
            {"export", "GENERAR STICKER"},
            {"play", "PROBAR AUDIO"},
            {"videoaudio", "VIDEO CON AUDIO"},
            {"addsticker", "AÑADIR STICKER"},
            {"addimage", "PACK DE IMÁGENES"},
            {"addmotion", "PACK DE MOVIMIENTO"},
            {"shareimage", "CREAR IMAGEN COMPARTIR"},
            {"sharemotion", "CREAR MOVIMIENTO COMPARTIR"},
            {"send", "ENVIAR PACK"}
    };

    public static final class OptionStyle {
        public int mode;
        public int color1;
        public int color2;
        public int stroke;
        public boolean outline;
        public boolean custom;
    }

    public static final String KEY_BG = "bg";
    public static final String KEY_CARD = "card";
    public static final String KEY_STROKE = "stroke";
    public static final String KEY_TEXT = "text";
    public static final String KEY_MUTED = "muted";
    public static final String KEY_ACCENT = "accent";
    public static final String KEY_GREEN = "green";
    public static final String KEY_AMBER = "amber";
    public static final String KEY_RED = "red";
    public static final String KEY_SEC1 = "sec1";
    public static final String KEY_SEC2 = "sec2";
    public static final String KEY_SEC3 = "sec3";
    public static final String KEY_SEC4 = "sec4";

    public static final int COLOR_BG = 0xFF060B12;
    public static final int COLOR_CARD = 0xFF0D1622;
    public static final int COLOR_STROKE = 0xFF1D2E40;
    public static final int COLOR_TEXT = 0xFFE9F2F9;
    public static final int COLOR_MUTED = 0xFF8DA3B8;
    public static final int COLOR_ACCENT = 0xFF22D3EE;
    public static final int COLOR_GREEN = 0xFF34D399;
    public static final int COLOR_AMBER = 0xFFFBBF24;
    public static final int COLOR_RED = 0xFFF87171;
    public static final int COLOR_SEC1 = 0xFF22D3EE;
    public static final int COLOR_SEC2 = 0xFF34D399;
    public static final int COLOR_SEC3 = 0xFFFBBF24;
    public static final int COLOR_SEC4 = 0xFFA78BFA;

    public static final int[] SWATCHES = {
            0xFF060B12, 0xFF000000, 0xFF101418, 0xFF1E1B4B,
            0xFF0D1622, 0xFF111827, 0xFF1F2937, 0xFF2E1065,
            0xFFE9F2F9, 0xFFCBD5E1, 0xFF8DA3B8, 0xFF64748B,
            0xFF22D3EE, 0xFF06B6D4, 0xFF3B82F6, 0xFF8B5CF6,
            0xFF34D399, 0xFF10B981, 0xFFFBBF24, 0xFFF59E0B,
            0xFFF87171, 0xFFEF4444, 0xFFEC4899, 0xFFA78BFA
    };

    public static final class Palette {
        public int bg;
        public int card;
        public int stroke;
        public int text;
        public int muted;
        public int accent;
        public int green;
        public int amber;
        public int red;
        public final int[] section = new int[4];
    }

    private ThemeManager() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("theme", Context.MODE_PRIVATE);
    }

    public static int getMode(Context context) {
        return prefs(context).getInt("theme_mode", MODE_CUSTOM);
    }

    public static void setMode(Context context, int mode) {
        prefs(context).edit().putInt("theme_mode", mode).apply();
    }

    public static int getCustom(Context context, String key, int fallback) {
        return prefs(context).getInt("custom_" + key, fallback);
    }

    public static void setCustom(Context context, String key, int color) {
        prefs(context).edit().putInt("custom_" + key, color).apply();
    }

    public static Palette load(Context context) {
        switch (getMode(context)) {
            case MODE_AMOLED:
                return amoled();
            case MODE_YOU:
                return you(context);
            case MODE_LIGHT:
                return light();
            case MODE_DARK:
                return dark();
            case MODE_CUSTOM:
            default:
                return custom(context);
        }
    }

    public static Palette light() {
        Palette p = new Palette();
        p.bg = 0xFFF5F7FA;
        p.card = 0xFFFFFFFF;
        p.stroke = 0xFFD6DEE8;
        p.text = 0xFF101828;
        p.muted = 0xFF5F6F80;
        p.accent = 0xFF0284C7;
        p.green = 0xFF059669;
        p.amber = 0xFFD97706;
        p.red = 0xFFDC2626;
        p.section[0] = 0xFF0284C7;
        p.section[1] = 0xFF059669;
        p.section[2] = 0xFFD97706;
        p.section[3] = 0xFF7C3AED;
        return p;
    }

    public static Palette dark() {
        Palette p = new Palette();
        p.bg = 0xFF0B1220;
        p.card = 0xFF151E2C;
        p.stroke = 0xFF263447;
        p.text = 0xFFE7EEF7;
        p.muted = 0xFF94A3B8;
        p.accent = 0xFF38BDF8;
        p.green = 0xFF34D399;
        p.amber = 0xFFFBBF24;
        p.red = 0xFFF87171;
        p.section[0] = 0xFF38BDF8;
        p.section[1] = 0xFF34D399;
        p.section[2] = 0xFFFBBF24;
        p.section[3] = 0xFFC4B5FD;
        return p;
    }

    public static OptionStyle optionStyle(Context context, String key) {
        SharedPreferences prefs = prefs(context);
        OptionStyle style = new OptionStyle();
        String base = "opt_" + key + "_";
        style.custom = prefs.contains(base + "mode");
        style.mode = prefs.getInt(base + "mode",
                prefs.getInt("opt_global_mode", OPTION_OUTLINE));
        style.color1 = prefs.getInt(base + "c1",
                prefs.getInt("opt_global_c1", COLOR_ACCENT));
        style.color2 = prefs.getInt(base + "c2",
                prefs.getInt("opt_global_c2", COLOR_GREEN));
        style.stroke = prefs.getInt(base + "stroke",
                prefs.getInt("opt_global_stroke", COLOR_ACCENT));
        style.outline = prefs.getBoolean(base + "outline", true);
        return style;
    }

    public static void setGlobalOptionMode(Context context, int mode) {
        prefs(context).edit().putInt("opt_global_mode", mode).apply();
    }

    public static void setOptionMode(Context context, String key, int mode) {
        prefs(context).edit().putInt("opt_" + key + "_mode", mode).apply();
    }

    public static void setOptionColor(Context context, String key, int field, int color) {
        String name = field == COLOR_1 ? "c1" : field == COLOR_2 ? "c2" : "stroke";
        prefs(context).edit().putInt("opt_" + key + "_" + name, color).apply();
    }

    public static void setOptionOutline(Context context, String key, boolean outline) {
        prefs(context).edit().putBoolean("opt_" + key + "_outline", outline).apply();
    }

    public static void clearOptionOverrides(Context context) {
        SharedPreferences prefs = prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("opt_") && !key.startsWith("opt_global_")) {
                editor.remove(key);
            }
        }
        editor.apply();
    }

    public static int getCornerPercent(Context context) {
        int value = prefs(context).getInt("corner_percent", 50);
        return Math.max(1, Math.min(100, value));
    }

    public static void setCornerPercent(Context context, int percent) {
        prefs(context).edit().putInt("corner_percent",
                Math.max(1, Math.min(100, percent))).apply();
    }

    /** Factor de redondeo: 1% ≈ cuadrado, 50% = actual, 100% = píldora. */
    public static float cornerScale(Context context) {
        return getCornerPercent(context) / 50f;
    }

    public static int getUiStyle(Context context) {
        return prefs(context).getInt("ui_style", STYLE_M3);
    }

    public static void setUiStyle(Context context, int style) {
        prefs(context).edit().putInt("ui_style", style).apply();
    }

    public static int getCardOpacity(Context context) {
        return prefs(context).getInt("card_opacity", 210);
    }

    public static void setCardOpacity(Context context, int opacity) {
        prefs(context).edit().putInt("card_opacity", opacity).apply();
    }

    public static int getGlassBlur(Context context) {
        return prefs(context).getInt("glass_blur", 18);
    }

    public static void setGlassBlur(Context context, int blur) {
        prefs(context).edit().putInt("glass_blur", blur).apply();
    }

    public static int getBottomStyle(Context context) {
        return prefs(context).getInt("bottom_style", BOTTOM_GLASS);
    }

    public static void setBottomStyle(Context context, int style) {
        prefs(context).edit().putInt("bottom_style", style).apply();
    }

    public static Palette custom(Context context) {
        Palette p = new Palette();
        p.bg = getCustom(context, KEY_BG, COLOR_BG);
        p.card = getCustom(context, KEY_CARD, COLOR_CARD);
        p.stroke = getCustom(context, KEY_STROKE, COLOR_STROKE);
        p.text = getCustom(context, KEY_TEXT, COLOR_TEXT);
        p.muted = getCustom(context, KEY_MUTED, COLOR_MUTED);
        p.accent = getCustom(context, KEY_ACCENT, COLOR_ACCENT);
        p.green = getCustom(context, KEY_GREEN, COLOR_GREEN);
        p.amber = getCustom(context, KEY_AMBER, COLOR_AMBER);
        p.red = getCustom(context, KEY_RED, COLOR_RED);
        p.section[0] = getCustom(context, KEY_SEC1, COLOR_SEC1);
        p.section[1] = getCustom(context, KEY_SEC2, COLOR_SEC2);
        p.section[2] = getCustom(context, KEY_SEC3, COLOR_SEC3);
        p.section[3] = getCustom(context, KEY_SEC4, COLOR_SEC4);
        return p;
    }

    public static Palette amoled() {
        Palette p = new Palette();
        p.bg = 0xFF000000;
        p.card = 0xFF080808;
        p.stroke = 0xFF242424;
        p.text = 0xFFFFFFFF;
        p.muted = 0xFF9AA6AE;
        p.accent = COLOR_ACCENT;
        p.green = COLOR_GREEN;
        p.amber = COLOR_AMBER;
        p.red = COLOR_RED;
        p.section[0] = COLOR_ACCENT;
        p.section[1] = COLOR_GREEN;
        p.section[2] = COLOR_AMBER;
        p.section[3] = COLOR_SEC4;
        return p;
    }

    public static Palette you(Context context) {
        Palette p = new Palette();
        if (Build.VERSION.SDK_INT >= 31) {
            int neutral900 = sys(context, android.R.color.system_neutral1_900, 0xFF111318);
            int neutral50 = sys(context, android.R.color.system_neutral1_50, 0xFFE3E2E9);
            int accent200 = sys(context, android.R.color.system_accent1_200, 0xFFC9C0FF);
            int accent400 = sys(context, android.R.color.system_accent1_400, 0xFFA79AFF);
            int accent2 = sys(context, android.R.color.system_accent2_200, 0xFFB8E6C8);
            int accent3 = sys(context, android.R.color.system_accent3_200, 0xFFF5D3A6);
            p.bg = neutral900;
            p.card = blend(neutral900, accent400, 0.10f);
            p.stroke = blend(neutral900, neutral50, 0.22f);
            p.text = neutral50;
            p.muted = blend(neutral50, neutral900, 0.42f);
            p.accent = accent200;
            p.green = accent2;
            p.amber = accent3;
            p.red = 0xFFF2B8B5;
            p.section[0] = accent200;
            p.section[1] = accent2;
            p.section[2] = accent3;
            p.section[3] = accent400;
        } else {
            p.bg = 0xFF101014;
            p.card = 0xFF1B1B22;
            p.stroke = 0xFF32323E;
            p.text = 0xFFE7E0EC;
            p.muted = 0xFFA9A2B6;
            p.accent = 0xFFD0BCFF;
            p.green = 0xFFB8E6C8;
            p.amber = 0xFFF5D3A6;
            p.red = 0xFFF2B8B5;
            p.section[0] = 0xFFD0BCFF;
            p.section[1] = 0xFFB8E6C8;
            p.section[2] = 0xFFF5D3A6;
            p.section[3] = 0xFFA79AFF;
        }
        return p;
    }

    private static int sys(Context context, int id, int fallback) {
        try {
            return context.getColor(id);
        } catch (Exception e) {
            return fallback;
        }
    }

    public static void resetCustom(Context context) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putInt("custom_" + KEY_BG, COLOR_BG)
                .putInt("custom_" + KEY_CARD, COLOR_CARD)
                .putInt("custom_" + KEY_STROKE, COLOR_STROKE)
                .putInt("custom_" + KEY_TEXT, COLOR_TEXT)
                .putInt("custom_" + KEY_MUTED, COLOR_MUTED)
                .putInt("custom_" + KEY_ACCENT, COLOR_ACCENT)
                .putInt("custom_" + KEY_GREEN, COLOR_GREEN)
                .putInt("custom_" + KEY_AMBER, COLOR_AMBER)
                .putInt("custom_" + KEY_RED, COLOR_RED)
                .putInt("custom_" + KEY_SEC1, COLOR_SEC1)
                .putInt("custom_" + KEY_SEC2, COLOR_SEC2)
                .putInt("custom_" + KEY_SEC3, COLOR_SEC3)
                .putInt("custom_" + KEY_SEC4, COLOR_SEC4)
                .putInt("theme_mode", MODE_CUSTOM)
                .apply();
    }

    public static void randomize(Context context) {
        Random random = new Random();
        float hue = random.nextFloat() * 360f;
        Palette p = new Palette();
        p.bg = Color.HSVToColor(new float[]{hue, 0.35f, 0.06f});
        p.card = Color.HSVToColor(new float[]{hue, 0.30f, 0.11f});
        p.stroke = Color.HSVToColor(new float[]{hue, 0.25f, 0.20f});
        p.text = Color.HSVToColor(new float[]{hue, 0.06f, 0.96f});
        p.muted = Color.HSVToColor(new float[]{hue, 0.15f, 0.62f});
        p.accent = Color.HSVToColor(new float[]{hue, 0.75f, 0.95f});
        p.green = Color.HSVToColor(new float[]{140f, 0.65f, 0.85f});
        p.amber = Color.HSVToColor(new float[]{45f, 0.85f, 0.98f});
        p.red = Color.HSVToColor(new float[]{2f, 0.70f, 0.95f});
        p.section[0] = p.accent;
        p.section[1] = p.green;
        p.section[2] = p.amber;
        p.section[3] = Color.HSVToColor(new float[]{(hue + 150f) % 360f, 0.60f, 0.95f});
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putInt("theme_mode", MODE_CUSTOM)
                .putInt("custom_" + KEY_BG, p.bg)
                .putInt("custom_" + KEY_CARD, p.card)
                .putInt("custom_" + KEY_STROKE, p.stroke)
                .putInt("custom_" + KEY_TEXT, p.text)
                .putInt("custom_" + KEY_MUTED, p.muted)
                .putInt("custom_" + KEY_ACCENT, p.accent)
                .putInt("custom_" + KEY_GREEN, p.green)
                .putInt("custom_" + KEY_AMBER, p.amber)
                .putInt("custom_" + KEY_RED, p.red)
                .putInt("custom_" + KEY_SEC1, p.section[0])
                .putInt("custom_" + KEY_SEC2, p.section[1])
                .putInt("custom_" + KEY_SEC3, p.section[2])
                .putInt("custom_" + KEY_SEC4, p.section[3])
                .apply();
    }

    private static int blend(int from, int to, float amount) {
        int r = (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * amount);
        int g = (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * amount);
        int b = (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount);
        return Color.argb(255, r, g, b);
    }
}
