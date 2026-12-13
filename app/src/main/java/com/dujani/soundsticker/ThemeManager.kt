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
 * `MainActivity`, `DebugActivity`, `ThemePresetActivity` y los tests.
 * No hay temas predefinidos: el modo aleatorio combina las 24 bits de
 * color, los 6 fondos, los 3 estilos de interfaz, el redondeo y la
 * opacidad, de modo que cada combinación es prácticamente irrepetible.
 */
object ThemeManager {

    const val MODE_CUSTOM = 0
    const val MODE_AMOLED = 1
    const val MODE_YOU = 2
    const val MODE_LIGHT = 3
    const val MODE_DARK = 4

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

    private val _cambio = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** Señal reactiva: cualquier cambio de tema invalida la paleta en Compose. */
    val cambio: kotlinx.coroutines.flow.StateFlow<Long> = _cambio

    internal fun notificarCambio() {
        _cambio.value = System.currentTimeMillis()
    }

    @JvmField
    val OPTIONS = arrayOf(
        arrayOf("pick", "ELEGIR VÍDEO"),
        arrayOf("export", "GENERAR STICKER"),
        arrayOf("play", "PROBAR AUDIO"),
        arrayOf("videoaudio", "VIDEO CON AUDIO"),
        arrayOf("addsticker", "AÑADIR STICKERS SELECCIONADOS"),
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
    fun getMode(context: Context): Int {
        val mode = prefs(context).getInt("theme_mode", MODE_CUSTOM)
        // Migración: el antiguo MODE_PRESET (5) ya no existe; sus colores
        // guardados se conservan como tema personalizado.
        return if (mode == 5) MODE_CUSTOM else mode
    }

    @JvmStatic
    fun setMode(context: Context, mode: Int) {
        prefs(context).edit().putInt("theme_mode", mode).apply()
        notificarCambio()
    }

    @JvmStatic
    fun getCustom(context: Context, key: String, fallback: Int): Int =
        prefs(context).getInt("custom_$key", fallback)

    @JvmStatic
    fun setCustom(context: Context, key: String, color: Int) {
        prefs(context).edit().putInt("custom_$key", color).apply()
        notificarCambio()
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
        notificarCambio()
    }

    @JvmStatic
    fun load(context: Context): Palette = when (getMode(context)) {
        MODE_AMOLED -> amoled()
        MODE_YOU -> you(context)
        MODE_LIGHT -> light()
        MODE_DARK -> dark()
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
        notificarCambio()
    }

    @JvmStatic
    fun setOptionMode(context: Context, key: String, mode: Int) {
        prefs(context).edit().putInt("opt_${key}_mode", mode).apply()
        notificarCambio()
    }

    @JvmStatic
    fun setOptionColor(context: Context, key: String, field: Int, color: Int) {
        val name = if (field == COLOR_1) "c1" else if (field == COLOR_2) "c2" else "stroke"
        prefs(context).edit().putInt("opt_${key}_$name", color).apply()
        notificarCambio()
    }

    @JvmStatic
    fun setOptionOutline(context: Context, key: String, outline: Boolean) {
        prefs(context).edit().putBoolean("opt_${key}_outline", outline).apply()
        notificarCambio()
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
        notificarCambio()
    }

    @JvmStatic
    fun getCornerPercent(context: Context): Int {
        val value = prefs(context).getInt("corner_percent", 50)
        return Math.max(1, Math.min(100, value))
    }

    @JvmStatic
    fun setCornerPercent(context: Context, percent: Int) {
        val limpio = Math.max(1, Math.min(100, percent))
        prefs(context).edit().putInt("corner_percent", limpio).apply()
        StyleConfigStore.mirror(context, "corner", limpio)
        notificarCambio()
    }

    /** Factor de redondeo: 1% ≈ cuadrado, 50% = actual, 100% = píldora. */
    @JvmStatic
    fun cornerScale(context: Context): Float = getCornerPercent(context) / 50f

    /**
     * Estilo de interfaz activo. Delegado a DataStore (InterfaceStyleStore)
     * para que exista un único valor real; se mantiene la firma estática para
     * todo el código Java existente.
     */
    @JvmStatic
    fun getUiStyle(context: Context): Int = InterfaceStyleStore.current(context)

    @JvmStatic
    fun setUiStyle(context: Context, style: Int) {
        InterfaceStyleStore.set(context, style)
    }

    @JvmStatic
    fun getCardOpacity(context: Context): Int =
        prefs(context).getInt("card_opacity", 210)

    @JvmStatic
    fun setCardOpacity(context: Context, opacity: Int) {
        prefs(context).edit().putInt("card_opacity", opacity).apply()
        StyleConfigStore.mirror(context, "opacity", opacity)
        notificarCambio()
    }

    @JvmStatic
    fun getGlassBlur(context: Context): Int =
        prefs(context).getInt("glass_blur", 18)

    @JvmStatic
    fun setGlassBlur(context: Context, blur: Int) {
        prefs(context).edit().putInt("glass_blur", blur).apply()
        StyleConfigStore.mirror(context, "blur", blur)
        notificarCambio()
    }

    @JvmStatic
    fun getBottomStyle(context: Context): Int =
        prefs(context).getInt("bottom_style", BOTTOM_GLASS)

    @JvmStatic
    fun setBottomStyle(context: Context, style: Int) {
        prefs(context).edit().putInt("bottom_style", style).apply()
        StyleConfigStore.mirror(context, "bottom", style)
        notificarCambio()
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
        notificarCambio()
    }

    /**
     * Genera un tema completo nuevo sin partir de una lista de presets.
     *
     * Combina todas las posibilidades existentes: paleta de 13 colores,
     * 6 fondos animados, 3 estilos de interfaz, redondeo de 1–100 % y
     * opacidad de tarjetas de 170–235. Los colores se calculan en HSV, así
     * que el número de combinaciones es prácticamente infinito.
     */
    @JvmStatic
    fun randomTheme(context: Context) {
        val random = Random()
        val previous = custom(context)
        var p = randomPalette(random)
        var intentos = 0
        while (intentos < 12 &&
            p.bg == previous.bg &&
            p.card == previous.card &&
            p.accent == previous.accent
        ) {
            p = randomPalette(random)
            intentos++
        }
        if (p.bg == previous.bg && p.accent == previous.accent) {
            // Garantiza que dos toques seguidos nunca dejen el mismo acento.
            p.accent = hsv(
                random.nextFloat() * 360f,
                0.70f + random.nextFloat() * 0.28f,
                0.88f + random.nextFloat() * 0.12f
            )
            p.section[0] = p.accent
        }

        val background = random.nextInt(BG_NAMES.size)
        val uiStyle = random.nextInt(3)
        val corners = 1 + random.nextInt(100)
        val opacity = 170 + random.nextInt(66)
        val blur = 8 + random.nextInt(23)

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
            .putInt("bg_style", background)
            .putInt("corner_percent", corners)
            .putInt("card_opacity", opacity)
            .putInt("glass_blur", blur)
            .remove("ui_style")
            .apply()
        // `ui_style` ya no vive en SharedPreferences: se escribe en DataStore
        // para que ALEATORIO no deje dos valores contradictorios.
        setUiStyle(context, uiStyle)
        val actualMiuix = MiuixStore.load(context)
        MiuixStore.save(
            context,
            actualMiuix.copy(
                enabled = uiStyle == STYLE_MIUIX,
                cornerPercent = corners,
                cardOpacity = opacity,
                blur = blur,
                previousStyle = if (uiStyle == STYLE_MIUIX) {
                    actualMiuix.previousStyle
                } else {
                    uiStyle
                }
            )
        )
        notificarCambio()
    }

    /** Nombre anterior del generador; conserva compatibilidad. */
    @JvmStatic
    fun randomize(context: Context) = randomTheme(context)

    private fun randomPalette(random: Random): Palette {
        val base = random.nextFloat() * 360f
        // Armonías: monocromática, complementaria, tríada, análoga y
        // complementaria dividida. El acento siempre contrasta con el fondo.
        val accentHue = when (random.nextInt(5)) {
            0 -> base
            1 -> base + 180f
            2 -> base + 120f
            3 -> base + 30f
            else -> base + 210f
        }
        val oscuro = random.nextBoolean()
        val p = Palette()
        if (oscuro) {
            p.bg = hsv(base, 0.35f + random.nextFloat() * 0.20f,
                0.035f + random.nextFloat() * 0.055f)
            p.card = hsv(base, 0.30f + random.nextFloat() * 0.20f,
                0.090f + random.nextFloat() * 0.070f)
            p.stroke = hsv(base, 0.25f + random.nextFloat() * 0.20f,
                0.170f + random.nextFloat() * 0.100f)
            p.text = hsv(base, 0.04f + random.nextFloat() * 0.08f,
                0.94f + random.nextFloat() * 0.05f)
            p.muted = hsv(base, 0.10f + random.nextFloat() * 0.12f,
                0.58f + random.nextFloat() * 0.14f)
        } else {
            p.bg = hsv(base, 0.05f + random.nextFloat() * 0.08f,
                0.94f + random.nextFloat() * 0.04f)
            p.card = hsv(base, 0.02f + random.nextFloat() * 0.06f,
                0.98f + random.nextFloat() * 0.02f)
            p.stroke = hsv(base, 0.09f + random.nextFloat() * 0.10f,
                0.78f + random.nextFloat() * 0.10f)
            p.text = hsv(base, 0.10f + random.nextFloat() * 0.14f,
                0.10f + random.nextFloat() * 0.08f)
            p.muted = hsv(base, 0.08f + random.nextFloat() * 0.10f,
                0.36f + random.nextFloat() * 0.12f)
        }
        p.accent = hsv(accentHue, 0.62f + random.nextFloat() * 0.33f,
            0.86f + random.nextFloat() * 0.14f)
        p.green = hsv(132f + random.nextFloat() * 22f,
            0.55f + random.nextFloat() * 0.25f,
            0.76f + random.nextFloat() * 0.18f)
        p.amber = hsv(38f + random.nextFloat() * 14f,
            0.70f + random.nextFloat() * 0.25f,
            0.90f + random.nextFloat() * 0.10f)
        p.red = hsv(350f + random.nextFloat() * 20f,
            0.60f + random.nextFloat() * 0.25f,
            0.86f + random.nextFloat() * 0.12f)
        p.section[0] = p.accent
        p.section[1] = p.green
        p.section[2] = p.amber
        p.section[3] = hsv(accentHue + 120f + random.nextFloat() * 90f,
            0.55f + random.nextFloat() * 0.25f,
            0.82f + random.nextFloat() * 0.16f)
        return p
    }

    private fun hsv(hue: Float, saturation: Float, value: Float): Int {
        var h = hue % 360f
        if (h < 0f) h += 360f
        return Color.HSVToColor(
            floatArrayOf(
                h,
                saturation.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f)
            )
        )
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * amount).toInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * amount).toInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount).toInt()
        return Color.argb(255, r, g, b)
    }
}
