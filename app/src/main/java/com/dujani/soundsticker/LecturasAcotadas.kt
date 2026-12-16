/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import java.io.File

/**
 * B2: lecturas de archivo/red con tope y poda de temporales.
 *
 * Antes varios JSON de estado se leían con `readText()` sin límite: un
 * archivo corrupto o enorme (o una respuesta remota desbocada) podía
 * agotar la memoria. Ahora cada lectura declara su tope y devuelve
 * null si se supera, sin cargar el exceso.
 */

/** Texto del archivo si no supera [maxBytes]; null si falta o excede. */
fun File.leerTextoConTope(maxBytes: Int): String? {
    if (!isFile || length() > maxBytes) return null
    val bytes = leerBytesConTope(maxBytes) ?: return null
    return String(bytes, Charsets.UTF_8)
}

/** Bytes del archivo si no supera [maxBytes]; null si falta o excede. */
fun File.leerBytesConTope(maxBytes: Int): ByteArray? {
    if (!isFile || length() > maxBytes) return null
    return inputStream().use { entrada ->
        val bytes = LecturaLimitada.leerHasta(entrada, maxBytes + 1)
        if (bytes.size > maxBytes) null else bytes
    }
}

/** Lee un flujo de red con tope; lo que exceda no se carga en memoria. */
fun leerFlujoTextoConTope(
    flujo: java.io.InputStream?, maxBytes: Int = 1_048_576
): String {
    if (flujo == null) return ""
    val bytes = flujo.use { LecturaLimitada.leerHasta(it, maxBytes) }
    return String(bytes, Charsets.UTF_8)
}

/**
 * Cuotas de temporales: borra primero lo más viejo que [maxEdadMs] y
 * después, de más viejo a más nuevo, hasta bajar de [maxBytes].
 * Devuelve cuántos archivos se borraron. Solo toca [carpeta].
 */
object CuotasTemporales {

    fun podar(
        carpeta: File,
        maxBytes: Long,
        maxEdadMs: Long,
        ahoraMs: Long = System.currentTimeMillis()
    ): Int {
        if (!carpeta.isDirectory) return 0
        val archivos = carpeta.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var borrados = 0
        var total = archivos.sumOf { it.length() }
        val iterador = archivos.iterator()
        while (iterador.hasNext()) {
            val archivo = iterador.next()
            val caducado = ahoraMs - archivo.lastModified() > maxEdadMs
            if (!caducado && total <= maxBytes) break
            val tamano = archivo.length()
            if (archivo.delete()) {
                borrados++
                total -= tamano
            }
        }
        return borrados
    }
}
