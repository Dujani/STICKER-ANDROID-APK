package com.dujani.soundsticker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Envío en segundo plano con WorkManager: espera a tener red (offline →
 * online), reintenta con espera creciente y solo marca ENVIADO tras
 * respuesta satisfactoria de Telegram. Sin consentimiento o sin
 * configuración no envía nada.
 */
class TelegramWorker(
    context: Context, parametros: WorkerParameters
) : CoroutineWorker(context, parametros) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (ModoOperacion.esOffline(context)) {
            // Modo OFFLINE elegido por Dujani: no se envía; queda en cola.
            return Result.success()
        }
        val config = AlmacenTelegram.leer(context)
        if (!config.configurado || !config.consentimiento) {
            return Result.success()
        }
        val problemas = SupervisorSeguridad.verificar(context)
        if (problemas.isNotEmpty()) {
            SupervisorSeguridad.registrar(
                context, "ENVIO_DETENIDO", problemas.joinToString("; ")
            )
            return Result.success()
        }
        val ahora = System.currentTimeMillis()
        val cola = ColaInformes.leer(context)
        val listos = ColaInformes.listosParaEnviar(cola, ahora)
        if (listos.isEmpty()) return Result.success()
        val (mensajes, seleccionados) = ColaInformes.agrupar(
            listos, config.dobleRepresentacion, config.frecuenciaMinutos,
            config.ultimoEnvioMs, ahora
        )
        if (seleccionados.isEmpty()) {
            // Dentro de la ventana de frecuencia y sin críticos: esperar.
            programar(context, config.frecuenciaMinutos.toLong())
            return Result.success()
        }
        val token = AlmacenTelegram.tokenParaEnviar(context)
            ?: return Result.success()
        var error: TelegramBot.ResultadoApi.Error? = null
        for (mensaje in mensajes) {
            val (_, fallo) = TelegramBot.enviarTexto(
                token, config.chatId, mensaje
            )
            if (fallo != null) {
                error = fallo
                break
            }
        }
        val claves = seleccionados.map { it.clave }.toSet()
        return if (error == null) {
            ColaInformes.guardar(
                context, ColaInformes.marcarEnviados(cola, claves)
            )
            AlmacenTelegram.guardar(
                context, config.copy(
                    ultimoEnvioMs = System.currentTimeMillis(),
                    ultimoEstado = "ENVIADO (${seleccionados.size} informe(s))",
                    historial = config.historial +
                        "${System.currentTimeMillis()}\tENVIADO\t" +
                        "${seleccionados.size} informe(s)"
                )
            )
            Result.success()
        } else {
            val detalle = TelegramBot.mensajeError(error)
            ColaInformes.guardar(
                context, ColaInformes.marcarFallo(
                    cola, claves, detalle, System.currentTimeMillis(),
                    error.reintentarTrasS
                )
            )
            AlmacenTelegram.guardar(
                context, config.copy(
                    ultimoEstado = "FALLO: $detalle",
                    historial = config.historial +
                        "${System.currentTimeMillis()}\tFALLO\t$detalle"
                )
            )
            if (error.clase == "TOKEN_INVALIDO" ||
                error.clase == "BOT_BLOQUEADO_O_SIN_PERMISO" ||
                error.clase == "CHAT_NO_ENCONTRADO"
            ) {
                // No reintentar en bucle: requiere acción de Dujani.
                Result.success()
            } else {
                Result.retry()
            }
        }
    }

    companion object {
        private const val NOMBRE = "envio_informes_diagnostico"

        fun programar(context: Context, retrasoMinutos: Long = 0) {
            runCatching {
                val peticion = OneTimeWorkRequestBuilder<TelegramWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES
                    )
                    .apply {
                        if (retrasoMinutos > 0) {
                            setInitialDelay(retrasoMinutos, TimeUnit.MINUTES)
                        }
                    }
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    NOMBRE, ExistingWorkPolicy.KEEP, peticion
                )
            }
        }
    }
}
