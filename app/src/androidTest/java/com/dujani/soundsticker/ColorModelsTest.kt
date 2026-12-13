package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Conversiones matemáticas del motor cromático compartido por MIUIX,
 * Material 3 y la Combinación infinita.
 */
@RunWith(AndroidJUnit4::class)
class ColorModelsTest {

    private fun assertColor(
        esperado: ColorValue,
        obtenido: ColorValue,
        tolerancia: Int = 1,
        mensaje: String = ""
    ) {
        assertTrue(
            "$mensaje R ${obtenido.r} != ${esperado.r}",
            abs(obtenido.r - esperado.r) <= tolerancia
        )
        assertTrue(
            "$mensaje G ${obtenido.g} != ${esperado.g}",
            abs(obtenido.g - esperado.g) <= tolerancia
        )
        assertTrue(
            "$mensaje B ${obtenido.b} != ${esperado.b}",
            abs(obtenido.b - esperado.b) <= tolerancia
        )
    }

    @Test
    fun hexYArgbSeInterpretanYFormateanIgualQueAndroid() {
        assertEquals(ColorValue(255, 136, 0), ColorFormat.parseHex("#FF8800"))
        assertEquals("#FF8800", ColorFormat.HEX.format(ColorValue(255, 136, 0)))
        val conAlfa = ColorFormat.parseHex("#80FF8800")
        assertNotNull(conAlfa)
        assertEquals(0x80, conAlfa!!.a)
        assertEquals(255, conAlfa.r)
        assertEquals("#80FF8800", ColorFormat.ARGB.format(conAlfa))
        assertNull(ColorFormat.parseHex("#GG0000"))
        assertNull(ColorFormat.parseHex("#12345"))
    }

    @Test
    fun rgbHslRoundTripConservaElColor() {
        val original = ColorValue(38, 142, 220)
        val hsl = ColorFormat.rgbToHsl(original)
        val vuelta = ColorFormat.hslToRgb(hsl[0], hsl[1], hsl[2])
        assertColor(original, vuelta, 1, "HSL")
        val hsv = ColorFormat.rgbToHsv(original)
        val vueltaHsv = ColorFormat.hsvToRgb(hsv[0], hsv[1], hsv[2])
        assertColor(original, vueltaHsv, 1, "HSV")
    }

    @Test
    fun cmykRoundTripConservaElColor() {
        val original = ColorValue(220, 60, 15)
        val cmyk = ColorFormat.rgbToCmyk(original)
        val vuelta = ColorFormat.cmykToRgb(cmyk[0], cmyk[1], cmyk[2], cmyk[3])
        assertColor(original, vuelta, 1, "CMYK")
    }

    @Test
    fun cielabRoundTripConservaElColor() {
        for (color in listOf(
            ColorValue(255, 0, 0),
            ColorValue(0, 128, 64),
            ColorValue(24, 32, 48),
            ColorValue(250, 240, 230)
        )) {
            val lab = ColorFormat.rgbToLab(color)
            val vuelta = ColorFormat.labToRgb(lab[0], lab[1], lab[2])
            assertColor(color, vuelta, 2, "LAB")
        }
    }

    @Test
    fun oklchRoundTripConservaElColor() {
        for (color in listOf(
            ColorValue(255, 0, 0),
            ColorValue(0, 200, 255),
            ColorValue(80, 30, 160),
            ColorValue(245, 245, 245)
        )) {
            val oklch = ColorFormat.rgbToOklch(color)
            val vuelta = ColorFormat.oklchToRgb(oklch[0], oklch[1], oklch[2])
            assertColor(color, vuelta, 2, "OKLCH")
        }
    }

    @Test
    fun alfaSeConservaSoloEnLosFormatosQueLaAdmiten() {
        val semitransparente = ColorValue(10, 20, 30, 128)
        assertEquals(
            128,
            ColorFormat.RGBA.parse("rgba(10, 20, 30, 0.5)")!!.a
        )
        assertEquals(255, ColorFormat.RGB.format(semitransparente).let {
            ColorFormat.RGB.parse(it)!!.a
        })
        assertEquals(
            "#80141E26",
            ColorFormat.ARGB.format(ColorValue(20, 30, 38, 128))
        )
    }

    @Test
    fun canalesEditadosReconstruyenElColorEnCadaFormato() {
        val base = ColorValue(90, 160, 210, 200)
        for (formato in ColorFormat.values()) {
            val canales = formato.channelsOf(base)
            val vuelta = formato.fromChannels(canales)
            assertColor(base, vuelta, 2, formato.label)
        }
        // HSL con saturación 0 produce gris neutro, no un color inventado.
        val gris = ColorFormat.HSL.fromChannels(listOf(210f, 0f, 50f))
        assertEquals(gris.r, gris.g)
        assertEquals(gris.g, gris.b)
    }

    @Test
    fun parseAnyDetectaElFormatoPorElPrefijo() {
        assertEquals(ColorFormat.RGBA, ColorFormat.parseAny("rgba(1, 2, 3, 0.4)")!!.first)
        assertEquals(ColorFormat.HSL, ColorFormat.parseAny("hsl(200, 50%, 40%)")!!.first)
        assertEquals(ColorFormat.OKLCH, ColorFormat.parseAny("oklch(0.7, 0.1, 200)")!!.first)
        assertEquals(ColorFormat.HEX, ColorFormat.parseAny("#102030")!!.first)
        assertNull(ColorFormat.parseAny("color inventado"))
    }

    @Test
    fun validacionRechazaValoresFueraDeRangoSinLanzar() {
        assertNull(ColorFormat.HEX.parse(""))
        assertNull(ColorFormat.RGB.parse("rgb()"))
        assertEquals(0, ColorFormat.RGB.parse("rgb(-20, 300, 10)")!!.r)
        assertEquals(255, ColorFormat.RGB.parse("rgb(-20, 300, 10)")!!.g)
    }

    @Test
    fun todosLosFormatosDeUnColorSonDistintosYNoVacios() {
        val color = ColorValue(12, 200, 130, 255)
        val formatos = ColorFormat.allFormats(color)
        assertEquals(ColorFormat.values().size, formatos.size)
        assertTrue(formatos.values.none { it.isBlank() })
    }
}
