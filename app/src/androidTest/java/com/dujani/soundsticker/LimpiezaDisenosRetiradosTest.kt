package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migración 2.65.143: con un diseño futurista activo al actualizar,
 * la app vuelve al tema original, borra la preferencia y purga las
 * combinaciones de diseño, conservando la barra inferior de Aspecto.
 */
@RunWith(AndroidJUnit4::class)
class LimpiezaDisenosRetiradosTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs
        get() = context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    private var prefsGuardadas: Map<String, Any?> = emptyMap()
    private var estiloGuardado = ThemeManager.STYLE_M3
    private var visualesGuardados: Map<Int, StyleVisuals> = emptyMap()
    private var fondoGuardado = BackgroundCatalog.PREDETERMINADO
    private var contornoGuardado = 70
    private var grosorGuardado = AppearanceStore.GROSOR_DEFECTO
    private var labGuardado = ThemeLabState()

    @Before
    fun guardarEstado() {
        prefsGuardadas = HashMap(prefs.all)
        estiloGuardado = ThemeManager.getUiStyle(context)
        visualesGuardados = StyleConfigStore.current(context)
        runBlocking { BackgroundStore.preparar(context) }
        fondoGuardado = BackgroundStore.estado.value.effect
        AppearanceStore.cargarBloqueante(context)
        contornoGuardado = AppearanceStore.intensidadContorno()
        grosorGuardado = AppearanceStore.grosorContorno()
        labGuardado = InfiniteThemeLab.load(context)
    }

    @After
    fun restaurarEstado() {
        val editor = prefs.edit().clear()
        for ((clave, valor) in prefsGuardadas) {
            when (valor) {
                is Int -> editor.putInt(clave, valor)
                is Boolean -> editor.putBoolean(clave, valor)
                is Float -> editor.putFloat(clave, valor)
                is Long -> editor.putLong(clave, valor)
                is String -> editor.putString(clave, valor)
            }
        }
        editor.commit()
        ThemeManager.setUiStyle(context, estiloGuardado)
        for ((estilo, visuales) in visualesGuardados) {
            StyleConfigStore.save(context, estilo, visuales)
        }
        runBlocking {
            BackgroundStore.actualizarAhora(context) {
                it.copy(effect = fondoGuardado)
            }
        }
        AppearanceStore.setContorno(context, contornoGuardado)
        AppearanceStore.setGrosor(context, grosorGuardado)
        InfiniteThemeLab.save(context, labGuardado)
        StyleConfigStore.esperarPersistencia()
        InfiniteThemeLab.esperarPersistencia()
        AppearanceStore.esperarPersistencia()
        InterfaceStyleStore.esperarPersistencia()
    }

    @Test
    fun disenoActivoVuelveAlTemaOriginalSinFantasma() {
        // Estado como lo dejaba aplicar el diseño 17 (Radial).
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_GLASS)
        val visualesGlass = StyleConfigStore.forStyle(
            context, ThemeManager.STYLE_GLASS
        )
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_GLASS,
            visualesGlass.copy(
                cornerPercent = 90,
                cardOpacity = 150,
                bottomStyle = ThemeManager.BOTTOM_SOLID,
                navBar = StyleVisuals.NAV_ACCENT,
                controls = StyleVisuals.CONTROL_PILL
            )
        )
        ThemeManager.setMode(context, ThemeManager.MODE_CUSTOM)
        ThemeManager.setCustom(context, ThemeManager.KEY_BG, 0xFF101010.toInt())
        ThemeManager.setCustom(
            context, ThemeManager.KEY_ACCENT, 0xFFFF00FF.toInt()
        )
        ThemeManager.setBackgroundStyle(context, ThemeManager.BG_NEBULA)
        ThemeManager.setGlobalOptionMode(
            context, ThemeManager.OPTION_GRADIENT
        )
        runBlocking {
            BackgroundStore.actualizarAhora(context) {
                it.copy(effect = "nebulosa")
            }
        }
        AppearanceStore.setContorno(context, 100)
        AppearanceStore.setGrosor(context, 5)
        val combinacionDiseno = InfiniteThemeLab.fromCurrent(context)
            .copy(seed = -61017L, name = "RADIAL")
        InfiniteThemeLab.record(context, combinacionDiseno)
        InfiniteThemeLab.esperarPersistencia()
        prefs.edit().putInt("diseno_futurista_activo", 17).commit()

        assertTrue(LimpiezaDisenosRetirados.ejecutar(context))

        // Preferencia borrada y segunda pasada sin efecto.
        assertFalse(prefs.contains("diseno_futurista_activo"))
        assertFalse(LimpiezaDisenosRetirados.ejecutar(context))
        // Paleta y modo originales, fondo predeterminado.
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))
        assertEquals(ThemeManager.COLOR_BG, ThemeManager.load(context).bg)
        assertEquals(
            ThemeManager.COLOR_ACCENT, ThemeManager.load(context).accent
        )
        assertEquals(ThemeManager.BG_GRID, ThemeManager.getBackgroundStyle(context))
        assertEquals(
            BackgroundCatalog.PREDETERMINADO,
            BackgroundStore.estado.value.effect
        )
        assertEquals(
            ThemeManager.OPTION_OUTLINE,
            ThemeManager.optionStyle(context, "pick").mode
        )
        // Estilo original y contorno predeterminado.
        assertEquals(ThemeManager.STYLE_M3, ThemeManager.getUiStyle(context))
        assertEquals(70, AppearanceStore.intensidadContorno())
        assertEquals(
            AppearanceStore.GROSOR_DEFECTO, AppearanceStore.grosorContorno()
        )
        // Aspecto: la barra SÓLIDA que se veía se conserva.
        assertEquals(
            ThemeManager.BOTTOM_SOLID, ThemeManager.getBottomStyle(context)
        )
        assertEquals(
            ThemeManager.BOTTOM_SOLID,
            StyleConfigStore.forStyle(context, ThemeManager.STYLE_M3).bottomStyle
        )
        // Sin combinaciones de diseño reaplicables.
        val lab = InfiniteThemeLab.load(context)
        assertTrue(lab.history.none { it.seed in -61024L..-61001L })
        assertTrue(lab.favorites.none { it.seed in -61024L..-61001L })
        assertTrue(
            lab.last == null || lab.last!!.seed !in -61024L..-61001L
        )
    }

    @Test
    fun sinDisenoNoSeTocaElTemaElegido() {
        prefs.edit().remove("diseno_futurista_activo").commit()
        ThemeManager.setMode(context, ThemeManager.MODE_CUSTOM)
        ThemeManager.setCustom(
            context, ThemeManager.KEY_ACCENT, 0xFF123456.toInt()
        )
        assertFalse(LimpiezaDisenosRetirados.ejecutar(context))
        assertEquals(0xFF123456.toInt(), ThemeManager.load(context).accent)
    }
}
