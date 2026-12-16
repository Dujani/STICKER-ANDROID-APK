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
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Administrador único de los guiones que ejecuta la terminal integrada.
 *
 * Motivo: Android no permite ejecutar archivos del directorio privado de la
 * app, así que los guiones se interpretan con `/system/bin/sh <archivo>`. Ese
 * archivo debe estar escrito, sincronizado y validado **antes** de lanzar el
 * proceso; si no, el shell devuelve «No such file or directory» (código 127)
 * y el envío nunca llega a Baileys.
 *
 * Todas las funciones de envío, vinculación y diagnóstico usan este objeto.
 * Nunca se borra un guion recién creado: la limpieza solo toca archivos con
 * más de [MAX_EDAD_MS] de antigüedad.
 */
object TerminalScriptManager {

    /** Los guiones de una ejecución en curso duran minutos, no horas. */
    private const val MAX_EDAD_MS = 6L * 60L * 60L * 1000L

    /** Último guion reclamado (compatibilidad con versiones anteriores). */
    private const val CLAVE_EJECUTADO = "ultimo_guion_ejecutado"

    /** Registro persistente de operaciones reclamadas: ruta -> instante. */
    private const val CLAVE_REGISTRO = "guiones_ejecutados"
    private const val MAX_REGISTRO = 200

    data class Guion(val archivo: File, val comando: String)

    @JvmStatic
    fun directorio(context: Context): File {
        val tmp = File(context.filesDir, "terminal/tmp")
        if (!tmp.isDirectory && !tmp.mkdirs()) {
            throw IOException("No se pudo crear el directorio temporal de la terminal.")
        }
        return tmp
    }

    /**
     * Escribe el guion de forma atómica: primero un archivo parcial, se
     * sincroniza en disco y solo entonces se renombra al nombre definitivo.
     * Así el shell nunca puede ver un archivo a medio escribir.
     */
    @JvmStatic
    @Synchronized
    fun crear(context: Context, prefijo: String, contenido: String): File {
        if (contenido.isBlank()) {
            throw IOException("El guion de la terminal está vacío.")
        }
        val dir = directorio(context)
        var sello = System.currentTimeMillis()
        var definitivo = File(dir, "$prefijo-$sello.sh")
        while (definitivo.exists()) {
            sello += 1L
            definitivo = File(dir, "$prefijo-$sello.sh")
        }
        val parcial = File(dir, ".$prefijo-$sello.part")
        try {
            FileOutputStream(parcial).use { salida ->
                salida.write(contenido.toByteArray(Charsets.UTF_8))
                salida.flush()
                salida.fd.sync()
            }
            parcial.setReadable(true, true)
            parcial.setExecutable(true, true)
            // Publicación sin sobrescribir: createLink falla si el
            // nombre ya existe (renameTo lo pisaría en silencio).
            try {
                java.nio.file.Files.createLink(
                    definitivo.toPath(), parcial.toPath()
                )
                parcial.delete()
            } catch (_: java.nio.file.FileAlreadyExistsException) {
                throw IOException(
                    "Ya existe un guion con ese nombre; inténtalo de nuevo."
                )
            } catch (_: UnsupportedOperationException) {
                if (definitivo.exists() || !parcial.renameTo(definitivo)) {
                    throw IOException(
                        "No se pudo publicar el guion de la terminal."
                    )
                }
            } catch (_: IOException) {
                // Android puede prohibir enlaces duros en el
                // almacenamiento de la app (FileSystemException
                // «definitivo -> parcial: Operation not permitted»):
                // era el error de compatibilidad al enviar. El nombre
                // definitivo es único y este método es sincronizado,
                // así que renombrar no sobrescribe ningún guion.
                if (definitivo.exists() || !parcial.renameTo(definitivo)) {
                    throw IOException(
                        "No se pudo publicar el guion de la terminal."
                    )
                }
            }
        } finally {
            if (parcial.exists()) parcial.delete()
        }
        validar(definitivo)?.let { throw IOException(it) }
        return definitivo
    }

    /**
     * Devuelve `null` si el guion se puede ejecutar o un mensaje en español
     * que explica exactamente qué falta. Se comprueba antes de lanzar el
     * proceso: nunca se intenta ejecutar un archivo inexistente.
     */
    @JvmStatic
    fun validar(archivo: File?): String? {
        if (archivo == null) return "No se preparó el guion de la terminal."
        if (!archivo.exists()) return "El guion no existe: ${archivo.name}"
        if (!archivo.isFile) return "El guion no es un archivo válido."
        if (archivo.length() <= 0L) return "El guion está vacío."
        if (!archivo.canRead()) return "El guion no se puede leer."
        val primera = runCatchingSeguro {
            archivo.bufferedReader().use { it.readLine() }
        }.getOrNull()
        if (primera == null || !primera.startsWith("#!")) {
            return "El guion no tiene intérprete (#!)."
        }
        val shell = File("/system/bin/sh")
        if (!shell.isFile || !shell.canExecute()) {
            return "No está disponible el intérprete /system/bin/sh."
        }
        return null
    }

    /**
     * Crea y valida el guion. Si la primera creación no queda válida se
     * reintenta **una sola vez** la creación; jamás se reintenta el envío, para
     * no duplicar mensajes.
     */
    @JvmStatic
    fun guion(context: Context, prefijo: String, contenido: String): Guion {
        var archivo = crear(context, prefijo, contenido)
        var problema = validar(archivo)
        if (problema != null) {
            archivo = crear(context, prefijo, contenido)
            problema = validar(archivo)
            if (problema != null) throw IOException(problema)
        }
        return Guion(archivo, comando(archivo))
    }

    /**
     * Reclama la ejecución de un guion **una sola vez**, aunque la actividad
     * se recree (rotación, cambio de tema, muerte del proceso). Sin esto, al
     * reconstruirse la pantalla se volvería a lanzar el mismo guion y el
     * mensaje podría enviarse dos veces.
     *
     * Devuelve `true` la primera vez y `false` si ese guion ya se lanzó.
     */
    @JvmStatic
    fun reclamarEjecucion(context: Context, guion: File): Boolean {
        val prefs = context.getSharedPreferences("terminal_auto", Context.MODE_PRIVATE)
        synchronized(prefs) {
            // Registro por operación, no solo el último: A→B→A no reejecuta
            // A. La clave es la ruta única del guion (cada envío crea el
            // suyo) y el registro persiste entre recreaciones/procesos.
            val registro = try {
                org.json.JSONObject(prefs.getString(CLAVE_REGISTRO, "{}") ?: "{}")
            } catch (_: Exception) {
                org.json.JSONObject()
            }
            if (registro.has(guion.absolutePath) ||
                prefs.getString(CLAVE_EJECUTADO, null) == guion.absolutePath
            ) {
                return false
            }
            registro.put(guion.absolutePath, System.currentTimeMillis())
            // Poda: se conservan las operaciones más recientes.
            if (registro.length() > MAX_REGISTRO) {
                val claves = registro.keys().asSequence()
                    .sortedBy { registro.optLong(it, 0L) }
                    .toList()
                for (clave in claves.take(registro.length() - MAX_REGISTRO)) {
                    registro.remove(clave)
                }
            }
            // commit=true y comprobado: el registro debe estar en disco
            // antes de ejecutar, o un reinicio reejecutaría el guion.
            prefs.edit(commit = true) {
                putString(CLAVE_REGISTRO, registro.toString())
                putString(CLAVE_EJECUTADO, guion.absolutePath)
            }
            if (prefs.getString(CLAVE_EJECUTADO, null) != guion.absolutePath) {
                return false
            }
            return true
        }
    }

    /** Comando seguro para la terminal: shell + ruta citada. */
    @JvmStatic
    fun comando(archivo: File): String = "/system/bin/sh " + citar(archivo.absolutePath)

    /**
     * Comando para ejecutar la CLI en una sesión no interactiva (`sh -c`).
     * `profile.sh` solo se carga en sesiones interactivas, así que la función
     * `sticker` no existe ahí: hay que invocar `bin/sticker.sh` directamente.
     */
    @JvmStatic
    fun comandoSticker(argumentos: String): String =
        "exec /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" $argumentos"

    @JvmStatic
    fun citar(texto: String): String = "'" + texto.replace("'", "'\\''") + "'"

    /**
     * Limpia guiones y resultados antiguos. Se llama al abrir la app y respeta
     * [retener] (rutas en uso). Un guion de un envío en curso nunca se borra
     * porque su antigüedad es de minutos.
     */
    @JvmStatic
    @JvmOverloads
    @Synchronized
    fun limpiarAntiguos(context: Context, retener: Set<String> = emptySet()) {
        val dir = runCatchingSeguro { directorio(context) }.getOrNull() ?: return
        val limite = System.currentTimeMillis() - MAX_EDAD_MS
        dir.listFiles()?.forEach { archivo ->
            if (!archivo.isFile) return@forEach
            if (archivo.absolutePath in retener) return@forEach
            if (archivo.name.startsWith(".")) return@forEach
            if (!archivo.name.endsWith(".sh") && !archivo.name.endsWith(".json")) return@forEach
            if (archivo.lastModified() in 1L..limite) archivo.delete()
        }
    }
}
