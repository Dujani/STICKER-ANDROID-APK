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
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro local de operaciones multimedia para diagnóstico. */
object MediaTrace {

    private val LOCK = Any()
    private const val FILE = "media_trace.log"

    @JvmStatic
    fun newOperation(prefix: String): String =
        prefix + "-" + System.currentTimeMillis() + "-" +
            Integer.toHexString((Math.random() * 0x7FFFFFFF).toInt())

    @JvmStatic
    fun log(context: Context?, operation: String, message: String) {
        if (context == null) return
        synchronized(LOCK) {
            try {
                val file = File(context.filesDir, FILE)
                if (file.length() > 512 * 1024) file.delete()
                FileOutputStream(file, true).use { out ->
                    val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
                    val line = time + " [" + operation + "] " + message + "\n"
                    out.write(line.toByteArray(StandardCharsets.UTF_8))
                }
            } catch (ignored: Exception) {
            }
        }
    }

    @JvmStatic
    fun path(context: Context): String = File(context.filesDir, FILE).absolutePath
}
