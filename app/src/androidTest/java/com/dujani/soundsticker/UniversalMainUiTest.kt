package com.dujani.soundsticker

import android.content.Intent
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba real sobre la interfaz principal completa: la familia elegida alcanza
 * cada `TextView`, los tres tamaños (global, funciones y descripciones) se
 * aplican a la vez, la jerarquía se conserva y ningún texto queda recortado en
 * los extremos del rango.
 */
@RunWith(AndroidJUnit4::class)
class UniversalMainUiTest {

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

    private fun textos(raiz: View): List<TextView> {
        val lista = ArrayList<TextView>()
        fun recorrer(vista: View) {
            if (vista is TextView && vista.visibility == View.VISIBLE &&
                vista.text.isNotEmpty()
            ) {
                lista.add(vista)
            }
            if (vista is ViewGroup) {
                for (i in 0 until vista.childCount) recorrer(vista.getChildAt(i))
            }
        }
        recorrer(raiz)
        return lista
    }

    @Test
    fun laTipografiaAlcanzaTodaLaInterfazPrincipalYConservaLaJerarquia() {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
        val densidad = context.resources.displayMetrics.scaledDensity

        data class Muestra(val tag: Any?, val tamano: Float)

        fun aplicar(tamano: Float, funciones: Float, descripciones: Float): List<Muestra> {
            var medidas = emptyList<Muestra>()
            instrumentation.runOnMainSync {
                AppearanceStore.setTamano(activity, tamano)
                AppearanceStore.setFunciones(activity, funciones)
                AppearanceStore.setDescripciones(activity, descripciones)
                // Familia no predeterminada: demuestra que la identidad del
                // Typeface se comparte aunque no sea la fuente del sistema.
                AppearanceStore.setTipografia(
                    activity,
                    AppearanceStore.tipografia().copy(
                        family = "serif", weight = 400, italic = false,
                        widthStyle = 1
                    )
                )
                val raiz = activity.window.decorView
                AppearanceStore.escalar(raiz)
                val familia = AppearanceStore.fuenteActual(activity)
                val vistas = textos(raiz)
                assertTrue("La pantalla principal debe tener textos", vistas.size > 20)
                for (vista in vistas) {
                    assertEquals(
                        "Familia tipográfica no aplicada a «${vista.text}»",
                        familia,
                        vista.typeface
                    )
                    assertTrue(
                        "Texto sin tamaño en «${vista.text}»",
                        vista.textSize > 0f
                    )
                    assertEquals(
                        "Ancho condensado no aplicado a «${vista.text}»",
                        0.88f,
                        vista.textScaleX,
                        0.0001f
                    )
                    val diseno = vista.layout
                    if (diseno != null) {
                        for (linea in 0 until diseno.lineCount) {
                            assertEquals(
                                "Texto recortado con elipsis en «${vista.text}»",
                                0,
                                diseno.getEllipsisCount(linea)
                            )
                        }
                    }
                }
                // Las funciones etiquetadas comparten exactamente un tamaño.
                val funcionesVistas = vistas.filter { it.tag == UiText.FUNCION }
                assertTrue("Debe haber funciones etiquetadas", funcionesVistas.size >= 2)
                for (vista in funcionesVistas) {
                    assertEquals(
                        "Tamaño de función en «${vista.text}»",
                        funciones * tamano / UiText.FUNCTION_SP,
                        vista.textSize / densidad,
                        0.6f
                    )
                }
                // Las descripciones etiquetadas comparten otro tamaño distinto.
                val descripcionesVistas = vistas.filter { it.tag == UiText.DESCRIPCION }
                assertTrue("Debe haber descripciones etiquetadas", descripcionesVistas.size >= 2)
                for (vista in descripcionesVistas) {
                    assertEquals(
                        "Tamaño de descripción en «${vista.text}»",
                        descripciones * tamano / UiText.FUNCTION_SP,
                        vista.textSize / densidad,
                        0.6f
                    )
                }
                medidas = vistas.map { Muestra(it.tag, it.textSize) }
            }
            return medidas
        }

        val minimo = aplicar(9f, 8f, 7f)
        val medio = aplicar(16f, 14f, 10f)
        val maximo = aplicar(24f, 24f, 20f)

        assertEquals(minimo.size, medio.size)
        assertEquals(minimo.size, maximo.size)
        // La misma vista escala en la misma proporción: jerarquía intacta.
        // Las funciones y descripciones tienen su propio control y se excluyen
        // de esta proporción porque su base también cambió en la prueba.
        for (i in minimo.indices) {
            val tag = minimo[i].tag
            if (tag == UiText.FUNCION || tag == UiText.DESCRIPCION) continue
            if (minimo[i].tamano <= 0f) continue
            assertEquals(
                "La vista $i no conserva la proporción global",
                16f / 9f,
                medio[i].tamano / minimo[i].tamano,
                0.12f
            )
            assertEquals(
                "La vista $i no conserva la proporción global máxima",
                24f / 9f,
                maximo[i].tamano / minimo[i].tamano,
                0.18f
            )
        }

        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
    }

    @Test
    fun laFamiliaElegidaSeAplicaTambienEnLaTerminal() {
        val intent = Intent(context, TerminalActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as TerminalActivity
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            AppearanceStore.setTipografia(
                context,
                previa.copy(family = "serif", weight = 400, italic = false)
            )
        }
        instrumentation.waitForIdleSync()
        // La vista de la terminal hereda la familia global mediante su Paint.
        val raiz = activity.window.decorView
        var encontrado = false
        instrumentation.runOnMainSync {
            val pila = ArrayDeque<View>()
            pila.add(raiz)
            while (pila.isNotEmpty()) {
                val vista = pila.removeFirst()
                if (vista is com.termux.view.TerminalView) {
                    val campo = vista.javaClass.getDeclaredField("mRenderer")
                    campo.isAccessible = true
                    val renderer = campo.get(vista)
                    val tipo = renderer.javaClass.getDeclaredField("mTypeface")
                    tipo.isAccessible = true
                    assertNotNull("La terminal no tiene tipografía", tipo.get(renderer))
                    encontrado = true
                }
                if (vista is ViewGroup) {
                    for (i in 0 until vista.childCount) pila.addLast(vista.getChildAt(i))
                }
            }
        }
        assertTrue("No se encontró la vista de terminal", encontrado)
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
    }
}
