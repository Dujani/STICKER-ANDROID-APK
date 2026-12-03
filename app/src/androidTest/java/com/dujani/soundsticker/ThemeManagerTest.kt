package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Equivalencia funcional de ThemeManager tras la migración a Kotlin. */
@RunWith(AndroidJUnit4::class)
class ThemeManagerTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private var saved: Map<String, *> = emptyMap<String, Any?>()

    @Before
    fun snapshot() {
        prefs = context.getSharedPreferences("theme", Context.MODE_PRIVATE)
        saved = HashMap(prefs.all)
    }

    @After
    fun restore() {
        val editor = prefs.edit().clear()
        for ((key, value) in saved) {
            when (value) {
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    editor.putStringSet(key, value as Set<String>)
                }
            }
        }
        editor.commit()
    }

    @Test
    fun loadDevuelveLaPaletaDelModoActivo() {
        ThemeManager.setMode(context, ThemeManager.MODE_LIGHT)
        assertEquals(0xFFF5F7FA.toInt(), ThemeManager.load(context).bg)

        ThemeManager.setMode(context, ThemeManager.MODE_DARK)
        assertEquals(0xFF0B1220.toInt(), ThemeManager.load(context).bg)

        ThemeManager.setMode(context, ThemeManager.MODE_AMOLED)
        val amoled = ThemeManager.load(context)
        assertEquals(0xFF000000.toInt(), amoled.bg)
        assertEquals(ThemeManager.COLOR_ACCENT, amoled.accent)
    }

    @Test
    fun elAntiguoModoPresetMigraAPersonalizado() {
        ThemeManager.setMode(context, 5)
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))
    }

    @Test
    fun paletasFijasCoincidenConLosValoresOriginales() {
        val light = ThemeManager.light()
        assertEquals(0xFF101828.toInt(), light.text)
        assertEquals(0xFF0284C7.toInt(), light.section[0])
        assertEquals(0xFF7C3AED.toInt(), light.section[3])

        val dark = ThemeManager.dark()
        assertEquals(0xFF151E2C.toInt(), dark.card)
        assertEquals(0xFFC4B5FD.toInt(), dark.section[3])

        val amoled = ThemeManager.amoled()
        assertEquals(0xFF080808.toInt(), amoled.card)
        assertEquals(0xFF9AA6AE.toInt(), amoled.muted)
        assertEquals(ThemeManager.COLOR_SEC4, amoled.section[3])
    }

    @Test
    fun personalizadoUsaValoresPorDefectoYPersisteCambios() {
        ThemeManager.resetCustom(context)
        val base = ThemeManager.custom(context)
        assertEquals(ThemeManager.COLOR_BG, base.bg)
        assertEquals(ThemeManager.COLOR_CARD, base.card)
        assertEquals(ThemeManager.COLOR_SEC4, base.section[3])
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))

        ThemeManager.setCustom(context, ThemeManager.KEY_ACCENT, 0xFF123456.toInt())
        ThemeManager.setCustom(context, ThemeManager.KEY_SEC2, 0xFF654321.toInt())
        val changed = ThemeManager.load(context)
        assertEquals(0xFF123456.toInt(), changed.accent)
        assertEquals(0xFF654321.toInt(), changed.section[1])
        assertEquals(ThemeManager.COLOR_BG, changed.bg)
    }

    @Test
    fun esquinasSeLimitanYEscalan() {
        ThemeManager.setCornerPercent(context, 0)
        assertEquals(1, ThemeManager.getCornerPercent(context))
        assertEquals(0.02f, ThemeManager.cornerScale(context), 0.0001f)

        ThemeManager.setCornerPercent(context, 50)
        assertEquals(50, ThemeManager.getCornerPercent(context))
        assertEquals(1f, ThemeManager.cornerScale(context), 0.0001f)

        ThemeManager.setCornerPercent(context, 999)
        assertEquals(100, ThemeManager.getCornerPercent(context))
        assertEquals(2f, ThemeManager.cornerScale(context), 0.0001f)
    }

    @Test
    fun estilosDeFondoYUISeLimitanAlRangoValido() {
        ThemeManager.setBackgroundStyle(context, -5)
        assertEquals(ThemeManager.BG_GRID, ThemeManager.getBackgroundStyle(context))
        ThemeManager.setBackgroundStyle(context, 99)
        assertEquals(
            ThemeManager.BG_NAMES.size - 1,
            ThemeManager.getBackgroundStyle(context)
        )

        ThemeManager.setUiStyle(context, ThemeManager.STYLE_MIUIX)
        assertEquals(ThemeManager.STYLE_MIUIX, ThemeManager.getUiStyle(context))
        ThemeManager.setBottomStyle(context, ThemeManager.BOTTOM_MINIMAL)
        assertEquals(ThemeManager.BOTTOM_MINIMAL, ThemeManager.getBottomStyle(context))
        ThemeManager.setCardOpacity(context, 180)
        assertEquals(180, ThemeManager.getCardOpacity(context))
        ThemeManager.setGlassBlur(context, 24)
        assertEquals(24, ThemeManager.getGlassBlur(context))
    }

    @Test
    fun optionStyleHeredaGlobalesYLosOverridesLocalesGanan() {
        ThemeManager.clearOptionOverrides(context)
        ThemeManager.setGlobalOptionMode(context, ThemeManager.OPTION_GRADIENT)
        ThemeManager.setOptionColor(context, "test", ThemeManager.COLOR_1, 0xFF010203.toInt())

        val inherited = ThemeManager.optionStyle(context, "test")
        assertFalse(inherited.custom)
        assertEquals(ThemeManager.OPTION_GRADIENT, inherited.mode)
        assertEquals(0xFF010203.toInt(), inherited.color1)
        assertEquals(ThemeManager.COLOR_GREEN, inherited.color2)
        assertEquals(ThemeManager.COLOR_ACCENT, inherited.stroke)
        assertTrue(inherited.outline)

        ThemeManager.setOptionMode(context, "test", ThemeManager.OPTION_SOLID)
        ThemeManager.setOptionOutline(context, "test", false)
        val custom = ThemeManager.optionStyle(context, "test")
        assertTrue(custom.custom)
        assertEquals(ThemeManager.OPTION_SOLID, custom.mode)
        assertFalse(custom.outline)

        ThemeManager.clearOptionOverrides(context)
        val cleared = ThemeManager.optionStyle(context, "test")
        assertFalse(cleared.custom)
        assertEquals(ThemeManager.OPTION_GRADIENT, cleared.mode)
        assertEquals(ThemeManager.COLOR_ACCENT, cleared.color1)
        assertTrue(cleared.outline)
    }

    @Test
    fun randomThemeCombinaTodoYNoRepite() {
        ThemeManager.setBackgroundStyle(context, ThemeManager.BG_GRID)
        ThemeManager.setCornerPercent(context, 50)
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_M3)

        ThemeManager.randomTheme(context)
        val first = ThemeManager.load(context)
        val firstBg = ThemeManager.getBackgroundStyle(context)
        val firstCorners = ThemeManager.getCornerPercent(context)
        val firstUi = ThemeManager.getUiStyle(context)
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))
        assertTrue(firstCorners in 1..100)
        assertTrue(firstBg in 0 until ThemeManager.BG_NAMES.size)
        assertTrue(firstUi in 0..2)

        ThemeManager.randomTheme(context)
        val second = ThemeManager.load(context)
        assertTrue(
            "Dos combinaciones seguidas deben diferir",
            first.accent != second.accent ||
                first.bg != second.bg ||
                firstBg != ThemeManager.getBackgroundStyle(context) ||
                firstCorners != ThemeManager.getCornerPercent(context) ||
                firstUi != ThemeManager.getUiStyle(context)
        )
    }

    @Test
    fun randomizeGuardaUnTemaPersonalizadoCoherente() {
        ThemeManager.randomize(context)
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))
        val p = ThemeManager.load(context)
        assertEquals(p.accent, p.section[0])
        assertEquals(p.green, p.section[1])
        assertEquals(p.amber, p.section[2])
        assertNotEquals(p.bg, p.accent)
    }
}
