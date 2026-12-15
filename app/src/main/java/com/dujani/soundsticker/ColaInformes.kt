package com.dujani.soundsticker

import android.content.Context
import java.io.File
import java.util.Base64

/**
 * Cola persistente de informes (fase 4): sobrevive a reinicios y a estar
 * sin conexión. Dedupe por apartado+código, prioridad por gravedad,
 * reintentos con espera creciente, agrupación por ventana de frecuencia y
 * doble representación (resumen comprensible + registro técnico). Un
 * informe solo pasa a ENVIADO tras respuesta satisfactoria de Telegram.
 * Persistencia con File Guard; textos filtrados de secretos.
 */
object ColaInformes {

    enum class EstadoInforme { PENDIENTE, ENVIANDO, ENVIADO, FALLIDO }

    data class InformeEncolado(
        val clave: String,
        val gravedad: GravedadDiagnostico,
        val resumen: String,
        val informeComprensible: String,
        val registroTecnico: String,
        val creadoMs: Long,
        val intentos: Int = 0,
        val proximoIntentoMs: Long = creadoMs,
        val estado: EstadoInforme = EstadoInforme.PENDIENTE,
        val ocurrencias: Int = 1,
        val ultimoError: String = ""
    )

    /**
     * Candado global de la cola: encolar, leer, guardar y el ciclo
     * leer-modificar-guardar del worker pasan por el mismo monitor, así un
     * evento encolado durante un envío nunca se pierde al guardar el worker.
     */
    private val candado = Any()

    const val MAX_COLA = 200
    const val MAX_INTENTOS = 8

    /** Espera entre reintentos: 1, 2, 5, 15, 30, 60, 120, 240 minutos. */
    fun esperaReintentoMs(intentos: Int): Long {
        val minutos = listOf(1L, 2L, 5L, 15L, 30L, 60L, 120L, 240L)
        return minutos[intentos.coerceIn(0, minutos.size - 1)] * 60_000L
    }

    /** Encola con dedupe: misma clave suma ocurrencias, no duplica. */
    fun encolarEn(
        cola: List<InformeEncolado>, nuevo: InformeEncolado
    ): List<InformeEncolado> {
        val existente = cola.firstOrNull {
            it.clave == nuevo.clave && it.estado != EstadoInforme.ENVIADO
        }
        val fusionada = if (existente == null) {
            cola + nuevo
        } else {
            cola.map {
                if (it === existente) {
                    it.copy(
                        ocurrencias = it.ocurrencias + 1,
                        resumen = nuevo.resumen,
                        informeComprensible = nuevo.informeComprensible,
                        registroTecnico = nuevo.registroTecnico,
                        gravedad = minOf(it.gravedad, nuevo.gravedad)
                    )
                } else it
            }
        }
        return fusionada
            .sortedWith(
                compareBy<InformeEncolado> { it.gravedad.ordinal }
                    .thenBy { it.creadoMs }
            )
            .take(MAX_COLA)
    }

    /** Pendientes listos para enviar (respeta espera y máximo de intentos). */
    fun listosParaEnviar(
        cola: List<InformeEncolado>, ahoraMs: Long
    ): List<InformeEncolado> = cola.filter {
        (it.estado == EstadoInforme.PENDIENTE ||
            it.estado == EstadoInforme.FALLIDO) &&
            it.proximoIntentoMs <= ahoraMs && it.intentos < MAX_INTENTOS
    }.sortedWith(
        compareBy<InformeEncolado> { it.gravedad.ordinal }
            .thenBy { it.creadoMs }
    )

    /**
     * Agrupa informes en mensajes: primero el resumen comprensible de todos
     * y, si la política pide doble representación, después el registro
     * técnico de cada uno. Respeta la frecuencia: si el último envío fue
     * hace menos de la ventana, solo salen los CRÍTICO.
     */
    fun agrupar(
        listos: List<InformeEncolado>,
        dobleRepresentacion: Boolean,
        frecuenciaMinutos: Int,
        ultimoEnvioMs: Long,
        ahoraMs: Long
    ): Pair<List<String>, List<InformeEncolado>> {
        if (listos.isEmpty()) return emptyList<String>() to emptyList()
        val dentroDeVentana = ahoraMs - ultimoEnvioMs <
            frecuenciaMinutos.coerceAtLeast(0) * 60_000L
        val seleccionados = if (dentroDeVentana) {
            listos.filter { it.gravedad == GravedadDiagnostico.CRITICO }
        } else listos
        if (seleccionados.isEmpty()) return emptyList<String>() to emptyList()
        val mensajes = mutableListOf<String>()
        mensajes += buildString {
            appendLine(
                "SoundStickerStudio · Diagnóstico (${seleccionados.size} informe(s))"
            )
            for (informe in seleccionados) {
                appendLine()
                appendLine(TelegramBot.filtrarSecretos(informe.resumen))
                appendLine(
                    TelegramBot.filtrarSecretos(informe.informeComprensible)
                )
                if (informe.ocurrencias > 1) {
                    appendLine("Ocurrencias agrupadas: ${informe.ocurrencias}")
                }
            }
        }.trim()
        if (dobleRepresentacion) {
            for (informe in seleccionados) {
                mensajes += "REGISTRO TÉCNICO\n" +
                    TelegramBot.filtrarSecretos(informe.registroTecnico)
            }
        }
        return mensajes to seleccionados
    }

    fun marcarEnviados(
        cola: List<InformeEncolado>, claves: Set<String>
    ): List<InformeEncolado> = cola.filterNot { it.clave in claves }

    fun marcarFallo(
        cola: List<InformeEncolado>,
        claves: Set<String>,
        error: String,
        ahoraMs: Long,
        reintentarTrasS: Long = 0
    ): List<InformeEncolado> = cola.map { informe ->
        if (informe.clave !in claves) {
            informe
        } else {
            val intentos = informe.intentos + 1
            informe.copy(
                intentos = intentos,
                estado = if (intentos >= MAX_INTENTOS) {
                    EstadoInforme.FALLIDO
                } else EstadoInforme.PENDIENTE,
                proximoIntentoMs = ahoraMs + maxOf(
                    esperaReintentoMs(intentos), reintentarTrasS * 1000L
                ),
                ultimoError = TelegramBot.filtrarSecretos(error)
            )
        }
    }

    // -- Persistencia -------------------------------------------------------

    private fun archivo(context: Context): File =
        File(context.filesDir, "diagnostico/cola_informes.txt")

    private fun codificar(texto: String): String =
        Base64.getEncoder().encodeToString(texto.toByteArray())

    private fun decodificar(texto: String): String =
        runCatching { String(Base64.getDecoder().decode(texto)) }
            .getOrDefault("")

    fun leer(context: Context): List<InformeEncolado> =
        synchronized(candado) { leerSinCandado(context) }

    private fun leerSinCandado(context: Context): List<InformeEncolado> {
        val f = archivo(context)
        if (!f.isFile) return emptyList()
        return runCatching {
            f.readLines().mapNotNull { linea ->
                val p = linea.split('\t')
                if (p.size < 11) return@mapNotNull null
                InformeEncolado(
                    clave = decodificar(p[0]),
                    gravedad = runCatching {
                        GravedadDiagnostico.valueOf(p[1])
                    }.getOrDefault(GravedadDiagnostico.MEDIO),
                    resumen = decodificar(p[2]),
                    informeComprensible = decodificar(p[3]),
                    registroTecnico = decodificar(p[4]),
                    creadoMs = p[5].toLongOrNull() ?: 0L,
                    intentos = p[6].toIntOrNull() ?: 0,
                    proximoIntentoMs = p[7].toLongOrNull() ?: 0L,
                    estado = runCatching {
                        EstadoInforme.valueOf(p[8])
                    }.getOrDefault(EstadoInforme.PENDIENTE),
                    ocurrencias = p[9].toIntOrNull() ?: 1,
                    ultimoError = decodificar(p[10])
                )
            }
        }.getOrDefault(emptyList())
    }

    fun guardar(context: Context, cola: List<InformeEncolado>) {
        synchronized(candado) { guardarSinCandado(context, cola) }
    }

    /**
     * Leer-modificar-guardar atómico frente a encolados simultáneos: el
     * worker marca enviados/fallos sobre la cola fresca, no sobre su copia.
     */
    fun actualizar(
        context: Context,
        transformacion: (List<InformeEncolado>) -> List<InformeEncolado>
    ): List<InformeEncolado> = synchronized(candado) {
        val nueva = transformacion(leerSinCandado(context))
        guardarSinCandado(context, nueva)
        nueva
    }

    private fun guardarSinCandado(context: Context, cola: List<InformeEncolado>) {
        archivo(context).parentFile?.mkdirs()
        val texto = cola.joinToString("\n") { i ->
            listOf(
                codificar(i.clave), i.gravedad.name,
                codificar(TelegramBot.filtrarSecretos(i.resumen)),
                codificar(TelegramBot.filtrarSecretos(i.informeComprensible)),
                codificar(TelegramBot.filtrarSecretos(i.registroTecnico)),
                i.creadoMs.toString(),
                i.intentos.toString(), i.proximoIntentoMs.toString(),
                i.estado.name, i.ocurrencias.toString(),
                codificar(TelegramBot.filtrarSecretos(i.ultimoError))
            ).joinToString("\t")
        }
        FileGuard.reemplazarAtomico(
            archivo(context),
            (if (texto.isEmpty()) "" else texto + "\n").toByteArray()
        )
    }

    /**
     * Encola un evento detectado de forma automática (sin casillas ni
     * selectores). Los eventos del propio envío se excluyen para no crear
     * ciclos.
     */
    fun encolarEvento(context: Context, evento: EventoDiagnostico) {
        runCatching {
            // Solo se excluyen los eventos del propio envío (anti-ciclo);
            // las alertas de seguridad —alteración, copia o extracción
            // de la credencial— SÍ se informan automáticamente.
            if (evento.codigo.startsWith("telegram-envio")) return
            val config = AlmacenTelegram.leer(context)
            if (!config.configurado &&
                !ServicioInformes.configurado(context)
            ) return
            // Automático: cada fallo/vulnerabilidad/error detectado se
            // informa (gravedad BAJO o mayor); lo INFORMATIVO no es un
            // fallo y no se envía. La agrupación anti-duplicados evita
            // repetir el mismo evento.
            if (evento.gravedad == GravedadDiagnostico.INFORMATIVO) return
            val nuevo = InformeEncolado(
                clave = evento.claveDedup(),
                gravedad = evento.gravedad,
                resumen = evento.resumen(),
                informeComprensible = evento.informeComprensible(),
                registroTecnico = evento.registroTecnico(),
                creadoMs = System.currentTimeMillis()
            )
            actualizar(context) { encolarEn(it, nuevo) }
            TelegramWorker.programar(context)
        }
    }

    // -- Plan de envío persistente ------------------------------------------
    // El lote agrupado se congela en disco antes de enviar el primer trozo y
    // el progreso (mensaje y trozo confirmados) se guarda tras cada trozo
    // aceptado por Telegram. Si el envío falla o el proceso muere a mitad,
    // el reintento continúa donde quedó: ningún trozo ya entregado se
    // reenvía.

    data class PlanEnvio(
        val claves: List<String>,
        val mensajes: List<String>,
        val mensajeActual: Int = 0,
        val trozoActual: Int = 0,
        val creadoMs: Long = System.currentTimeMillis()
    ) {
        val terminado: Boolean get() = mensajeActual >= mensajes.size
    }

    fun serializarPlan(plan: PlanEnvio): String = buildString {
        appendLine("v1")
        appendLine("${plan.creadoMs}\t${plan.mensajeActual}\t${plan.trozoActual}")
        appendLine(plan.claves.size.toString())
        plan.claves.forEach { appendLine(codificar(it)) }
        appendLine(plan.mensajes.size.toString())
        plan.mensajes.forEach {
            appendLine(codificar(TelegramBot.filtrarSecretos(it)))
        }
    }

    fun deserializarPlan(texto: String): PlanEnvio? = runCatching {
        val lineas = texto.lines()
        if (lineas.firstOrNull() != "v1") return null
        val cabecera = lineas[1].split('\t')
        var indice = 2
        val numClaves = lineas[indice++].toInt()
        val claves = (0 until numClaves).map { decodificar(lineas[indice++]) }
        val numMensajes = lineas[indice++].toInt()
        val mensajes = (0 until numMensajes).map { decodificar(lineas[indice++]) }
        if (claves.isEmpty() || mensajes.isEmpty()) return null
        PlanEnvio(
            claves = claves,
            mensajes = mensajes,
            mensajeActual = cabecera[1].toInt().coerceIn(0, mensajes.size),
            trozoActual = cabecera[2].toInt().coerceAtLeast(0),
            creadoMs = cabecera[0].toLongOrNull() ?: 0L
        )
    }.getOrNull()

    private fun archivoPlan(context: Context): File =
        File(context.filesDir, "diagnostico/plan_envio.txt")

    fun leerPlan(context: Context): PlanEnvio? = synchronized(candado) {
        val f = archivoPlan(context)
        if (!f.isFile) null
        else runCatching { deserializarPlan(f.readText()) }.getOrNull()
    }

    fun guardarPlan(context: Context, plan: PlanEnvio) {
        synchronized(candado) {
            archivoPlan(context).parentFile?.mkdirs()
            FileGuard.reemplazarAtomico(
                archivoPlan(context), serializarPlan(plan).toByteArray()
            )
        }
    }

    fun borrarPlan(context: Context) {
        synchronized(candado) {
            runCatching { archivoPlan(context).delete() }
            runCatching { File(archivoPlan(context).path + ".anterior").delete() }
        }
    }

    fun estadoTexto(context: Context): String {
        val cola = leer(context)
        if (cola.isEmpty()) return "Cola vacía."
        val pendientes = cola.count {
            it.estado == EstadoInforme.PENDIENTE
        }
        val fallidos = cola.count { it.estado == EstadoInforme.FALLIDO }
        return "Cola: ${cola.size} informe(s) · $pendientes pendiente(s) · " +
            "$fallidos fallido(s) tras $MAX_INTENTOS intentos."
    }
}
