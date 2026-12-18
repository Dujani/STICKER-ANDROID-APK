/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

    // Mínimo entre comprobaciones para no duplicar onCreate+onResume;
    // la petición condicional ETag/304 no consume el límite de GitHub.
    private const val INTERVALO_MINIMO_MS = 5_000L
    private const val INTERVALO_PERIODICO_MS = 60_000L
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
    @Volatile private var dialogoVisibleDesde = 0L
    // Un diálogo real no vive más que esto sin cerrarse; pasado el
    // plazo el candado se considera pegado (actividad destruida sin
    // aviso de cierre) y deja de bloquear VER Y DESCARGAR en silencio.
    const val CADUCIDAD_DIALOGO_MS = 120_000L
    private val manejador by lazy { Handler(Looper.getMainLooper()) }
    private var actividadesIniciadas = 0
    private var actividadPeriodica: Activity? = null

    /**
     * «AHORA NO» solo vale para esta apertura: cuando la app vuelve de
     * segundo plano (aunque el proceso siga vivo) es una apertura nueva
     * y el aviso vuelve a mostrarse si la actualización sigue ahí.
     * Antes la marca vivía todo el proceso y reabrir no avisaba.
     */
    fun iniciar(aplicacion: Application) {
        aplicacion.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    if (actividadesIniciadas == 0) {
                        versionMostrada = null
                    }
                    actividadesIniciadas++
                }

                override fun onActivityStopped(activity: Activity) {
                    actividadesIniciadas =
                        (actividadesIniciadas - 1).coerceAtLeast(0)
                    // Sin actividades visibles no puede quedar un diálogo
                    // de actualización abierto: soltar el candado para que
                    // no bloquee el botón al volver (fallo mudo 2.65.137).
                    if (actividadesIniciadas == 0) dialogoCerrado()
                }

                override fun onActivityCreated(
                    activity: Activity, estado: Bundle?
                ) = Unit

                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity, estado: Bundle
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) {
                    if (actividadPeriodica === activity) {
                        actividadPeriodica = null
                        manejador.removeCallbacksAndMessages(null)
                    }
                }
            }
        )
    }


    /** Reserva la única ventana; un candado caducado no bloquea. */
    fun intentarMarcarDialogoVisible(
        ahora: Long = System.currentTimeMillis()
    ): Boolean {
        if (dialogoVisible.get() &&
            ahora - dialogoVisibleDesde > CADUCIDAD_DIALOGO_MS
        ) dialogoVisible.set(false)
        val ok = dialogoVisible.compareAndSet(false, true)
        if (ok) dialogoVisibleDesde = ahora
        return ok
    }

    /**
     * Pulsación expresa de VER Y DESCARGAR: el usuario pide la ventana
     * ahora; un candado anterior sin ventana real no puede dejar el
     * botón mudo. Reserva siempre y devuelve true.
     */
    fun forzarDialogoVisible(
        ahora: Long = System.currentTimeMillis()
    ): Boolean {
        dialogoVisible.set(true)
        dialogoVisibleDesde = ahora
        return true
    }

    fun dialogoCerrado() {
        dialogoVisible.set(false)
        dialogoVisibleDesde = 0L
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
        programarPeriodica(activity)
        val ahora = System.currentTimeMillis()
        // Al abrir o volver a esta pantalla se comprueba en cuanto:
        // la espera por errores anteriores ya no deja la detección
        // muda justo cuando el usuario abre la app.
        if (!Actualizaciones.debeComprobar(
                ahora, ultimaComprobacion, proximaComprobacion,
                forzar = true, enCurso = comprobando.get()
            )
        ) return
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
     * Con la app abierta en cualquier pantalla se vuelve a comprobar
     * cada minuto: una versión subida mientras se usa la app aparece
     * sola, sin reiniciar ni cambiar de pantalla. Sin foco de ventana
     * (segundo plano u otra pantalla delante) no se consulta la red.
     */
    private fun programarPeriodica(activity: Activity) {
        if (actividadPeriodica === activity) return
        actividadPeriodica = activity
        manejador.removeCallbacksAndMessages(null)
        val tarea = object : Runnable {
            override fun run() {
                if (actividadPeriodica !== activity ||
                    activity.isFinishing || activity.isDestroyed
                ) return
                if (activity.hasWindowFocus() &&
                    !dialogoVisible.get()
                ) {
                    val conocida = infoConocida
                    if (conocida != null &&
                        !yaMostrada(conocida.version)
                    ) {
                        mostrarSiProcede(activity, conocida)
                    } else {
                        // Aunque ya se avisara de una versión, se sigue
                        // comprobando: puede subirse otra más nueva con
                        // la app abierta y debe aparecer también.
                        alReanudar(activity)
                    }
                }
                manejador.postDelayed(this, INTERVALO_PERIODICO_MS)
            }
        }
        manejador.postDelayed(tarea, INTERVALO_PERIODICO_MS)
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
