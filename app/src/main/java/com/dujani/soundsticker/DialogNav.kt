/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.ref.WeakReference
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

    // Referencias débiles (82): la pila nunca retiene actividades ni
    // diálogos muertos (antes el valor referenciaba la clave débil).
    private val PILAS = WeakHashMap<Activity, Deque<WeakReference<Dialog>>>()
    private val CERRADO_EN = WeakHashMap<Dialog, Long>()
    private val AL_VOLVER = WeakHashMap<Dialog, Runnable>()
    private const val MAX_PILA = 32

    private fun pila(activity: Activity): Deque<WeakReference<Dialog>> =
        PILAS.getOrPut(activity) { ArrayDeque() }

    private fun limpiar(pila: Deque<WeakReference<Dialog>>) {
        pila.removeAll { it.get() == null }
    }

    private fun quitar(pila: Deque<WeakReference<Dialog>>, dialog: Dialog) {
        pila.removeAll { it.get() == null || it.get() === dialog }
    }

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
        if (activity.isFinishing || activity.isDestroyed) return
        synchronized(PILAS) {
            val pila = pila(activity)
            quitar(pila, dialog)
            val ahora = System.currentTimeMillis()
            // Descarta padres viejos cerrados por una acción hace rato: un
            // menú abierto minutos después no debe «volver» a una ventana
            // muerta ni resucitarla.
            while (!pila.isEmpty()) {
                val padre = pila.peek()?.get()
                if (padre == null) {
                    pila.pop()
                    continue
                }
                if (padre.isShowing) break
                val cerrado = CERRADO_EN[padre]
                if (cerrado == null || ahora - cerrado <= VENTANA_HIJO_MS) break
                pila.pop()
                AL_VOLVER.remove(padre)
                CERRADO_EN.remove(padre)
            }
            pila.push(WeakReference(dialog))
            while (pila.size > MAX_PILA) pila.removeLast()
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
        synchronized(PILAS) {
            val pila = pila(activity)
            quitar(pila, dialog)
            AL_VOLVER.remove(dialog)
            try {
                dialog.dismiss()
            } catch (ignored: RuntimeException) {
            }
            if (activity.isFinishing || activity.isDestroyed) {
                pila.clear()
                return
            }
            // Si reabrir el padre falla no se pierde el camino (82): se
            // prueba con el siguiente ancestro vivo.
            while (!pila.isEmpty()) {
                val padre = pila.peek()?.get()
                if (padre == null) {
                    pila.pop()
                    continue
                }
                try {
                    if (!padre.isShowing) padre.show()
                } catch (ignored: RuntimeException) {
                    pila.pop()
                    AL_VOLVER.remove(padre)
                    continue
                }
                val refresco = AL_VOLVER[padre]
                if (refresco != null) {
                    try {
                        refresco.run()
                    } catch (ignored: RuntimeException) {
                    }
                }
                return
            }
        }
    }

    /**
     * Cierre definitivo por acción (82): sale de la pila y se cierra sin
     * que un hijo posterior lo resucite al retroceder.
     */
    @JvmStatic
    fun cerrarSinVolver(activity: Activity?, dialog: Dialog?) {
        if (activity == null || dialog == null) return
        olvidar(activity, dialog)
        try {
            dialog.dismiss()
        } catch (ignored: RuntimeException) {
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
        synchronized(PILAS) {
            quitar(pila(activity), dialog)
            AL_VOLVER.remove(dialog)
            CERRADO_EN.remove(dialog)
        }
    }

    /** Cierra toda la pila de diálogos de la actividad (salida completa). */
    @JvmStatic
    fun cerrarTodo(activity: Activity?) {
        if (activity == null) return
        val pila = synchronized(PILAS) { PILAS.remove(activity) } ?: return
        for (ref in pila) {
            val dialog = ref.get() ?: continue
            AL_VOLVER.remove(dialog)
            CERRADO_EN.remove(dialog)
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
