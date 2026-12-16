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
        // Destino anterior rechazado (403) o ruta principal activa:
        // reconfigurar solo con el bot antes de enviar, aunque la
        // cola esté vacía (antes el estado viejo de fallo quedaba
        // mostrándose porque la recuperación solo corría al enviar
        // un lote). No se pide token ni se toca la bóveda.
        var config = AlmacenTelegram.leer(context)
        if (config.hayToken && (ReconfiguracionAutomatica.necesaria(config) ||
                config.rutaPrincipalServicio)
        ) {
            runCatchingSeguro {
                ReconfiguracionAutomatica.ejecutar(
                    context,
                    forzar = ReconfiguracionAutomatica.necesaria(config)
                )
            }
            config = AlmacenTelegram.leer(context)
        }
        val directo = config.directoVigente && config.consentimiento
        if (!directo && !ServicioInformes.configurado(context)) {
            return Result.success()
        }
        // Otra instalación sin consentimiento expreso: la cola queda
        // en el dispositivo, sin marcar fallos ni reintentar en
        // bucle. Al aceptar en la interfaz se programa el envío.
        if (!config.hayToken && !ServicioInformes.puedeEnviar(context)) {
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
                val recuperableYa = ServicioInformes.configurado(context) &&
                    enCola.any { it.ultimoError.contains("403") }
                if (proximo > ahora && !recuperableYa) {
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
                    runCatchingSeguro { TelegramBot.procesarComandos(context) }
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
                if (config.hayToken) {
                    val envioMs = System.currentTimeMillis()
                    AlmacenTelegram.actualizar(context) { actual ->
                        val total = actual.informesEnviadosTotal +
                            clavesServicio.size
                        actual.copy(
                            destinoRechazado = false,
                            ultimoEnvioMs = envioMs,
                            informesEnviadosTotal = total,
                            ultimoEstado = TelegramBot.textoUltimoEnvio(
                                total, envioMs
                            ),
                            historial = actual.historial +
                                "$envioMs\tENVIADO\t" +
                                "${clavesServicio.size} informe(s)"
                        )
                    }
                }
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

        fun enviarDirecto(chatId: Long): TelegramBot.ResultadoApi.Error? {
            var fallo: TelegramBot.ResultadoApi.Error? = null
            while (planActual.mensajeActual < planActual.mensajes.size &&
                fallo == null
            ) {
                val mensaje = planActual.mensajes[planActual.mensajeActual]
                val (_, errorTrozo) = TelegramBot.enviarTexto(
                    token, chatId, mensaje,
                    desdeTrozo = planActual.trozoActual,
                    formatoHtml = planActual.esHtml
                        .getOrElse(planActual.mensajeActual) { false }
                ) { trozoConfirmado ->
                    planActual = planActual.copy(
                        trozoActual = trozoConfirmado + 1
                    )
                    ColaInformes.guardarPlan(context, planActual)
                }
                if (errorTrozo != null) {
                    fallo = errorTrozo
                } else {
                    planActual = planActual.copy(
                        mensajeActual = planActual.mensajeActual + 1,
                        trozoActual = 0
                    )
                    ColaInformes.guardarPlan(context, planActual)
                }
            }
            // Aparte del resumen y el registro técnico: log completo en
            // TXT como documento adjunto, con su confirmación en el plan.
            if (fallo == null && planActual.documentoTxt.isNotBlank() &&
                !planActual.documentoEnviado
            ) {
                val (_, falloDocumento) = TelegramBot.enviarDocumento(
                    token, chatId,
                    planActual.documentoNombre.ifBlank { "informe.txt" },
                    planActual.documentoTxt
                )
                if (falloDocumento != null) {
                    fallo = falloDocumento
                } else {
                    planActual = planActual.copy(documentoEnviado = true)
                    ColaInformes.guardarPlan(context, planActual)
                }
            }
            return fallo
        }

        var error = enviarDirecto(config.chatId)
        if (error?.clase == "BOT_BLOQUEADO_O_SIN_PERMISO" ||
            error?.clase == "CHAT_NO_ENCONTRADO"
        ) {
            // Destino rechazado en vivo: cancelarlo y reconfigurar
            // solo con el bot (getMe + detección + prueba real). Si
            // aparece un chat directo válido, el lote sale por ahí;
            // si no, la ruta principal lo recupera más abajo.
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(destinoRechazado = true)
            }
            val reconfiguracion = runCatchingSeguro {
                ReconfiguracionAutomatica.ejecutar(context, forzar = true)
            }.getOrNull()
            val chatNuevo = reconfiguracion?.chatNuevo
            if (chatNuevo != null) {
                error = enviarDirecto(chatNuevo.id)
            }
        }
        // El token en memoria se borra en cuanto termina el envío directo.
        tokenChars.fill('\u0000')
        val claves = planActual.claves.toSet()
        val falloDirecto = error
        if (falloDirecto == null) {
            ColaInformes.actualizar(context) {
                ColaInformes.marcarEnviados(it, claves)
            }
            AlmacenDiagnostico.marcarEnviados(context, claves)
            ColaInformes.borrarPlan(context)
            val envioDirectoMs = System.currentTimeMillis()
            AlmacenTelegram.actualizar(context) { actual ->
                val total = actual.informesEnviadosTotal + claves.size
                actual.copy(
                    destinoRechazado = false,
                    ultimoEnvioMs = envioDirectoMs,
                    informesEnviadosTotal = total,
                    ultimoEstado = TelegramBot.textoUltimoEnvio(
                        total, envioDirectoMs
                    ) + " · ÚLTIMO LOTE: ${claves.size} INFORME(S)",
                    historial = actual.historial +
                        "$envioDirectoMs\tENVIADO\t" +
                        "${claves.size} informe(s)"
                )
            }
            runCatchingSeguro { TelegramBot.procesarComandos(context) }
            return Result.success()
        }

        // Ruta directa rechazada (403/401/chat no encontrado): la cola se
        // recupera sola por la ruta alternativa del servicio de informes,
        // sin pedir token ni reconfigurar y sin perder ningún informe.
        val recuperable = falloDirecto.clase in setOf(
            "BOT_BLOQUEADO_O_SIN_PERMISO", "CHAT_NO_ENCONTRADO",
            "TOKEN_INVALIDO"
        )
        if (recuperable && ServicioInformes.configurado(context)) {
            val gravedad = ColaInformes.leer(context)
                .filter { it.clave in claves }
                .minOfOrNull { it.gravedad } ?: GravedadDiagnostico.MEDIO
            val restantes = planActual.mensajes
                .drop(planActual.mensajeActual)
                .mapIndexed { indice, mensaje ->
                    val esHtml = planActual.esHtml.getOrElse(
                        planActual.mensajeActual + indice
                    ) { false }
                    if (esHtml) textoPlanoHtml(mensaje) else mensaje
                }
                .ifEmpty {
                    listOf(
                        "LOG COMPLETO DEL INFORME ADJUNTO EN FORMATO TXT."
                    )
                }
            val resultado = ServicioInformes.enviar(
                context, restantes, planActual.claves, gravedad,
                esHtml = restantes.map { false },
                documentoNombre = planActual.documentoNombre,
                documentoTxt = if (planActual.documentoEnviado) {
                    ""
                } else {
                    planActual.documentoTxt
                }
            )
            if (resultado.ok) {
                ColaInformes.actualizar(context) {
                    ColaInformes.marcarEnviados(it, claves)
                }
                AlmacenDiagnostico.marcarEnviados(context, claves)
                ColaInformes.borrarPlan(context)
                val envioRutaMs = System.currentTimeMillis()
                AlmacenTelegram.actualizar(context) { actual ->
                    val total = actual.informesEnviadosTotal + claves.size
                    actual.copy(
                        destinoRechazado = false,
                        ultimoEnvioMs = envioRutaMs,
                        informesEnviadosTotal = total,
                        ultimoEstado = TelegramBot.textoUltimoEnvio(
                            total, envioRutaMs
                        ) + " · ÚLTIMO LOTE: ${claves.size} INFORME(S)",
                        historial = actual.historial +
                            "$envioRutaMs\tENVIADO\t" +
                            "Ruta principal: ${claves.size} informe(s)"
                    )
                }
                return Result.success()
            }
            val detalleAlt = "FALLO: RUTA DIRECTA RECHAZADA " +
                "(${falloDirecto.codigoHttp}) Y RUTA ALTERNATIVA SIN " +
                "ALCANCE (${resultado.detalle}): ${claves.size} " +
                "INFORME(S) A SALVO EN COLA, REINTENTO AUTOMÁTICO"
            ColaInformes.actualizar(context) {
                ColaInformes.marcarFallo(
                    it, claves, detalleAlt, System.currentTimeMillis()
                )
            }
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    ultimoEstado = detalleAlt,
                    historial = actual.historial +
                        "${System.currentTimeMillis()}\tFALLO\t$detalleAlt"
                )
            }
            return Result.retry()
        }

        val detalle = TelegramBot.mensajeError(falloDirecto)
        ColaInformes.actualizar(context) {
            ColaInformes.marcarFallo(
                it, claves, detalle, System.currentTimeMillis(),
                falloDirecto.reintentarTrasS
            )
        }
        AlmacenTelegram.actualizar(context) { actual ->
            actual.copy(
                ultimoEstado = "FALLO: $detalle",
                historial = actual.historial +
                    "${System.currentTimeMillis()}\tFALLO\t$detalle"
            )
        }
        // Nunca se abandona la cola: reintento automático con espera
        // creciente también tras 403, por si el bot vuelve al grupo.
        return Result.retry()
    }

    /** Resumen HTML a texto plano legible para la ruta alternativa. */
    private fun textoPlanoHtml(html: String): String = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</blockquote>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }
        .replace(Regex("\n{3,}"), "\n\n").trim()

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
            runCatchingSeguro {
                val peticion = PeriodicWorkRequestBuilder<TelegramWorker>(
                    15, TimeUnit.MINUTES
                ).setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build()
                ).setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES
                ).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    NOMBRE + "_periodico",
                    // UPDATE: las restricciones de batería nuevas se
                    // aplican al actualizar, no quedan las viejas.
                    androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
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
            runCatchingSeguro {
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
