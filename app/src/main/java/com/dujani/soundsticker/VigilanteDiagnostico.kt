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
import android.os.SystemClock
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Vigilante permanente del centro de diagnóstico.
 *
 * - Excepciones no controladas: se registran como evento con stack
 *   pertinente antes de delegar en el manejador anterior (nunca se
 *   traga el fallo ni se finge que la app siguió viva).
 * - Latido: un hilo daemon escribe la marca de vida cada 15 s.
 * - ANR: sonda del hilo principal; si la app está en primer plano y el
 *   hilo principal no responde en 6 s, se registra una anomalía real
 *   (con enfriamiento de 10 min para no inundar el historial).
 */
object VigilanteDiagnostico {

    private val iniciado = AtomicBoolean(false)
    private val actividadesVisibles = AtomicInteger(0)
    private val ultimoLatidoPrincipal = AtomicLong(SystemClock.elapsedRealtime())
    private val ultimoAvisoAnr = AtomicLong(0L)
    @Volatile private var arranqueProcesoMs: Long = 0L

    fun iniciar(context: Context) {
        if (!iniciado.compareAndSet(false, true)) return
        val app = context.applicationContext
        arranqueProcesoMs = System.currentTimeMillis()
        instalarCapturaExcepciones(app)
        registrarPrimerPlano(app)
        iniciarLatido(app)
        // Recuperación automática segura al arrancar: temporales propios
        // viejos, con respaldo y anti-ciclos. El latido obsoleto se
        // reconcilia tras el diagnóstico para conservar su evidencia.
        Thread({
            runCatchingSeguro {
                RecuperacionAutonoma.ejecutarSeguras(app, incluirLatido = false)
            }
        }, "recuperacion-automatica").apply { isDaemon = true; start() }
    }

    fun arranqueProceso(): Long = arranqueProcesoMs

    fun latidoPrincipalEdadMs(): Long =
        SystemClock.elapsedRealtime() - ultimoLatidoPrincipal.get()

    fun enPrimerPlano(): Boolean = actividadesVisibles.get() > 0

    private fun instalarCapturaExcepciones(context: Context) {
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { hilo, error ->
            runCatchingSeguro {
                AlmacenDiagnostico.registrarEvento(
                    context,
                    MotorDiagnostico.evento(
                        context = context,
                        apartadoId = "excepciones",
                        codigo = "EXCEPCION_NO_CONTROLADA",
                        tipo = TipoHallazgo.ERROR_OPERATIVO,
                        gravedad = GravedadDiagnostico.CRITICO,
                        problema = "Excepción no controlada en el hilo ${hilo.name}",
                        descripcion = "El proceso terminó por " +
                            "${error.javaClass.name}: ${error.message ?: "sin mensaje"}",
                        causaProbable = "Hipótesis: defecto del código en la ruta " +
                            "que se estaba ejecutando; el stack indica el punto exacto.",
                        consecuencias = "La app se cierra; el trabajo en curso puede perderse.",
                        componente = hilo.name,
                        recomendacion = "Repite la acción tras actualizar; si se " +
                            "reproduce, el registro técnico identifica el módulo.",
                        evidencia = "${error.javaClass.name}: ${error.message ?: ""}",
                        verificaciones = "Captura instalada en Application; " +
                            "delegación al manejador anterior conservada.",
                        excepcion = error.javaClass.name,
                        stack = error.stackTrace.take(12)
                            .joinToString("\n") { "  at $it" }
                    )
                )
            }
            if (anterior != null) {
                anterior.uncaughtException(hilo, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    private fun registrarPrimerPlano(context: Context) {
        val aplicacion = context as? Application ?: return
        aplicacion.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    actividadesVisibles.incrementAndGet()
                }
                override fun onActivityStopped(activity: Activity) {
                    actividadesVisibles.decrementAndGet()
                }
                override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        )
    }

    private fun iniciarLatido(context: Context) {
        val principal = Handler(Looper.getMainLooper())
        Thread({
            var ciclo = 0
            while (true) {
                runCatchingSeguro {
                    ciclo++
                    // Latido solo útil: en primer plano cada ciclo;
                    // en segundo plano, uno de cada cuatro (~60 s).
                    if (enPrimerPlano() || ciclo % 4 == 0) {
                        AlmacenDiagnostico.escribirLatido(
                            context, System.currentTimeMillis(),
                            arranqueProcesoMs
                        )
                    }
                    // Sonda del hilo principal: si no ejecuta en 6 s con la
                    // app visible, hay un bloqueo real tipo ANR.
                    val antes = ultimoLatidoPrincipal.get()
                    principal.post {
                        ultimoLatidoPrincipal.set(SystemClock.elapsedRealtime())
                    }
                    Thread.sleep(6_000)
                    val edad = SystemClock.elapsedRealtime() -
                        ultimoLatidoPrincipal.get()
                    val ahora = System.currentTimeMillis()
                    if (enPrimerPlano() && edad > 6_000 &&
                        ultimoLatidoPrincipal.get() == antes &&
                        ahora - ultimoAvisoAnr.get() > 10 * 60_000L
                    ) {
                        ultimoAvisoAnr.set(ahora)
                        AlmacenDiagnostico.registrarEvento(
                            context,
                            MotorDiagnostico.evento(
                                context = context,
                                apartadoId = "watchdog",
                                codigo = "HILO_PRINCIPAL_BLOQUEADO",
                                tipo = TipoHallazgo.ANOMALIA,
                                gravedad = GravedadDiagnostico.ALTO,
                                problema = "El hilo principal no respondió en 6 s",
                                descripcion = "Con la app en primer plano, la sonda " +
                                    "del watchdog tardó más de 6 s: bloqueo tipo ANR.",
                                causaProbable = "Hipótesis: trabajo pesado o espera " +
                                    "de E/S en el hilo principal, o contención de un candado.",
                                consecuencias = "La interfaz se congela y Android puede " +
                                    "mostrar el diálogo de ANR.",
                                componente = "hilo principal",
                                recomendacion = "Anota qué estabas haciendo; el " +
                                    "apartado de salidas de proceso confirmará si hubo ANR.",
                                evidencia = "edad de la sonda: ${edad} ms en primer plano",
                                verificaciones = "Sonda Handler al hilo principal " +
                                    "cada 15 s; enfriamiento de aviso 10 min."
                            )
                        )
                    }
                    Thread.sleep(9_000)
                }
            }
        }, "vigilante-diagnostico").apply {
            isDaemon = true
            start()
        }
    }
}
