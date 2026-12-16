package com.dujani.soundsticker

import android.content.Context
import android.os.Build
import org.junit.Assume
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Entorno de ejecución aislado para las pruebas de la CLI.
 *
 * Las pruebas nunca deben tocar la sesión real de WhatsApp del usuario: un
 * `@Before` que borraba `whatsapp/auth` dejaba la cuenta desvinculada. Aquí se
 * crea un STICKER_HOME temporal cuyo único contenido compartido es el motor
 * Node (enlace simbólico); credenciales, tareas, salidas y perfiles viven en
 * el directorio temporal.
 *
 * El borrado NO sigue enlaces simbólicos: `File.deleteRecursively()` sí los
 * seguía y llegó a vaciar el motor Node real.
 */
object EntornoPrueba {

    /**
     * Los binarios nativos (FFmpeg, Node, terminal) solo existen para
     * ARM64, el destino real. En emulador x86_64 esas pruebas se
     * omiten con causa visible en vez de fallar por timeout/crash.
     */
    fun requiereArm64() {
        Assume.assumeTrue(
            "Requiere binarios ARM64; ABI del dispositivo: " +
                Build.SUPPORTED_ABIS.joinToString(),
            // El puente de traducción x86 anuncia arm64-v8a en
            // SUPPORTED_ABIS aunque los binarios no corran: manda
            // la ABI primaria del dispositivo.
            Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a"
        )
    }

    /** Crea un STICKER_HOME vacío con el motor Node enlazado. */
    fun crear(context: Context, spec: TerminalEnvironment.Spec, nombre: String): File {
        val home = File(context.cacheDir, "entorno-prueba/$nombre")
        borrarSinSeguirEnlaces(home.toPath())
        home.mkdirs()
        val nodo = File(home, "node")
        val motor = File(spec.home, "node")
        if (!motor.isDirectory) {
            throw IOException("El motor Node no está instalado en ${motor.absolutePath}")
        }
        Files.createSymbolicLink(nodo.toPath(), motor.toPath())
        return home
    }

    /**
     * Prepara el mismo intérprete y entorno que la terminal, pero con
     * STICKER_HOME apuntando al directorio aislado.
     */
    fun proceso(
        spec: TerminalEnvironment.Spec,
        home: File,
        vararg args: String
    ): ProcessBuilder {
        val pb = ProcessBuilder(
            "/system/bin/sh",
            File(spec.home, "bin/sticker.sh").absolutePath,
            *args
        )
        pb.redirectErrorStream(true)
        pb.directory(home)
        val env = pb.environment()
        env.clear()
        for (entry in spec.env) {
            val i = entry.indexOf('=')
            if (i > 0) env[entry.substring(0, i)] = entry.substring(i + 1)
        }
        env["STICKER_HOME"] = home.absolutePath
        env["HOME"] = home.absolutePath
        env["PWD"] = home.absolutePath
        return pb
    }

    /**
     * Borra un árbol sin atravesar enlaces simbólicos.
     *
     * `walkFileTree` sin `FOLLOW_LINKS` entrega el propio enlace en
     * `visitFile`; ahí se borra el enlace, nunca el directorio de destino.
     */
    private fun borrarSinSeguirEnlaces(raiz: Path) {
        if (!Files.exists(raiz, LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(
            raiz,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(
                    file: Path,
                    attrs: BasicFileAttributes
                ): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(
                    file: Path,
                    exc: IOException
                ): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(
                    dir: Path,
                    exc: IOException?
                ): FileVisitResult {
                    Files.deleteIfExists(dir)
                    return FileVisitResult.CONTINUE
                }
            }
        )
    }
}
