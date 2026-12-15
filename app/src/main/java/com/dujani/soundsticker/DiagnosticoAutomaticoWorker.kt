package com.dujani.soundsticker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Diagnóstico automático: los motores detectan advertencias,
 * pendientes, errores, fallos, bugs y vulnerabilidades sin que nadie
 * abra la pantalla ni apriete botones, y cada hallazgo nuevo o que
 * reaparece se encola para su envío automático (también en OFFLINE).
 * Anti-duplicados: lo ya informado sin cambios no se reenvía; lo
 * resuelto se marca histórico y si reaparece se informa de nuevo.
 */
class DiagnosticoAutomaticoWorker(
    context: Context, parametros: WorkerParameters
) : CoroutineWorker(context, parametros) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val resultados = MotorDiagnostico.ejecutar(context, completo = false)
            val previos = AlmacenDiagnostico.leerEventos(context)
            val detectados =
                MotorDiagnostico.eventosDeResultados(context, resultados)
            val fusion = LogicaHistorialDiagnostico.reconciliar(
                LogicaHistorialDiagnostico.fusionar(
                    previos, detectados, System.currentTimeMillis()
                ),
                resultados, detectados
            )
            AlmacenDiagnostico.guardarEventos(context, fusion)
            LogicaHistorialDiagnostico.eventosParaInformar(previos, detectados)
                .forEach { ColaInformes.encolarEvento(context, it) }
            AlmacenDiagnostico.guardarUltimaEjecucion(
                context, "automático", System.currentTimeMillis()
            )
            // Alteración de la credencial/firma también se vigila aquí.
            val problemas = SupervisorSeguridad.verificar(context)
            if (problemas.isNotEmpty() &&
                AlmacenTelegram.leer(context).configurado
            ) {
                SupervisorSeguridad.alertar(
                    context, "SUPERVISION", problemas.joinToString("; ")
                )
            }
            TelegramWorker.programarInmediato(context)
            Result.success()
        }.getOrDefault(Result.retry())
    }

    companion object {
        private const val NOMBRE = "diagnostico_automatico"

        /** Al arrancar/actualizar: una pasada inmediata. */
        fun programarAhora(context: Context) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    NOMBRE + "_ahora",
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<DiagnosticoAutomaticoWorker>()
                        .build()
                )
            }
        }

        /** Pasada periódica cada 6 horas, sin depender de la interfaz. */
        fun programarPeriodico(context: Context) {
            runCatching {
                val peticion =
                    PeriodicWorkRequestBuilder<DiagnosticoAutomaticoWorker>(
                        6, TimeUnit.HOURS
                    ).setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    ).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    NOMBRE,
                    ExistingPeriodicWorkPolicy.KEEP,
                    peticion
                )
            }
        }
    }
}
