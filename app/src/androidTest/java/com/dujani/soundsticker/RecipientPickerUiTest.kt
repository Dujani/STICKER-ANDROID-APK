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
        assertTrue("No se pudo marcar a Ana\n${volcado()}", pulsarCasillaDe("Ana"))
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
        assertTrue("No se pudo volver a marcar a Ana\n${volcado()}",
            pulsarCasillaDe("Ana"))
        val remarcado = esperarTextos(6_000) {
            it.any { t -> t.contains("SELECCIONADOS: 1") }
        }
        assertTrue("El contador no refleja el remarcado: $remarcado",
            remarcado.any { it.contains("SELECCIONADOS: 1") })
        assertTrue(
            "No se pudo desmarcar a Ana desde su casilla\n${volcado()}",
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
     * Casilla de un destinatario. Estructura real de la fila en
     * MainDialogsUi.mostrarDestinos: Row { Checkbox; TextoEnvio(
     * "NOMBRE\nJID") }, sin fila clickable: el único nodo que alterna
     * la selección es el Checkbox. Encima, fuera de la LazyColumn,
     * hay otra casilla marcada por defecto (modo nativo, «Audio
     * integrado en el sticker (Baileys)»), que no debe confundirse
     * con la de ningún destinatario.
     *
     * Emparejado por fila: la etiqueta es el nodo de texto más corto
     * que contiene el nombre y la arroba del JID (un ancestro que
     * agregara textos de descendientes sería más largo y su índice
     * en el recorrido previo a la etiqueta emparejaba con la casilla
     * equivocada); la casilla es la checkable a la izquierda de la
     * etiqueta, con solape vertical con ella y el centro más cercano
     * al suyo. Eso excluye la del modo nativo, que está varias filas
     * por encima. Si los límites vinieran vacíos (fila recortada por
     * el scroll del diálogo), se cae a la checkable que precede a la
     * etiqueta en el recorrido del árbol.
     */
    private fun casillaDe(nombre: String): AccessibilityNodeInfo? {
        val nodos = ArrayList<AccessibilityNodeInfo>()
        recorrer(instrumentation.uiAutomation.rootInActiveWindow) { nodos.add(it) }
        val etiqueta = nodos
            .filter {
                val texto = it.text?.toString() ?: ""
                texto.contains(nombre, true) && texto.contains("@") &&
                    !it.isCheckable
            }
            .minByOrNull { it.text?.toString()?.length ?: Int.MAX_VALUE }
            ?: return null
        fun limites(nodo: AccessibilityNodeInfo): android.graphics.Rect {
            val rect = android.graphics.Rect()
            nodo.getBoundsInScreen(rect)
            return rect
        }
        val fila = limites(etiqueta)
        if (fila.width() > 0 && fila.height() > 0) {
            val deLaFila = nodos.filter { it.isCheckable }
                .filter { casilla ->
                    val rect = limites(casilla)
                    rect.width() > 0 && rect.height() > 0 &&
                        rect.centerX() < fila.left &&
                        minOf(rect.bottom, fila.bottom) >
                        maxOf(rect.top, fila.top)
                }
                .minByOrNull { casilla ->
                    kotlin.math.abs(
                        limites(casilla).centerY() - fila.centerY()
                    )
                }
            if (deLaFila != null) return deLaFila
        }
        // Respaldo por orden del árbol: la checkable que precede a la
        // etiqueta (en la fila, el Checkbox va antes que el texto).
        val indice = nodos.indexOf(etiqueta)
        if (indice <= 0) return null
        return (indice - 1 downTo 0)
            .map { nodos[it] }
            .firstOrNull { it.isCheckable }
    }

    /**
     * Pulsa la casilla y verifica que alterna de verdad, con nodo
     * fresco en cada intento: primero la acción de clic del nodo
     * checkable (el Checkbox, único OnClick que alterna) y solo si
     * el estado sigue sin cambiar tras verificarlo de nuevo, un toque
     * real en el centro de la casilla fresca y visible. El toque
     * inyectado sin esa verificación deshacía el marcado que la
     * acción de accesibilidad ya había hecho (doble alternancia) y
     * la prueba fallaba en el marcado inicial.
     */
    private fun pulsarCasillaDe(nombre: String): Boolean {
        val antes = casillaDe(nombre)?.isChecked ?: return false
        // La semántica ToggleableState de la casilla puede tardar en
        // refrescarse tras alternar (en CI el contador ya cambiaba y
        // isChecked seguía viejo; repetir el clic deshacía el
        // marcado). El contador SELECCIONADOS es la señal inmediata
        // de que la alternancia ocurrió: se acepta cualquiera de las
        // dos, y el estado de la casilla se sigue exigiendo en los
        // asserts del cuerpo de la prueba tras recomponer.
        fun contador(): Int? = textosDeVentanaActiva()
            .firstOrNull { it.startsWith("SELECCIONADOS:") }
            ?.removePrefix("SELECCIONADOS:")?.trim()
            ?.takeWhile { it.isDigit() }?.toIntOrNull()
        val contadorAntes = contador()
        val contadorEsperado = contadorAntes?.plus(if (antes) -1 else 1)
        fun alterno(): Boolean = EntornoPrueba.esperarHasta(8_000) {
            instrumentation.waitForIdleSync()
            casillaDe(nombre)?.isChecked == !antes ||
                (contadorEsperado != null && contador() == contadorEsperado)
        }
        // Un solo ACTION_CLICK: repetirlo con la semántica aún sin
        // refrescar deshacía el marcado (doble alternancia vista en
        // CI al volver a marcar tras DESELECCIONAR TODOS, con la
        // casilla ya desmarcada y el contador en 0). Si ese clic no
        // alterna en 8 s, queda el toque real de abajo, también una
        // sola vez y con el estado reverificado.
        val casilla = casillaDe(nombre) ?: return false
        if (casilla.performAction(AccessibilityNodeInfo.ACTION_CLICK) &&
            alterno()
        ) {
            return true
        }
        if (casillaDe(nombre)?.isChecked == !antes ||
            (contadorEsperado != null && contador() == contadorEsperado)
        ) {
            return true
        }
        // La acción de accesibilidad no alternó en dos intentos con
        // nodo fresco: toque real, solo con el estado aún sin cambiar
        // y la casilla entera dentro de la pantalla (un toque sobre
        // una casilla recortada por el scroll caería en otro control).
        val fresca = casillaDe(nombre) ?: return false
        if (fresca.isChecked != antes) return true
        val rect = android.graphics.Rect()
        fresca.getBoundsInScreen(rect)
        val pantalla = context.resources.displayMetrics
        if (rect.width() <= 0 || rect.height() <= 0 ||
            rect.left < 0 || rect.top < 0 ||
            rect.right > pantalla.widthPixels ||
            rect.bottom > pantalla.heightPixels
        ) {
            return false
        }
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
