package com.dujani.soundsticker

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.util.ArrayDeque
import java.util.Deque
import java.util.WeakHashMap

/**
 * Pila de retroceso para los diálogos/menús de la app.
 *
 * Antes, abrir un submenú cerraba el menú anterior y «CANCELAR» (o Atrás)
 * devolvía directamente a la interfaz principal, perdiendo el camino.
 * Ahora cada diálogo mostrado se apila sobre el anterior: CANCELAR, CERRAR,
 * la «×», tocar fuera y el botón Atrás del sistema retroceden UNA ventana,
 * reabriendo la anterior tal como estaba, paso a paso hasta el menú
 * principal. Solo cuando la pila queda vacía se llega a la interfaz
 * principal.
 *
 * Un diálogo cerrado por una acción (enviar, aplicar…) no resucita: si el
 * siguiente diálogo se abre mucho después, la pila vieja se descarta.
 *
 * Migrado a Kotlin en la fase 3 de Compose sin cambiar la API ni la
 * semántica: los diálogos clásicos siguen cableando sus botones
 * CANCELAR/CERRAR/× por texto y los diálogos Compose llaman a [atras]
 * desde sus propios botones con esas mismas etiquetas.
 */
object DialogNav {

    /** Ventana para considerar que un diálogo nuevo es hijo del anterior. */
    private const val VENTANA_HIJO_MS = 1500L

    private val PILAS = WeakHashMap<Activity, Deque<Dialog>>()
    private val CERRADO_EN = WeakHashMap<Dialog, Long>()
    private val AL_VOLVER = WeakHashMap<Dialog, Runnable>()

    private fun pila(activity: Activity): Deque<Dialog> =
        PILAS.getOrPut(activity) { ArrayDeque() }

    /**
     * Prepara un diálogo antes de mostrarlo: Atrás/tocar fuera retroceden
     * una ventana y los botones CANCELAR/CERRAR/× del contenido hacen lo
     * mismo en vez de cerrar todo hasta la interfaz principal.
     */
    @JvmStatic
    fun preparar(activity: Activity?, dialog: Dialog?, content: View?) {
        if (activity == null || dialog == null) return
        dialog.setOnCancelListener { atras(activity, dialog) }
        if (content != null) cablearBotonesAtras(activity, dialog, content)
    }

    /**
     * Igual que [preparar] para diálogos Compose: no hay TextView que
     * cablear; sus botones CANCELAR/CERRAR/× llaman a [atras] directamente
     * y Atrás/tocar fuera llegan por el OnCancelListener.
     */
    @JvmStatic
    fun prepararCompose(activity: Activity?, dialog: Dialog?) {
        if (activity == null || dialog == null) return
        dialog.setOnCancelListener { atras(activity, dialog) }
    }

    /** Registra el diálogo ya visible en la pila de su actividad. */
    @JvmStatic
    fun mostrado(activity: Activity?, dialog: Dialog?) {
        if (activity == null || dialog == null) return
        val pila = pila(activity)
        pila.remove(dialog)
        val ahora = System.currentTimeMillis()
        // Descarta padres viejos cerrados por una acción hace rato: un menú
        // abierto minutos después no debe «volver» a una ventana muerta.
        while (!pila.isEmpty()) {
            val padre = pila.peek()
            if (padre.isShowing) break
            val cerrado = CERRADO_EN[padre]
            // Sin marca de cierre el detach aún no llegó: se acaba de
            // cerrar para abrir este hijo, así que es padre legítimo.
            if (cerrado == null || ahora - cerrado <= VENTANA_HIJO_MS) break
            pila.pop()
        }
        pila.push(dialog)
        val decor = dialog.window?.decorView
        if (decor != null && decor.tag == null) {
            decor.tag = true
            decor.addOnAttachStateChangeListener(
                object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                    }

                    override fun onViewDetachedFromWindow(v: View) {
                        CERRADO_EN[dialog] = System.currentTimeMillis()
                    }
                }
            )
        }
    }

    /**
     * Acción que se ejecuta cuando se vuelve a este diálogo desde un hijo
     * (p. ej. repintar una lista cuyos valores cambiaron en el submenú).
     */
    @JvmStatic
    fun alVolver(dialog: Dialog?, accion: Runnable?) {
        if (dialog != null && accion != null) AL_VOLVER[dialog] = accion
    }

    /** Retrocede una ventana: cierra este diálogo y reabre el anterior. */
    @JvmStatic
    fun atras(activity: Activity?, dialog: Dialog?) {
        if (activity == null || dialog == null) return
        val pila = pila(activity)
        pila.remove(dialog)
        try {
            dialog.dismiss()
        } catch (ignored: RuntimeException) {
        }
        val padre = pila.peek() ?: return
        if (activity.isFinishing || activity.isDestroyed) {
            pila.clear()
            return
        }
        try {
            if (!padre.isShowing) padre.show()
        } catch (ignored: RuntimeException) {
            pila.remove(padre)
            return
        }
        val refresco = AL_VOLVER[padre]
        if (refresco != null) {
            try {
                refresco.run()
            } catch (ignored: RuntimeException) {
            }
        }
    }

    /**
     * Retira un diálogo de la pila sin reabrir nada: es para ventanas
     * transitorias (p. ej. «PREPARANDO ENCUADRE») que se descartan al
     * abrir la ventana real. Sin esto quedaban como padre en la pila y
     * al retroceder desde el editor sin aplicar, [atras] las reabría ya
     * terminadas, pegadas en pantalla hasta pulsar su CANCELAR.
     */
    @JvmStatic
    fun olvidar(activity: Activity?, dialog: Dialog?) {
        if (activity == null || dialog == null) return
        pila(activity).remove(dialog)
        AL_VOLVER.remove(dialog)
    }

    /** Cierra toda la pila de diálogos de la actividad (salida completa). */
    @JvmStatic
    fun cerrarTodo(activity: Activity?) {
        if (activity == null) return
        val pila = PILAS.remove(activity) ?: return
        for (dialog in pila) {
            try {
                dialog.dismiss()
            } catch (ignored: RuntimeException) {
            }
        }
    }

    private fun cablearBotonesAtras(activity: Activity, dialog: Dialog, view: View) {
        if (view is TextView) {
            val texto = view.text
            if (texto != null) {
                val limpio = texto.toString().trim()
                if (limpio == "CANCELAR" || limpio == "CERRAR" || limpio == "×") {
                    view.setOnClickListener { atras(activity, dialog) }
                    return
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                cablearBotonesAtras(activity, dialog, view.getChildAt(i))
            }
        }
    }
}
