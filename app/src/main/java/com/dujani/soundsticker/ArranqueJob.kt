/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Recuperación del segundo plano sin depender del broadcast BOOT_COMPLETED.
 *
 * Algunos ROM (por ejemplo Nubia/ZTE) filtran los broadcasts implícitos de
 * arranque de las apps que no están en su lista de autoarranque. Los trabajos
 * persistentes de JobScheduler sí los reprograma el sistema tras el reinicio:
 *
 *  · 4210: vigilante periódico cada 30 minutos (antes 15: menos
 *    despertares, misma red de seguridad tras reinicio). Es la red de seguridad y el
 *    sistema lo vuelve a programar tras cada reinicio.
 *  · 4211: trabajo único con una latencia corta y **sin fecha límite**. La
 *    latencia evita que el trabajo se ejecute y se consuma mientras el
 *    teléfono todavía se está apagando; la fecha límite hacía que el sistema
 *    lo descartara si el apagado duraba más de lo previsto.
 *
 * El servicio comprueba si ya hay motor antes de arrancar nada, así que los
 * dos trabajos nunca duplican la conexión.
 */
class ArranqueJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        val trabajo = params ?: return false
        Thread({
            try {
                val servicioVivo = WhatsAppFondoManager.servicioActivo(this)
                val motorVivo = WhatsAppFondo.activo(this)
                if (servicioVivo && motorVivo) {
                    // Latido: mientras la conexión vive, siempre queda un
                    // trabajo pendiente que sobrevive al próximo apagado.
                    ArranqueJob.programarInmediato(this, ArranqueJob.LATENCIA_CORAZON_MS)
                    WhatsAppFondoManager.registrarArranque(
                        this,
                        "TRABAJO: latido (id=${trabajo.jobId}); siguiente revisión en 15 min."
                    )
                } else {
                    WhatsAppFondoManager.registrarArranque(
                        this,
                        "TRABAJO: ejecución (id=${trabajo.jobId} servicio=$servicioVivo " +
                            "motor=$motorVivo)."
                    )
                    BootReceiver.recuperarBloqueante(this)
                }
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                Log.w("WhatsAppFondo", "Fallo en el trabajo de arranque", t)
                WhatsAppFondoManager.marcarError(
                    this,
                    "Fallo en el trabajo de arranque: ${t.message}"
                )
            } finally {
                jobFinished(trabajo, false)
            }
        }, "whatsapp-fondo-trabajo").start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}

object ArranqueJob {

    // Fuera del rango 100000–101000 reservado a WorkManager en
    // SoundStickerApplication.workManagerConfiguration.
    const val ID = 4210
    const val ID_INMEDIATO = 4211

    /** Latencia del latido que mantiene siempre un trabajo pendiente. */
    const val LATENCIA_CORAZON_MS = 15 * 60 * 1000L

    const val EXTRA_BOOT_ID = "boot_id"
    const val EXTRA_BOOT_WALL = "boot_wall"
    const val EXTRA_PROGRAMADO = "programado"

    private fun gestor(context: Context): JobScheduler? =
        context.getSystemService(JobScheduler::class.java)

    private fun componente(context: Context): ComponentName =
        ComponentName(context, ArranqueJobService::class.java)

    /** Huella del arranque actual; sirve para el diagnóstico. */
    fun bootId(): String = runCatchingSeguro {
        File("/proc/sys/kernel/random/boot_id").readText().trim()
    }.getOrDefault("")

    /** Respaldo por si el ROM no deja leer boot_id. */
    fun bootWall(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    private fun extras(): PersistableBundle = PersistableBundle().apply {
        putString(EXTRA_BOOT_ID, bootId())
        putLong(EXTRA_BOOT_WALL, bootWall())
        putLong(EXTRA_PROGRAMADO, System.currentTimeMillis())
    }

    /** Vigilante periódico: el sistema lo reprograma tras cada reinicio. */
    fun programar(context: Context) {
        val gestor = gestor(context) ?: return
        val info = JobInfo.Builder(ID, componente(context))
            .setPersisted(true)
            .setPeriodic(30 * 60 * 1000L, 10 * 60 * 1000L)
            .setRequiresBatteryNotLow(true)
            .build()
        val resultado = runCatchingSeguro { gestor.schedule(info) }.getOrElse { -1 }
        WhatsAppFondoManager.registrarArranque(
            context,
            "TRABAJO: vigilante programado (resultado=$resultado)."
        )
    }

    /**
     * Se programa al apagar el dispositivo o como latido. La latencia impide
     * que el trabajo se ejecute y se consuma mientras el apagado está en
     * curso: el teléfono se apaga antes y el trabajo persistente queda para
     * el próximo arranque.
     */
    fun programarInmediato(context: Context, latenciaMs: Long = 30_000L) {
        val gestor = gestor(context) ?: return
        val resultado = runCatchingSeguro {
            gestor.schedule(
                JobInfo.Builder(ID_INMEDIATO, componente(context))
                    .setPersisted(true)
                    .setMinimumLatency(latenciaMs)
                    .setExtras(extras())
                    .build()
            )
        }.getOrElse { -1 }
        WhatsAppFondoManager.registrarArranque(
            context,
            "TRABAJO: recuperación inmediata programada " +
                "(resultado=$resultado latencia=${latenciaMs / 1000} s)."
        )
    }

    fun cancelar(context: Context) {
        val gestor = gestor(context) ?: return
        runCatchingSeguro {
            gestor.cancel(ID)
            gestor.cancel(ID_INMEDIATO)
        }
    }
}
