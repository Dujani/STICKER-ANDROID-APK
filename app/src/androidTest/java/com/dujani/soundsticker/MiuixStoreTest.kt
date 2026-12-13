package com.dujani.soundsticker

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MIUIX no puede ser una tarjeta decorativa: sus ajustes viven en DataStore,
 * sobreviven a una nueva lectura y se materializan en el único ThemeManager
 * que usa el resto de la app. Al desactivar se recupera el estilo anterior.
 */
@RunWith(AndroidJUnit4::class)
class MiuixStoreTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var previo: MiuixSettings
    private var estiloPrevio = 0
    private var esquinasPrevias = 0
    private var opacidadPrevia = 0
    private var desenfoquePrevio = 0
    private var barraPrevia = 0

    @Before
    fun recordarEstado() {
        previo = MiuixStore.load(context)
        estiloPrevio = ThemeManager.getUiStyle(context)
        esquinasPrevias = ThemeManager.getCornerPercent(context)
        opacidadPrevia = ThemeManager.getCardOpacity(context)
        desenfoquePrevio = ThemeManager.getGlassBlur(context)
        barraPrevia = ThemeManager.getBottomStyle(context)
    }

    @After
    fun restaurarEstado() {
        MiuixStore.save(context, previo)
        ThemeManager.setUiStyle(context, estiloPrevio)
        ThemeManager.setCornerPercent(context, esquinasPrevias)
        ThemeManager.setCardOpacity(context, opacidadPrevia)
        ThemeManager.setGlassBlur(context, desenfoquePrevio)
        ThemeManager.setBottomStyle(context, barraPrevia)
    }

    @Test
    fun losAjustesSobrevivenALaRelecturaYSeMaterializan() {
        val prueba = previo.copy(
            enabled = true,
            dark = false,
            dynamicColor = true,
            variant = 3,
            seed = 0xFF00E5FF.toInt(),
            cornerPercent = 73,
            cardOpacity = 188,
            blur = 21,
            bottomStyle = ThemeManager.BOTTOM_SOLID,
            smoothRounding = false,
            showPreview = false,
            controlScale = 2,
            previousStyle = ThemeManager.STYLE_GLASS
        )
        MiuixStore.save(context, prueba, applied = true)

        val leido = MiuixStore.load(context)
        assertTrue(leido.enabled)
        assertFalse(leido.dark)
        assertTrue(leido.dynamicColor)
        assertEquals(3, leido.variant)
        assertEquals(0xFF00E5FF.toInt(), leido.seed)
        assertEquals(73, leido.cornerPercent)
        assertEquals(188, leido.cardOpacity)
        assertEquals(21, leido.blur)
        assertEquals(ThemeManager.BOTTOM_SOLID, leido.bottomStyle)
        assertFalse(leido.smoothRounding)
        assertFalse(leido.showPreview)
        assertEquals(2, leido.controlScale)
        assertEquals(ThemeManager.STYLE_GLASS, leido.previousStyle)

        MiuixStore.aplicarEnThemeManager(context, leido)
        assertEquals(ThemeManager.STYLE_MIUIX, ThemeManager.getUiStyle(context))
        assertEquals(73, ThemeManager.getCornerPercent(context))
        assertEquals(188, ThemeManager.getCardOpacity(context))
        assertEquals(21, ThemeManager.getGlassBlur(context))
        assertEquals(ThemeManager.BOTTOM_SOLID, ThemeManager.getBottomStyle(context))
    }

    @Test
    fun laPantallaDeTemasSobreviveALaRecreacionSinPerderAjustes() {
        val prueba = previo.copy(
            enabled = true,
            variant = 2,
            cornerPercent = 64,
            cardOpacity = 201,
            controlScale = 0,
            previousStyle = ThemeManager.STYLE_M3
        )
        MiuixStore.save(context, prueba, applied = true)

        ActivityScenario.launch(ThemePresetActivity::class.java).use { escenario ->
            escenario.recreate()
            escenario.onActivity { actividad ->
                assertEquals(false, actividad.isFinishing)
            }
        }

        val releido = MiuixStore.load(context)
        assertTrue(releido.enabled)
        assertEquals(2, releido.variant)
        assertEquals(64, releido.cornerPercent)
        assertEquals(201, releido.cardOpacity)
        assertEquals(0, releido.controlScale)
    }

    @Test
    fun desactivarRestauraElEstiloAnteriorSinCrearOtroMotor() {
        val activo = previo.copy(
            enabled = true,
            previousStyle = ThemeManager.STYLE_GLASS
        )
        MiuixStore.save(context, activo)
        MiuixStore.aplicarEnThemeManager(context, activo)
        assertEquals(ThemeManager.STYLE_MIUIX, ThemeManager.getUiStyle(context))

        val apagado = activo.copy(enabled = false)
        MiuixStore.save(context, apagado)
        MiuixStore.aplicarEnThemeManager(context, apagado)

        val releido = MiuixStore.load(context)
        assertFalse(releido.enabled)
        assertEquals(ThemeManager.STYLE_GLASS, ThemeManager.getUiStyle(context))
    }
}
