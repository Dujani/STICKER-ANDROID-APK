/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Diagnóstico automático COMPLETO cada hora: los motores detectan
 * advertencias, pendientes, errores, fallos, bugs y vulnerabilidades
 * en los 24 apartados sin que nadie abra la pantalla ni apriete
 * botones, y cada hallazgo nuevo, que reaparece o que empeora se
 * encola para su envío automático al bot con los formatos establecidos
 * (también en OFFLINE; la cola sale en cuanto hay internet).
 * Anti-duplicados: lo ya informado sin empeorar no se reenvía; lo
 * resuelto se marca histórico y si reaparece se informa de nuevo.
 * En la misma pasada se ejecuta la prueba de conexión automática.
 */
class DiagnosticoAutomaticoWorker(
    context: Context, parametros: WorkerParameters
) : CoroutineWorker(context, parametros) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        // Si un diagnóstico completo (automático o manual) corrió hace
        // menos de 50 minutos, esta pasada no lo repite: el completo
        // queda garantizado cada hora sin duplicar trabajo al reabrir.
        // Ahorro de batería: con ahorro activo o batería baja sin
        // cargar, la pasada completa se difiere (reintento con
        // espera creciente) en vez de despertar el procesador.
        if (LogicaBateria.diferirTrabajoPesado(context)) {
            return Result.retry()
        }
        val ultima = AlmacenDiagnostico.ultimaEjecucion(context)
        if (ultima != null && ultima.first.contains("completo") &&
            System.currentTimeMillis() - ultima.second < 50 * 60_000L
        ) {
            return Result.success()
        }
        return runCatchingSeguro {
            val resultados = MotorDiagnostico.ejecutar(context, completo = true)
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
                context, "automático completo", System.currentTimeMillis()
            )
            // Resumen del diagnóstico horario: se informa solo si su
            // contenido cambió (anti-duplicados).
            InformesApp.resumenDiagnostico(
                context, resultados, "automático completo"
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
            // Prueba de conexión automática en la misma pasada horaria:
            // si falla, su aviso queda encolado para el bot.
            PruebaConexionAutomatica.verificar(context, forzar = true)
            TelegramWorker.programarInmediato(context)
            Result.success()
        }.getOrDefault(Result.retry())
    }

    companion object {
        private const val NOMBRE = "diagnostico_automatico"

        /** Al arrancar/actualizar: una pasada inmediata. */
        fun programarAhora(context: Context) {
            runCatchingSeguro {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    NOMBRE + "_ahora",
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<DiagnosticoAutomaticoWorker>()
                        .build()
                )
            }
        }

        /**
         * Pasada periódica COMPLETA cada hora, sin depender de la
         * interfaz ni de que haya red (el diagnóstico es local; los
         * informes esperan en cola hasta que haya internet). UPDATE
         * sustituye la programación anterior de 6 horas al actualizar.
         */
        fun programarPeriodico(context: Context) {
            runCatchingSeguro {
                val peticion =
                    PeriodicWorkRequestBuilder<DiagnosticoAutomaticoWorker>(
                        1, TimeUnit.HOURS
                    ).setConstraints(
                        Constraints.Builder()
                            .setRequiresBatteryNotLow(true)
                            .build()
                    ).setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES
                    ).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    NOMBRE,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    peticion
                )
            }
        }
    }
}
