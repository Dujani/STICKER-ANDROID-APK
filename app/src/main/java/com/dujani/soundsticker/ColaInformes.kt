/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale


/**
 * Formato de los informes enviados al bot, como el de la imagen de
 * referencia de Dujani: titular destacado y bloque citado con la lista
 * de puntos clave. En Telegram eso es HTML (<b><i>titular</i></b> +
 * <blockquote> con puntos); todo texto del informe se escapa y se
 * filtra de secretos antes de formatearlo, y el resumen se recorta
 * para caber en un solo mensaje sin partir etiquetas. El detalle
 * completo viaja aparte en el log TXT adjunto.
 */
object FormatoInforme {

    const val MAX_LOG_TXT = 200_000

    fun escaparHtml(texto: String): String = texto
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private val ETIQUETAS = listOf(
        "Apartado", "Problema", "Descripción", "Causa probable (hipótesis)",
        "Gravedad", "Consecuencias", "Componente", "Fecha",
        "Recomendación", "Estado"
    )

    /** Campos del informe comprensible, con valores de varias líneas. */
    fun campos(informeComprensible: String): Map<String, String> {
        val mapa = LinkedHashMap<String, StringBuilder>()
        var actual: String? = null
        for (linea in informeComprensible.lines()) {
            val etiqueta = ETIQUETAS.firstOrNull { linea.startsWith("$it:") }
            if (etiqueta != null) {
                actual = etiqueta
                mapa[etiqueta] = StringBuilder(
                    linea.removePrefix("$etiqueta:").trim()
                )
            } else if (actual != null) {
                mapa.getValue(actual).append("\n").append(linea)
            }
        }
        return mapa.mapValues { it.value.toString().trim() }
    }

    private fun recortar(texto: String, maximo: Int): String {
        val limpio = TelegramBot.filtrarSecretos(texto).trim()
        return if (limpio.length <= maximo) limpio
        else limpio.take(maximo - 1).trimEnd() + "…"
    }

    /** Titular claro del problema o informe. */
    fun titular(informe: ColaInformes.InformeEncolado): String {
        val problema = campos(informe.informeComprensible)["Problema"]
        val base = problema?.takeIf { it.isNotBlank() }
            ?: informe.resumen
                .replace(Regex("^\\[[^\\]]+\\]\\s*"), "")
                .substringBefore(" (")
        return recortar(base, 240).ifBlank { "Informe de la aplicación" }
    }

    /**
     * Resumen con titular destacado y bloque citado de puntos clave:
     * qué se detectó, apartado, gravedad, estado, fecha y acción.
     */
    fun resumenHtml(informe: ColaInformes.InformeEncolado): String {
        val campos = campos(informe.informeComprensible)
        val puntos = mutableListOf<Pair<String, String>>()
        val detectado = campos["Descripción"]?.takeIf { it.isNotBlank() }
            ?: campos["Problema"].orEmpty()
        if (detectado.isNotBlank()) {
            puntos += "Detectado" to recortar(detectado, 900)
        }
        campos["Apartado"]?.takeIf { it.isNotBlank() }?.let {
            puntos += "Apartado" to recortar(it, 200)
        }
        val gravedad = campos["Gravedad"]?.takeIf { it.isNotBlank() }
            ?: informe.gravedad.etiqueta
        puntos += "Gravedad" to recortar(gravedad, 200)
        campos["Estado"]?.takeIf { it.isNotBlank() }?.let {
            puntos += "Estado" to recortar(it, 200)
        }
        campos["Fecha"]?.takeIf { it.isNotBlank() }?.let {
            puntos += "Fecha" to recortar(it, 200)
        }
        if (informe.ocurrencias > 1) {
            puntos += "Ocurrencias agrupadas" to informe.ocurrencias.toString()
        }
        campos["Recomendación"]?.takeIf { it.isNotBlank() }?.let {
            puntos += "Acción" to recortar(it, 500)
        }
        puntos += "Log completo" to "adjunto en formato TXT"
        return buildString {
            append("<b><i>")
            append(escaparHtml(titular(informe)))
            append("</i></b>\n\n<blockquote>")
            puntos.forEachIndexed { indice, (nombre, valor) ->
                if (indice > 0) append("\n")
                append("- <b>")
                append(escaparHtml(nombre))
                append(":</b> ")
                append(escaparHtml(valor))
            }
            append("</blockquote>")
        }
    }

    /** Nombre seguro del documento TXT adjunto. */
    fun nombreDocumento(ahoraMs: Long): String =
        "informe-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            .format(Date(ahoraMs)) + ".txt"

    /**
     * Log completo en texto plano: resumen, informe comprensible y
     * registro técnico de cada informe del lote, filtrado de secretos
     * y con tope de tamaño declarado si se recorta.
     */
    fun logTxt(
        informes: List<ColaInformes.InformeEncolado>, ahoraMs: Long
    ): String {
        val fecha = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(Date(ahoraMs))
        val completo = buildString {
            appendLine("Laboratorio de Sticker · Log completo de informes")
            appendLine("Generado: $fecha")
            appendLine("Informes en este envío: ${informes.size}")
            for (informe in informes) {
                appendLine()
                appendLine("=".repeat(60))
                appendLine(TelegramBot.filtrarSecretos(informe.resumen))
                appendLine("Gravedad: ${informe.gravedad.etiqueta}")
                appendLine("Clave: ${informe.clave}")
                appendLine("Ocurrencias agrupadas: ${informe.ocurrencias}")
                appendLine()
                appendLine("RESUMEN")
                appendLine(
                    TelegramBot.filtrarSecretos(informe.informeComprensible)
                )
                appendLine()
                appendLine("REGISTRO TÉCNICO")
                appendLine(
                    TelegramBot.filtrarSecretos(informe.registroTecnico)
                )
            }
        }.trim() + "\n"
        return if (completo.length <= MAX_LOG_TXT) completo
        else completo.take(MAX_LOG_TXT) +
            "\n[Log recortado a $MAX_LOG_TXT caracteres por tamaño]\n"
    }
}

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
            // Sin abandono: tras MAX_INTENTOS se sigue reintentando con
            // la espera mayor; la cola se recupera sola cuando una ruta
            // vuelve a funcionar y ningún informe se pierde.
            it.proximoIntentoMs <= ahoraMs
    }.sortedWith(
        compareBy<InformeEncolado> { it.gravedad.ordinal }
            .thenBy { it.creadoMs }
    )

    /** Lote listo para enviar: resúmenes, registros y log TXT. */
    data class LoteAgrupado(
        val mensajes: List<String>,
        val esHtml: List<Boolean>,
        val seleccionados: List<InformeEncolado>,
        val documentoNombre: String = "",
        val documentoTxt: String = ""
    )

    /**
     * Agrupa informes en mensajes con el formato establecido: por cada
     * informe, un resumen con titular destacado y bloque citado de
     * puntos clave (HTML); si la política pide doble representación,
     * después el registro técnico de cada uno en texto plano. Aparte
     * va el log completo en TXT como documento adjunto. Respeta la
     * frecuencia: si el último envío fue hace menos de la ventana,
     * solo salen los CRÍTICO.
     */
    fun agruparLote(
        listos: List<InformeEncolado>,
        dobleRepresentacion: Boolean,
        frecuenciaMinutos: Int,
        ultimoEnvioMs: Long,
        ahoraMs: Long
    ): LoteAgrupado {
        if (listos.isEmpty()) {
            return LoteAgrupado(emptyList(), emptyList(), emptyList())
        }
        val dentroDeVentana = ahoraMs - ultimoEnvioMs <
            frecuenciaMinutos.coerceAtLeast(0) * 60_000L
        val seleccionados = if (dentroDeVentana) {
            listos.filter { it.gravedad == GravedadDiagnostico.CRITICO }
        } else listos
        if (seleccionados.isEmpty()) {
            return LoteAgrupado(emptyList(), emptyList(), emptyList())
        }
        val mensajes = mutableListOf<String>()
        val esHtml = mutableListOf<Boolean>()
        for (informe in seleccionados) {
            mensajes += FormatoInforme.resumenHtml(informe)
            esHtml += true
        }
        if (dobleRepresentacion) {
            for (informe in seleccionados) {
                mensajes += "REGISTRO TÉCNICO\n" +
                    TelegramBot.filtrarSecretos(informe.registroTecnico)
                esHtml += false
            }
        }
        return LoteAgrupado(
            mensajes = mensajes,
            esHtml = esHtml,
            seleccionados = seleccionados,
            documentoNombre = FormatoInforme.nombreDocumento(ahoraMs),
            documentoTxt = FormatoInforme.logTxt(seleccionados, ahoraMs)
        )
    }

    fun agrupar(
        listos: List<InformeEncolado>,
        dobleRepresentacion: Boolean,
        frecuenciaMinutos: Int,
        ultimoEnvioMs: Long,
        ahoraMs: Long
    ): Pair<List<String>, List<InformeEncolado>> =
        agruparLote(
            listos, dobleRepresentacion, frecuenciaMinutos,
            ultimoEnvioMs, ahoraMs
        ).let { it.mensajes to it.seleccionados }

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
        runCatchingSeguro { String(Base64.getDecoder().decode(texto)) }
            .getOrDefault("")

    fun leer(context: Context): List<InformeEncolado> =
        synchronized(candado) { leerSinCandado(context) }

    private fun leerSinCandado(context: Context): List<InformeEncolado> {
        val f = archivo(context)
        if (!f.isFile) return emptyList()
        // Lectura limitada: un archivo corrupto o enorme no se
        // carga entero en memoria.
        if (f.length() > 16L * 1024 * 1024) return emptyList()
        return runCatchingSeguro {
            f.bufferedReader().useLines { lineas ->
                lineas.take(MAX_COLA * 2)
                    .filter { it.length <= 1_000_000 }
                    .mapNotNull { linea ->
                val p = linea.split('\t')
                if (p.size < 11) return@mapNotNull null
                InformeEncolado(
                    clave = decodificar(p[0]),
                    gravedad = runCatchingSeguro {
                        GravedadDiagnostico.valueOf(p[1])
                    }.getOrDefault(GravedadDiagnostico.MEDIO),
                    resumen = decodificar(p[2]),
                    informeComprensible = decodificar(p[3]),
                    registroTecnico = decodificar(p[4]),
                    creadoMs = p[5].toLongOrNull() ?: 0L,
                    intentos = p[6].toIntOrNull() ?: 0,
                    proximoIntentoMs = p[7].toLongOrNull() ?: 0L,
                    estado = runCatchingSeguro {
                        EstadoInforme.valueOf(p[8])
                    }.getOrDefault(EstadoInforme.PENDIENTE),
                    ocurrencias = p[9].toIntOrNull() ?: 1,
                    ultimoError = decodificar(p[10])
                )
                    }.toList()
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
        runCatchingSeguro {
            // Solo se excluyen los eventos del propio envío (anti-ciclo);
            // las alertas de seguridad —alteración, copia o extracción
            // de la credencial— SÍ se informan automáticamente.
            if (evento.codigo.startsWith("telegram-envio")) return
            val config = AlmacenTelegram.leer(context)
            // Con token en la bóveda se encola siempre, también con
            // el destino anterior cancelado: la cola sale por la ruta
            // que funcione tras reconfigurar solo con el bot.
            // Sin configuración directa solo se encola con
            // consentimiento expreso aceptado (A1/M6): nada se
            // recoge «por si acaso» antes de preguntar.
            if (!config.hayToken &&
                ServicioInformes.consentimiento(context) !=
                ServicioInformes.Consentimiento.ACEPTADO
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
        val creadoMs: Long = System.currentTimeMillis(),
        /** Qué mensajes van en HTML (titular + bloque citado). */
        val esHtml: List<Boolean> = emptyList(),
        /** Log completo TXT adjunto; vacío en planes antiguos. */
        val documentoNombre: String = "",
        val documentoTxt: String = "",
        val documentoEnviado: Boolean = false
    ) {
        val terminado: Boolean
            get() = mensajeActual >= mensajes.size &&
                (documentoTxt.isBlank() || documentoEnviado)
    }

    fun serializarPlan(plan: PlanEnvio): String = buildString {
        appendLine("v2")
        appendLine(
            "${plan.creadoMs}\t${plan.mensajeActual}\t${plan.trozoActual}" +
                "\t${if (plan.documentoEnviado) 1 else 0}"
        )
        appendLine(plan.claves.size.toString())
        plan.claves.forEach { appendLine(codificar(it)) }
        appendLine(plan.mensajes.size.toString())
        plan.mensajes.forEach {
            appendLine(codificar(TelegramBot.filtrarSecretos(it)))
        }
        appendLine(
            plan.mensajes.indices.joinToString("") {
                if (plan.esHtml.getOrElse(it) { false }) "1" else "0"
            }
        )
        appendLine(codificar(plan.documentoNombre))
        appendLine(
            codificar(TelegramBot.filtrarSecretos(plan.documentoTxt))
        )
    }

    fun deserializarPlan(texto: String): PlanEnvio? = runCatchingSeguro {
        val lineas = texto.lines()
        val version = lineas.firstOrNull()
        if (version != "v1" && version != "v2") return null
        val cabecera = lineas[1].split('\t')
        var indice = 2
        val numClaves = lineas[indice++].toInt()
        val claves = (0 until numClaves).map { decodificar(lineas[indice++]) }
        val numMensajes = lineas[indice++].toInt()
        val mensajes = (0 until numMensajes).map { decodificar(lineas[indice++]) }
        if (claves.isEmpty() || mensajes.isEmpty()) return null
        if (version == "v1") {
            return PlanEnvio(
                claves = claves,
                mensajes = mensajes,
                mensajeActual = cabecera[1].toInt().coerceIn(0, mensajes.size),
                trozoActual = cabecera[2].toInt().coerceAtLeast(0),
                creadoMs = cabecera[0].toLongOrNull() ?: 0L
            )
        }
        val marcas = lineas.getOrElse(indice++) { "" }
        val marcasHtml = mensajes.indices.map { marcas.getOrNull(it) == '1' }
        val esHtml = if (marcasHtml.any { it }) marcasHtml else emptyList()
        val documentoNombre = decodificar(lineas.getOrElse(indice++) { "" })
        val documentoTxt = decodificar(lineas.getOrElse(indice) { "" })
        PlanEnvio(
            claves = claves,
            mensajes = mensajes,
            mensajeActual = cabecera[1].toInt().coerceIn(0, mensajes.size),
            trozoActual = cabecera[2].toInt().coerceAtLeast(0),
            creadoMs = cabecera[0].toLongOrNull() ?: 0L,
            esHtml = esHtml,
            documentoNombre = documentoNombre,
            documentoTxt = documentoTxt,
            documentoEnviado = cabecera.getOrNull(3) == "1"
        )
    }.getOrNull()

    private fun archivoPlan(context: Context): File =
        File(context.filesDir, "diagnostico/plan_envio.txt")

    fun leerPlan(context: Context): PlanEnvio? = synchronized(candado) {
        val f = archivoPlan(context)
        if (!f.isFile || f.length() > 4L * 1024 * 1024) null
        else runCatchingSeguro {
            deserializarPlan(
                f.inputStream().use { entrada ->
                    String(
                        LecturaLimitada.leerHasta(
                            entrada, 4 * 1024 * 1024
                        ),
                        Charsets.UTF_8
                    )
                }
            )
        }.getOrNull()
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
            runCatchingSeguro { archivoPlan(context).delete() }
            runCatchingSeguro { File(archivoPlan(context).path + ".anterior").delete() }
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
