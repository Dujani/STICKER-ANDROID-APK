package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generador procedural de la Combinación infinita: semillas reproducibles,
 * bloqueos reales, historial/favoritos persistentes y aplicación global.
 */
@RunWith(AndroidJUnit4::class)
class InfiniteThemeLabTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var estadoOriginal: ThemeLabState = ThemeLabState()
    private var estiloOriginal = ThemeManager.STYLE_M3
    private var visualsOriginales: Map<Int, StyleVisuals> = emptyMap()

    @Before
    fun snapshot() {
        estadoOriginal = InfiniteThemeLab.load(context)
        estiloOriginal = ThemeManager.getUiStyle(context)
        visualsOriginales = StyleConfigStore.current(context)
    }

    @After
    fun restore() {
        InfiniteThemeLab.save(context, estadoOriginal)
        ThemeManager.setUiStyle(context, estiloOriginal)
        for ((estilo, visuales) in visualsOriginales) {
            StyleConfigStore.save(context, estilo, visuales)
        }
        StyleConfigStore.aplicar(context, estiloOriginal)
    }

    private fun ajustes() = ThemeLabSettings(
        intervalSec = 5,
        intensity = 0.8f,
        autoApply = false,
        autoBackgrounds = true,
        multiCount = 4
    )

    @Test
    fun laMismaSemillaProduceExactamenteLaMismaCombinacion() {
        val primera = InfiniteThemeLab.generate(123456789L, ajustes(), null)
        val segunda = InfiniteThemeLab.generate(123456789L, ajustes(), null)
        // La marca de creación es metadato; el contenido visual debe ser
        // exactamente el mismo para poder recuperar la combinación.
        assertEquals(primera.copy(createdAt = 0L), segunda.copy(createdAt = 0L))
        assertEquals(primera.seed, segunda.seed)
    }

    @Test
    fun semillasDistintasProducenCombinacionesDistintas() {
        val a = InfiniteThemeLab.generate(1L, ajustes(), null)
        val b = InfiniteThemeLab.generate(2L, ajustes(), null)
        assertNotEquals(a.accent, b.accent)
        assertNotEquals(a.bg, b.bg)
        assertTrue(a.cornerPercent in 1..100)
        assertTrue(a.cardOpacity in 30..255)
        assertTrue(a.bgStyle in 0 until ThemeManager.BG_NAMES.size)
    }

    @Test
    fun bloquearColoresCopiaLaPaletaDeLaBase() {
        val base = InfiniteThemeLab.generate(99L, ajustes(), null)
        val bloqueado = InfiniteThemeLab.generate(
            100L,
            ajustes().copy(locks = setOf(ThemeLabSettings.LOCK_COLORS)),
            base
        )
        assertEquals(base.bg, bloqueado.bg)
        assertEquals(base.card, bloqueado.card)
        assertEquals(base.accent, bloqueado.accent)
        assertEquals(base.text, bloqueado.text)
        assertEquals(base.sec1, bloqueado.sec1)
        assertEquals(base.sec4, bloqueado.sec4)
    }

    @Test
    fun bloquearFondoYContornosNoLosAleatoriza() {
        val base = InfiniteThemeLab.generate(7L, ajustes(), null)
        val bloqueado = InfiniteThemeLab.generate(
            8L,
            ajustes().copy(
                locks = setOf(
                    ThemeLabSettings.LOCK_BACKGROUND,
                    ThemeLabSettings.LOCK_OUTLINE
                )
            ),
            base
        )
        assertEquals(base.bgStyle, bloqueado.bgStyle)
        assertEquals(base.cornerPercent, bloqueado.cornerPercent)
        assertEquals(base.outlineIntensity, bloqueado.outlineIntensity)
    }

    @Test
    fun historialYFavoritosPersistenSinDuplicados() {
        val combinacion = InfiniteThemeLab.generate(555L, ajustes(), null)
        InfiniteThemeLab.record(context, combinacion)
        InfiniteThemeLab.record(context, combinacion)
        InfiniteThemeLab.favorito(context, combinacion)
        InfiniteThemeLab.favorito(context, combinacion)
        InfiniteThemeLab.reiniciarCache()
        val leido = InfiniteThemeLab.load(context)
        assertEquals(1, leido.history.count { it.seed == 555L })
        assertEquals(1, leido.favorites.count { it.seed == 555L })
        assertEquals(555L, leido.last?.seed)
        assertTrue(leido.history.size <= 40)
    }

    @Test
    fun aplicarUnaCombinacionActualizaTemaYConfiguracionDelEstilo() {
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_GLASS)
        val combinacion = InfiniteThemeLab.generate(4242L, ajustes(), null)
            .copy(navBar = StyleVisuals.NAV_ACCENT, progress = StyleVisuals.PROGRESS_NEON)
        InfiniteThemeLab.apply(context, combinacion)
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))
        assertEquals(combinacion.bg, ThemeManager.load(context).bg)
        assertEquals(combinacion.accent, ThemeManager.load(context).accent)
        assertEquals(combinacion.bgStyle, ThemeManager.getBackgroundStyle(context))
        assertEquals(
            StyleVisuals.NAV_ACCENT,
            StyleConfigStore.forStyle(context, ThemeManager.STYLE_GLASS).navBar
        )
        assertEquals(
            StyleVisuals.PROGRESS_NEON,
            StyleConfigStore.forStyle(context, ThemeManager.STYLE_GLASS).progress
        )
    }

    @Test
    fun losAjustesSeSaneanYPersisten() {
        val saneado = ThemeLabSettings(
            intervalSec = 0,
            speedMs = 10,
            intensity = 5f,
            harmony = 99,
            colorCount = 100,
            effectIntensity = -2f,
            multiCount = 0
        )
        InfiniteThemeLab.save(context, ThemeLabState(settings = saneado))
        InfiniteThemeLab.reiniciarCache()
        val leido = InfiniteThemeLab.load(context).settings
        assertEquals(1, leido.intervalSec)
        assertEquals(120, leido.speedMs)
        assertEquals(1f, leido.intensity)
        assertEquals(10, leido.harmony)
        assertEquals(13, leido.colorCount)
        assertEquals(0f, leido.effectIntensity)
        assertEquals(2, leido.multiCount)
    }
}
