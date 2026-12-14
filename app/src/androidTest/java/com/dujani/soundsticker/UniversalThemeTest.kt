package com.dujani.soundsticker

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * El tema se publica mediante un único proveedor derivado de ThemeManager.
 * Cualquier modo (personalizado, AMOLED, You, claro u oscuro) produce un
 * esquema Material 3 con los colores reales del tema, y el envoltorio Compose
 * no pierde ni la tipografía ni el esquema al anidarse.
 */
@RunWith(AndroidJUnit4::class)
class UniversalThemeTest {

    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var modoPrevio = 0
    private var tipografiaPrevia = AppTypography()

    @Before
    fun guardar() {
        modoPrevio = ThemeManager.getMode(context)
        tipografiaPrevia = AppearanceStore.tipografia()
    }

    @After
    fun restaurar() {
        ThemeManager.setMode(context, modoPrevio)
        AppearanceStore.setTipografia(context, tipografiaPrevia)
    }

    @Test
    fun cadaModoDelTemaProduceUnEsquemaConSusColores() {
        for (modo in intArrayOf(
            ThemeManager.MODE_CUSTOM,
            ThemeManager.MODE_AMOLED,
            ThemeManager.MODE_YOU,
            ThemeManager.MODE_LIGHT,
            ThemeManager.MODE_DARK
        )) {
            ThemeManager.setMode(context, modo)
            val palette = ThemeManager.load(context)
            val scheme = esquemaTema(context, palette)
            assertEquals("primary en modo $modo", Color(palette.accent), scheme.primary)
            assertEquals("background en modo $modo", Color(palette.bg), scheme.background)
            // La superficie lleva la opacidad de tarjetas elegida.
            assertEquals(
                "surface en modo $modo",
                Color(StyleConfigStore.surfaceColor(context, palette)),
                scheme.surface
            )
            assertEquals("onBackground en modo $modo", Color(palette.text), scheme.onBackground)
            assertEquals(
                "onSurfaceVariant en modo $modo",
                Color(palette.muted),
                scheme.onSurfaceVariant
            )
            assertEquals("error en modo $modo", Color(palette.red), scheme.error)
            assertEquals("tertiary en modo $modo", Color(palette.amber), scheme.tertiary)
            // El texto sobre el acento siempre contrasta, sea el tema claro u oscuro.
            assertTrue(
                "onPrimary debe contrastar en modo $modo",
                kotlin.math.abs(scheme.onPrimary.luminance() - scheme.primary.luminance()) > 0.4f
            )
        }
    }

    @Test
    fun labThemeConservaEsquemaYTipografiaDelProveedorGlobal() {
        ThemeManager.setMode(context, ThemeManager.MODE_AMOLED)
        val palette = ThemeManager.load(context)
        AppearanceStore.setTipografia(
            context,
            tipografiaPrevia.copy(family = "serif", weight = 400, italic = false)
        )
        var primario: Color? = null
        var fondo: Color? = null
        var familia: androidx.compose.ui.text.font.FontFamily? = null
        rule.setContent {
            AppTypographyScope {
                LabTheme(palette) {
                    primario = MaterialTheme.colorScheme.primary
                    fondo = MaterialTheme.colorScheme.background
                    familia = MaterialTheme.typography.bodyMedium.fontFamily
                    ContenidoPrueba()
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(Color(palette.accent), primario)
            assertEquals(Color(palette.bg), fondo)
            assertEquals(androidx.compose.ui.text.font.FontFamily.Serif, familia)
        }
    }

    @Test
    fun mainActivityReconstruyeSuInterfazConLaPaletaNueva() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        instrumentation.waitForIdleSync()

        instrumentation.runOnMainSync {
            ThemeManager.setMode(activity, ThemeManager.MODE_LIGHT)
            val metodo = MainActivityControlador::class.java
                .getDeclaredMethod("applyThemeLive")
            metodo.isAccessible = true
            metodo.invoke(activity)
        }
        instrumentation.waitForIdleSync()
        val palette = ThemeManager.load(context)
        // Android 15+ fuerza edge-to-edge: la barra puede quedar transparente
        // y dejar ver el fondo temático de la ventana. Cualquiera de las dos
        // situaciones es válida; lo importante es que no conserve el color
        // anterior del tema.
        val barra = activity.window.statusBarColor
        assertTrue(
            "La barra de estado debe mostrar el fondo del tema o ser transparente",
            barra == palette.bg || barra == 0
        )
        var textosConPaleta = 0
        instrumentation.runOnMainSync {
            val pila = ArrayDeque<View>()
            pila.add(activity.window.decorView)
            while (pila.isNotEmpty()) {
                val vista = pila.removeFirst()
                if (vista is TextView && vista.text.isNotEmpty()) {
                    val color = vista.currentTextColor
                    if (color == palette.text || color == palette.muted ||
                        color == palette.accent || color == palette.green ||
                        color == palette.amber || color == palette.red
                    ) {
                        textosConPaleta++
                    }
                }
                if (vista is ViewGroup) {
                    for (i in 0 until vista.childCount) pila.addLast(vista.getChildAt(i))
                }
            }
        }
        assertTrue(
            "La interfaz debe usar los colores del tema activo, no colores fijos",
            textosConPaleta >= 5
        )
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
    }

    @Composable
    private fun ContenidoPrueba() {
        androidx.compose.material3.Text("TEXTO DE PRUEBA")
    }
}
