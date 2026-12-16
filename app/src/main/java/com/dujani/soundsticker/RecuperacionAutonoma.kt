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

/**
 * Recuperación autónoma segura (fase 3).
 *
 * Solo acciones conocidas y reversibles, con respaldo previo, validación
 * posterior y registro en el historial de diagnóstico. Anti-ciclos: máximo
 * [MAX_INTENTOS] intentos por acción en 24 h; alcanzado el tope se detiene
 * y lo dice, no reintenta en bucle. Ninguna acción borra datos del usuario:
 * temporales propios de diagnóstico y latido obsoleto son lo único que se
 * retira, y queda manifiesto del respaldo.
 */
object RecuperacionAutonoma {

    const val MAX_INTENTOS = 3
    const val VENTANA_MS = 24L * 60 * 60 * 1000

    enum class Accion(val etiqueta: String) {
        LIMPIAR_TEMPORALES("Limpiar temporales propios de diagnóstico"),
        RECONCILIAR_LATIDO("Reconciliar latido obsoleto del watchdog")
    }

    data class ResultadoRecuperacion(
        val accion: Accion,
        val ejecutada: Boolean,
        val detalle: String
    )

    private fun registroIntentos(context: Context): File =
        File(context.filesDir, "diagnostico/recuperacion.log")

    fun intentosRecientes(
        context: Context, accion: Accion, ahoraMs: Long = System.currentTimeMillis()
    ): Int = runCatchingSeguro {
        registroIntentos(context).takeIf { it.isFile }?.readLines()
            ?.count { linea ->
                val partes = linea.split('\t')
                partes.size >= 2 && partes[1] == accion.name &&
                    (partes[0].toLongOrNull() ?: 0L) >= ahoraMs - VENTANA_MS
            } ?: 0
    }.getOrDefault(0)

    fun ejecutar(
        context: Context,
        accion: Accion,
        ahoraMs: Long = System.currentTimeMillis()
    ): ResultadoRecuperacion {
        if (intentosRecientes(context, accion, ahoraMs) >= MAX_INTENTOS) {
            return ResultadoRecuperacion(
                accion, false,
                "Detenida por anti-ciclos: $MAX_INTENTOS intentos en 24 h. " +
                    "Requiere revisión manual."
            )
        }
        // Respaldo previo: manifiesto con hash de lo que se va a tocar.
        val objetivos = objetivos(context, accion, ahoraMs)
        val carpetaRespaldo = File(
            context.filesDir, "diagnostico/respaldos/$ahoraMs-${accion.name}"
        )
        val manifiesto = StringBuilder()
        var respaldoOk = true
        for (objetivo in objetivos) {
            if (objetivo.isFile) {
                val destino = File(carpetaRespaldo, objetivo.name)
                val r = FileGuard.copiarProtegido(objetivo, destino)
                manifiesto.appendLine(
                    "${objetivo.path}\t${r.sha256}\t${if (r.ok) "RESPALDADO" else "FALLO"}"
                )
                if (!r.ok) respaldoOk = false
            }
        }
        if (!respaldoOk) {
            registrar(context, accion, ahoraMs, "ABORTADA respaldo no validado")
            return ResultadoRecuperacion(
                accion, false,
                "Abortada: el respaldo previo no validó; nada se tocó."
            )
        }
        if (objetivos.isNotEmpty()) {
            carpetaRespaldo.mkdirs()
            FileGuard.reemplazarAtomico(
                File(carpetaRespaldo, "manifiesto.txt"),
                manifiesto.toString().toByteArray()
            )
        }
        var retirados = 0
        for (objetivo in objetivos) {
            if (objetivo.delete()) retirados++
        }
        // Validación posterior: los objetivos ya no existen.
        val restantes = objetivos.count { it.exists() }
        val detalle = if (restantes == 0) {
            "Recuperación validada: $retirados archivo(s) retirado(s) con " +
                "respaldo en ${carpetaRespaldo.name}."
        } else {
            "Recuperación parcial: quedan $restantes archivo(s); respaldo " +
                "conservado en ${carpetaRespaldo.name}."
        }
        registrar(
            context, accion, ahoraMs,
            if (restantes == 0) "VALIDADA $detalle" else "PARCIAL $detalle"
        )
        AlmacenDiagnostico.registrarEvento(
            context,
            MotorDiagnostico.evento(
                context, "configuracion",
                "recuperacion-${accion.name.lowercase()}", TipoHallazgo.INFORMATIVO,
                GravedadDiagnostico.INFORMATIVO,
                "Recuperación autónoma: ${accion.etiqueta}",
                detalle,
                "Acción segura programada por el diagnóstico.",
                "Sin pérdida de datos del usuario; respaldo conservado.",
                "RecuperacionAutonoma",
                "Revisar el manifiesto del respaldo si algo no cuadra.",
                evidencia = detalle
            )
        )
        return ResultadoRecuperacion(accion, restantes == 0, detalle)
    }

    /** ¿Hay trabajo seguro pendiente para esta acción? */
    fun hayTrabajoPendiente(
        context: Context,
        accion: Accion,
        ahoraMs: Long = System.currentTimeMillis()
    ): Boolean = objetivos(context, accion, ahoraMs).isNotEmpty()

    /**
     * Invocación automática cuando es segura: solo ejecuta acciones con
     * objetivos reales (temporales propios viejos; latido obsoleto solo si
     * [incluirLatido], para no borrar la evidencia antes de diagnosticar).
     * Con respaldo, validación posterior y anti-ciclos de [ejecutar].
     */
    fun ejecutarSeguras(
        context: Context, incluirLatido: Boolean
    ): List<ResultadoRecuperacion> = Accion.entries
        .filter { incluirLatido || it != Accion.RECONCILIAR_LATIDO }
        .filter { hayTrabajoPendiente(context, it) }
        .map { ejecutar(context, it) }

    private fun objetivos(
        context: Context, accion: Accion, ahoraMs: Long
    ): List<File> = when (accion) {
        Accion.LIMPIAR_TEMPORALES -> {
            val carpeta = File(context.cacheDir, "diagnostico-tmp")
            carpeta.listFiles()
                ?.filter { it.isFile && ahoraMs - it.lastModified() > 3_600_000L }
                ?: emptyList()
        }
        Accion.RECONCILIAR_LATIDO -> {
            val latido = AlmacenDiagnostico.leerLatido(context)
            val marca = latido?.optLong("latido", 0L) ?: 0L
            if (marca > 0 && ahoraMs - marca > 10 * 60_000L) {
                listOf(File(context.filesDir, "diagnostico_latido.json"))
                    .filter { it.isFile }
            } else emptyList()
        }
    }

    private fun registrar(
        context: Context, accion: Accion, ahoraMs: Long, detalle: String
    ) {
        runCatchingSeguro {
            val archivo = registroIntentos(context)
            archivo.parentFile?.mkdirs()
            synchronized(this) {
                archivo.appendText("$ahoraMs\t${accion.name}\t$detalle\n")
            }
        }
    }
}
