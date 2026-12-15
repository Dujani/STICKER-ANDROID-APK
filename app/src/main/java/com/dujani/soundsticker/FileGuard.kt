package com.dujani.soundsticker

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * File Guard (fase 3): ninguna escritura protegida toca el original hasta
 * que el temporal está completo y validado.
 *
 * Protocolo: comprobar espacio → escribir temporal en la misma carpeta →
 * fsync → SHA-256 del temporal (y contra el esperado si se da) → copia de
 * la versión anterior → reemplazo atómico (rename) → verificar hash final.
 * Si algo falla, el original queda intacto y el temporal se retira. Con
 * espacio insuficiente se detiene antes de cualquier operación destructiva.
 * Protege registros, configuración y bases de datos: esas rutas solo deben
 * escribirse a través de esta guardia.
 */
object FileGuard {

    data class ResultadoGuardia(
        val ok: Boolean,
        val detalle: String,
        val sha256: String = "",
        val copiaAnterior: File? = null
    )

    private val SEGMENTOS_PROTEGIDOS = setOf(
        "diagnostico", "config", "databases", "shared_prefs", "datastore"
    )

    fun esRutaProtegida(archivo: File): Boolean =
        archivo.path.split(File.separatorChar).any { it in SEGMENTOS_PROTEGIDOS } ||
            archivo.extension.lowercase() in setOf("db", "sqlite", "sqlite3")

    fun sha256(datos: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(datos)
            .joinToString("") { "%02x".format(it) }

    fun sha256(archivo: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        archivo.inputStream().use { entrada ->
            val bufer = ByteArray(64 * 1024)
            while (true) {
                val leidos = entrada.read(bufer)
                if (leidos <= 0) break
                md.update(bufer, 0, leidos)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Espacio necesario: temporal + copia anterior + margen. Si no cabe,
     * no se empieza nada destructivo.
     */
    fun espacioSuficiente(destino: File, bytesNuevos: Long): Boolean {
        val carpeta = destino.absoluteFile.parentFile ?: return false
        val anterior = if (destino.isFile) destino.length() else 0L
        val necesario = bytesNuevos + anterior + 64 * 1024L
        return carpeta.usableSpace >= necesario
    }

    // Candados por destino: dos reemplazos del mismo archivo no se
    // entrelazan (temporal/copia/rename) entre hilos.
    private val candados = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun reemplazarAtomico(
        destino: File,
        contenido: ByteArray,
        shaEsperado: String? = null,
        conservarAnterior: Boolean = true
    ): ResultadoGuardia {
        val clave = runCatchingSeguro { destino.canonicalPath }
            .getOrDefault(destino.absolutePath)
        val candado = candados.computeIfAbsent(clave) { Any() }
        return synchronized(candado) {
            reemplazarSinCandado(
                destino, contenido, shaEsperado, conservarAnterior
            )
        }
    }

    private fun reemplazarSinCandado(
        destino: File,
        contenido: ByteArray,
        shaEsperado: String? = null,
        conservarAnterior: Boolean = true
    ): ResultadoGuardia {
        val carpeta = destino.absoluteFile.parentFile
            ?: return ResultadoGuardia(false, "Destino sin carpeta padre.")
        if (!carpeta.exists() && !carpeta.mkdirs()) {
            return ResultadoGuardia(false, "No se pudo crear ${carpeta.path}.")
        }
        if (!espacioSuficiente(destino, contenido.size.toLong())) {
            return ResultadoGuardia(
                false,
                "Espacio insuficiente (${carpeta.usableSpace} bytes libres); " +
                    "operación detenida sin tocar el original."
            )
        }
        val shaContenido = sha256(contenido)
        if (shaEsperado != null && !shaEsperado.equals(shaContenido, true)) {
            return ResultadoGuardia(
                false,
                "SHA-256 del contenido no coincide con el esperado; " +
                    "original intacto."
            )
        }
        val temporal = File(carpeta, ".${destino.name}.guard-${System.nanoTime()}.tmp")
        var copia: File? = null
        return try {
            FileOutputStream(temporal).use { salida ->
                salida.write(contenido)
                salida.flush()
                salida.channel.force(true)
            }
            if (sha256(temporal) != shaContenido) {
                temporal.delete()
                return ResultadoGuardia(
                    false, "El temporal no validó su SHA-256; original intacto."
                )
            }
            if (conservarAnterior && destino.isFile) {
                copia = File(carpeta, "${destino.name}.anterior")
                val copiaTmp = File(carpeta, ".${destino.name}.anterior.tmp")
                destino.inputStream().use { e ->
                    FileOutputStream(copiaTmp).use { s ->
                        e.copyTo(s); s.flush(); s.channel.force(true)
                    }
                }
                if (sha256(copiaTmp) != sha256(destino)) {
                    copiaTmp.delete(); temporal.delete()
                    return ResultadoGuardia(
                        false,
                        "La copia anterior no validó; original intacto."
                    )
                }
                mover(copiaTmp, copia)
            }
            mover(temporal, destino)
            if (sha256(destino) != shaContenido) {
                // Restaurar la anterior si el resultado no valida.
                copia?.takeIf { it.isFile }?.let { mover(it, destino) }
                return ResultadoGuardia(
                    false,
                    "El archivo final no validó su SHA-256; se restauró la " +
                        "versión anterior."
                )
            }
            ResultadoGuardia(
                true,
                "Reemplazo atómico validado por SHA-256" +
                    if (copia != null) " con copia anterior conservada." else ".",
                shaContenido, copia
            )
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            runCatchingSeguro { temporal.delete() }
            ResultadoGuardia(
                false,
                "Fallo de guardia (${t.javaClass.simpleName}: ${t.message}); " +
                    "el original no se sustituyó."
            )
        }
    }

    /**
     * Copia protegida archivo→archivo con el mismo protocolo, por
     * streaming con cuota: nunca se carga el origen entero en memoria.
     */
    fun copiarProtegido(origen: File, destino: File): ResultadoGuardia {
        if (!origen.isFile) {
            return ResultadoGuardia(false, "Origen inexistente: ${origen.path}")
        }
        if (origen.length() > 64L * 1024 * 1024) {
            return ResultadoGuardia(
                false, "Origen demasiado grande para copia protegida."
            )
        }
        val contenido = origen.inputStream().buffered().use { entrada ->
            LecturaLimitada.leerHasta(entrada, 64 * 1024 * 1024)
        }
        return reemplazarAtomico(destino, contenido, sha256(contenido))
    }

    private fun mover(desde: File, hasta: File) {
        try {
            Files.move(
                desde.toPath(), hasta.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(
                desde.toPath(), hasta.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }
}
