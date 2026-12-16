package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Configuración visual independiente por estilo: al cambiar de MIUIX a
 * Material 3 y volver, cada uno conserva sus barras, controles, menús,
 * diálogos y superficies.
 */
@RunWith(AndroidJUnit4::class)
class StyleConfigTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var originales: Map<Int, StyleVisuals> = emptyMap()
    private var estiloOriginal = ThemeManager.STYLE_M3

    @Before
    fun snapshot() {
        originales = StyleConfigStore.current(context)
        estiloOriginal = ThemeManager.getUiStyle(context)
    }

    @After
    fun restore() {
        for ((estilo, visuales) in originales) {
            StyleConfigStore.save(context, estilo, visuales)
        }
        ThemeManager.setUiStyle(context, estiloOriginal)
        StyleConfigStore.aplicar(context, estiloOriginal)
        StyleConfigStore.reiniciarCache()
        StyleConfigStore.current(context)
    }

    @Test
    fun cadaEstiloConservaSuPropiaConfiguracion() {
        val base = StyleConfigStore.forStyle(context, ThemeManager.STYLE_M3)
        val glass = StyleConfigStore.forStyle(context, ThemeManager.STYLE_GLASS)
        StyleConfigStore.save(
            context, ThemeManager.STYLE_M3,
            base.copy(
                navBar = StyleVisuals.NAV_SOLID,
                toolbar = StyleVisuals.TOOLBAR_COMPACT,
                progress = StyleVisuals.PROGRESS_SEGMENTS,
                controls = StyleVisuals.CONTROL_SQUARE,
                menus = StyleVisuals.MENU_SHEET,
                dialogs = StyleVisuals.DIALOG_NEON,
                surfaces = StyleVisuals.SURFACE_FLAT,
                cornerPercent = 11
            )
        )
        StyleConfigStore.save(
            context, ThemeManager.STYLE_GLASS,
            glass.copy(
                navBar = StyleVisuals.NAV_ACCENT,
                toolbar = StyleVisuals.TOOLBAR_STANDARD,
                progress = StyleVisuals.PROGRESS_NEON,
                controls = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogs = StyleVisuals.DIALOG_SHEET,
                surfaces = StyleVisuals.SURFACE_ELEVATED,
                cornerPercent = 93
            )
        )

        val m3 = StyleConfigStore.forStyle(context, ThemeManager.STYLE_M3)
        val gl = StyleConfigStore.forStyle(context, ThemeManager.STYLE_GLASS)
        assertEquals(StyleVisuals.NAV_SOLID, m3.navBar)
        assertEquals(StyleVisuals.CONTROL_SQUARE, m3.controls)
        assertEquals(11, m3.cornerPercent)
        assertEquals(StyleVisuals.NAV_ACCENT, gl.navBar)
        assertEquals(StyleVisuals.CONTROL_PILL, gl.controls)
        assertEquals(93, gl.cornerPercent)
        assertNotEquals(m3, gl)
    }

    @Test
    fun laConfiguracionPersisteTrasRecargarElAlmacen() {
        val original = StyleConfigStore.forStyle(context, ThemeManager.STYLE_MIUIX)
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_MIUIX,
            original.copy(
                navBar = StyleVisuals.NAV_SOLID,
                blur = 27,
                cardOpacity = 120,
                progress = StyleVisuals.PROGRESS_NEON
            )
        )
        StyleConfigStore.reiniciarCache()
        val leido = StyleConfigStore.forStyle(context, ThemeManager.STYLE_MIUIX)
        assertEquals(StyleVisuals.NAV_SOLID, leido.navBar)
        assertEquals(27, leido.blur)
        assertEquals(120, leido.cardOpacity)
        assertEquals(StyleVisuals.PROGRESS_NEON, leido.progress)
    }

    @Test
    fun guardarElEstiloActivoLoAplicaAlMotorGlobal() {
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_GLASS)
        val original = StyleConfigStore.forStyle(context, ThemeManager.STYLE_GLASS)
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_GLASS,
            original.copy(
                cornerPercent = 77,
                cardOpacity = 133,
                blur = 9,
                bottomStyle = ThemeManager.BOTTOM_MINIMAL
            )
        )
        assertEquals(77, ThemeManager.getCornerPercent(context))
        assertEquals(133, ThemeManager.getCardOpacity(context))
        assertEquals(9, ThemeManager.getGlassBlur(context))
        assertEquals(ThemeManager.BOTTOM_MINIMAL, ThemeManager.getBottomStyle(context))
    }

    @Test
    fun guardarUnEstiloInactivoNoAlteraLosMotoresGlobales() {
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_M3)
        StyleConfigStore.aplicar(context, ThemeManager.STYLE_M3)
        val antes = ThemeManager.getCornerPercent(context)
        val original = StyleConfigStore.forStyle(context, ThemeManager.STYLE_GLASS)
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_GLASS,
            original.copy(cornerPercent = 12, blur = 1)
        )
        assertEquals(antes, ThemeManager.getCornerPercent(context))
    }

    @Test
    fun cambiarDeEstiloMaterializaSuConfiguracionCompleta() {
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_M3)
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_M3,
            StyleConfigStore.forStyle(context, ThemeManager.STYLE_M3)
                .copy(cornerPercent = 22, navBar = StyleVisuals.NAV_SOLID)
        )
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_MIUIX)
        val miuix = StyleConfigStore.forStyle(context, ThemeManager.STYLE_MIUIX)
            .copy(cornerPercent = 61, navBar = StyleVisuals.NAV_ACCENT)
        StyleConfigStore.save(context, ThemeManager.STYLE_MIUIX, miuix)
        StyleConfigStore.aplicar(context, ThemeManager.STYLE_MIUIX)
        assertEquals(61, ThemeManager.getCornerPercent(context))

        ThemeManager.setUiStyle(context, ThemeManager.STYLE_M3)
        StyleConfigStore.aplicar(context, ThemeManager.STYLE_M3)
        assertEquals(22, ThemeManager.getCornerPercent(context))
        assertEquals(
            StyleVisuals.NAV_SOLID,
            StyleConfigStore.actual(context).navBar
        )
    }

    @Test
    fun colorDeBarraDeNavegacionSigueLaConfiguracionDelEstiloActivo() {
        val palette = ThemeManager.load(context)
        val estilo = ThemeManager.getUiStyle(context)
        val original = StyleConfigStore.forStyle(context, estilo)
        StyleConfigStore.save(
            context, estilo,
            original.copy(navBar = StyleVisuals.NAV_SOLID)
        )
        assertEquals(palette.bg, StyleConfigStore.navBarColor(context, palette))
        StyleConfigStore.save(
            context, estilo,
            original.copy(navBar = StyleVisuals.NAV_ACCENT)
        )
        assertNotEquals(palette.bg, StyleConfigStore.navBarColor(context, palette))
    }

    @Test
    fun firmaCambiaAlCambiarCategoriasDelEstilo() {
        val estilo = ThemeManager.getUiStyle(context)
        val original = StyleConfigStore.forStyle(context, estilo)
        val antes = StyleConfigStore.signature(context)
        StyleConfigStore.save(
            context, estilo,
            original.copy(
                menus = (original.menus + 1) % 3,
                dialogs = (original.dialogs + 1) % 3
            )
        )
        assertNotEquals(antes, StyleConfigStore.signature(context))
    }

    @Test
    fun opcionesPersonalizadasSeAplicanEnCualquierEstilo() {
        // Opacidad, desenfoque, barra inferior y tamaño de controles valen
        // igual con Material 3, Liquid Glass y MIUIX: los helpers globales
        // leen la configuración del estilo activo, sin suelos por estilo.
        for (estilo in intArrayOf(
            ThemeManager.STYLE_M3,
            ThemeManager.STYLE_GLASS,
            ThemeManager.STYLE_MIUIX
        )) {
            ThemeManager.setUiStyle(context, estilo)
            val original = StyleConfigStore.forStyle(context, estilo)
            StyleConfigStore.save(
                context, estilo,
                original.copy(
                    cardOpacity = 181,
                    blur = 24,
                    bottomStyle = ThemeManager.BOTTOM_MINIMAL,
                    controlScale = 2, controlSizePercent = 100
                )
            )
            StyleConfigStore.aplicar(context, estilo)
            // La persistencia es asíncrona coalescida: se espera a que
            // drene antes de medir, y se comprueba que el estilo activo
            // y el porcentaje fino son los recién guardados (una lectura
            // tardía de DataStore no debe revertirlos).
            StyleConfigStore.esperarPersistencia()
            assertEquals(
                "El estilo activo debe ser el recién elegido",
                estilo, ThemeManager.getUiStyle(context)
            )
            assertEquals(
                "El porcentaje fino debe conservarse tras persistir",
                100, StyleConfigStore.actual(context).controlSizePercent
            )
            assertEquals(181, ThemeManager.getCardOpacity(context))
            assertEquals(24, StyleConfigStore.blurDp(context))
            assertEquals(
                ThemeManager.BOTTOM_MINIMAL,
                ThemeManager.getBottomStyle(context)
            )
            // factorDesdePercent(100)=1.22 -> 46*1.22=56
            assertEquals(56, StyleConfigStore.controlHeightDp(context, 46))
            val superficie = StyleConfigStore.surfaceColor(
                context, ThemeManager.load(context)
            )
            assertEquals(181, android.graphics.Color.alpha(superficie))
            assertEquals(
                181,
                android.graphics.Color.alpha(
                    StyleConfigStore.conOpacidadTarjeta(context, 0xFF112233.toInt())
                )
            )
        }
        // Compacto reduce la altura; normal la conserva.
        val estilo = ThemeManager.getUiStyle(context)
        val original = StyleConfigStore.forStyle(context, estilo)
        StyleConfigStore.save(context, estilo, original.copy(controlScale = 0, controlSizePercent = 0))
        StyleConfigStore.esperarPersistencia()
        assertEquals(0, StyleConfigStore.actual(context).controlSizePercent)
        // factorDesdePercent(0)=0.82 -> 46*0.82=38
        assertEquals(38, StyleConfigStore.controlHeightDp(context, 46))
        StyleConfigStore.save(context, estilo, original.copy(controlScale = 1, controlSizePercent = 50))
        StyleConfigStore.esperarPersistencia()
        assertEquals(50, StyleConfigStore.actual(context).controlSizePercent)
        assertEquals(46, StyleConfigStore.controlHeightDp(context, 46))
    }
}
