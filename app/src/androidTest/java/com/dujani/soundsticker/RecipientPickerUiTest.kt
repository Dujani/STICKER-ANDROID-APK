package com.dujani.soundsticker

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Selector único de destinatarios sobre la pantalla real.
 *
 * Comprueba lo que el backend ya no puede demostrar: que la interfaz muestra
 * contactos y grupos juntos, busca, marca casillas, actualiza el contador y
 * permite quitar la selección. No pulsa «ENVIAR A SELECCIONADOS»: esta prueba
 * no habla con WhatsApp ni envía mensajes reales.
 */
@RunWith(AndroidJUnit4::class)
class RecipientPickerUiTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var activity: MainActivity

    @Before
    fun abrirPrincipal() {
        activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After
    fun cerrar() {
        // Cierra el diálogo antes de terminar la actividad para no dejar una
        // ventana huérfana que interfiera con la siguiente prueba.
        pulsarTexto("CANCELAR")
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            if (!activity.isFinishing) activity.finish()
        }
        instrumentation.waitForIdleSync()
    }

    @Test
    fun selectorCombinaContactosYGruposConBusquedaYResumen() {
        val destinos = listOf(
            SoundStickerSendFlow.Destino(
                "5215511112222@s.whatsapp.net", "Ana", false,
                "individual", "5215511112222"
            ),
            SoundStickerSendFlow.Destino(
                "5215533334444@s.whatsapp.net", "Luis", false,
                "individual", "5215533334444"
            ),
            SoundStickerSendFlow.Destino(
                "120363000000000000@g.us", "Familia", true, "grupo"
            )
        )
        abrirSelector(destinos)

        val inicial = textosDeVentanaActiva()
        assertTrue("No apareció el selector: $inicial\n${volcado()}",
            inicial.any { it.contains("ELEGIR DESTINATARIOS") })
        assertTrue("No hay sección de contactos: $inicial",
            inicial.any { it.startsWith("CONTACTOS", true) && it.contains("2") })
        assertTrue("No hay sección de grupos: $inicial",
            inicial.any { it.startsWith("GRUPOS", true) && it.contains("1") })
        assertTrue("No aparece el contacto Ana: $inicial\n${volcado()}",
            inicial.any { it.contains("Ana", true) })
        assertTrue("No aparece el grupo Familia: $inicial",
            inicial.any { it.contains("Familia", true) })
        assertTrue("El contador no empieza en cero: $inicial",
            inicial.any { it.contains("SELECCIONADOS: 0") })
        assertTrue("Falta quitar selección: $inicial",
            inicial.any { it.equals("DESELECCIONAR TODOS", true) })
        assertTrue("Falta el botón de envío: $inicial",
            inicial.any { it.equals("ENVIAR A SELECCIONADOS", true) })

        // Marcar a Ana actualiza el contador y el resumen individual.
        assertTrue("No se pudo marcar a Ana",
            pulsarNodo { it.isCheckable && it.text?.toString()?.contains("Ana", true) == true })
        instrumentation.waitForIdleSync()
        val marcado = textosDeVentanaActiva()
        assertTrue("El contador no refleja la selección: $marcado",
            marcado.any { it.contains("SELECCIONADOS: 1") })
        assertTrue("El resumen no identifica el chat: $marcado",
            marcado.any { it.contains("CHAT", true) && it.contains("Ana", true) })

        // La búsqueda filtra por nombre y conserva lo ya seleccionado.
        assertTrue("No se encontró el buscador",
            escribirEnBuscador("Familia"))
        // La lista se filtra en el siguiente frame de Compose: se espera al
        // estado final en lugar de leer una instantánea intermedia.
        val filtrado = esperarTextos(6_000) {
            it.any { t -> t.contains("Familia", true) } &&
                it.none { t -> t.startsWith("CONTACTOS", true) }
        }
        assertTrue("La búsqueda no mostró el grupo: $filtrado",
            filtrado.any { it.contains("Familia", true) })
        assertFalse("La búsqueda no ocultó la sección de contactos: $filtrado",
            filtrado.any { it.startsWith("CONTACTOS", true) })
        assertTrue("La selección se perdió al buscar: $filtrado",
            filtrado.any { it.contains("SELECCIONADOS: 1") })

        // Al limpiar la búsqueda, Ana sigue marcada.
        assertTrue("No se pudo limpiar la búsqueda",
            escribirEnBuscador(""))
        instrumentation.waitForIdleSync()
        val limpio = textosDeVentanaActiva()
        assertTrue("Ana no reapareció al limpiar: $limpio",
            limpio.any { it.contains("Ana", true) })
        assertTrue("La casilla de Ana perdió su estado",
            nodo { it.isCheckable && it.text?.toString()?.contains("Ana", true) == true }
                ?.isChecked == true)

        // Quitar la selección vuelve a cero y desmarca la casilla.
        assertTrue("No se pudo pulsar DESELECCIONAR TODOS",
            pulsarTexto("DESELECCIONAR TODOS"))
        instrumentation.waitForIdleSync()
        val vacio = textosDeVentanaActiva()
        assertTrue("El contador no volvió a cero: $vacio",
            vacio.any { it.contains("SELECCIONADOS: 0") })
        assertEquals("La casilla de Ana sigue marcada", false,
            nodo { it.isCheckable && it.text?.toString()?.contains("Ana", true) == true }
                ?.isChecked)
    }

    private fun abrirSelector(destinos: List<SoundStickerSendFlow.Destino>) {
        instrumentation.runOnMainSync {
            val metodo = MainActivityControlador::class.java.getDeclaredMethod(
                "showDestinosWhatsApp",
                StickerPackBuilder.Pack::class.java,
                SoundStickerWriter.SoundSticker::class.java,
                File::class.java,
                java.util.List::class.java,
                String::class.java
            )
            metodo.isAccessible = true
            // El selector solo usa pack/sound/media al pulsar enviar o
            // compartir; esta prueba verifica la pantalla y no envía nada.
            metodo.invoke(activity, null, null, null, destinos, null)
        }
        instrumentation.waitForIdleSync()
        // El diálogo es una ventana propia; se espera a que reciba el foco.
        val limite = System.currentTimeMillis() + 4_000
        while (System.currentTimeMillis() < limite) {
            if (textosDeVentanaActiva().any { it.contains("ELEGIR DESTINATARIOS") }) return
            Thread.sleep(80)
            instrumentation.waitForIdleSync()
        }
    }

    private fun esperarTextos(
        limiteMs: Long,
        condicion: (List<String>) -> Boolean
    ): List<String> {
        val fin = System.currentTimeMillis() + limiteMs
        var textos = textosDeVentanaActiva()
        while (System.currentTimeMillis() < fin && !condicion(textos)) {
            Thread.sleep(150)
            instrumentation.waitForIdleSync()
            textos = textosDeVentanaActiva()
        }
        return textos
    }

    private fun textosDeVentanaActiva(): List<String> {
        val lista = ArrayList<String>()
        recorrer(instrumentation.uiAutomation.rootInActiveWindow) {
            it.text?.toString()?.takeIf { texto -> texto.isNotBlank() }?.let(lista::add)
        }
        return lista
    }

    private fun nodo(condicion: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        var encontrado: AccessibilityNodeInfo? = null
        recorrer(instrumentation.uiAutomation.rootInActiveWindow) {
            if (encontrado == null && condicion(it)) encontrado = it
        }
        return encontrado
    }

    private fun volcado(): String {
        val lineas = ArrayList<String>()
        recorrer(instrumentation.uiAutomation.rootInActiveWindow) { n ->
            val texto = n.text?.toString()?.replace("\n", " ")
            val desc = n.contentDescription?.toString()?.replace("\n", " ")
            val r = android.graphics.Rect()
            n.getBoundsInScreen(r)
            lineas.add("${n.className} t='${texto ?: ""}' d='${desc ?: ""}' b=$r c=${n.isClickable} k=${n.isCheckable}")
        }
        return lineas.joinToString("\n")
    }

    private fun pulsarNodo(condicion: (AccessibilityNodeInfo) -> Boolean): Boolean {
        val nodo = nodo(condicion) ?: return false
        var clickable: AccessibilityNodeInfo? = nodo
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        return (clickable ?: nodo).performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun pulsarTexto(texto: String): Boolean =
        pulsarNodo { it.text?.toString()?.trim()?.equals(texto, true) == true }

    private fun escribirEnBuscador(texto: String): Boolean {
        val campo = nodo {
            it.className?.toString() == "android.widget.EditText"
        } ?: return false
        campo.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val argumentos = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                texto
            )
        }
        return campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, argumentos)
    }

    private fun recorrer(
        nodo: AccessibilityNodeInfo?,
        accion: (AccessibilityNodeInfo) -> Unit
    ) {
        if (nodo == null) return
        accion(nodo)
        for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i), accion)
    }
}
