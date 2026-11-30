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
    public static final int MODE_PRESET = 5;

    public static final int BG_GRID = 0;
    public static final int BG_PARTICLES = 1;
    public static final int BG_MATRIX = 2;
    public static final int BG_GALAXY = 3;
    public static final int BG_NEBULA = 4;
    public static final int BG_CIRCUITS = 5;
    public static final String[] BG_NAMES = {
            "Malla", "Partículas", "Matrix", "Galaxia", "Nebulosa", "Circuitos"
    };

    public static final String[] PRESET_NAMES = {
            "Cyberpunk Neon", "Matrix Green", "Holographic Blue", "Purple Quantum",
            "Red Plasma", "Electric Cyan", "Aurora", "Deep Space", "Dark Glass",
            "Titanium", "Digital Core", "Synthwave", "Neon Minimal",
            "Quantum Violet", "Futuristic White"
    };

    // bg, card, stroke, text, muted, accent, green, amber, red, sec1..sec4
    private static final int[][] PRESET_COLORS = {
            {0xFF05010F, 0xFF12061F, 0xFF3B0A5C, 0xFFF5E9FF, 0xFFB49ACB,
             0xFFFF2BD6, 0xFF00F5A0, 0xFFFFD60A, 0xFFFF3B5C,
             0xFFFF2BD6, 0xFF00F5A0, 0xFFFFD60A, 0xFF7C3AED},
            {0xFF000A05, 0xFF02150C, 0xFF064E3B, 0xFFD1FAE5, 0xFF6EE7B7,
             0xFF00FF7F, 0xFF22C55E, 0xFFFDE047, 0xFFFB7185,
             0xFF00FF7F, 0xFF22C55E, 0xFFFDE047, 0xFF2DD4BF},
            {0xFF030A1A, 0xFF07162E, 0xFF123B66, 0xFFE0F2FE, 0xFF7DD3FC,
             0xFF38BDF8, 0xFF2DD4BF, 0xFFFBBF24, 0xFFFB7185,
             0xFF38BDF8, 0xFF2DD4BF, 0xFFFBBF24, 0xFF818CF8},
            {0xFF0B0418, 0xFF170A2B, 0xFF3B1D66, 0xFFF3E8FF, 0xFFC4B5FD,
             0xFFA855F7, 0xFF34D399, 0xFFFBBF24, 0xFFFB7185,
             0xFFA855F7, 0xFF34D399, 0xFFFBBF24, 0xFFF472B6},
            {0xFF120305, 0xFF22070B, 0xFF5C1018, 0xFFFFE4E6, 0xFFFCA5A5,
             0xFFFF3B5C, 0xFF22C55E, 0xFFFFB020, 0xFFFF6B81,
             0xFFFF3B5C, 0xFFFF6B81, 0xFFFFB020, 0xFF22C55E},
            {0xFF001014, 0xFF001E26, 0xFF064E5C, 0xFFCFFAFE, 0xFF67E8F9,
             0xFF22D3EE, 0xFF34D399, 0xFFFFD166, 0xFFFF6B81,
             0xFF22D3EE, 0xFF34D399, 0xFFFFD166, 0xFF818CF8},
            {0xFF06121A, 0xFF0A2230, 0xFF145A6A, 0xFFE6FFFA, 0xFF99F6E4,
             0xFF2DD4BF, 0xFF86EFAC, 0xFFFDE68A, 0xFFFCA5A5,
             0xFF2DD4BF, 0xFF86EFAC, 0xFFFDE68A, 0xFFC4B5FD},
            {0xFF02040A, 0xFF060B18, 0xFF152238, 0xFFE2E8F0, 0xFF94A3B8,
             0xFF60A5FA, 0xFF34D399, 0xFFFBBF24, 0xFFFB7185,
             0xFF60A5FA, 0xFF34D399, 0xFFFBBF24, 0xFFA78BFA},
            {0xFF05080C, 0xFF0E151D, 0xFF26384A, 0xFFE8F0F8, 0xFFA8BAC9,
             0xFF7DD3FC, 0xFF6EE7B7, 0xFFFCD34D, 0xFFFDA4AF,
             0xFF7DD3FC, 0xFF6EE7B7, 0xFFFCD34D, 0xFFC4B5FD},
            {0xFF0B0D10, 0xFF171B21, 0xFF3A4654, 0xFFF1F5F9, 0xFFAAB6C4,
             0xFFCBD5E1, 0xFF94A3B8, 0xFFFCD34D, 0xFFF87171,
             0xFFCBD5E1, 0xFF94A3B8, 0xFFFCD34D, 0xFF7DD3FC},
            {0xFF00110D, 0xFF00251C, 0xFF04543F, 0xFFCCFBF1, 0xFF5EEAD4,
             0xFF00FFC8, 0xFF4ADE80, 0xFFFDE047, 0xFFFB7185,
             0xFF00FFC8, 0xFF4ADE80, 0xFFFDE047, 0xFF38BDF8},
            {0xFF14021A, 0xFF26052E, 0xFF5B1266, 0xFFFFE4FF, 0xFFF0ABFC,
             0xFFFF4FD8, 0xFF22D3EE, 0xFFFFD166, 0xFFFF6B81,
             0xFFFF4FD8, 0xFF22D3EE, 0xFFFFD166, 0xFFA78BFA},
            {0xFF08090B, 0xFF121417, 0xFF2A2E35, 0xFFF4F4F5, 0xFFA1A1AA,
             0xFFE4E4E7, 0xFF4ADE80, 0xFFFACC15, 0xFFF87171,
             0xFFE4E4E7, 0xFF4ADE80, 0xFFFACC15, 0xFF60A5FA},
            {0xFF080317, 0xFF130A2A, 0xFF3A1D6E, 0xFFF5F3FF, 0xFFC4B5FD,
             0xFF8B5CF6, 0xFF2DD4BF, 0xFFFBBF24, 0xFFFB7185,
             0xFF8B5CF6, 0xFF2DD4BF, 0xFFFBBF24, 0xFFF472B6},
            {0xFFF7FAFC, 0xFFFFFFFF, 0xFFCBD5E1, 0xFF0F172A, 0xFF64748B,
             0xFF0891B2, 0xFF059669, 0xFFD97706, 0xFFDC2626,
             0xFF0891B2, 0xFF059669, 0xFFD97706, 0xFF7C3AED}
    };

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

    public static int getBackgroundStyle(Context context) {
        return Math.max(0, Math.min(BG_NAMES.length - 1,
                prefs(context).getInt("bg_style", BG_GRID)));
    }

    public static void setBackgroundStyle(Context context, int style) {
        prefs(context).edit().putInt("bg_style",
                Math.max(0, Math.min(BG_NAMES.length - 1, style))).apply();
    }

    public static int getPreset(Context context) {
        return Math.max(0, Math.min(PRESET_NAMES.length - 1,
                prefs(context).getInt("preset_index", 0)));
    }

    public static void setPreset(Context context, int index) {
        int value = Math.max(0, Math.min(PRESET_NAMES.length - 1, index));
        prefs(context).edit().putInt("preset_index", value)
                .putInt("theme_mode", MODE_PRESET).apply();
    }

    public static void randomPreset(Context context) {
        int previous = getPreset(context);
        int next = previous;
        java.util.Random random = new java.util.Random();
        for (int i = 0; i < 20 && next == previous; i++) {
            next = random.nextInt(PRESET_NAMES.length);
        }
        setPreset(context, next);
    }

    public static Palette preset(int index) {
        int safe = Math.max(0, Math.min(PRESET_COLORS.length - 1, index));
        int[] c = PRESET_COLORS[safe];
        Palette p = new Palette();
        p.bg = c[0];
        p.card = c[1];
        p.stroke = c[2];
        p.text = c[3];
        p.muted = c[4];
        p.accent = c[5];
        p.green = c[6];
        p.amber = c[7];
        p.red = c[8];
        p.section[0] = c[9];
        p.section[1] = c[10];
        p.section[2] = c[11];
        p.section[3] = c[12];
        return p;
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
            case MODE_PRESET:
                return preset(getPreset(context));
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
