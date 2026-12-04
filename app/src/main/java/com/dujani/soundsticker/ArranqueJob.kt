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
 *  · 4210: vigilante periódico cada 15 minutos. Es la red de seguridad y el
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
                WhatsAppFondoManager.registrarArranque(
                    this,
                    "TRABAJO: ejecución (id=${trabajo.jobId} servicio=$servicioVivo " +
                        "motor=$motorVivo)."
                )
                if (!servicioVivo || !motorVivo) {
                    BootReceiver.recuperarBloqueante(this)
                }
            } catch (t: Throwable) {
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

    const val ID = 4210
    const val ID_INMEDIATO = 4211

    const val EXTRA_BOOT_ID = "boot_id"
    const val EXTRA_BOOT_WALL = "boot_wall"
    const val EXTRA_PROGRAMADO = "programado"

    private fun gestor(context: Context): JobScheduler? =
        context.getSystemService(JobScheduler::class.java)

    private fun componente(context: Context): ComponentName =
        ComponentName(context, ArranqueJobService::class.java)

    /** Huella del arranque actual; sirve para el diagnóstico. */
    fun bootId(): String = runCatching {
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
            .setPeriodic(15 * 60 * 1000L, 5 * 60 * 1000L)
            .build()
        val resultado = runCatching { gestor.schedule(info) }.getOrElse { -1 }
        WhatsAppFondoManager.registrarArranque(
            context,
            "TRABAJO: vigilante programado (resultado=$resultado)."
        )
    }

    /**
     * Se programa al apagar el dispositivo. La latencia de 30 s impide que el
     * trabajo se ejecute y se consuma mientras el apagado está en curso: el
     * teléfono se apaga antes y el trabajo persistente queda para el próximo
     * arranque.
     */
    fun programarInmediato(context: Context) {
        val gestor = gestor(context) ?: return
        val resultado = runCatching {
            gestor.schedule(
                JobInfo.Builder(ID_INMEDIATO, componente(context))
                    .setPersisted(true)
                    .setMinimumLatency(30_000L)
                    .setExtras(extras())
                    .build()
            )
        }.getOrElse { -1 }
        WhatsAppFondoManager.registrarArranque(
            context,
            "TRABAJO: recuperación inmediata programada (resultado=$resultado)."
        )
    }

    fun cancelar(context: Context) {
        val gestor = gestor(context) ?: return
        runCatching {
            gestor.cancel(ID)
            gestor.cancel(ID_INMEDIATO)
        }
    }
}
