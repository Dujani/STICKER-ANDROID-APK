package com.dujani.soundsticker

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba real sobre la interfaz principal completa: la familia elegida
 * alcanza cada texto, los tres tamaños (global, funciones y descripciones)
 * se aplican a la vez y la jerarquía se conserva en los extremos del rango.
 *
 * La pantalla principal es Compose desde la conversión final: ya no hay
 * TextView con tags FUNCION/DESCRIPCION que inspeccionar. Los textos se
 * leen de la semántica Compose (árbol sin fusionar): cada nodo con texto
 * publica su TextLayoutResult con el estilo ya resuelto (familia, tamaño
 * y transformación geométrica), que es lo que realmente se pinta.
 */
@RunWith(AndroidJUnit4::class)
class UniversalMainUiTest {

    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var previa = AppTypography()

    @Before
    fun guardar() {
        previa = AppearanceStore.tipografia()
    }

    @After
    fun restaurar() {
        AppearanceStore.setTipografia(context, previa)
    }

    /** Texto pintado con su estilo resuelto, leído de la semántica. */
    private data class Muestra(
        val texto: String,
        val tamanoSp: Float,
        val familia: FontFamily?,
        val escalaX: Float,
        val desbordaAncho: Boolean
    )

    private fun muestras(): List<Muestra> {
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
                val layout = layouts.getOrNull(indice) ?: layouts.firstOrNull()
                val estilo = layout?.layoutInput?.style
                Muestra(
                    texto = texto.text,
                    tamanoSp = estilo?.fontSize?.value ?: 0f,
                    familia = estilo?.fontFamily,
                    escalaX = estilo?.textGeometricTransform?.scaleX ?: 1f,
                    desbordaAncho = layout?.didOverflowWidth ?: false
                )
            }
        }.filter { it.texto.isNotBlank() }
    }

    @Test
    fun laTipografiaAlcanzaTodaLaInterfazPrincipalYConservaLaJerarquia() {
        // La pantalla principal debe estar compuesta con sus textos.
        rule.waitUntil(timeoutMillis = 20_000) {
            muestras().any { it.texto.trim() == "LABORATORIO" } &&
                muestras().any { it.texto.trim() == "CENTRAR FOTOGRAMA / VÍDEO" }
        }

        fun aplicar(
            tamano: Float,
            funciones: Float,
            descripciones: Float
        ): List<Muestra> {
            instrumentation.runOnMainSync {
                AppearanceStore.setTamano(context, tamano)
                AppearanceStore.setFunciones(context, funciones)
                AppearanceStore.setDescripciones(context, descripciones)
                // Familia no predeterminada y condensada: demuestra que
                // familia y ancho alcanzan cada texto Compose.
                AppearanceStore.setTipografia(
                    context,
                    AppearanceStore.tipografia().copy(
                        family = "serif", weight = 400, italic = false,
                        widthStyle = 1
                    )
                )
            }
            // Recomposición con la nueva tipografía: se espera a que el
            // tamaño de función pintado sea el esperado.
            val esperadoFuncion = funciones * tamano / UiText.FUNCTION_SP
            rule.waitUntil(timeoutMillis = 15_000) {
                muestras().any {
                    it.texto.trim() == "CENTRAR FOTOGRAMA / VÍDEO" &&
                        kotlin.math.abs(it.tamanoSp - esperadoFuncion) < 0.6f
                }
            }
            val vistas = muestras()
            assertTrue(
                "La pantalla principal debe tener textos: ${vistas.size}",
                vistas.size > 20
            )
            for (vista in vistas) {
                assertEquals(
                    "Familia tipográfica no aplicada a «${vista.texto}»",
                    FontFamily.Serif,
                    vista.familia
                )
                assertTrue(
                    "Texto sin tamaño en «${vista.texto}»",
                    vista.tamanoSp > 0f
                )
                // Ancho condensado (0,88) en todo texto corto. El
                // párrafo largo justificado es la única excepción,
                // deliberada y documentada en TextoMayusculas
                // (estiloParrafoJustificado): con escala 0,88 el
                // texto quedaba más estrecho que su caja y dejaba
                // un hueco a la derecha, así que el párrafo va a
                // escala 1,0. No es un fallo de AppTypographyScope:
                // familia y tamaño sí le llegan (asertados arriba).
                val largo = vista.texto.trim().length >= 90
                if (largo) {
                    assertEquals(
                        "Párrafo justificado sin escala neutra " +
                            "«${vista.texto}»",
                        1f,
                        vista.escalaX,
                        0.0001f
                    )
                } else if (vista.texto.trim().length < 80) {
                    assertEquals(
                        "Ancho condensado no aplicado a «${vista.texto}»",
                        0.88f,
                        vista.escalaX,
                        0.0001f
                    )
                } else {
                    // Zona frontera del umbral de párrafo (la
                    // compactación de saltos puede acortar el texto
                    // mostrado): solo valen los dos valores reales.
                    assertTrue(
                        "Escala inesperada ${vista.escalaX} en " +
                            "«${vista.texto}»",
                        kotlin.math.abs(vista.escalaX - 0.88f) < 0.0001f ||
                            kotlin.math.abs(vista.escalaX - 1f) < 0.0001f
                    )
                }
            }
            // Ambas rutas existen de verdad en la pantalla: textos
            // cortos condensados y al menos un párrafo justificado.
            assertTrue(
                "Debe haber textos cortos condensados",
                vistas.any {
                    it.texto.trim().length < 80 &&
                        kotlin.math.abs(it.escalaX - 0.88f) < 0.0001f
                }
            )
            assertTrue(
                "Debe haber un párrafo largo justificado a escala 1,0",
                vistas.any {
                    it.texto.trim().length >= 90 &&
                        kotlin.math.abs(it.escalaX - 1f) < 0.0001f
                }
            )
            // Las funciones principales comparten exactamente un tamaño:
            // el de fspFuncion() con la escala global aplicada.
            val funcionesVistas = vistas.filter {
                it.texto.trim() in listOf(
                    "CENTRAR FOTOGRAMA / VÍDEO",
                    "CREAR VÍDEO MP4 512X512",
                    "REENVIAR ÚLTIMO STICKER"
                )
            }
            assertTrue(
                "Debe haber funciones principales: $vistas",
                funcionesVistas.size >= 2
            )
            for (vista in funcionesVistas) {
                assertEquals(
                    "Tamaño de función en «${vista.texto}»",
                    esperadoFuncion,
                    vista.tamanoSp,
                    0.6f
                )
                assertTrue(
                    "Función recortada en «${vista.texto}»",
                    !vista.desbordaAncho
                )
            }
            // Las descripciones de sección comparten el tamaño de
            // fspDescripcion() con la misma escala global.
            val descripcionesVistas = vistas.filter {
                it.texto.trim().startsWith("ELIGE EL VÍDEO") ||
                    it.texto.trim().startsWith("REVISA EL FRAGMENTO")
            }
            assertTrue(
                "Debe haber descripciones de sección: $vistas",
                descripcionesVistas.size >= 2
            )
            for (vista in descripcionesVistas) {
                assertEquals(
                    "Tamaño de descripción en «${vista.texto}»",
                    descripciones * tamano / UiText.FUNCTION_SP,
                    vista.tamanoSp,
                    0.6f
                )
            }
            return vistas
        }

        val minimo = aplicar(9f, 8f, 7f)
        val medio = aplicar(16f, 14f, 10f)
        val maximo = aplicar(24f, 24f, 20f)

        // El título conserva la proporción global exacta entre extremos:
        // su base no depende de los controles de funciones/descripciones.
        fun titulo(muestras: List<Muestra>): Float =
            muestras.first { it.texto.trim() == "LABORATORIO" }.tamanoSp
        assertEquals(
            "El título no conserva la proporción global",
            16f / 9f,
            titulo(medio) / titulo(minimo),
            0.12f
        )
        assertEquals(
            "El título no conserva la proporción global máxima",
            24f / 9f,
            titulo(maximo) / titulo(minimo),
            0.18f
        )
        // Y el conjunto de textos es el mismo en los tres tamaños.
        assertEquals(
            minimo.map { it.texto }.sorted(),
            medio.map { it.texto }.sorted()
        )
        assertEquals(
            minimo.map { it.texto }.sorted(),
            maximo.map { it.texto }.sorted()
        )
    }

    @Test
    fun laFamiliaElegidaSeAplicaTambienEnLaTerminal() {
        // Solo esta prueba: TerminalView y su JNI solo existen para
        // ARM64; en emulador x86_64 el entorno nunca termina de
        // prepararse y la vista no aparece (timeout en CI). El resto
        // de la clase sí corre en x86_64.
        EntornoPrueba.requiereArm64()
        EntornoPrueba.prepararUi()
        val intent = Intent(context, TerminalActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as TerminalActivity
        instrumentation.runOnMainSync {
            AppearanceStore.setTipografia(
                context,
                previa.copy(family = "serif", weight = 400, italic = false)
            )
        }
        // La TerminalView solo se compone cuando el entorno termina de
        // prepararse en segundo plano (extracción del motor): hay que
        // esperarla por condición, no leer la jerarquía al instante.
        var terminal: com.termux.view.TerminalView? = null
        val aparecio = EntornoPrueba.esperarHasta(90_000) {
            instrumentation.runOnMainSync {
                terminal = buscarTerminal(activity.window.decorView)
            }
            terminal != null
        }
        assertTrue(
            "No se encontró la vista de terminal tras preparar el entorno",
            aparecio
        )
        // La vista de la terminal hereda la familia global mediante su
        // Paint (renderer), con la serif elegida.
        instrumentation.runOnMainSync {
            val vista = terminal!!
            val campo = vista.javaClass.getDeclaredField("mRenderer")
            campo.isAccessible = true
            val renderer = campo.get(vista)
            assertNotNull("La terminal no tiene renderer", renderer)
            val tipo = renderer.javaClass.getDeclaredField("mTypeface")
            tipo.isAccessible = true
            val typeface = tipo.get(renderer) as? android.graphics.Typeface
            assertNotNull("La terminal no tiene tipografía", typeface)
            assertEquals(
                "La terminal debe usar la familia global elegida",
                AppearanceStore.fuenteActual(context),
                typeface
            )
        }
        instrumentation.runOnMainSync { activity.finish() }
    }

    private fun buscarTerminal(raiz: View): com.termux.view.TerminalView? {
        if (raiz is com.termux.view.TerminalView) return raiz
        if (raiz is ViewGroup) {
            for (i in 0 until raiz.childCount) {
                buscarTerminal(raiz.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
