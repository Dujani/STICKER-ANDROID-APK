package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import java.util.Random

/**
 * Temas de la app: personalizado, Material AMOLED y Material You.
 *
 * Migrado de Java a Kotlin conservando el contrato estático que usan
 * `MainActivity`, `DebugActivity`, `ThemePresetActivity` y los tests:
 * constantes, `Palette`, `OptionStyle` y todos los métodos `@JvmStatic`.
 */
object ThemeManager {

    const val MODE_CUSTOM = 0
    const val MODE_AMOLED = 1
    const val MODE_YOU = 2
    const val MODE_LIGHT = 3
    const val MODE_DARK = 4
    const val MODE_PRESET = 5

    const val BG_GRID = 0
    const val BG_PARTICLES = 1
    const val BG_MATRIX = 2
    const val BG_GALAXY = 3
    const val BG_NEBULA = 4
    const val BG_CIRCUITS = 5
    @JvmField
    val BG_NAMES = arrayOf(
        "Malla", "Partículas", "Matrix", "Galaxia", "Nebulosa", "Circuitos"
    )

    @JvmField
    val PRESET_NAMES = arrayOf(
        "Cyberpunk Neon", "Matrix Green", "Holographic Blue", "Purple Quantum",
        "Red Plasma", "Electric Cyan", "Aurora", "Deep Space", "Dark Glass",
        "Titanium", "Digital Core", "Synthwave", "Neon Minimal",
        "Quantum Violet", "Futuristic White"
    )

    // bg, card, stroke, text, muted, accent, green, amber, red, sec1..sec4
    private val PRESET_COLORS = arrayOf(
        intArrayOf(
            0xFF05010F.toInt(), 0xFF12061F.toInt(), 0xFF3B0A5C.toInt(),
            0xFFF5E9FF.toInt(), 0xFFB49ACB.toInt(), 0xFFFF2BD6.toInt(),
            0xFF00F5A0.toInt(), 0xFFFFD60A.toInt(), 0xFFFF3B5C.toInt(),
            0xFFFF2BD6.toInt(), 0xFF00F5A0.toInt(), 0xFFFFD60A.toInt(),
            0xFF7C3AED.toInt()
        ),
        intArrayOf(
            0xFF000A05.toInt(), 0xFF02150C.toInt(), 0xFF064E3B.toInt(),
            0xFFD1FAE5.toInt(), 0xFF6EE7B7.toInt(), 0xFF00FF7F.toInt(),
            0xFF22C55E.toInt(), 0xFFFDE047.toInt(), 0xFFFB7185.toInt(),
            0xFF00FF7F.toInt(), 0xFF22C55E.toInt(), 0xFFFDE047.toInt(),
            0xFF2DD4BF.toInt()
        ),
        intArrayOf(
            0xFF030A1A.toInt(), 0xFF07162E.toInt(), 0xFF123B66.toInt(),
            0xFFE0F2FE.toInt(), 0xFF7DD3FC.toInt(), 0xFF38BDF8.toInt(),
            0xFF2DD4BF.toInt(), 0xFFFBBF24.toInt(), 0xFFFB7185.toInt(),
            0xFF38BDF8.toInt(), 0xFF2DD4BF.toInt(), 0xFFFBBF24.toInt(),
            0xFF818CF8.toInt()
        ),
        intArrayOf(
            0xFF0B0418.toInt(), 0xFF170A2B.toInt(), 0xFF3B1D66.toInt(),
            0xFFF3E8FF.toInt(), 0xFFC4B5FD.toInt(), 0xFFA855F7.toInt(),
            0xFF34D399.toInt(), 0xFFFBBF24.toInt(), 0xFFFB7185.toInt(),
            0xFFA855F7.toInt(), 0xFF34D399.toInt(), 0xFFFBBF24.toInt(),
            0xFFF472B6.toInt()
        ),
        intArrayOf(
            0xFF120305.toInt(), 0xFF22070B.toInt(), 0xFF5C1018.toInt(),
            0xFFFFE4E6.toInt(), 0xFFFCA5A5.toInt(), 0xFFFF3B5C.toInt(),
            0xFF22C55E.toInt(), 0xFFFFB020.toInt(), 0xFFFF6B81.toInt(),
            0xFFFF3B5C.toInt(), 0xFFFF6B81.toInt(), 0xFFFFB020.toInt(),
            0xFF22C55E.toInt()
        ),
        intArrayOf(
            0xFF001014.toInt(), 0xFF001E26.toInt(), 0xFF064E5C.toInt(),
            0xFFCFFAFE.toInt(), 0xFF67E8F9.toInt(), 0xFF22D3EE.toInt(),
            0xFF34D399.toInt(), 0xFFFFD166.toInt(), 0xFFFF6B81.toInt(),
            0xFF22D3EE.toInt(), 0xFF34D399.toInt(), 0xFFFFD166.toInt(),
            0xFF818CF8.toInt()
        ),
        intArrayOf(
            0xFF06121A.toInt(), 0xFF0A2230.toInt(), 0xFF145A6A.toInt(),
            0xFFE6FFFA.toInt(), 0xFF99F6E4.toInt(), 0xFF2DD4BF.toInt(),
            0xFF86EFAC.toInt(), 0xFFFDE68A.toInt(), 0xFFFCA5A5.toInt(),
            0xFF2DD4BF.toInt(), 0xFF86EFAC.toInt(), 0xFFFDE68A.toInt(),
            0xFFC4B5FD.toInt()
        ),
        intArrayOf(
            0xFF02040A.toInt(), 0xFF060B18.toInt(), 0xFF152238.toInt(),
            0xFFE2E8F0.toInt(), 0xFF94A3B8.toInt(), 0xFF60A5FA.toInt(),
            0xFF34D399.toInt(), 0xFFFBBF24.toInt(), 0xFFFB7185.toInt(),
            0xFF60A5FA.toInt(), 0xFF34D399.toInt(), 0xFFFBBF24.toInt(),
            0xFFA78BFA.toInt()
        ),
        intArrayOf(
            0xFF05080C.toInt(), 0xFF0E151D.toInt(), 0xFF26384A.toInt(),
            0xFFE8F0F8.toInt(), 0xFFA8BAC9.toInt(), 0xFF7DD3FC.toInt(),
            0xFF6EE7B7.toInt(), 0xFFFCD34D.toInt(), 0xFFFDA4AF.toInt(),
            0xFF7DD3FC.toInt(), 0xFF6EE7B7.toInt(), 0xFFFCD34D.toInt(),
            0xFFC4B5FD.toInt()
        ),
        intArrayOf(
            0xFF0B0D10.toInt(), 0xFF171B21.toInt(), 0xFF3A4654.toInt(),
            0xFFF1F5F9.toInt(), 0xFFAAB6C4.toInt(), 0xFFCBD5E1.toInt(),
            0xFF94A3B8.toInt(), 0xFFFCD34D.toInt(), 0xFFF87171.toInt(),
            0xFFCBD5E1.toInt(), 0xFF94A3B8.toInt(), 0xFFFCD34D.toInt(),
            0xFF7DD3FC.toInt()
        ),
        intArrayOf(
            0xFF00110D.toInt(), 0xFF00251C.toInt(), 0xFF04543F.toInt(),
            0xFFCCFBF1.toInt(), 0xFF5EEAD4.toInt(), 0xFF00FFC8.toInt(),
            0xFF4ADE80.toInt(), 0xFFFDE047.toInt(), 0xFFFB7185.toInt(),
            0xFF00FFC8.toInt(), 0xFF4ADE80.toInt(), 0xFFFDE047.toInt(),
            0xFF38BDF8.toInt()
        ),
        intArrayOf(
            0xFF14021A.toInt(), 0xFF26052E.toInt(), 0xFF5B1266.toInt(),
            0xFFFFE4FF.toInt(), 0xFFF0ABFC.toInt(), 0xFFFF4FD8.toInt(),
            0xFF22D3EE.toInt(), 0xFFFFD166.toInt(), 0xFFFF6B81.toInt(),
            0xFFFF4FD8.toInt(), 0xFF22D3EE.toInt(), 0xFFFFD166.toInt(),
            0xFFA78BFA.toInt()
        ),
        intArrayOf(
            0xFF08090B.toInt(), 0xFF121417.toInt(), 0xFF2A2E35.toInt(),
            0xFFF4F4F5.toInt(), 0xFFA1A1AA.toInt(), 0xFFE4E4E7.toInt(),
            0xFF4ADE80.toInt(), 0xFFFACC15.toInt(), 0xFFF87171.toInt(),
            0xFFE4E4E7.toInt(), 0xFF4ADE80.toInt(), 0xFFFACC15.toInt(),
            0xFF60A5FA.toInt()
        ),
        intArrayOf(
            0xFF080317.toInt(), 0xFF130A2A.toInt(), 0xFF3A1D6E.toInt(),
            0xFFF5F3FF.toInt(), 0xFFC4B5FD.toInt(), 0xFF8B5CF6.toInt(),
            0xFF2DD4BF.toInt(), 0xFFFBBF24.toInt(), 0xFFFB7185.toInt(),
            0xFF8B5CF6.toInt(), 0xFF2DD4BF.toInt(), 0xFFFBBF24.toInt(),
            0xFFF472B6.toInt()
        ),
        intArrayOf(
            0xFFF7FAFC.toInt(), 0xFFFFFFFF.toInt(), 0xFFCBD5E1.toInt(),
            0xFF0F172A.toInt(), 0xFF64748B.toInt(), 0xFF0891B2.toInt(),
            0xFF059669.toInt(), 0xFFD97706.toInt(), 0xFFDC2626.toInt(),
            0xFF0891B2.toInt(), 0xFF059669.toInt(), 0xFFD97706.toInt(),
            0xFF7C3AED.toInt()
        )
    )

    const val STYLE_M3 = 0
    const val STYLE_GLASS = 1
    const val STYLE_MIUIX = 2
    const val BOTTOM_GLASS = 0
    const val BOTTOM_SOLID = 1
    const val BOTTOM_MINIMAL = 2

    const val OPTION_SOLID = 0
    const val OPTION_GRADIENT = 1
    const val OPTION_OUTLINE = 2
    const val OPTION_TRANSPARENT = 3

    const val COLOR_1 = 0
    const val COLOR_2 = 1
    const val COLOR_BORDER = 2

    @JvmField
    val OPTIONS = arrayOf(
        arrayOf("pick", "ELEGIR VÍDEO"),
        arrayOf("export", "GENERAR STICKER"),
        arrayOf("play", "PROBAR AUDIO"),
        arrayOf("videoaudio", "VIDEO CON AUDIO"),
        arrayOf("addsticker", "AÑADIR STICKER"),
        arrayOf("addimage", "PACK DE IMÁGENES"),
        arrayOf("addmotion", "PACK DE MOVIMIENTO"),
        arrayOf("shareimage", "CREAR IMAGEN COMPARTIR"),
        arrayOf("sharemotion", "CREAR MOVIMIENTO COMPARTIR"),
        arrayOf("send", "ENVIAR PACK")
    )

    class OptionStyle {
        @JvmField var mode: Int = 0
        @JvmField var color1: Int = 0
        @JvmField var color2: Int = 0
        @JvmField var stroke: Int = 0
        @JvmField var outline: Boolean = false
        @JvmField var custom: Boolean = false
    }

    const val KEY_BG = "bg"
    const val KEY_CARD = "card"
    const val KEY_STROKE = "stroke"
    const val KEY_TEXT = "text"
    const val KEY_MUTED = "muted"
    const val KEY_ACCENT = "accent"
    const val KEY_GREEN = "green"
    const val KEY_AMBER = "amber"
    const val KEY_RED = "red"
    const val KEY_SEC1 = "sec1"
    const val KEY_SEC2 = "sec2"
    const val KEY_SEC3 = "sec3"
    const val KEY_SEC4 = "sec4"

    @JvmField val COLOR_BG = 0xFF060B12.toInt()
    @JvmField val COLOR_CARD = 0xFF0D1622.toInt()
    @JvmField val COLOR_STROKE = 0xFF1D2E40.toInt()
    @JvmField val COLOR_TEXT = 0xFFE9F2F9.toInt()
    @JvmField val COLOR_MUTED = 0xFF8DA3B8.toInt()
    @JvmField val COLOR_ACCENT = 0xFF22D3EE.toInt()
    @JvmField val COLOR_GREEN = 0xFF34D399.toInt()
    @JvmField val COLOR_AMBER = 0xFFFBBF24.toInt()
    @JvmField val COLOR_RED = 0xFFF87171.toInt()
    @JvmField val COLOR_SEC1 = 0xFF22D3EE.toInt()
    @JvmField val COLOR_SEC2 = 0xFF34D399.toInt()
    @JvmField val COLOR_SEC3 = 0xFFFBBF24.toInt()
    @JvmField val COLOR_SEC4 = 0xFFA78BFA.toInt()

    @JvmField
    val SWATCHES = intArrayOf(
        0xFF060B12.toInt(), 0xFF000000.toInt(), 0xFF101418.toInt(),
        0xFF1E1B4B.toInt(), 0xFF0D1622.toInt(), 0xFF111827.toInt(),
        0xFF1F2937.toInt(), 0xFF2E1065.toInt(), 0xFFE9F2F9.toInt(),
        0xFFCBD5E1.toInt(), 0xFF8DA3B8.toInt(), 0xFF64748B.toInt(),
        0xFF22D3EE.toInt(), 0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(),
        0xFF8B5CF6.toInt(), 0xFF34D399.toInt(), 0xFF10B981.toInt(),
        0xFFFBBF24.toInt(), 0xFFF59E0B.toInt(), 0xFFF87171.toInt(),
        0xFFEF4444.toInt(), 0xFFEC4899.toInt(), 0xFFA78BFA.toInt()
    )

    class Palette {
        @JvmField var bg: Int = 0
        @JvmField var card: Int = 0
        @JvmField var stroke: Int = 0
        @JvmField var text: Int = 0
        @JvmField var muted: Int = 0
        @JvmField var accent: Int = 0
        @JvmField var green: Int = 0
        @JvmField var amber: Int = 0
        @JvmField var red: Int = 0
        @JvmField val section: IntArray = IntArray(4)
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    @JvmStatic
    fun getMode(context: Context): Int =
        prefs(context).getInt("theme_mode", MODE_CUSTOM)

    @JvmStatic
    fun setMode(context: Context, mode: Int) {
        prefs(context).edit().putInt("theme_mode", mode).apply()
    }

    @JvmStatic
    fun getCustom(context: Context, key: String, fallback: Int): Int =
        prefs(context).getInt("custom_$key", fallback)

    @JvmStatic
    fun setCustom(context: Context, key: String, color: Int) {
        prefs(context).edit().putInt("custom_$key", color).apply()
    }

    @JvmStatic
    fun getBackgroundStyle(context: Context): Int = Math.max(
        0,
        Math.min(BG_NAMES.size - 1, prefs(context).getInt("bg_style", BG_GRID))
    )

    @JvmStatic
    fun setBackgroundStyle(context: Context, style: Int) {
        prefs(context).edit().putInt(
            "bg_style",
            Math.max(0, Math.min(BG_NAMES.size - 1, style))
        ).apply()
    }

    @JvmStatic
    fun getPreset(context: Context): Int = Math.max(
        0,
        Math.min(
            PRESET_NAMES.size - 1,
            prefs(context).getInt("preset_index", 0)
        )
    )

    @JvmStatic
    fun setPreset(context: Context, index: Int) {
        val value = Math.max(0, Math.min(PRESET_NAMES.size - 1, index))
        prefs(context).edit().putInt("preset_index", value)
            .putInt("theme_mode", MODE_PRESET).apply()
    }

    @JvmStatic
    fun randomPreset(context: Context) {
        val previous = getPreset(context)
        var next = previous
        val random = Random()
        var i = 0
        while (i < 20 && next == previous) {
            next = random.nextInt(PRESET_NAMES.size)
            i++
        }
        setPreset(context, next)
    }

    @JvmStatic
    fun preset(index: Int): Palette {
        val safe = Math.max(0, Math.min(PRESET_COLORS.size - 1, index))
        val c = PRESET_COLORS[safe]
        val p = Palette()
        p.bg = c[0]
        p.card = c[1]
        p.stroke = c[2]
        p.text = c[3]
        p.muted = c[4]
        p.accent = c[5]
        p.green = c[6]
        p.amber = c[7]
        p.red = c[8]
        p.section[0] = c[9]
        p.section[1] = c[10]
        p.section[2] = c[11]
        p.section[3] = c[12]
        return p
    }

    @JvmStatic
    fun load(context: Context): Palette = when (getMode(context)) {
        MODE_AMOLED -> amoled()
        MODE_YOU -> you(context)
        MODE_LIGHT -> light()
        MODE_DARK -> dark()
        MODE_PRESET -> preset(getPreset(context))
        else -> custom(context)
    }

    @JvmStatic
    fun light(): Palette {
        val p = Palette()
        p.bg = 0xFFF5F7FA.toInt()
        p.card = 0xFFFFFFFF.toInt()
        p.stroke = 0xFFD6DEE8.toInt()
        p.text = 0xFF101828.toInt()
        p.muted = 0xFF5F6F80.toInt()
        p.accent = 0xFF0284C7.toInt()
        p.green = 0xFF059669.toInt()
        p.amber = 0xFFD97706.toInt()
        p.red = 0xFFDC2626.toInt()
        p.section[0] = 0xFF0284C7.toInt()
        p.section[1] = 0xFF059669.toInt()
        p.section[2] = 0xFFD97706.toInt()
        p.section[3] = 0xFF7C3AED.toInt()
        return p
    }

    @JvmStatic
    fun dark(): Palette {
        val p = Palette()
        p.bg = 0xFF0B1220.toInt()
        p.card = 0xFF151E2C.toInt()
        p.stroke = 0xFF263447.toInt()
        p.text = 0xFFE7EEF7.toInt()
        p.muted = 0xFF94A3B8.toInt()
        p.accent = 0xFF38BDF8.toInt()
        p.green = 0xFF34D399.toInt()
        p.amber = 0xFFFBBF24.toInt()
        p.red = 0xFFF87171.toInt()
        p.section[0] = 0xFF38BDF8.toInt()
        p.section[1] = 0xFF34D399.toInt()
        p.section[2] = 0xFFFBBF24.toInt()
        p.section[3] = 0xFFC4B5FD.toInt()
        return p
    }

    @JvmStatic
    fun optionStyle(context: Context, key: String): OptionStyle {
        val prefs = prefs(context)
        val style = OptionStyle()
        val base = "opt_${key}_"
        style.custom = prefs.contains(base + "mode")
        style.mode = prefs.getInt(
            base + "mode",
            prefs.getInt("opt_global_mode", OPTION_OUTLINE)
        )
        style.color1 = prefs.getInt(
            base + "c1",
            prefs.getInt("opt_global_c1", COLOR_ACCENT)
        )
        style.color2 = prefs.getInt(
            base + "c2",
            prefs.getInt("opt_global_c2", COLOR_GREEN)
        )
        style.stroke = prefs.getInt(
            base + "stroke",
            prefs.getInt("opt_global_stroke", COLOR_ACCENT)
        )
        style.outline = prefs.getBoolean(base + "outline", true)
        return style
    }

    @JvmStatic
    fun setGlobalOptionMode(context: Context, mode: Int) {
        prefs(context).edit().putInt("opt_global_mode", mode).apply()
    }

    @JvmStatic
    fun setOptionMode(context: Context, key: String, mode: Int) {
        prefs(context).edit().putInt("opt_${key}_mode", mode).apply()
    }

    @JvmStatic
    fun setOptionColor(context: Context, key: String, field: Int, color: Int) {
        val name = if (field == COLOR_1) "c1" else if (field == COLOR_2) "c2" else "stroke"
        prefs(context).edit().putInt("opt_${key}_$name", color).apply()
    }

    @JvmStatic
    fun setOptionOutline(context: Context, key: String, outline: Boolean) {
        prefs(context).edit().putBoolean("opt_${key}_outline", outline).apply()
    }

    @JvmStatic
    fun clearOptionOverrides(context: Context) {
        val prefs = prefs(context)
        val editor = prefs.edit()
        for (key in prefs.all.keys) {
            if (key.startsWith("opt_") && !key.startsWith("opt_global_")) {
                editor.remove(key)
            }
        }
        editor.apply()
    }

    @JvmStatic
    fun getCornerPercent(context: Context): Int {
        val value = prefs(context).getInt("corner_percent", 50)
        return Math.max(1, Math.min(100, value))
    }

    @JvmStatic
    fun setCornerPercent(context: Context, percent: Int) {
        prefs(context).edit().putInt(
            "corner_percent",
            Math.max(1, Math.min(100, percent))
        ).apply()
    }

    /** Factor de redondeo: 1% ≈ cuadrado, 50% = actual, 100% = píldora. */
    @JvmStatic
    fun cornerScale(context: Context): Float = getCornerPercent(context) / 50f

    @JvmStatic
    fun getUiStyle(context: Context): Int =
        prefs(context).getInt("ui_style", STYLE_M3)

    @JvmStatic
    fun setUiStyle(context: Context, style: Int) {
        prefs(context).edit().putInt("ui_style", style).apply()
    }

    @JvmStatic
    fun getCardOpacity(context: Context): Int =
        prefs(context).getInt("card_opacity", 210)

    @JvmStatic
    fun setCardOpacity(context: Context, opacity: Int) {
        prefs(context).edit().putInt("card_opacity", opacity).apply()
    }

    @JvmStatic
    fun getGlassBlur(context: Context): Int =
        prefs(context).getInt("glass_blur", 18)

    @JvmStatic
    fun setGlassBlur(context: Context, blur: Int) {
        prefs(context).edit().putInt("glass_blur", blur).apply()
    }

    @JvmStatic
    fun getBottomStyle(context: Context): Int =
        prefs(context).getInt("bottom_style", BOTTOM_GLASS)

    @JvmStatic
    fun setBottomStyle(context: Context, style: Int) {
        prefs(context).edit().putInt("bottom_style", style).apply()
    }

    @JvmStatic
    fun custom(context: Context): Palette {
        val p = Palette()
        p.bg = getCustom(context, KEY_BG, COLOR_BG)
        p.card = getCustom(context, KEY_CARD, COLOR_CARD)
        p.stroke = getCustom(context, KEY_STROKE, COLOR_STROKE)
        p.text = getCustom(context, KEY_TEXT, COLOR_TEXT)
        p.muted = getCustom(context, KEY_MUTED, COLOR_MUTED)
        p.accent = getCustom(context, KEY_ACCENT, COLOR_ACCENT)
        p.green = getCustom(context, KEY_GREEN, COLOR_GREEN)
        p.amber = getCustom(context, KEY_AMBER, COLOR_AMBER)
        p.red = getCustom(context, KEY_RED, COLOR_RED)
        p.section[0] = getCustom(context, KEY_SEC1, COLOR_SEC1)
        p.section[1] = getCustom(context, KEY_SEC2, COLOR_SEC2)
        p.section[2] = getCustom(context, KEY_SEC3, COLOR_SEC3)
        p.section[3] = getCustom(context, KEY_SEC4, COLOR_SEC4)
        return p
    }

    @JvmStatic
    fun amoled(): Palette {
        val p = Palette()
        p.bg = 0xFF000000.toInt()
        p.card = 0xFF080808.toInt()
        p.stroke = 0xFF242424.toInt()
        p.text = 0xFFFFFFFF.toInt()
        p.muted = 0xFF9AA6AE.toInt()
        p.accent = COLOR_ACCENT
        p.green = COLOR_GREEN
        p.amber = COLOR_AMBER
        p.red = COLOR_RED
        p.section[0] = COLOR_ACCENT
        p.section[1] = COLOR_GREEN
        p.section[2] = COLOR_AMBER
        p.section[3] = COLOR_SEC4
        return p
    }

    @JvmStatic
    fun you(context: Context): Palette {
        val p = Palette()
        if (Build.VERSION.SDK_INT >= 31) {
            val neutral900 = sys(context, android.R.color.system_neutral1_900, 0xFF111318.toInt())
            val neutral50 = sys(context, android.R.color.system_neutral1_50, 0xFFE3E2E9.toInt())
            val accent200 = sys(context, android.R.color.system_accent1_200, 0xFFC9C0FF.toInt())
            val accent400 = sys(context, android.R.color.system_accent1_400, 0xFFA79AFF.toInt())
            val accent2 = sys(context, android.R.color.system_accent2_200, 0xFFB8E6C8.toInt())
            val accent3 = sys(context, android.R.color.system_accent3_200, 0xFFF5D3A6.toInt())
            p.bg = neutral900
            p.card = blend(neutral900, accent400, 0.10f)
            p.stroke = blend(neutral900, neutral50, 0.22f)
            p.text = neutral50
            p.muted = blend(neutral50, neutral900, 0.42f)
            p.accent = accent200
            p.green = accent2
            p.amber = accent3
            p.red = 0xFFF2B8B5.toInt()
            p.section[0] = accent200
            p.section[1] = accent2
            p.section[2] = accent3
            p.section[3] = accent400
        } else {
            p.bg = 0xFF101014.toInt()
            p.card = 0xFF1B1B22.toInt()
            p.stroke = 0xFF32323E.toInt()
            p.text = 0xFFE7E0EC.toInt()
            p.muted = 0xFFA9A2B6.toInt()
            p.accent = 0xFFD0BCFF.toInt()
            p.green = 0xFFB8E6C8.toInt()
            p.amber = 0xFFF5D3A6.toInt()
            p.red = 0xFFF2B8B5.toInt()
            p.section[0] = 0xFFD0BCFF.toInt()
            p.section[1] = 0xFFB8E6C8.toInt()
            p.section[2] = 0xFFF5D3A6.toInt()
            p.section[3] = 0xFFA79AFF.toInt()
        }
        return p
    }

    private fun sys(context: Context, id: Int, fallback: Int): Int = try {
        context.getColor(id)
    } catch (e: Exception) {
        fallback
    }

    @JvmStatic
    fun resetCustom(context: Context) {
        prefs(context).edit()
            .putInt("custom_$KEY_BG", COLOR_BG)
            .putInt("custom_$KEY_CARD", COLOR_CARD)
            .putInt("custom_$KEY_STROKE", COLOR_STROKE)
            .putInt("custom_$KEY_TEXT", COLOR_TEXT)
            .putInt("custom_$KEY_MUTED", COLOR_MUTED)
            .putInt("custom_$KEY_ACCENT", COLOR_ACCENT)
            .putInt("custom_$KEY_GREEN", COLOR_GREEN)
            .putInt("custom_$KEY_AMBER", COLOR_AMBER)
            .putInt("custom_$KEY_RED", COLOR_RED)
            .putInt("custom_$KEY_SEC1", COLOR_SEC1)
            .putInt("custom_$KEY_SEC2", COLOR_SEC2)
            .putInt("custom_$KEY_SEC3", COLOR_SEC3)
            .putInt("custom_$KEY_SEC4", COLOR_SEC4)
            .putInt("theme_mode", MODE_CUSTOM)
            .apply()
    }

    @JvmStatic
    fun randomize(context: Context) {
        val random = Random()
        val hue = random.nextFloat() * 360f
        val p = Palette()
        p.bg = Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.06f))
        p.card = Color.HSVToColor(floatArrayOf(hue, 0.30f, 0.11f))
        p.stroke = Color.HSVToColor(floatArrayOf(hue, 0.25f, 0.20f))
        p.text = Color.HSVToColor(floatArrayOf(hue, 0.06f, 0.96f))
        p.muted = Color.HSVToColor(floatArrayOf(hue, 0.15f, 0.62f))
        p.accent = Color.HSVToColor(floatArrayOf(hue, 0.75f, 0.95f))
        p.green = Color.HSVToColor(floatArrayOf(140f, 0.65f, 0.85f))
        p.amber = Color.HSVToColor(floatArrayOf(45f, 0.85f, 0.98f))
        p.red = Color.HSVToColor(floatArrayOf(2f, 0.70f, 0.95f))
        p.section[0] = p.accent
        p.section[1] = p.green
        p.section[2] = p.amber
        p.section[3] = Color.HSVToColor(floatArrayOf((hue + 150f) % 360f, 0.60f, 0.95f))
        prefs(context).edit()
            .putInt("theme_mode", MODE_CUSTOM)
            .putInt("custom_$KEY_BG", p.bg)
            .putInt("custom_$KEY_CARD", p.card)
            .putInt("custom_$KEY_STROKE", p.stroke)
            .putInt("custom_$KEY_TEXT", p.text)
            .putInt("custom_$KEY_MUTED", p.muted)
            .putInt("custom_$KEY_ACCENT", p.accent)
            .putInt("custom_$KEY_GREEN", p.green)
            .putInt("custom_$KEY_AMBER", p.amber)
            .putInt("custom_$KEY_RED", p.red)
            .putInt("custom_$KEY_SEC1", p.section[0])
            .putInt("custom_$KEY_SEC2", p.section[1])
            .putInt("custom_$KEY_SEC3", p.section[2])
            .putInt("custom_$KEY_SEC4", p.section[3])
            .apply()
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * amount).toInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * amount).toInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount).toInt()
        return Color.argb(255, r, g, b)
    }
}
