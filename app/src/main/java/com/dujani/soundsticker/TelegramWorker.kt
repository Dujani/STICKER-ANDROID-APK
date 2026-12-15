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
 *
 * El lote agrupado se congela en un plan persistente antes de enviar y el
 * progreso por mensaje/trozo se guarda tras cada confirmación: un fallo a
 * mitad o la muerte del proceso no reenvían trozos ya entregados. Todas las
 * lecturas/escrituras de cola y configuración pasan por sus candados
 * globales y por actualizaciones atómicas sobre el estado fresco.
 */
class TelegramWorker(
    context: Context, parametros: WorkerParameters
) : CoroutineWorker(context, parametros) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (ModoOperacion.esOffline(context)) {
            // Modo OFFLINE elegido por Dujani: no se envía; queda en cola.
            // Al volver a ONLINE, ModoOperacion.guardar reprograma este
            // trabajo de inmediato.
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

        // Plan anterior a medias: se reanuda donde quedó, respetando la
        // espera de reintento registrada para sus informes.
        var plan = ColaInformes.leerPlan(context)
        if (plan != null) {
            val enCola = ColaInformes.leer(context)
                .filter { it.clave in plan.claves }
            if (enCola.isEmpty()) {
                ColaInformes.borrarPlan(context)
                plan = null
            } else {
                val proximo = enCola.minOf { it.proximoIntentoMs }
                if (proximo > ahora) {
                    val minutos = ((proximo - ahora) / 60_000L) + 1
                    programar(context, minutos)
                    return Result.success()
                }
            }
        }
        if (plan == null) {
            // Informes que quedaron ENVIANDO sin plan (proceso muerto antes
            // de congelar el lote) vuelven a PENDIENTE: nada se pierde.
            ColaInformes.actualizar(context) { cola ->
                cola.map {
                    if (it.estado == ColaInformes.EstadoInforme.ENVIANDO) {
                        it.copy(estado = ColaInformes.EstadoInforme.PENDIENTE)
                    } else it
                }
            }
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
            plan = ColaInformes.PlanEnvio(
                claves = seleccionados.map { it.clave },
                mensajes = mensajes
            )
            // Congelar el lote y marcar ENVIANDO antes del primer trozo.
            ColaInformes.guardarPlan(context, plan)
            val clavesPlan = plan.claves.toSet()
            ColaInformes.actualizar(context) { actual ->
                actual.map {
                    if (it.clave in clavesPlan) {
                        it.copy(estado = ColaInformes.EstadoInforme.ENVIANDO)
                    } else it
                }
            }
        }

        val tokenChars = AlmacenTelegram.tokenParaEnviarChars(context)
            ?: return Result.success()
        val token = String(tokenChars)
        var planActual = plan ?: return Result.success()
        var error: TelegramBot.ResultadoApi.Error? = null
        while (!planActual.terminado && error == null) {
            val mensaje = planActual.mensajes[planActual.mensajeActual]
            val (_, fallo) = TelegramBot.enviarTexto(
                token, config.chatId, mensaje,
                desdeTrozo = planActual.trozoActual
            ) { trozoConfirmado ->
                planActual = planActual.copy(trozoActual = trozoConfirmado + 1)
                ColaInformes.guardarPlan(context, planActual)
            }
            if (fallo != null) {
                error = fallo
            } else {
                planActual = planActual.copy(
                    mensajeActual = planActual.mensajeActual + 1,
                    trozoActual = 0
                )
                ColaInformes.guardarPlan(context, planActual)
            }
        }
        // El token en memoria se borra en cuanto termina el envío.
        tokenChars.fill('\u0000')
        val claves = planActual.claves.toSet()
        return if (error == null) {
            ColaInformes.actualizar(context) {
                ColaInformes.marcarEnviados(it, claves)
            }
            ColaInformes.borrarPlan(context)
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    ultimoEnvioMs = System.currentTimeMillis(),
                    ultimoEstado = "ENVIADO (${claves.size} informe(s))",
                    historial = actual.historial +
                        "${System.currentTimeMillis()}\tENVIADO\t" +
                        "${claves.size} informe(s)"
                )
            }
            Result.success()
        } else {
            val detalle = TelegramBot.mensajeError(error)
            // El plan conserva el progreso: el reintento continúa en el
            // mensaje/trozo siguiente, sin duplicar lo ya entregado.
            ColaInformes.actualizar(context) {
                ColaInformes.marcarFallo(
                    it, claves, detalle, System.currentTimeMillis(),
                    error.reintentarTrasS
                )
            }
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    ultimoEstado = "FALLO: $detalle",
                    historial = actual.historial +
                        "${System.currentTimeMillis()}\tFALLO\t$detalle"
                )
            }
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
            encolar(context, retrasoMinutos, ExistingWorkPolicy.KEEP)
        }

        /**
         * Reprograma para enviar ya (p. ej. al volver a ONLINE): si no hay
         * trabajo, entra de inmediato; si hay uno en curso, este se encadena
         * detrás sin cancelarlo a mitad de envío.
         */
        fun programarInmediato(context: Context) {
            encolar(context, 0, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }

        private fun encolar(
            context: Context, retrasoMinutos: Long, politica: ExistingWorkPolicy
        ) {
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
                    NOMBRE, politica, peticion
                )
            }
        }
    }
}
