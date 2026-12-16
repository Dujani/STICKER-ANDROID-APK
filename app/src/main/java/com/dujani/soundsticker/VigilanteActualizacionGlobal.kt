/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Activity
import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Vigilante global de actualizaciones (Fase 1).
 *
 * La ventana «actualización disponible» es una sola en toda la app
 * ([AyudaModoActualizacionCompose.ContenidoDialogoActualizacion]) y
 * aparece en cualquier pantalla —principal, Información/Dashboard,
 * Temas, terminal, archivos, diagnóstico, buscador, fuente/duración,
 * MP4 y depuración— siempre que exista realmente una actualización
 * estable más nueva, sin excepción y sin duplicar ventanas:
 *
 * · una sola ventana visible a la vez en todo el proceso;
 * · una sola vez por versión y apertura de la app (si se cierra con la
 *   «×» no reaparece en esta apertura; «AHORA NO» se recuerda por
 *   versión en preferencias, como hasta ahora);
 * · detectar y anunciar también en OFFLINE (solo lectura y diálogo);
 * · detectar y avisar no descarga ni instala nada: solo si el usuario
 *   pulsa DESCARGAR E INSTALAR, con progreso 0–100 en el diálogo y
 *   cancelación real al cerrar.
 *
 * La pantalla principal conserva su banner y su comprobación; este
 * vigilante cubre el resto de actividades y comparte con ella el
 * registro de versión ya mostrada para no repetir el aviso al cambiar
 * de pantalla.
 */
object VigilanteActualizacionGlobal {

    const val PREFS = "sound_sticker"
    const val PREF_DESCARTADA = "actualizacion_descartada"

    private const val INTERVALO_MS = 15_000L
    private const val ESPERA_ERROR_MS = 60_000L

    @Volatile
    private var versionMostrada: String? = null

    @Volatile
    private var infoConocida: Actualizaciones.Info? = null

    @Volatile
    private var ultimaComprobacion = 0L

    @Volatile
    private var proximaComprobacion = 0L

    private val comprobando = AtomicBoolean(false)
    private val dialogoVisible = AtomicBoolean(false)

    /** Reserva la única ventana de actualización; false si ya hay una. */
    fun intentarMarcarDialogoVisible(): Boolean =
        dialogoVisible.compareAndSet(false, true)

    fun dialogoCerrado() {
        dialogoVisible.set(false)
    }

    fun hayDialogoVisible(): Boolean = dialogoVisible.get()

    fun marcarMostrada(version: String) {
        versionMostrada = version
    }

    fun yaMostrada(version: String): Boolean = versionMostrada == version

    fun registrarInfo(info: Actualizaciones.Info?) {
        infoConocida = info
    }

    fun marcarDescartada(version: String) {
        if (infoConocida?.version == version) infoConocida = null
        versionMostrada = version
    }

    fun versionDescartada(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PREF_DESCARTADA, "") ?: ""

    /**
     * Llamar desde `onResume` de cada actividad (excepto la principal,
     * que ya comprueba y pinta su banner). Si ya se conoce una
     * actualización pendiente se muestra al instante en esta pantalla;
     * si no, se comprueba en segundo plano con freno entre consultas.
     */
    fun alReanudar(activity: Activity) {
        if (activity is MainActivityControlador) return
        if (dialogoVisible.get()) return
        infoConocida?.let { info ->
            if (mostrarSiProcede(activity, info)) return
            // Ya mostrada en esta apertura: no insistir en cada
            // pantalla. «AHORA NO» no se persiste: al reabrir la app
            // el aviso vuelve si la actualización sigue existiendo.
            if (yaMostrada(info.version)) {
                return
            }
        }
        val ahora = System.currentTimeMillis()
        if (ahora < proximaComprobacion) return
        if (ahora - ultimaComprobacion < INTERVALO_MS) return
        if (!comprobando.compareAndSet(false, true)) return
        ultimaComprobacion = ahora
        Thread({
            try {
                val info = Actualizaciones.comprobarBloqueante(activity)
                registrarInfo(info)
                if (info != null) {
                    activity.runOnUiThread {
                        mostrarSiProcede(activity, info)
                    }
                }
            } catch (_: Exception) {
                // Sin red no se inventa una actualización ni se afirma
                // que la app esté al día: se reintenta más tarde.
                proximaComprobacion =
                    System.currentTimeMillis() + ESPERA_ERROR_MS
            } finally {
                comprobando.set(false)
            }
        }, "vigilante-actualizacion").start()
    }

    /**
     * Muestra la ventana compartida si procede. Solo se marca como
     * mostrada si quedó realmente visible, para que un intento fallido
     * en una transición no queme el aviso.
     */
    fun mostrarSiProcede(
        activity: Activity,
        info: Actualizaciones.Info
    ): Boolean {
        if (yaMostrada(info.version)) return false
        if (activity.isFinishing || activity.isDestroyed) return false
        val mostrado =
            AyudaModoActualizacionCompose.mostrarActualizacionInfo(
                activity, info
            )
        if (mostrado) marcarMostrada(info.version)
        return mostrado
    }
}
