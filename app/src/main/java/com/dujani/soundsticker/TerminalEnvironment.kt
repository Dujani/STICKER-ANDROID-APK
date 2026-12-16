/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.ZipInputStream

/**
 * Prepara el entorno privado de la terminal integrada.
 *
 * Android 16 bloquea la ejecución de archivos situados en el directorio
 * privado de la app, así que aquí solo se guardan datos y scripts: la CLI se
 * ejecuta con `/system/bin/sh` y los binarios nativos (Node.js, FFmpeg) se
 * leen desde `nativeLibraryDir`, que sí es ejecutable.
 */
object TerminalEnvironment {

    /** Versión del entorno; al cambiarla se reescriben guiones y motor Node. */
    const val VERSION = "92"

    class Spec(
        val shell: String,
        val cwd: String,
        val env: Array<String>,
        val home: String,
        val nativeLib: String
    )

    @Synchronized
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
        instalarMotorWhatsApp(context, root)
        prepararTls(root)

        // Nombre del prompt personalizado en la terminal (PERSONALIZAR);
        // se sanea igual que en la interfaz y viaja en el entorno para que
        // cada sesión nueva nazca ya con «<nombre>>».
        val prompt = context.getSharedPreferences("terminal", Context.MODE_PRIVATE)
            .getString("prompt_nombre", "sticker")
            ?.filter { it.isLetterOrDigit() || it in " ._-" }
            ?.trim()?.replace(Regex("\\s+"), " ")?.take(24)
            ?.ifBlank { "sticker" } ?: "sticker"
        val nativeLib = context.applicationInfo.nativeLibraryDir ?: ""
        val path = root.absolutePath
        val ca = File(root, "tls/ca.pem")
        val env = mutableListOf(
            "HOME=$path/home",
            "PWD=$path/home",
            "STICKER_HOME=$path",
            "SOUNDSTICKER_PACKAGE=${context.packageName}",
            "STICKER_NATIVELIB=$nativeLib",
            "TMPDIR=$path/tmp",
            "PATH=$path/bin:/system/bin:/system/xbin",
            "ENV=$path/profile.sh",
            "STICKER_PROMPT=$prompt",
            "TERM=xterm-256color",
            "LANG=es_ES.UTF-8",
            "LC_ALL=es_ES.UTF-8",
            "ANDROID_DATA=/data",
            "ANDROID_ROOT=/system",
            "OPENSSL_CONF=$path/tls/openssl.cnf"
        )
        if (ca.isFile && ca.length() > 0L) {
            // El Node empaquetado fue compilado en Termux y busca sus
            // certificados allí; se le indica el almacén del sistema.
            env.add("SSL_CERT_FILE=${ca.absolutePath}")
            env.add("NODE_EXTRA_CA_CERTS=${ca.absolutePath}")
        }
        return Spec("/system/bin/sh", "$path/home", env.toTypedArray(), path, nativeLib)
    }

    private fun copyAsset(context: Context, asset: String, destination: File) {
        // Staging + rename: nunca queda un guion a medio escribir.
        val temporal = File(destination.parentFile,
            destination.name + ".tmp-" + android.os.Process.myPid())
        try {
            context.assets.open(asset).use { input ->
                temporal.outputStream().use { output -> input.copyTo(output) }
            }
            temporal.setReadable(true, true)
            temporal.setExecutable(true, true)
            if (!temporal.renameTo(destination)) {
                // rename sobre destino existente puede fallar en algunos FS.
                destination.delete()
                if (!temporal.renameTo(destination)) {
                    throw IOException("No se pudo instalar " + destination.name)
                }
            }
        } finally {
            temporal.delete()
        }
        destination.setReadable(true, true)
        destination.setExecutable(true, true)
    }

    private val ARCHIVOS_CLAVE = listOf(
        "whatsapp.mjs", "sound-sticker.mjs", "package.json",
        "paises.json"
    )

    private fun sha256Archivo(archivo: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        archivo.inputStream().buffered().use { entrada ->
            val bufer = ByteArray(64 * 1024)
            while (true) {
                val leidos = entrada.read(bufer)
                if (leidos <= 0) break
                md.update(bufer, 0, leidos)
            }
        }
        return md.digest().joinToString("") { "%02x".format(java.util.Locale.US, it) }
    }

    private fun escribirIntegridad(destino: File) {
        val lineas = ARCHIVOS_CLAVE.map { nombre ->
            "$nombre=" + sha256Archivo(File(destino, nombre))
        }
        File(destino, ".integridad").writeText(lineas.joinToString("\n"))
    }

    /**
     * Integridad del motor: versión, archivos clave presentes y su
     * SHA-256 igual al registrado al extraer. Un motor manipulado o
     * a medias se reextrae en vez de ejecutarse.
     */
    private fun motorIntegro(destino: File): Boolean {
        val marca = File(destino, ".version")
        if (!marca.isFile || marca.length() > 64 ||
            marca.readText().trim() != VERSION
        ) return false
        if (!File(destino, "node_modules").isDirectory) return false
        val registro = File(destino, ".integridad")
        if (!registro.isFile || registro.length() > 4096) return false
        val esperados = registro.readLines()
            .mapNotNull { linea ->
                val partes = linea.split("=", limit = 2)
                if (partes.size == 2) partes[0] to partes[1] else null
            }.toMap()
        return ARCHIVOS_CLAVE.all { nombre ->
            val archivo = File(destino, nombre)
            archivo.isFile && archivo.length() > 0 &&
                esperados[nombre] == sha256Archivo(archivo)
        }
    }

    /**
     * Extrae el motor de WhatsApp (Baileys) una sola vez por versión.
     *
     * Se guarda comprimido como un único asset para no ralentizar la
     * instalación con casi 2 000 archivos sueltos. La extracción se hace fuera
     * del hilo principal (ver TerminalActivity).
     */
    private fun instalarMotorWhatsApp(context: Context, root: File) {
        val destino = File(root, "node")
        // Aunque la versión coincida, si falta un archivo clave se repara.
        if (motorIntegro(destino)) return

        // El servicio de fondo y una pantalla pueden coincidir al preparar el
        // entorno. Se bloquea entre procesos y se extrae en un directorio
        // temporal: nunca queda un node/ vacío a medio escribir.
        val candado = File(root, ".node.lock")
        RandomAccessFile(candado, "rw").use { archivo ->
            archivo.channel.lock().use {
                if (motorIntegro(destino)) return
                val temporal = File(root, "node.tmp-${android.os.Process.myPid()}")
                temporal.deleteRecursively()
                temporal.mkdirs()
                try {
                    val raizCanonica = temporal.canonicalPath + File.separator
                    // Límites de extracción: entradas, bytes por
                    // entrada y total (bomba ZIP imposible).
                    var entradas = 0
                    var bytesTotales = 0L
                    context.assets.open("terminal/node.zip").use { entrada ->
                        ZipInputStream(BufferedInputStream(entrada)).use { zip ->
                            while (true) {
                                val item = zip.nextEntry ?: break
                                if (++entradas > 6000) {
                                    throw IOException("Motor con demasiadas entradas")
                                }
                                val archivo = File(temporal, item.name).canonicalFile
                                if (!archivo.path.startsWith(raizCanonica)) {
                                    throw IOException("Entrada ZIP fuera del destino: ${item.name}")
                                }
                                if (item.isDirectory) {
                                    archivo.mkdirs()
                                } else {
                                    archivo.parentFile?.mkdirs()
                                    var bytesEntrada = 0L
                                    archivo.outputStream().use { salida ->
                                        val bufer = ByteArray(64 * 1024)
                                        while (true) {
                                            val leidos = zip.read(bufer)
                                            if (leidos <= 0) break
                                            bytesEntrada += leidos
                                            bytesTotales += leidos
                                            if (bytesEntrada > 64L * 1024 * 1024 ||
                                                bytesTotales > 384L * 1024 * 1024
                                            ) {
                                                throw IOException(
                                                    "Motor demasiado grande al extraer"
                                                )
                                            }
                                            salida.write(bufer, 0, leidos)
                                        }
                                    }
                                }
                                zip.closeEntry()
                            }
                        }
                    }
                    File(temporal, ".version").writeText(VERSION)
                    escribirIntegridad(temporal)
                    if (!motorIntegro(temporal)) {
                        throw IOException("El motor extraído quedó incompleto")
                    }
                    // Sustitución con respaldo: si el rename falla, el
                    // motor anterior sigue en su sitio.
                    val respaldo = File(root,
                        "node.bak-" + android.os.Process.myPid())
                    respaldo.deleteRecursively()
                    val habiaDestino = destino.exists()
                    if (habiaDestino && !destino.renameTo(respaldo)) {
                        throw IOException("No se pudo sustituir el motor de WhatsApp")
                    }
                    if (!temporal.renameTo(destino)) {
                        if (habiaDestino) respaldo.renameTo(destino)
                        throw IOException("No se pudo instalar el motor de WhatsApp")
                    }
                    respaldo.deleteRecursively()
                } finally {
                    temporal.deleteRecursively()
                }
            }
        }
    }

    /**
     * Crea un almacén de certificados propio a partir de los del sistema.
     *
     * El Node.js empaquetado procede de Termux y su OpenSSL busca
     * `/data/data/com.termux/...`, una ruta que esta app no puede leer. Con
     * `SSL_CERT_FILE` apuntando a este archivo, TLS funciona sin depender de
     * Termux ni de certificados de usuario.
     */
    private fun prepararTls(root: File) {
        val tls = File(root, "tls")
        tls.mkdirs()
        val configuracion = File(tls, "openssl.cnf")
        if (!configuracion.isFile) configuracion.writeText("")

        val destino = File(tls, "ca.pem")
        // Refresco de CA: si el almacén tiene más de 30 días se
        // regenera desde el sistema (raíces nuevas/revocadas).
        val treintaDias = 30L * 24 * 60 * 60 * 1000
        if (destino.isFile && destino.length() > 0L &&
            System.currentTimeMillis() - destino.lastModified() < treintaDias
        ) return

        val sistema = File("/system/etc/security/cacerts")
        if (!sistema.isDirectory) return
        val temporal = File(tls, "ca.pem.tmp-" + android.os.Process.myPid())
        try {
            temporal.outputStream().buffered().use { salida ->
                sistema.listFiles()?.sortedBy { it.name }?.forEach { certificado ->
                    runCatchingSeguro {
                        certificado.inputStream().use { entrada ->
                            entrada.copyTo(salida)
                        }
                    }
                }
            }
            if (temporal.length() > 0 && !temporal.renameTo(destino)) {
                destino.delete()
                temporal.renameTo(destino)
            }
        } finally {
            temporal.delete()
        }
    }
}