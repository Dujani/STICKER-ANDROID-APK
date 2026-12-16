/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Color independiente de la implementación visual.
 *
 * El motor de temas (MIUIX, Material 3, Liquid Glass y el generador infinito)
 * comparte este modelo. Ningún componente guarda colores en un formato propio:
 * todo se convierte a ARGB de 8 bits al aplicarse.
 */
data class ColorValue(val r: Int, val g: Int, val b: Int, val a: Int = 255) {
    init {
        require(r in 0..255 && g in 0..255 && b in 0..255 && a in 0..255) {
            "Canal fuera de rango: $r,$g,$b,$a"
        }
    }

    fun toArgb(): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    fun withAlpha(alpha: Int): ColorValue = copy(a = alpha.coerceIn(0, 255))

    fun opaque(): ColorValue = copy(a = 255)

    companion object {
        fun of(argb: Int): ColorValue = ColorValue(
            (argb ushr 16) and 0xFF,
            (argb ushr 8) and 0xFF,
            argb and 0xFF,
            (argb ushr 24) and 0xFF
        )

        fun fromChannels(r: Float, g: Float, b: Float, a: Float = 1f): ColorValue =
            ColorValue(
                (r * 255f).roundToInt().coerceIn(0, 255),
                (g * 255f).roundToInt().coerceIn(0, 255),
                (b * 255f).roundToInt().coerceIn(0, 255),
                (a * 255f).roundToInt().coerceIn(0, 255)
            )
    }
}

/** Especificación de un canal editable del color. */
data class ColorChannel(
    val label: String,
    val min: Float,
    val max: Float,
    val decimals: Int = 0,
    val suffix: String = ""
)

/** Formatos de color solicitados. */
enum class ColorFormat(
    val label: String,
    val channels: List<ColorChannel>
) {
    RGB(
        "RGB",
        listOf(
            ColorChannel("R", 0f, 255f),
            ColorChannel("G", 0f, 255f),
            ColorChannel("B", 0f, 255f)
        )
    ),
    RGBA(
        "RGBA",
        listOf(
            ColorChannel("R", 0f, 255f),
            ColorChannel("G", 0f, 255f),
            ColorChannel("B", 0f, 255f),
            ColorChannel("A", 0f, 1f, 2)
        )
    ),
    HEX("HEX", emptyList()),
    ARGB(
        "ARGB",
        listOf(
            ColorChannel("R", 0f, 255f),
            ColorChannel("G", 0f, 255f),
            ColorChannel("B", 0f, 255f),
            ColorChannel("A", 0f, 1f, 2)
        )
    ),
    HSL(
        "HSL",
        listOf(
            ColorChannel("H", 0f, 360f, 0, "°"),
            ColorChannel("S", 0f, 100f, 0, "%"),
            ColorChannel("L", 0f, 100f, 0, "%")
        )
    ),
    HSLA(
        "HSLA",
        listOf(
            ColorChannel("H", 0f, 360f, 0, "°"),
            ColorChannel("S", 0f, 100f, 0, "%"),
            ColorChannel("L", 0f, 100f, 0, "%"),
            ColorChannel("A", 0f, 1f, 2)
        )
    ),
    HSV(
        "HSV",
        listOf(
            ColorChannel("H", 0f, 360f, 0, "°"),
            ColorChannel("S", 0f, 100f, 0, "%"),
            ColorChannel("V", 0f, 100f, 0, "%")
        )
    ),
    HSB(
        "HSB",
        listOf(
            ColorChannel("H", 0f, 360f, 0, "°"),
            ColorChannel("S", 0f, 100f, 0, "%"),
            ColorChannel("B", 0f, 100f, 0, "%")
        )
    ),
    CMYK(
        "CMYK",
        listOf(
            ColorChannel("C", 0f, 100f, 0, "%"),
            ColorChannel("M", 0f, 100f, 0, "%"),
            ColorChannel("Y", 0f, 100f, 0, "%"),
            ColorChannel("K", 0f, 100f, 0, "%")
        )
    ),
    LAB(
        "CIELAB",
        listOf(
            ColorChannel("L*", 0f, 100f, 1),
            ColorChannel("a*", -128f, 127f, 1),
            ColorChannel("b*", -128f, 127f, 1)
        )
    ),
    OKLCH(
        "OKLCH",
        listOf(
            ColorChannel("L", 0f, 1f, 3),
            ColorChannel("C", 0f, 0.4f, 3),
            ColorChannel("H", 0f, 360f, 1, "°")
        )
    );

    val acceptsAlpha: Boolean
        get() = this == RGBA || this == HSLA || this == ARGB || this == HEX

    /** Valores actuales del color en la unidad de cada canal. */
    fun channelsOf(color: ColorValue): List<Float> = when (this) {
        RGB -> listOf(color.r.toFloat(), color.g.toFloat(), color.b.toFloat())
        RGBA -> listOf(
            color.r.toFloat(), color.g.toFloat(), color.b.toFloat(),
            color.a / 255f
        )
        HEX -> listOf(
            color.r.toFloat(), color.g.toFloat(), color.b.toFloat()
        )
        ARGB -> listOf(
            color.r.toFloat(), color.g.toFloat(), color.b.toFloat(),
            color.a / 255f
        )
        HSL -> rgbToHsl(color).let {
            listOf(it[0], it[1] * 100f, it[2] * 100f)
        }
        HSLA -> rgbToHsl(color).let {
            listOf(it[0], it[1] * 100f, it[2] * 100f, color.a / 255f)
        }
        HSV -> rgbToHsv(color).let {
            listOf(it[0], it[1] * 100f, it[2] * 100f)
        }
        HSB -> rgbToHsv(color).let {
            listOf(it[0], it[1] * 100f, it[2] * 100f)
        }
        CMYK -> rgbToCmyk(color).map { it * 100f }
        LAB -> rgbToLab(color).toList()
        OKLCH -> rgbToOklch(color).toList()
    }

    /** Reconstruye el color desde los canales editados. */
    fun fromChannels(values: List<Float>): ColorValue {
        fun v(i: Int, fallback: Float = 0f) = values.getOrElse(i) { fallback }
        val color = when (this) {
            RGB, HEX -> ColorValue(
                v(0).roundToInt().coerceIn(0, 255),
                v(1).roundToInt().coerceIn(0, 255),
                v(2).roundToInt().coerceIn(0, 255)
            )
            RGBA, ARGB -> ColorValue(
                v(0).roundToInt().coerceIn(0, 255),
                v(1).roundToInt().coerceIn(0, 255),
                v(2).roundToInt().coerceIn(0, 255),
                (v(3, 1f) * 255f).roundToInt().coerceIn(0, 255)
            )
            HSL -> hslToRgb(v(0), v(1) / 100f, v(2) / 100f)
            HSLA -> hslToRgb(v(0), v(1) / 100f, v(2) / 100f)
                .withAlpha((v(3, 1f) * 255f).roundToInt().coerceIn(0, 255))
            HSV, HSB -> hsvToRgb(v(0), v(1) / 100f, v(2) / 100f)
            CMYK -> cmykToRgb(
                v(0) / 100f, v(1) / 100f, v(2) / 100f, v(3) / 100f
            )
            LAB -> labToRgb(v(0), v(1), v(2))
            OKLCH -> oklchToRgb(v(0), v(1), v(2))
        }
        return if (this == RGBA || this == HSLA || this == ARGB) {
            color
        } else {
            color.withAlpha(255)
        }
    }

    fun format(color: ColorValue): String = when (this) {
        RGB -> "rgb(${color.r}, ${color.g}, ${color.b})"
        RGBA -> "rgba(${color.r}, ${color.g}, ${color.b}, " +
            String.format(java.util.Locale.US, "%.3f", color.a / 255f) + ")"
        HEX -> String.format(java.util.Locale.US, "#%02X%02X%02X", color.r, color.g, color.b)
        ARGB -> String.format(
            "#%02X%02X%02X%02X", color.a, color.r, color.g, color.b
        )
        HSL -> rgbToHsl(color).let {
            "hsl(${it[0].roundToInt()}, ${(it[1] * 100).roundToInt()}%, " +
                "${(it[2] * 100).roundToInt()}%)"
        }
        HSLA -> rgbToHsl(color).let {
            "hsla(${it[0].roundToInt()}, ${(it[1] * 100).roundToInt()}%, " +
                "${(it[2] * 100).roundToInt()}%, " +
                String.format(java.util.Locale.US, "%.2f", color.a / 255f) + ")"
        }
        HSV -> rgbToHsv(color).let {
            "hsv(${it[0].roundToInt()}, ${(it[1] * 100).roundToInt()}%, " +
                "${(it[2] * 100).roundToInt()}%)"
        }
        HSB -> rgbToHsv(color).let {
            "hsb(${it[0].roundToInt()}, ${(it[1] * 100).roundToInt()}%, " +
                "${(it[2] * 100).roundToInt()}%)"
        }
        CMYK -> rgbToCmyk(color).let {
            "cmyk(${(it[0] * 100).roundToInt()}%, ${(it[1] * 100).roundToInt()}%, " +
                "${(it[2] * 100).roundToInt()}%, ${(it[3] * 100).roundToInt()}%)"
        }
        LAB -> rgbToLab(color).let {
            "lab(${fmt(it[0], 1)}, ${fmt(it[1], 1)}, ${fmt(it[2], 1)})"
        }
        OKLCH -> rgbToOklch(color).let {
            "oklch(${fmt(it[0], 3)}, ${fmt(it[1], 3)}, ${fmt(it[2], 1)})"
        }
    }

    /**
     * Acepta tanto la notación con prefijo (`rgb(...)`, `oklch(...)`) como los
     * valores hex. Devuelve `null` si el texto no es válido; nunca inventa un
     * color para ocultar un error de entrada.
     */
    fun parse(text: String): ColorValue? {
        val limpio = text.trim()
        if (limpio.isEmpty()) return null
        if (limpio.startsWith("#")) {
            return parseHex(limpio)
        }
        if (this == HEX || this == ARGB) {
            return parseHex(limpio)
        }
        val numeros = NUMERO.findAll(limpio).mapNotNull { it.value.toFloatOrNull() }
            .toList()
        if (numeros.isEmpty()) return null
        // Para HSL/HSV/LAB/OKLCH se aceptan valores con o sin prefijo.
        return when (this) {
            RGB -> if (numeros.size >= 3) ColorValue(
                numeros[0].roundToInt().coerceIn(0, 255),
                numeros[1].roundToInt().coerceIn(0, 255),
                numeros[2].roundToInt().coerceIn(0, 255)
            ) else null
            RGBA -> if (numeros.size >= 3) ColorValue(
                numeros[0].roundToInt().coerceIn(0, 255),
                numeros[1].roundToInt().coerceIn(0, 255),
                numeros[2].roundToInt().coerceIn(0, 255),
                (numeros.getOrElse(3) { 1f } * 255f).roundToInt()
                    .coerceIn(0, 255)
            ) else null
            HSL, HSLA -> if (numeros.size >= 3) {
                val alfa = if (numeros.size >= 4) numeros[3] else 1f
                hslToRgb(numeros[0], numeros[1] / 100f, numeros[2] / 100f)
                    .withAlpha((alfa * 255).roundToInt().coerceIn(0, 255))
            } else null
            HSV, HSB -> if (numeros.size >= 3) {
                hsvToRgb(numeros[0], numeros[1] / 100f, numeros[2] / 100f)
            } else null
            CMYK -> if (numeros.size >= 4) {
                cmykToRgb(
                    numeros[0] / 100f, numeros[1] / 100f,
                    numeros[2] / 100f, numeros[3] / 100f
                )
            } else null
            LAB -> if (numeros.size >= 3) {
                labToRgb(numeros[0], numeros[1], numeros[2])
            } else null
            OKLCH -> if (numeros.size >= 3) {
                oklchToRgb(numeros[0], numeros[1], numeros[2])
            } else null
            HEX, ARGB -> parseHex(limpio)
        }
    }

    companion object {
        private val NUMERO = Regex("-?\\d+(?:[.,]\\d+)?")
        private val HEX_PATTERN = Regex("^#?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

        fun parseHex(text: String): ColorValue? {
            val match = HEX_PATTERN.matchEntire(text.trim()) ?: return null
            val hex = match.groupValues[1]
            return if (hex.length == 6) {
                ColorValue(
                    hex.substring(0, 2).toInt(16),
                    hex.substring(2, 4).toInt(16),
                    hex.substring(4, 6).toInt(16)
                )
            } else {
                // Se interpreta como ARGB, igual que Android.
                ColorValue(
                    hex.substring(2, 4).toInt(16),
                    hex.substring(4, 6).toInt(16),
                    hex.substring(6, 8).toInt(16),
                    hex.substring(0, 2).toInt(16)
                )
            }
        }

        /** Detecta el formato por el prefijo y, si no hay, asume HEX. */
        fun parseAny(text: String): Pair<ColorFormat, ColorValue>? {
            val limpio = text.trim()
            if (limpio.startsWith("#")) {
                return parseHex(limpio)?.let { HEX to it }
            }
            val prefijo = limpio.substringBefore("(").trim().lowercase()
            val formato = when (prefijo) {
                "rgb" -> RGB
                "rgba" -> RGBA
                "hsl" -> HSL
                "hsla" -> HSLA
                "hsv" -> HSV
                "hsb" -> HSB
                "cmyk" -> CMYK
                "lab", "cielab" -> LAB
                "oklch" -> OKLCH
                "hex" -> HEX
                "argb" -> ARGB
                else -> null
            }
            if (formato != null) {
                formato.parse(limpio)?.let { return formato to it }
            }
            parseHex(limpio)?.let { return HEX to it }
            return null
        }

        /** Conversión completa, útil para copiar/pegar y para el editor. */
        fun allFormats(color: ColorValue): Map<ColorFormat, String> =
            ColorFormat.values().associateWith { it.format(color) }

        // ---------------------------------------------------------- HSL / HSV

        fun rgbToHsl(color: ColorValue): FloatArray {
            val r = color.r / 255f
            val g = color.g / 255f
            val b = color.b / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val l = (max + min) / 2f
            if (max == min) return floatArrayOf(0f, 0f, l)
            val d = max - min
            val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
            val h = when (max) {
                r -> ((g - b) / d + if (g < b) 6f else 0f)
                g -> ((b - r) / d + 2f)
                else -> ((r - g) / d + 4f)
            } * 60f
            // HSL se devuelve con luminosidad 0..1, igual que `hslToRgb`.
            return floatArrayOf(h, s, l)
        }

        fun hslToRgb(h: Float, s: Float, l: Float): ColorValue {
            val hh = ((h % 360f) + 360f) % 360f / 360f
            val ss = s.coerceIn(0f, 1f)
            val ll = l.coerceIn(0f, 1f)
            if (ss == 0f) {
                val v = (ll * 255f).roundToInt().coerceIn(0, 255)
                return ColorValue(v, v, v)
            }
            val q = if (ll < 0.5f) ll * (1 + ss) else ll + ss - ll * ss
            val p = 2 * ll - q
            fun canal(t: Float): Int {
                var tt = t
                if (tt < 0f) tt += 1f
                if (tt > 1f) tt -= 1f
                val valor = when {
                    tt < 1f / 6f -> p + (q - p) * 6f * tt
                    tt < 1f / 2f -> q
                    tt < 2f / 3f -> p + (q - p) * (2f / 3f - tt) * 6f
                    else -> p
                }
                return (valor * 255f).roundToInt().coerceIn(0, 255)
            }
            return ColorValue(canal(hh + 1f / 3f), canal(hh), canal(hh - 1f / 3f))
        }

        fun rgbToHsv(color: ColorValue): FloatArray {
            val r = color.r / 255f
            val g = color.g / 255f
            val b = color.b / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val d = max - min
            val h = when {
                d == 0f -> 0f
                max == r -> 60f * (((g - b) / d) % 6f)
                max == g -> 60f * (((b - r) / d) + 2f)
                else -> 60f * (((r - g) / d) + 4f)
            }.let { if (it < 0f) it + 360f else it }
            val s = if (max == 0f) 0f else d / max
            // HSV devuelve valor 0..1, igual que `hsvToRgb`.
            return floatArrayOf(h, s, max)
        }

        fun hsvToRgb(h: Float, s: Float, v: Float): ColorValue {
            val hh = ((h % 360f) + 360f) % 360f
            val ss = s.coerceIn(0f, 1f)
            val vv = v.coerceIn(0f, 1f)
            val c = vv * ss
            val x = c * (1 - abs((hh / 60f) % 2f - 1f))
            val m = vv - c
            val (rr, gg, bb) = when {
                hh < 60f -> Triple(c, x, 0f)
                hh < 120f -> Triple(x, c, 0f)
                hh < 180f -> Triple(0f, c, x)
                hh < 240f -> Triple(0f, x, c)
                hh < 300f -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
            return ColorValue(
                ((rr + m) * 255f).roundToInt().coerceIn(0, 255),
                ((gg + m) * 255f).roundToInt().coerceIn(0, 255),
                ((bb + m) * 255f).roundToInt().coerceIn(0, 255)
            )
        }

        // --------------------------------------------------------------- CMYK

        fun rgbToCmyk(color: ColorValue): FloatArray {
            val r = color.r / 255f
            val g = color.g / 255f
            val b = color.b / 255f
            val k = 1f - maxOf(r, g, b)
            if (k >= 1f) return floatArrayOf(0f, 0f, 0f, 1f)
            return floatArrayOf(
                (1f - r - k) / (1f - k),
                (1f - g - k) / (1f - k),
                (1f - b - k) / (1f - k),
                k
            )
        }

        fun cmykToRgb(c: Float, m: Float, y: Float, k: Float): ColorValue {
            val cc = c.coerceIn(0f, 1f)
            val mm = m.coerceIn(0f, 1f)
            val yy = y.coerceIn(0f, 1f)
            val kk = k.coerceIn(0f, 1f)
            return ColorValue(
                ((1 - cc) * (1 - kk) * 255f).roundToInt().coerceIn(0, 255),
                ((1 - mm) * (1 - kk) * 255f).roundToInt().coerceIn(0, 255),
                ((1 - yy) * (1 - kk) * 255f).roundToInt().coerceIn(0, 255)
            )
        }

        // ------------------------------------------------------------ CIELAB

        private fun srgbToLinear(v: Float): Float =
            if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

        private fun linearToSrgb(v: Float): Float =
            if (v <= 0.0031308f) v * 12.92f
            else 1.055f * v.pow(1f / 2.4f) - 0.055f

        private fun rgbToXyz(color: ColorValue): FloatArray {
            val r = srgbToLinear(color.r / 255f)
            val g = srgbToLinear(color.g / 255f)
            val b = srgbToLinear(color.b / 255f)
            return floatArrayOf(
                r * 0.4124564f + g * 0.3575761f + b * 0.1804375f,
                r * 0.2126729f + g * 0.7151522f + b * 0.0721750f,
                r * 0.0193339f + g * 0.1191920f + b * 0.9503041f
            )
        }

        private fun xyzToRgb(x: Float, y: Float, z: Float): ColorValue {
            val r = x * 3.2404542f + y * -1.5371385f + z * -0.4985314f
            val g = x * -0.9692660f + y * 1.8760108f + z * 0.0415560f
            val b = x * 0.0556434f + y * -0.2040259f + z * 1.0572252f
            fun canal(v: Float): Int =
                (linearToSrgb(v.coerceIn(0f, 1f)) * 255f)
                    .roundToInt().coerceIn(0, 255)
            return ColorValue(canal(r), canal(g), canal(b))
        }

        private fun labF(t: Float): Float =
            if (t > 0.008856f) cbrt(t) else (7.787f * t) + (16f / 116f)

        private fun labFInv(t: Float): Float {
            val cubo = t * t * t
            return if (cubo > 0.008856f) cubo else (t - 16f / 116f) / 7.787f
        }

        fun rgbToLab(color: ColorValue): FloatArray {
            val xyz = rgbToXyz(color)
            // D65, referencias 2°.
            val fx = labF(xyz[0] / 0.95047f)
            val fy = labF(xyz[1] / 1.00000f)
            val fz = labF(xyz[2] / 1.08883f)
            return floatArrayOf(
                (116f * fy - 16f),
                (500f * (fx - fy)),
                (200f * (fy - fz))
            )
        }

        fun labToRgb(l: Float, a: Float, b: Float): ColorValue {
            val fy = (l + 16f) / 116f
            val fx = fy + a / 500f
            val fz = fy - b / 200f
            return xyzToRgb(
                labFInv(fx) * 0.95047f,
                labFInv(fy) * 1.00000f,
                labFInv(fz) * 1.08883f
            )
        }

        // -------------------------------------------------------------- OKLab

        fun rgbToOklab(color: ColorValue): FloatArray {
            val r = srgbToLinear(color.r / 255f)
            val g = srgbToLinear(color.g / 255f)
            val b = srgbToLinear(color.b / 255f)
            val l = 0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b
            val m = 0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b
            val s = 0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b
            val l_ = cbrt(l)
            val m_ = cbrt(m)
            val s_ = cbrt(s)
            return floatArrayOf(
                0.2104542553f * l_ + 0.7936177850f * m_ - 0.0040720468f * s_,
                1.9779984951f * l_ - 2.4285922050f * m_ + 0.4505937099f * s_,
                0.0259040371f * l_ + 0.7827717662f * m_ - 0.8086757660f * s_
            )
        }

        fun oklabToRgb(l: Float, a: Float, b: Float): ColorValue {
            val l_ = l + 0.3963377774f * a + 0.2158037573f * b
            val m_ = l - 0.1055613458f * a - 0.0638541728f * b
            val s_ = l - 0.0894841775f * a - 1.2914855480f * b
            val l3 = l_ * l_ * l_
            val m3 = m_ * m_ * m_
            val s3 = s_ * s_ * s_
            val r = 4.0767416621f * l3 - 3.3077115913f * m3 + 0.2309699292f * s3
            val g = -1.2684380046f * l3 + 2.6097574011f * m3 - 0.3413193965f * s3
            val bb = -0.0041960863f * l3 - 0.7034186147f * m3 + 1.7076147010f * s3
            fun canal(v: Float): Int =
                (linearToSrgb(v.coerceIn(0f, 1f)) * 255f)
                    .roundToInt().coerceIn(0, 255)
            return ColorValue(canal(r), canal(g), canal(bb))
        }

        fun rgbToOklch(color: ColorValue): FloatArray {
            val lab = rgbToOklab(color)
            val c = sqrt(lab[1] * lab[1] + lab[2] * lab[2])
            var h = Math.toDegrees(atan2(lab[2], lab[1]).toDouble()).toFloat()
            if (h < 0f) h += 360f
            return floatArrayOf(lab[0], c, h)
        }

        fun oklchToRgb(l: Float, c: Float, h: Float): ColorValue {
            val rad = Math.toRadians(h.toDouble())
            return oklabToRgb(
                l,
                (c * cos(rad)).toFloat(),
                (c * sin(rad)).toFloat()
            )
        }

        private fun fmt(value: Float, decimals: Int): String =
            String.format(java.util.Locale.US, "%.${decimals}f", value)
    }
}
