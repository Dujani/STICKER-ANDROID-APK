package com.dujani.soundsticker

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    // La actividad real también sirve de anfitriona para el contenido
    // Compose de laboratorio de la segunda prueba.
    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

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
    fun mainActivityReconstruyeSuInterfazConLaPaletaNueva() {
        val activity = rule.activity
        rule.waitUntil(timeoutMillis = 20_000) {
            textosPintados().any { it.first.trim() == "LABORATORIO" }
        }
        instrumentationRunOnMain {
            ThemeManager.setMode(activity, ThemeManager.MODE_LIGHT)
            val metodo = MainActivityControlador::class.java
                .getDeclaredMethod("applyThemeLive")
            metodo.isAccessible = true
            metodo.invoke(activity)
        }
        val palette = ThemeManager.load(context)
        // Android 15+ fuerza edge-to-edge: la barra puede quedar transparente
        // y dejar ver el fondo temático de la ventana. Cualquiera de las dos
        // situaciones es válida; lo importante es que no conserve el color
        // anterior del tema.
        rule.waitUntil(timeoutMillis = 15_000) {
            activity.window.statusBarColor == palette.bg ||
                activity.window.statusBarColor == 0
        }
        val barra = activity.window.statusBarColor
        assertTrue(
            "La barra de estado debe mostrar el fondo del tema o ser transparente",
            barra == palette.bg || barra == 0
        )
        // La interfaz principal es Compose: los colores pintados se leen
        // del estilo resuelto de cada texto en la semántica (ya no hay
        // TextView con currentTextColor que inspeccionar). Se compara el
        // RGB sin alfa, porque algunos textos usan el color del tema con
        // transparencia.
        val coloresTema = (listOf(
            palette.text, palette.muted, palette.accent, palette.green,
            palette.amber, palette.red
        ) + palette.section.toList())
            .map { it and 0x00FFFFFF }.toSet()
        rule.waitUntil(timeoutMillis = 15_000) {
            textosPintados().count { (_, color) ->
                color != null && (color and 0x00FFFFFF) in coloresTema
            } >= 5
        }
        val textos = textosPintados()
        val textosConPaleta = textos.count { (_, color) ->
            color != null && (color and 0x00FFFFFF) in coloresTema
        }
        assertTrue(
            "La interfaz debe usar los colores del tema activo, no colores " +
                "fijos: $textosConPaleta de ${textos.size} textos $textos",
            textosConPaleta >= 5
        )
        // Y una parte sustancial de los textos sigue la paleta (el resto
        // son colores de contraste sobre botones rellenos y opciones).
        assertTrue(
            "Al menos un tercio de los textos debe usar la paleta: " +
                "$textosConPaleta/${textos.size}",
            textosConPaleta * 3 >= textos.size
        )
    }

    /** (texto, color ARGB pintado) de cada texto Compose de la pantalla. */
    private fun textosPintados(): List<Pair<String, Int?>> {
        val nodos = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        return nodos.flatMap { nodo ->
            val textos = nodo.config.getOrElse(SemanticsProperties.Text) {
                emptyList()
            }
            // TextLayoutResult se lee con su acción semántica
            // (GetTextLayoutResult), no como propiedad.
            val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            runCatching {
                nodo.config[
                    androidx.compose.ui.semantics.SemanticsActions
                        .GetTextLayoutResult
                ].action?.invoke(layouts)
            }
            textos.mapIndexed { indice, texto ->
                val estilo = (layouts.getOrNull(indice)
                    ?: layouts.firstOrNull())?.layoutInput?.style
                val color = estilo?.color
                texto.text to if (color == null ||
                    color == Color.Unspecified
                ) {
                    null
                } else {
                    android.graphics.Color.argb(
                        (color.alpha * 255).toInt(),
                        (color.red * 255).toInt(),
                        (color.green * 255).toInt(),
                        (color.blue * 255).toInt()
                    )
                }
            }
        }.filter { it.first.isNotBlank() }
    }

    private fun instrumentationRunOnMain(bloque: () -> Unit) {
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().runOnMainSync(bloque)
    }
}

/**
 * El envoltorio de laboratorio conserva esquema y tipografía del
 * proveedor global. Vive en su propia clase con createComposeRule()
 * vacío: antes hacía setContent sobre MainActivity, que ya tiene
 * contenido, y Compose lo rechazaba.
 */
@RunWith(AndroidJUnit4::class)
class UniversalThemeLabTest {

    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    @get:Rule(order = 1)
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

    @Composable
    private fun ContenidoPrueba() {
        androidx.compose.material3.Text("TEXTO DE PRUEBA")
    }
}
