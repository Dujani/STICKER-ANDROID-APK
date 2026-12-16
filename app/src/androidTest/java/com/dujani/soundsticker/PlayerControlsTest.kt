package com.dujani.soundsticker

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * La fila «« -5 S · ▶ REPRODUCIR · +5 S »» de ENTREGA debe ser única,
 * uniforme y equidistante, con pausa/reanudación en el mismo botón
 * (sin un PAUSAR separado). Desde la migración a Compose (2.65.41) los
 * controles se buscan por el árbol de accesibilidad, con las mismas
 * aserciones de geometría sobre el nodo pulsable de cada etiqueta.
 */
@RunWith(AndroidJUnit4::class)
class PlayerControlsTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun limitesPulsable(etiqueta: String): Rect? {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow
            ?: return null
        fun buscar(nodo: AccessibilityNodeInfo?): Rect? {
            if (nodo == null) return null
            if (nodo.text?.toString()?.trim()
                    ?.equals(etiqueta, true) == true
            ) {
                var pulsable: AccessibilityNodeInfo? = nodo
                while (pulsable != null && !pulsable.isClickable) {
                    pulsable = pulsable.parent
                }
                if (pulsable != null) {
                    val rect = Rect()
                    pulsable.getBoundsInScreen(rect)
                    return rect
                }
            }
            for (i in 0 until nodo.childCount) {
                buscar(nodo.getChild(i))?.let { return it }
            }
            return null
        }
        return buscar(raiz)
    }

    private fun textosVentana(): List<String> {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow
            ?: return emptyList()
        val textos = ArrayList<String>()
        fun recorrer(nodo: AccessibilityNodeInfo?) {
            if (nodo == null) return
            nodo.text?.toString()?.let { textos.add(it) }
            for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
        }
        recorrer(raiz)
        return textos
    }

    @Test
    fun losTresControlesCompartenFilaAnchoYSeparacion() {
        // Español, permiso concedido y sin diálogo tapando la pantalla:
        // con clearPackageData el diálogo de notificaciones en inglés
        // era la ventana activa y los controles no aparecían.
        EntornoPrueba.prepararUi()
        ActivityScenario.launch(MainActivity::class.java).use {
            // Espera por condición a que la fila de ENTREGA exista en el
            // árbol de accesibilidad, sin depender de un idle que una
            // animación puede impedir.
            val aparecieron = EntornoPrueba.esperarHasta(20_000) {
                limitesPulsable("« -5 S") != null &&
                    limitesPulsable("▶ REPRODUCIR") != null &&
                    limitesPulsable("+5 S »") != null
            }
            assertTrue(
                "No aparecieron los controles de ENTREGA: ${textosVentana()}",
                aparecieron
            )
            val atras = limitesPulsable("« -5 S")
            val reproducir = limitesPulsable("▶ REPRODUCIR")
            val adelante = limitesPulsable("+5 S »")
            assertNotNull("Falta «« -5 S»", atras)
            assertNotNull("Falta «▶ REPRODUCIR»", reproducir)
            assertNotNull("Falta «+5 S »»", adelante)
            val controles = listOf(atras!!, reproducir!!, adelante!!)

            // Misma fila: mismo borde superior y mismo alto.
            val altos = controles.map { it.height() }
            assertTrue("altos=$altos", altos.max() - altos.min() <= 2)
            val tops = controles.map { it.top }
            assertTrue("tops=$tops", tops.max() - tops.min() <= 2)

            // Mismo ancho y separación simétrica entre los tres.
            val anchos = controles.map { it.width() }
            assertTrue("anchos=$anchos", anchos.max() - anchos.min() <= 2)
            val hueco1 = reproducir.left - atras.right
            val hueco2 = adelante.left - reproducir.right
            assertTrue("huecos=$hueco1,$hueco2",
                hueco1 > 0 && abs(hueco1 - hueco2) <= 2)

            // Pausa/reanudación viven en el mismo botón: no hay PAUSAR.
            val textos = textosVentana().map { it.trim().uppercase() }
            assertTrue("PAUSAR debe seguir retirado: $textos",
                textos.none { it.contains("PAUSAR") })
            // Sin leyendas de fotograma/encuadre bajo el vídeo de
            // ENTREGA; REPETIR sigue en su sitio.
            assertTrue("Sobra la leyenda del fotograma: $textos",
                textos.none { it.startsWith("FOTOGRAMA ELEGIDO") })
            // El interruptor se renombró a «REPETIR VÍDEO» (sin CORTO).
            assertTrue("Falta REPETIR VÍDEO: $textos",
                textos.contains("REPETIR VÍDEO"))
            assertTrue("Sobra el nombre antiguo REPETIR VÍDEO CORTO: $textos",
                textos.none { it.contains("REPETIR VÍDEO CORTO") })
            assertEquals(3, controles.size)
        }
    }
}
