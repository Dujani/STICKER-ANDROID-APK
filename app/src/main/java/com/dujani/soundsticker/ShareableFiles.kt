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
import java.io.IOException
import java.util.Locale

/**
 * Fuente única de archivos compartibles. La usan tanto la pantalla Java
 * existente como el nuevo Centro de Archivos en Compose para no mantener dos
 * listados distintos.
 */
object ShareableFiles {

    @JvmStatic
    fun collect(context: Context): List<File> {
        val files = ArrayList<File>()
        add(files, File(context.filesDir, "shared"), null, context)
        val packs = File(context.filesDir, "stickerpacks")
        packs.listFiles()?.forEach { dir ->
            if (dir.isDirectory) {
                add(files, dir, arrayOf(".webp", ".png"), context)
            }
        }
        add(files, File(context.filesDir, "motion"), arrayOf(".mp4"), context)

        val unique = ArrayList<File>()
        val seen = HashSet<String>()
        for (file in files) {
            try {
                val key = file.canonicalPath
                if (seen.add(key)) unique.add(file)
            } catch (_: IOException) {
                unique.add(file)
            }
        }
        unique.sortWith { a, b -> b.lastModified().compareTo(a.lastModified()) }
        // Sin truncar en silencio (72): el centro muestra todos con lista
        // perezosa; antes solo salían 80 sin avisar.
        return unique
    }

    private fun add(
        out: MutableList<File>,
        dir: File,
        extensions: Array<String>?,
        context: Context
    ) {
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (!file.isFile || file.length() <= 0) continue
            if (!TrashManager.isManaged(context, file)) continue
            if (extensions != null) {
                val name = file.name.lowercase(Locale.US)
                if (extensions.none { name.endsWith(it) }) continue
            }
            out.add(file)
        }
    }

    @JvmStatic
    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
