/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.media.MediaMetadataRetriever
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

/** Tipo real de un archivo guardado, detectado por su contenido. */
enum class TipoArchivoGuardado(val etiqueta: String) {
    CON_AUDIO("CON AUDIO"),
    MOVIMIENTO_SIN_AUDIO("MOVIMIENTO SIN AUDIO"),
    ESTATICO("ESTÁTICO"),
    ESTATICO_CON_AUDIO("ESTÁTICO CON AUDIO"),
    AUDIO("AUDIO"),
    OTRO("ARCHIVO")
}

/**
 * Detecta si un sticker/archivo guardado es con audio, con movimiento
 * sin audio o estático, sea WebP suelto, comprimido (ZIP/STK/
 * WASTICKERS, mirando su interior), MP4/vídeo (pista de audio real) o
 * formato compatible con WhatsApp. La selección del Centro de
 * Archivos exige mismo formato y mismo tipo.
 */
object DetectorTipoArchivo {

    fun detectar(file: File): TipoArchivoGuardado {
        val ext = file.name.substringAfterLast('.', "")
            .lowercase(Locale.US)
        return try {
            when (ext) {
                "webp" -> {
                    val animado = PackValidator.isAnimatedWebp(file)
                    val conAudio = oggPar(file) != null
                    when {
                        animado && conAudio ->
                            TipoArchivoGuardado.CON_AUDIO
                        animado -> TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
                        conAudio -> TipoArchivoGuardado.ESTATICO_CON_AUDIO
                        else -> TipoArchivoGuardado.ESTATICO
                    }
                }
                "png", "jpg", "jpeg" -> TipoArchivoGuardado.ESTATICO
                "gif" -> TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
                "mp4", "webm", "mkv" -> if (videoConAudio(file)) {
                    TipoArchivoGuardado.CON_AUDIO
                } else {
                    TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
                }
                "ogg", "opus", "mp3", "m4a", "wav", "aac", "flac" ->
                    TipoArchivoGuardado.AUDIO
                "zip", "stk", "wastickers" -> detectarComprimido(file)
                else -> TipoArchivoGuardado.OTRO
            }
        } catch (e: Exception) {
            TipoArchivoGuardado.OTRO
        }
    }

    /** Ogg emparejado con un WebP suelto, si existe junto a él. */
    fun oggPar(webp: File): File? {
        val dir = webp.parentFile ?: return null
        val base = webp.name.substringBeforeLast('.')
        val directo = File(dir, "$base.ogg")
        if (directo.isFile && directo.length() > 0) return directo
        return null
    }

    private fun videoConAudio(file: File): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            "yes".equals(
                retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
                ),
                ignoreCase = true
            )
        } catch (e: Exception) {
            false
        } finally {
            try {
                retriever.release()
            } catch (ignored: Exception) {
            }
        }
    }

    private fun detectarComprimido(file: File): TipoArchivoGuardado {
        var hayAudio = false
        var hayAnimado = false
        var hayEstatico = false
        var hayVideo = false
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val nombre = entry.name.lowercase(Locale.US)
                when {
                    nombre.endsWith(".ogg") || nombre.endsWith(".opus") ||
                        nombre.endsWith(".mp3") ||
                        nombre.endsWith(".m4a") -> hayAudio = true
                    nombre.endsWith(".webp") -> {
                        val animado = zip.getInputStream(entry).use {
                            webpAnimado(it)
                        }
                        if (animado) hayAnimado = true
                        else hayEstatico = true
                    }
                    nombre.endsWith(".png") || nombre.endsWith(".jpg") ||
                        nombre.endsWith(".jpeg") -> hayEstatico = true
                    nombre.endsWith(".gif") -> hayAnimado = true
                    nombre.endsWith(".mp4") || nombre.endsWith(".webm") ||
                        nombre.endsWith(".mkv") -> hayVideo = true
                }
            }
        }
        return when {
            (hayAnimado || hayVideo) && hayAudio ->
                TipoArchivoGuardado.CON_AUDIO
            hayAnimado || hayVideo ->
                TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
            hayEstatico && hayAudio ->
                TipoArchivoGuardado.ESTATICO_CON_AUDIO
            hayEstatico -> TipoArchivoGuardado.ESTATICO
            hayAudio -> TipoArchivoGuardado.AUDIO
            else -> TipoArchivoGuardado.OTRO
        }
    }

    /** ANIM o bandera de animación VP8X en la cabecera WebP. */
    fun webpAnimado(input: InputStream): Boolean {
        val datos = ByteArray(4096)
        var leidos = 0
        while (leidos < datos.size) {
            val n = input.read(datos, leidos, datos.size - leidos)
            if (n < 0) break
            leidos += n
        }
        if (leidos < 21) return false
        fun fourCC(offset: Int, texto: String): Boolean {
            if (offset + 4 > leidos) return false
            return texto.indices.all {
                datos[offset + it] == texto[it].code.toByte()
            }
        }
        if (!fourCC(0, "RIFF") || !fourCC(8, "WEBP")) return false
        var offset = 12
        while (offset + 8 <= leidos) {
            val size = (datos[offset + 4].toInt() and 0xFF) or
                ((datos[offset + 5].toInt() and 0xFF) shl 8) or
                ((datos[offset + 6].toInt() and 0xFF) shl 16) or
                ((datos[offset + 7].toInt() and 0xFF) shl 24)
            if (fourCC(offset, "ANIM")) return true
            if (fourCC(offset, "VP8X") && offset + 8 < leidos &&
                (datos[offset + 8].toInt() and 0x02) != 0
            ) {
                return true
            }
            if (size < 0) return false
            offset += 8 + size + (size and 1)
        }
        return false
    }
}
