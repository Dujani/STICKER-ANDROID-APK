package com.dujani.soundsticker

import android.content.Context
import java.io.File

/**
 * Prepara el entorno privado de la terminal integrada.
 *
 * Android 16 bloquea la ejecución de archivos situados en el directorio
 * privado de la app, así que aquí solo se guardan datos y scripts: la CLI se
 * ejecuta con `/system/bin/sh` y los binarios nativos (Node.js, FFmpeg) se
 * leen desde `nativeLibraryDir`, que sí es ejecutable.
 */
object TerminalEnvironment {

    /** Versión del guion de la CLI; al cambiarla se reescribe en el próximo arranque. */
    const val VERSION = "1"

    class Spec(
        val shell: String,
        val cwd: String,
        val env: Array<String>,
        val home: String,
        val nativeLib: String
    )

    fun prepare(context: Context): Spec {
        val root = File(context.filesDir, "terminal")
        val bin = File(root, "bin")
        File(root, "home").mkdirs()
        bin.mkdirs()
        File(root, "tareas").mkdirs()
        File(root, "registros").mkdirs()
        File(root, "tmp").mkdirs()

        copyAsset(context, "terminal/sticker.sh", File(bin, "sticker.sh"))
        copyAsset(context, "terminal/profile.sh", File(root, "profile.sh"))

        val nativeLib = context.applicationInfo.nativeLibraryDir ?: ""
        val path = root.absolutePath
        val env = arrayOf(
            "HOME=$path/home",
            "PWD=$path/home",
            "STICKER_HOME=$path",
            "STICKER_NATIVELIB=$nativeLib",
            "TMPDIR=$path/tmp",
            "PATH=$path/bin:/system/bin:/system/xbin",
            "ENV=$path/profile.sh",
            "TERM=xterm-256color",
            "LANG=es_ES.UTF-8",
            "LC_ALL=es_ES.UTF-8",
            "ANDROID_DATA=/data",
            "ANDROID_ROOT=/system"
        )
        return Spec("/system/bin/sh", "$path/home", env, path, nativeLib)
    }

    private fun copyAsset(context: Context, asset: String, destination: File) {
        context.assets.open(asset).use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        }
        destination.setReadable(true, true)
        destination.setExecutable(true, true)
    }
}
