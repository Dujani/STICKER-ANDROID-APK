/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.content.edit
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistencia del centro de diagnóstico: historial de eventos con
 * retención, línea base de integridad, latido del watchdog y última
 * ejecución. Todo en el almacén privado de la app, escritura atómica.
 * Nunca guarda credenciales ni contenido de mensajes.
 */
object AlmacenDiagnostico {

    private const val ARCHIVO_HISTORIAL = "diagnostico_historial.json"
    private const val ARCHIVO_BASE = "diagnostico_linea_base.json"
    private const val ARCHIVO_LATIDO = "diagnostico_latido.json"
    private const val PREFS = "diagnostico_centro"
    private val candado = Any()

    // -- Historial de eventos --------------------------------------------

    fun leerEventos(context: Context): List<EventoDiagnostico> = synchronized(candado) {
        val archivo = File(context.filesDir, ARCHIVO_HISTORIAL)
        if (!archivo.isFile) return emptyList()
        if (archivo.length() > 8L * 1024 * 1024) return emptyList()
        val texto = runCatchingSeguro {
            archivo.inputStream().use { entrada ->
                String(
                    LecturaLimitada.leerHasta(entrada, 8 * 1024 * 1024),
                    Charsets.UTF_8
                )
            }
        }.getOrNull() ?: return emptyList()
        val arreglo = runCatchingSeguro { JSONArray(texto) }.getOrNull() ?: return emptyList()
        (0 until arreglo.length()).mapNotNull { indice ->
            arreglo.optJSONObject(indice)?.let { desdeJson(it) }
        }
    }

    fun guardarEventos(context: Context, eventos: List<EventoDiagnostico>) {
        synchronized(candado) { escribirEventos(context, eventos) }
    }

    /** Registra un evento suelto (watchdog, excepción) con deduplicación. */
    fun registrarEvento(context: Context, evento: EventoDiagnostico) {
        synchronized(candado) {
            val fusionados = LogicaHistorialDiagnostico.fusionar(
                leerEventosSinCandado(context), listOf(evento),
                System.currentTimeMillis()
            )
            escribirEventos(context, fusionados)
        }
        // Cola de informes: solo con consentimiento y gravedad suficiente;
        // sin red queda persistente y WorkManager la envía al volver.
        ColaInformes.encolarEvento(context, evento)
    }

    /**
     * Marca como enviados los eventos cuyas claves confirmó el envío:
     * salen del historial visible automáticamente solo entonces. Lo no
     * enviado permanece siempre.
     */
    fun marcarEnviados(context: Context, claves: Set<String>) {
        if (claves.isEmpty()) return
        synchronized(candado) {
            val ahora = System.currentTimeMillis()
            val eventos = leerEventosSinCandado(context).map { evento ->
                if (evento.claveDedup() in claves && evento.enviadoMs == 0L) {
                    evento.copy(enviadoMs = ahora)
                } else evento
            }
            escribirEventos(context, eventos)
        }
    }

    /**
     * Solo descarta lo ya enviado o resuelto; nunca borra un informe
     * que aún no se ha enviado.
     */
    fun borrarHistorial(context: Context) {
        synchronized(candado) {
            val eventos = leerEventosSinCandado(context).filter {
                it.enviadoMs == 0L && it.estadoEvento != "RESUELTO"
            }
            escribirEventos(context, eventos)
        }
    }

    // -- Filtros del historial (persistentes) -----------------------------
    // Por defecto TODAS (gravedad) y TODOS (tipo); la elección queda
    // guardada y se restaura al volver a abrir el diagnóstico.

    fun leerFiltrosHistorial(
        context: Context
    ): Pair<GravedadDiagnostico?, TipoHallazgo?> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val gravedad = prefs.getString("filtro_gravedad", "")
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatchingSeguro { GravedadDiagnostico.valueOf(it) }.getOrNull() }
        val tipo = prefs.getString("filtro_tipo", "")
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatchingSeguro { TipoHallazgo.valueOf(it) }.getOrNull() }
        return gravedad to tipo
    }

    fun guardarFiltrosHistorial(
        context: Context,
        gravedad: GravedadDiagnostico?,
        tipo: TipoHallazgo?
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("filtro_gravedad", gravedad?.name ?: "")
            putString("filtro_tipo", tipo?.name ?: "")
        }
    }

    private fun leerEventosSinCandado(context: Context): List<EventoDiagnostico> {
        val archivo = File(context.filesDir, ARCHIVO_HISTORIAL)
        if (!archivo.isFile) return emptyList()
        if (archivo.length() > 8L * 1024 * 1024) return emptyList()
        val texto = runCatchingSeguro {
            archivo.inputStream().use { entrada ->
                String(
                    LecturaLimitada.leerHasta(entrada, 8 * 1024 * 1024),
                    Charsets.UTF_8
                )
            }
        }.getOrNull() ?: return emptyList()
        val arreglo = runCatchingSeguro { JSONArray(texto) }.getOrNull() ?: return emptyList()
        return (0 until arreglo.length()).mapNotNull { indice ->
            arreglo.optJSONObject(indice)?.let { desdeJson(it) }
        }
    }

    private fun escribirEventos(context: Context, eventos: List<EventoDiagnostico>) {
        // Retención acotada al escribir: como mucho 500 eventos,
        // conservando siempre los no enviados/resueltos recientes.
        val acotados = if (eventos.size <= 500) eventos else {
            val protegidos = eventos.filter {
                it.enviadoMs == 0L && it.estadoEvento != "RESUELTO"
            }
            val resto = eventos.filter { it !in protegidos }
                .takeLast((500 - protegidos.size).coerceAtLeast(0))
            (protegidos + resto).sortedBy { it.fechaMs }
        }
        val arreglo = JSONArray()
        for (evento in acotados) arreglo.put(aJson(evento))
        escribirAtomico(File(context.filesDir, ARCHIVO_HISTORIAL), arreglo.toString())
    }

    private fun aJson(e: EventoDiagnostico): JSONObject = JSONObject().apply {
        // Filtrado de secretos también en el historial local: ningún texto
        // con forma de token queda guardado en disco.
        fun limpio(texto: String) = TelegramBot.filtrarSecretos(texto)
        put("id", limpio(e.id))
        put("codigo", limpio(e.codigo))
        put("apartadoId", limpio(e.apartadoId))
        put("tipo", e.tipo.name)
        put("gravedad", e.gravedad.name)
        put("problema", limpio(e.problema))
        put("descripcion", limpio(e.descripcion))
        put("causaProbable", limpio(e.causaProbable))
        put("consecuencias", limpio(e.consecuencias))
        put("componente", limpio(e.componente))
        put("fechaMs", e.fechaMs)
        put("recomendacion", limpio(e.recomendacion))
        put("estadoEvento", limpio(e.estadoEvento))
        put("excepcion", limpio(e.excepcion))
        put("stack", limpio(e.stack))
        put("modulo", limpio(e.modulo))
        put("versionApp", limpio(e.versionApp))
        put("dispositivo", limpio(e.dispositivo))
        put("evidencia", limpio(e.evidencia))
        put("verificaciones", limpio(e.verificaciones))
        put("ocurrencias", e.ocurrencias)
        put("primeraVezMs", e.primeraVezMs)
        put("ultimaVezMs", e.ultimaVezMs)
        put("enviadoMs", e.enviadoMs)
    }

    private fun desdeJson(o: JSONObject): EventoDiagnostico? = runCatchingSeguro {
        fun limpio(clave: String, defecto: String = "") =
            TelegramBot.filtrarSecretos(o.optString(clave, defecto))
        EventoDiagnostico(
            id = limpio("id"),
            codigo = limpio("codigo"),
            apartadoId = limpio("apartadoId"),
            tipo = TipoHallazgo.valueOf(o.optString("tipo", "INFORMATIVO")),
            gravedad = GravedadDiagnostico.valueOf(
                o.optString("gravedad", "INFORMATIVO")
            ),
            problema = limpio("problema"),
            descripcion = limpio("descripcion"),
            causaProbable = limpio("causaProbable"),
            consecuencias = limpio("consecuencias"),
            componente = limpio("componente"),
            fechaMs = o.optLong("fechaMs"),
            recomendacion = limpio("recomendacion"),
            estadoEvento = limpio("estadoEvento", "ABIERTO"),
            excepcion = limpio("excepcion"),
            stack = limpio("stack"),
            modulo = limpio("modulo"),
            versionApp = limpio("versionApp"),
            dispositivo = limpio("dispositivo"),
            evidencia = limpio("evidencia"),
            verificaciones = limpio("verificaciones"),
            ocurrencias = o.optInt("ocurrencias", 1),
            primeraVezMs = o.optLong("primeraVezMs", o.optLong("fechaMs")),
            ultimaVezMs = o.optLong("ultimaVezMs", o.optLong("fechaMs")),
            enviadoMs = o.optLong("enviadoMs", 0L)
        )
    }.getOrNull()

    // -- Línea base de integridad ----------------------------------------

    fun leerLineaBase(context: Context): JSONObject? {
        val archivo = File(context.filesDir, ARCHIVO_BASE)
        if (!archivo.isFile) return null
        return runCatchingSeguro {
            JSONObject(archivo.leerTextoConTope(1_048_576) ?: return@runCatchingSeguro null)
        }.getOrNull()
    }

    fun guardarLineaBase(context: Context, datos: JSONObject) {
        escribirAtomico(File(context.filesDir, ARCHIVO_BASE), datos.toString())
    }

    // -- Latido del watchdog ----------------------------------------------

    fun escribirLatido(context: Context, marcaMs: Long, arranqueMs: Long) {
        val datos = JSONObject().apply {
            put("latido", marcaMs)
            put("arranqueProceso", arranqueMs)
            put("pid", android.os.Process.myPid())
        }
        escribirAtomico(File(context.filesDir, ARCHIVO_LATIDO), datos.toString())
    }

    fun leerLatido(context: Context): JSONObject? {
        val archivo = File(context.filesDir, ARCHIVO_LATIDO)
        if (!archivo.isFile) return null
        return runCatchingSeguro {
            JSONObject(archivo.leerTextoConTope(1_048_576) ?: return@runCatchingSeguro null)
        }.getOrNull()
    }

    // -- Última ejecución y versión vista ---------------------------------

    fun guardarUltimaEjecucion(context: Context, modo: String, marcaMs: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("ultimo_modo", modo)
            putLong("ultima_ejecucion", marcaMs)
        }
    }

    fun ultimaEjecucion(context: Context): Pair<String, Long>? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val marca = prefs.getLong("ultima_ejecucion", 0L)
        if (marca <= 0L) return null
        return (prefs.getString("ultimo_modo", "") ?: "") to marca
    }

    /** Último versionCode registrado por el diagnóstico (-1 si ninguno). */
    fun versionVista(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("version_vista", -1L)

    /** Devuelve la versión vista antes y registra la actual (migración). */
    fun registrarVersionVista(context: Context, versionCode: Long): Long {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val anterior = prefs.getLong("version_vista", -1L)
        if (anterior != versionCode) {
            prefs.edit { putLong("version_vista", versionCode) }
        }
        return anterior
    }

    private fun escribirAtomico(archivo: File, texto: String) {
        runCatchingSeguro {
            archivo.parentFile?.mkdirs()
            val temporal = File(archivo.parentFile, archivo.name + ".tmp")
            temporal.writeText(texto)
            if (!temporal.renameTo(archivo)) {
                archivo.writeText(texto)
                temporal.delete()
            }
        }
    }
}
