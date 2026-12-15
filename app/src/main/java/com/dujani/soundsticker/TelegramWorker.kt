package com.dujani.soundsticker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Envío automático en segundo plano con WorkManager: espera a tener
 * red real, reintenta con espera creciente y solo marca ENVIADO tras
 * respuesta satisfactoria. El modo OFFLINE de la app NO bloquea los
 * informes: quedan exentos y se envían en cuanto hay internet, sin
 * apretar ningún botón. Sin configuración directa ni servicio
 * intermediario no envía nada. Tras enviar (o si no hay cola) recoge
 * comandos del bot con getUpdates cuando es posible.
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
        // OFFLINE no bloquea los informes (exentos, como la detección
        // de actualización): solo manda la red real del dispositivo.
        val config = AlmacenTelegram.leer(context)
        val directo = config.configurado && config.consentimiento
        if (!directo && !ServicioInformes.configurado(context)) {
            return Result.success()
        }
        val problemas = if (directo) {
            SupervisorSeguridad.verificar(context)
        } else {
            emptyList()
        }
        if (problemas.isNotEmpty()) {
            SupervisorSeguridad.registrar(
                context, "ENVIO_DETENIDO", problemas.joinToString("; ")
            )
            SupervisorSeguridad.alertar(
                context, "ENVIO_DETENIDO", problemas.joinToString("; ")
            )
            if (!ServicioInformes.configurado(context)) {
                return Result.success()
            }
        }
        val usarDirecto = directo && problemas.isEmpty()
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
            if (listos.isEmpty()) {
                if (usarDirecto) {
                    runCatching { TelegramBot.procesarComandos(context) }
                }
                return Result.success()
            }
            val lote = ColaInformes.agruparLote(
                listos, config.dobleRepresentacion, config.frecuenciaMinutos,
                config.ultimoEnvioMs, ahora
            )
            val mensajes = lote.mensajes
            val seleccionados = lote.seleccionados
            if (seleccionados.isEmpty()) {
                // Dentro de la ventana de frecuencia y sin críticos: esperar.
                programar(context, config.frecuenciaMinutos.toLong())
                return Result.success()
            }
            plan = ColaInformes.PlanEnvio(
                claves = seleccionados.map { it.clave },
                mensajes = mensajes,
                esHtml = lote.esHtml,
                documentoNombre = lote.documentoNombre,
                documentoTxt = lote.documentoTxt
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

        var planActual = plan ?: return Result.success()
        if (!usarDirecto) {
            // Vía servicio intermediario: sin token en la app; el
            // servicio reenvía con sus secretos del lado servidor.
            val gravedad = ColaInformes.leer(context)
                .filter { it.clave in planActual.claves }
                .minOfOrNull { it.gravedad } ?: GravedadDiagnostico.MEDIO
            val resultado = ServicioInformes.enviar(
                context, planActual.mensajes, planActual.claves, gravedad,
                esHtml = planActual.esHtml,
                documentoNombre = planActual.documentoNombre,
                documentoTxt = if (planActual.documentoEnviado) {
                    ""
                } else {
                    planActual.documentoTxt
                }
            )
            val clavesServicio = planActual.claves.toSet()
            return if (resultado.ok) {
                ColaInformes.actualizar(context) {
                    ColaInformes.marcarEnviados(it, clavesServicio)
                }
                // Envío confirmado: esos informes salen del historial.
                AlmacenDiagnostico.marcarEnviados(context, clavesServicio)
                ColaInformes.borrarPlan(context)
                Result.success()
            } else {
                ColaInformes.actualizar(context) {
                    ColaInformes.marcarFallo(
                        it, clavesServicio, resultado.detalle,
                        System.currentTimeMillis()
                    )
                }
                Result.retry()
            }
        }
        val tokenChars = AlmacenTelegram.tokenParaEnviarChars(context)
            ?: return Result.success()
        val token = String(tokenChars)
        var error: TelegramBot.ResultadoApi.Error? = null
        while (planActual.mensajeActual < planActual.mensajes.size &&
            error == null
        ) {
            val mensaje = planActual.mensajes[planActual.mensajeActual]
            val (_, fallo) = TelegramBot.enviarTexto(
                token, config.chatId, mensaje,
                desdeTrozo = planActual.trozoActual,
                formatoHtml = planActual.esHtml
                    .getOrElse(planActual.mensajeActual) { false }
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
        // Aparte del resumen y el registro técnico: log completo en
        // TXT como documento adjunto. El plan guarda su confirmación
        // para no reenviarlo si el proceso muere después.
        if (error == null && planActual.documentoTxt.isNotBlank() &&
            !planActual.documentoEnviado
        ) {
            val (_, falloDocumento) = TelegramBot.enviarDocumento(
                token, config.chatId,
                planActual.documentoNombre.ifBlank { "informe.txt" },
                planActual.documentoTxt
            )
            if (falloDocumento != null) {
                error = falloDocumento
            } else {
                planActual = planActual.copy(documentoEnviado = true)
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
            // Envío confirmado: esos informes salen del historial.
            AlmacenDiagnostico.marcarEnviados(context, claves)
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
            runCatching { TelegramBot.procesarComandos(context) }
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
         * Revisión periódica (mínimo de WorkManager: 15 min): envía lo
         * que haya en cola y recoge comandos del bot con getUpdates,
         * también en modo OFFLINE. Sin botones.
         */
        fun programarPeriodico(context: Context) {
            runCatching {
                val peticion = PeriodicWorkRequestBuilder<TelegramWorker>(
                    15, TimeUnit.MINUTES
                ).setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                ).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    NOMBRE + "_periodico",
                    androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                    peticion
                )
            }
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
