/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Modelo central del centro de diagnóstico (fase 2).
 *
 * Un solo vocabulario para todo: 24 apartados supervisados, gravedad
 * unificada CRÍTICO/ALTO/MEDIO/BAJO/INFORMATIVO y tipo de hallazgo que
 * distingue vulnerabilidad confirmada (solo con evidencia), sospecha,
 * anomalía y error operativo. Cada evento lleva doble representación:
 * informe comprensible y registro técnico, más un resumen fiel generado
 * solo desde sus propios campos (nunca inventa datos).
 */

enum class GravedadDiagnostico(val etiqueta: String) {
    CRITICO("CRÍTICO"),
    ALTO("ALTO"),
    MEDIO("MEDIO"),
    BAJO("BAJO"),
    INFORMATIVO("INFORMATIVO")
}

enum class TipoHallazgo(val etiqueta: String) {
    VULNERABILIDAD_CONFIRMADA("VULNERABILIDAD CONFIRMADA"),
    SOSPECHA("SOSPECHA"),
    ANOMALIA("ANOMALÍA"),
    ERROR_OPERATIVO("ERROR OPERATIVO"),
    INFORMATIVO("INFORMATIVO")
}

enum class EstadoApartado(val etiqueta: String) {
    CORRECTO("CORRECTO"),
    ADVERTENCIA("ADVERTENCIA"),
    ERROR("ERROR"),
    PENDIENTE("PENDIENTE"),
    NO_VERIFICABLE("NO VERIFICABLE")
}

data class ApartadoDiagnostico(
    val id: String,
    val numero: Int,
    val nombre: String,
    val descripcion: String,
    val seguridad: Boolean = false
)

object ApartadosDiagnostico {
    val TODOS: List<ApartadoDiagnostico> = listOf(
        ApartadoDiagnostico("excepciones", 1, "Excepciones no controladas",
            "Captura de fallos del proceso y último error registrado.", true),
        ApartadoDiagnostico("salidas-proceso", 2, "Salidas de proceso",
            "ApplicationExitInfo: crashes, ANR y motivos de salida.", true),
        ApartadoDiagnostico("watchdog", 3, "Watchdog, latido y ANR",
            "Latido del proceso y respuesta del hilo principal."),
        ApartadoDiagnostico("memoria", 4, "Memoria",
            "RAM disponible, presión de memoria y montón de la app."),
        ApartadoDiagnostico("almacenamiento", 5, "Almacenamiento",
            "Espacio libre y tamaño de datos/caché de la app."),
        ApartadoDiagnostico("multimedia", 6, "Multimedia y códecs",
            "Códecs de vídeo/audio que Android declara disponibles."),
        ApartadoDiagnostico("ffmpeg", 7, "FFmpeg y FFprobe",
            "Presencia, ejecución y versión de los binarios empaquetados."),
        ApartadoDiagnostico("webp", 8, "WebP animado",
            "Codificador WebP y prueba real de codificación 512×512."),
        ApartadoDiagnostico("opus", 9, "Opus y audio",
            "Codificador Opus para el audio integrado de los stickers."),
        ApartadoDiagnostico("node", 10, "Node.js integrado",
            "Presencia, ejecución y versión del motor Node empaquetado."),
        ApartadoDiagnostico("baileys", 11, "WhatsApp en segundo plano",
            "Estado observable del fondo sin leer credenciales.", true),
        ApartadoDiagnostico("red", 12, "Red y conectividad",
            "Red activa, validación, VPN y modo ONLINE/OFFLINE.", true),
        ApartadoDiagnostico("integridad-app", 13, "Integridad de la app",
            "Firma, depurabilidad, copia de seguridad y tráfico en claro.", true),
        ApartadoDiagnostico("integridad-archivos", 14, "Integridad de archivos",
            "Hashes de los archivos críticos del motor y la terminal.", true),
        ApartadoDiagnostico("permisos", 15, "Permisos",
            "Permisos concedidos, incluidos los sensibles.", true),
        ApartadoDiagnostico("componentes", 16, "Componentes exportados",
            "Actividades, servicios, receptores y proveedores expuestos.", true),
        ApartadoDiagnostico("dependencias", 17, "Dependencias y versiones",
            "Versiones declaradas y comprobables de las librerías."),
        ApartadoDiagnostico("recursos", 18, "Recursos del dispositivo",
            "Estado térmico oficial, batería, carga y núcleos."),
        ApartadoDiagnostico("compatibilidad", 19, "Compatibilidad",
            "Android, ABI, SDK objetivo y WhatsApp instalado."),
        ApartadoDiagnostico("actualizacion", 20, "Actualización",
            "Versión instalada y comprobación de versión nueva."),
        ApartadoDiagnostico("migracion", 21, "Migración de datos",
            "Cambio de versión y legibilidad de los almacenes propios."),
        ApartadoDiagnostico("modificaciones", 22, "Modificaciones inesperadas",
            "Comparación con la línea base de firma y componentes.", true),
        ApartadoDiagnostico("configuracion", 23, "Configuración y temas",
            "Tema, modo de operación e idioma legibles y en rango."),
        ApartadoDiagnostico("privacidad", 24, "Privacidad y datos",
            "Respaldo, exposición de datos y superficie sensible.", true)
    )

    fun porId(id: String): ApartadoDiagnostico? = TODOS.firstOrNull { it.id == id }
}

data class EventoDiagnostico(
    val id: String,
    val codigo: String,
    val apartadoId: String,
    val tipo: TipoHallazgo,
    val gravedad: GravedadDiagnostico,
    val problema: String,
    val descripcion: String,
    val causaProbable: String,
    val consecuencias: String,
    val componente: String,
    val fechaMs: Long,
    val recomendacion: String,
    val estadoEvento: String = "ABIERTO",
    val excepcion: String = "",
    val stack: String = "",
    val modulo: String = "",
    val versionApp: String = "",
    val dispositivo: String = "",
    val evidencia: String = "",
    val verificaciones: String = "",
    val ocurrencias: Int = 1,
    val primeraVezMs: Long = fechaMs,
    val ultimaVezMs: Long = fechaMs,
    /**
     * Cuándo se confirmó el envío de su informe (0 = aún no enviado).
     * Al confirmarse, el evento sale del historial visible; la marca
     * queda solo como registro anti-duplicados para no reenviar lo
     * mismo en cada diagnóstico horario mientras el fallo persista.
     */
    val enviadoMs: Long = 0L
) {
    val apartado: ApartadoDiagnostico? get() = ApartadosDiagnostico.porId(apartadoId)

    fun claveDedup(): String = "$apartadoId|$codigo"

    private fun fechaTexto(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ms))

    /** Resumen fiel: solo campos del propio evento, sin añadir nada. */
    fun resumen(): String =
        "[${gravedad.etiqueta}] ${apartado?.nombre ?: apartadoId}: $problema " +
            "(${tipo.etiqueta.lowercase(Locale.getDefault())}, " +
            "${fechaTexto(ultimaVezMs)}" +
            (if (ocurrencias > 1) ", $ocurrencias veces" else "") + ")"

    /** Primera representación: informe comprensible para Dujani. */
    fun informeComprensible(): String = buildString {
        appendLine("Apartado: ${apartado?.nombre ?: apartadoId}")
        appendLine("Problema: $problema")
        appendLine("Descripción: $descripcion")
        appendLine("Causa probable (hipótesis): $causaProbable")
        appendLine("Gravedad: ${gravedad.etiqueta} · Tipo: ${tipo.etiqueta}")
        appendLine("Consecuencias: $consecuencias")
        appendLine("Componente: $componente")
        appendLine("Fecha: ${fechaTexto(ultimaVezMs)}" +
            if (ocurrencias > 1) {
                " (primera vez ${fechaTexto(primeraVezMs)}, $ocurrencias veces)"
            } else {
                ""
            })
        appendLine("Recomendación: $recomendacion")
        append("Estado: $estadoEvento")
    }

    /** Segunda representación: registro técnico verificable. */
    fun registroTecnico(): String = buildString {
        appendLine("ID: $id")
        appendLine("Código: $codigo")
        appendLine("Apartado: $apartadoId")
        appendLine("Tipo: ${tipo.name} · Gravedad: ${gravedad.name}")
        if (excepcion.isNotBlank()) appendLine("Excepción: $excepcion")
        if (stack.isNotBlank()) appendLine("Stack pertinente:\n$stack")
        appendLine("Módulo: ${modulo.ifBlank { componente }}")
        appendLine("Versión de la app: ${versionApp.ifBlank { "sin datos" }}")
        appendLine("Dispositivo (mínimo): ${dispositivo.ifBlank { "sin datos" }}")
        appendLine("Evidencia: ${evidencia.ifBlank { "sin evidencia registrada" }}")
        appendLine(
            "Verificaciones: " +
                verificaciones.ifBlank { "sin verificaciones registradas" }
        )
        appendLine("Primera vez: ${fechaTexto(primeraVezMs)}")
        appendLine("Última vez: ${fechaTexto(ultimaVezMs)} · Ocurrencias: $ocurrencias")
        append("Estado: $estadoEvento")
    }
}

data class ResultadoApartado(
    val apartadoId: String,
    val estado: EstadoApartado,
    val detalle: String,
    val evidencia: String,
    val eventos: List<EventoDiagnostico> = emptyList(),
    val duracionMs: Long = 0L
) {
    val apartado: ApartadoDiagnostico? get() = ApartadosDiagnostico.porId(apartadoId)
}

data class PaginaDiagnostico(
    val elementos: List<EventoDiagnostico>,
    val pagina: Int,
    val totalPaginas: Int,
    val total: Int
)

/** Lógica pura del historial: fusión, retención, filtros y paginación. */
object LogicaHistorialDiagnostico {

    const val MAX_EVENTOS = 500
    const val RETENCION_DIAS = 90L

    /**
     * Fusiona eventos nuevos con el historial: mismo apartado+código se
     * deduplica sumando ocurrencias y actualizando la última vez; se
     * aplica retención por edad y tope de cantidad, conservando siempre
     * los más graves y recientes.
     */
    fun fusionar(
        existentes: List<EventoDiagnostico>,
        nuevos: List<EventoDiagnostico>,
        ahoraMs: Long,
        maxEventos: Int = MAX_EVENTOS,
        retencionDias: Long = RETENCION_DIAS
    ): List<EventoDiagnostico> {
        val mapa = LinkedHashMap<String, EventoDiagnostico>()
        for (evento in existentes) mapa[evento.claveDedup()] = evento
        for (nuevo in nuevos) {
            val previo = mapa[nuevo.claveDedup()]
            mapa[nuevo.claveDedup()] = if (previo == null) {
                nuevo
            } else {
                nuevo.copy(
                    id = previo.id,
                    estadoEvento = "ABIERTO",
                    ocurrencias = previo.ocurrencias + 1,
                    primeraVezMs = previo.primeraVezMs,
                    ultimaVezMs = maxOf(previo.ultimaVezMs, nuevo.ultimaVezMs),
                    // Si ya se envió y no empeoró, sigue marcado como
                    // enviado (fuera del historial, sin reenvío). Si
                    // empeora o cambia de tipo, vuelve a estar pendiente
                    // de envío y reaparece en el historial.
                    enviadoMs = if (
                        nuevo.gravedad.ordinal < previo.gravedad.ordinal ||
                        nuevo.tipo != previo.tipo ||
                        previo.estadoEvento == "RESUELTO"
                    ) 0L else previo.enviadoMs
                )
            }
        }
        val limite = ahoraMs - retencionDias * 24L * 60L * 60L * 1000L
        // Regla de Dujani: el historial solo se borra automáticamente
        // cuando el informe ya se envió. Lo abierto y sin enviar NO se
        // borra por edad ni por tope; la retención y el tope solo
        // descartan lo ya enviado o resuelto.
        val conservados = mapa.values.filter { evento ->
            val descartable = evento.enviadoMs > 0L ||
                evento.estadoEvento == "RESUELTO"
            !descartable || evento.ultimaVezMs >= limite
        }.sortedWith(
            compareBy<EventoDiagnostico> { it.gravedad.ordinal }
                .thenByDescending { it.ultimaVezMs }
        )
        if (conservados.size <= maxEventos) return conservados
        val intocables = conservados.filter {
            it.enviadoMs == 0L && it.estadoEvento != "RESUELTO"
        }
        val resto = conservados.filter {
            it.enviadoMs > 0L || it.estadoEvento == "RESUELTO"
        }.take((maxEventos - intocables.size).coerceAtLeast(0))
        return (intocables + resto).sortedWith(
            compareBy<EventoDiagnostico> { it.gravedad.ordinal }
                .thenByDescending { it.ultimaVezMs }
        )
    }

    /**
     * Eventos de una ejecución (manual o automática) que deben encolarse
     * como informe: los nuevos y los que empeoraron o cambiaron de forma
     * material. Repetir el diagnóstico sin cambios no reenvía lo mismo:
     * la agrupación anti-duplicados se respeta también aquí.
     */
    fun eventosParaInformar(
        previos: List<EventoDiagnostico>,
        nuevos: List<EventoDiagnostico>
    ): List<EventoDiagnostico> {
        val antes = previos.associateBy { it.claveDedup() }
        return nuevos.filter { nuevo ->
            val previo = antes[nuevo.claveDedup()]
            previo == null ||
                // Reapareció tras estar resuelto: se informa de nuevo.
                (previo.estadoEvento == "RESUELTO" &&
                    nuevo.estadoEvento != "RESUELTO") ||
                nuevo.gravedad.ordinal < previo.gravedad.ordinal ||
                nuevo.tipo != previo.tipo
            // Anti-duplicados horario: cambios solo de texto/evidencia
            // (espacio libre, tiempos, valores) no reenvían el mismo
            // fallo cada hora; lo ya enviado sin empeorar tampoco.
        }
    }

    /**
     * Reconcilia el historial con la ejecución actual: un evento abierto
     * cuyo apartado ahora da CORRECTO y que no se volvió a detectar pasa
     * a RESUELTO (histórico), no se presenta como fallo vigente. Las
     * menciones a componentes eliminados (Shizuku) se resuelven igual.
     * Si el fallo reaparece, la fusión lo reabre.
     */
    fun reconciliar(
        eventos: List<EventoDiagnostico>,
        resultados: List<ResultadoApartado>,
        detectados: List<EventoDiagnostico>
    ): List<EventoDiagnostico> {
        val correctos = resultados
            .filter { it.estado == EstadoApartado.CORRECTO }
            .map { it.apartadoId }.toSet()
        val clavesDetectadas = detectados.map { it.claveDedup() }.toSet()
        return eventos.map { evento ->
            val texto = (evento.problema + " " + evento.descripcion + " " +
                evento.codigo + " " + evento.componente)
                .lowercase(Locale.getDefault())
            when {
                evento.claveDedup() in clavesDetectadas ->
                    evento.copy(estadoEvento = "ABIERTO")
                "shizuku" in texto ->
                    evento.copy(estadoEvento = "RESUELTO")
                evento.apartadoId in correctos ->
                    evento.copy(estadoEvento = "RESUELTO")
                else -> evento
            }
        }
    }

    fun filtrar(
        eventos: List<EventoDiagnostico>,
        gravedad: GravedadDiagnostico? = null,
        tipo: TipoHallazgo? = null,
        apartadoId: String? = null,
        busqueda: String = ""
    ): List<EventoDiagnostico> {
        val texto = busqueda.trim().lowercase(Locale.getDefault())
        return eventos.filter { evento ->
            (gravedad == null || evento.gravedad == gravedad) &&
                (tipo == null || evento.tipo == tipo) &&
                (apartadoId == null || evento.apartadoId == apartadoId) &&
                (texto.isEmpty() || listOf(
                    evento.problema, evento.descripcion, evento.codigo,
                    evento.componente, evento.apartado?.nombre.orEmpty(),
                    evento.evidencia
                ).any { it.lowercase(Locale.getDefault()).contains(texto) })
        }.sortedWith(
            compareBy<EventoDiagnostico> { it.gravedad.ordinal }
                .thenByDescending { it.ultimaVezMs }
        )
    }

    fun paginar(
        eventos: List<EventoDiagnostico>,
        paginaSolicitada: Int,
        porPagina: Int = 10
    ): PaginaDiagnostico {
        val total = eventos.size
        val totalPaginas = if (total == 0) 1 else (total + porPagina - 1) / porPagina
        val pagina = paginaSolicitada.coerceIn(0, totalPaginas - 1)
        val desde = pagina * porPagina
        val hasta = minOf(desde + porPagina, total)
        return PaginaDiagnostico(
            elementos = if (desde >= total) emptyList() else eventos.subList(desde, hasta),
            pagina = pagina,
            totalPaginas = totalPaginas,
            total = total
        )
    }
}
