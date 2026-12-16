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
        EntornoPrueba.prepararUi()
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
        assertTrue("No se pudo marcar a Ana", pulsarCasillaDe("Ana"))
        val marcado = esperarTextos(6_000) {
            it.any { t -> t.contains("SELECCIONADOS: 1") }
        }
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
        val limpio = esperarTextos(6_000) {
            it.any { t -> t.contains("Ana", true) } &&
                it.any { t -> t.startsWith("CONTACTOS", true) }
        }
        assertTrue("Ana no reapareció al limpiar: $limpio",
            limpio.any { it.contains("Ana", true) })
        assertTrue("La casilla de Ana perdió su estado",
            casillaDe("Ana")?.isChecked == true)

        // Quitar la selección vuelve a cero y desmarca la casilla.
        assertTrue("No se pudo pulsar DESELECCIONAR TODOS",
            pulsarTexto("DESELECCIONAR TODOS"))
        val vacio = esperarTextos(6_000) {
            it.any { t -> t.contains("SELECCIONADOS: 0") }
        }
        assertTrue("El contador no volvió a cero: $vacio",
            vacio.any { it.contains("SELECCIONADOS: 0") })
        // La casilla se lee de un nodo fresco tras la recomposición,
        // esperando por condición: leerla en el mismo fotograma que
        // el contador devolvía el estado anterior en CI.
        val desmarcada = EntornoPrueba.esperarHasta(6_000) {
            casillaDe("Ana")?.isChecked == false
        }
        assertTrue(
            "La casilla de Ana sigue marcada\n${volcado()}",
            desmarcada
        )
        assertEquals("La casilla de Ana sigue marcada", false,
            casillaDe("Ana")?.isChecked)

        // Y la propia casilla marca y desmarca al pulsarla
        // directamente (segundo clic sobre el nodo checkable).
        assertTrue("No se pudo volver a marcar a Ana",
            pulsarCasillaDe("Ana"))
        val remarcado = esperarTextos(6_000) {
            it.any { t -> t.contains("SELECCIONADOS: 1") }
        }
        assertTrue("El contador no refleja el remarcado: $remarcado",
            remarcado.any { it.contains("SELECCIONADOS: 1") })
        assertTrue("No se pudo desmarcar a Ana desde su casilla",
            pulsarCasillaDe("Ana"))
        val desmarcado = esperarTextos(6_000) {
            it.any { t -> t.contains("SELECCIONADOS: 0") }
        }
        assertTrue("Desmarcar desde la casilla no volvió a cero: $desmarcado",
            desmarcado.any { it.contains("SELECCIONADOS: 0") })
        assertTrue(
            "La casilla de Ana sigue marcada tras el segundo clic\n" +
                volcado(),
            EntornoPrueba.esperarHasta(6_000) {
                casillaDe("Ana")?.isChecked == false
            }
        )
    }

    private fun abrirSelector(destinos: List<SoundStickerSendFlow.Destino>) {
        instrumentation.runOnMainSync {
            // Firma actual verificada en MainActivityControlador:
            // (Pack, SoundSticker, File, List<Destino>, String aviso).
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
        // El diálogo es una ventana propia; se espera por condición a
        // que sea la ventana activa con su título.
        EntornoPrueba.esperarHasta(10_000) {
            textosDeVentanaActiva().any { it.contains("ELEGIR DESTINATARIOS") }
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
            lineas.add("${n.className} t='${texto ?: ""}' d='${desc ?: ""}' b=$r c=${n.isClickable} k=${n.isCheckable} m=${n.isChecked}")
        }
        return lineas.joinToString("\n")
    }

    /**
     * Casilla de un destinatario. La fila NO es clickable: el único
     * nodo con OnClick que alterna la selección es el Checkbox
     * (onCheckedChange en MainDialogsUi.mostrarDestinos), y hay otra
     * casilla marcada por defecto encima (audio integrado Baileys).
     *
     * Emparejado por orden del árbol: en la jerarquía de
     * accesibilidad cada fila publica su Checkbox inmediatamente
     * antes que su etiqueta «NOMBRE\nJID», así que la casilla de Ana
     * es la checkable que precede a su etiqueta. El emparejado por
     * ancestro/solape anterior devolvía la casilla del modo nativo
     * (sigue marcada) tras DESELECCIONAR TODOS con el contador ya a
     * cero. Como cordura geométrica se exige que la casilla
     * precedente comparta fila con la etiqueta; si no, se cae al
     * solape vertical.
     */
    private fun casillaDe(nombre: String): AccessibilityNodeInfo? {
        val nodos = ArrayList<AccessibilityNodeInfo>()
        recorrer(instrumentation.uiAutomation.rootInActiveWindow) { nodos.add(it) }
        // La etiqueta de la fila es «NOMBRE\nJID»: se exige la arroba
        // del JID para no confundirla con el resumen «CHAT ANA».
        val indice = nodos.indexOfFirst {
            val texto = it.text?.toString() ?: ""
            texto.contains(nombre, true) && texto.contains("@") &&
                !it.isCheckable
        }
        if (indice < 0) return null
        val etiqueta = nodos[indice]
        fun limites(nodo: AccessibilityNodeInfo): android.graphics.Rect {
            val rect = android.graphics.Rect()
            nodo.getBoundsInScreen(rect)
            return rect
        }
        val fila = limites(etiqueta)
        val precedente = (indice - 1 downTo 0)
            .map { nodos[it] }
            .firstOrNull { it.isCheckable }
        if (precedente != null) {
            val rect = limites(precedente)
            val mismaFila = minOf(rect.bottom, fila.bottom) >
                maxOf(rect.top, fila.top) ||
                kotlin.math.abs(rect.centerY() - fila.centerY()) <=
                    maxOf(fila.height(), rect.height())
            if (mismaFila) return precedente
        }
        // Respaldo por solape vertical si el orden cambia.
        return nodos.filter { it.isCheckable }
            .filter { casilla ->
                val rect = limites(casilla)
                minOf(rect.bottom, fila.bottom) >
                    maxOf(rect.top, fila.top)
            }
            .minByOrNull { casilla ->
                kotlin.math.abs(
                    limites(casilla).centerY() - fila.centerY()
                )
            }
    }

    /**
     * Pulsa la casilla y verifica que alterna de verdad, con nodo
     * fresco en cada intento: primero la acción de clic del nodo
     * checkable (el Checkbox, único OnClick que alterna) y, si el
     * estado no cambia, un toque real en el centro de la casilla.
     */
    private fun pulsarCasillaDe(nombre: String): Boolean {
        val antes = casillaDe(nombre)?.isChecked ?: return false
        fun alterno(): Boolean = EntornoPrueba.esperarHasta(3_000) {
            casillaDe(nombre)?.isChecked == !antes
        }
        val casilla = casillaDe(nombre) ?: return false
        if (casilla.performAction(AccessibilityNodeInfo.ACTION_CLICK) &&
            alterno()
        ) {
            return true
        }
        // La acción de accesibilidad no alternó: toque real sobre el
        // centro de la casilla fresca.
        val fresca = casillaDe(nombre) ?: return false
        if (fresca.isChecked != antes) return true
        val rect = android.graphics.Rect()
        fresca.getBoundsInScreen(rect)
        if (rect.width() <= 0 || rect.height() <= 0) return false
        val ahora = android.os.SystemClock.uptimeMillis()
        val x = rect.centerX().toFloat()
        val y = rect.centerY().toFloat()
        val bajar = android.view.MotionEvent.obtain(
            ahora, ahora, android.view.MotionEvent.ACTION_DOWN, x, y, 0
        )
        val subir = android.view.MotionEvent.obtain(
            ahora, ahora + 80, android.view.MotionEvent.ACTION_UP, x, y, 0
        )
        val inyectado = try {
            instrumentation.uiAutomation.injectInputEvent(bajar, true) &&
                instrumentation.uiAutomation.injectInputEvent(subir, true)
        } finally {
            bajar.recycle()
            subir.recycle()
        }
        return inyectado && alterno()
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
