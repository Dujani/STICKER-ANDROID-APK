/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Valida un pack con las reglas públicas de WhatsApp:
 * 3–30 stickers, 512×512, WebP estático ≤100 KB o animado ≤500 KB,
 * sin mezclar tipos, y portada PNG 96×96 ≤50 KB.
 *
 * Migrado de Java a Kotlin conservando el contrato estático (`@JvmStatic`)
 * y los campos públicos de `Result` (`@JvmField`) que usan los llamadores Java.
 */
object PackValidator {

    const val STATIC_MAX_BYTES = 100 * 1024
    const val ANIMATED_MAX_BYTES = 510_976
    const val ANIMATED_MAX_DURATION_MS = 10_000L
    const val TRAY_MAX_BYTES = 50 * 1024
    const val MIN_STICKERS = 3
    const val MAX_STICKERS = 30

    class Result(@JvmField val ok: Boolean, @JvmField val message: String)

    @JvmStatic
    fun validate(context: Context, pack: StickerPackBuilder.Pack?): Result {
        if (pack == null) return Result(false, "No hay pack.")
        val count = pack.stickers?.size ?: 0
        if (count < MIN_STICKERS || count > MAX_STICKERS) {
            return Result(
                false,
                "WhatsApp exige entre " + MIN_STICKERS + " y " + MAX_STICKERS +
                    " stickers. Este pack tiene " + count + "."
            )
        }
        if (pack.name.isNullOrBlank() || pack.name.length > 128) {
            return Result(false, "El nombre del pack debe tener 1–128 caracteres.")
        }
        if (pack.publisher.isNullOrBlank() || pack.publisher.length > 128) {
            return Result(false, "El editor del pack debe tener 1–128 caracteres.")
        }
        if (pack.id.isNullOrBlank()) {
            return Result(false, "El pack no tiene identificador.")
        }
        val dir = StickerPackBuilder.dir(context, pack.id)
        var animatedCount = 0
        val nombresVistos = mutableSetOf<String>()
        // Primera pasada estructural: existencia, firma, tamaño 512×512
        // y tipo (estático/animado) de TODOS. Así un sticker de otro
        // tamaño se rechaza por su medida real y un pack mezclado por la
        // mezcla, en vez de que la validación autónoma de centrado o la
        // duración ilegible de un animado tapen la causa principal.
        // Ninguna comprobación se elimina: las de detalle van después.
        val archivos = mutableListOf<Pair<StickerPackBuilder.StickerFile, File>>()
        for (sticker in pack.stickers) {
            if (!nombresVistos.add(sticker.fileName)) {
                return Result(
                    false,
                    "Sticker duplicado en el pack: " + sticker.fileName + "."
                )
            }
            if (sticker.fileName.contains("/") ||
                sticker.fileName.contains("\\") ||
                !sticker.fileName.lowercase(Locale.US).endsWith(".webp")
            ) {
                return Result(
                    false,
                    "Nombre de sticker no válido: " + sticker.fileName + "."
                )
            }
            val file = File(dir, sticker.fileName)
            if (!file.isFile || file.length() == 0L) {
                return Result(false, "Falta el sticker " + sticker.fileName + ".")
            }
            // Firma real RIFF/WEBP, no solo extensión.
            if (!esWebpReal(file)) {
                return Result(
                    false,
                    "«" + sticker.fileName + "» no es un WebP real (firma inválida)."
                )
            }
            val animated = isAnimatedWebp(file)
            if (animated) animatedCount++
            // Tamaño antes que centrado: un 256×256 también sale
            // «descentrado» respecto al marco 512, pero la causa que el
            // usuario debe corregir es la medida.
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.absolutePath, options)
            if (options.outWidth != 512 || options.outHeight != 512) {
                return Result(
                    false,
                    "«" + sticker.fileName + "» no es 512×512 (" +
                        options.outWidth + "×" + options.outHeight + ")."
                )
            }
            archivos.add(sticker to file)
        }
        // Mezcla antes que duración/centrado: si el pack mezcla tipos,
        // esa es la causa principal aunque el animado además sea
        // ilegible o descentrado.
        if (animatedCount != 0 && animatedCount != count) {
            return Result(
                false,
                "El pack mezcla stickers estáticos y animados. " +
                    "WhatsApp exige que todos sean del mismo tipo."
            )
        }
        if ((animatedCount > 0) != pack.animated) {
            return Result(
                false,
                "El tipo del pack no coincide con sus archivos: " +
                    (if (animatedCount > 0) "los stickers son animados"
                    else "los stickers son estáticos") +
                    ". Vuelve a crear el pack."
            )
        }
        // Segunda pasada de detalle: peso, duración animada y validación
        // autónoma (estructura/animación/centrado), igual que antes.
        for ((sticker, file) in archivos) {
            val animated = isAnimatedWebp(file)
            val max = if (animated) ANIMATED_MAX_BYTES else STATIC_MAX_BYTES
            if (file.length() > max) {
                return Result(
                    false,
                    "«" + sticker.fileName + "» ocupa " + (file.length() / 1024) +
                        " KB y el límite " + (if (animated) "animado" else "estático") +
                        " es " + (max / 1024) + " KB."
                )
            }
            if (animated) {
                val duration = animationDurationMs(file)
                if (duration <= 0) {
                    return Result(
                        false,
                        "«" + sticker.fileName +
                            "» es animado pero su duración no se puede leer " +
                            "(" + duration + " ms); no se acepta a ciegas."
                    )
                }
                if (duration > ANIMATED_MAX_DURATION_MS) {
                    return Result(
                        false,
                        "«" + sticker.fileName + "» dura " +
                            String.format(Locale.US, "%.1f", duration / 1000.0) +
                            " s y WhatsApp admite máximo 10 s por sticker animado. " +
                            "Usa 5 s o 10 s, o comparte el MP4 con audio."
                    )
                }
            }
            // Validación autónoma: estructura, animación y centrado
            // verificable del contenido (píxeles del primer fotograma
            // decodificados) y del marco, tras generar y antes de
            // terminar/enviar. Un sticker descentrado rechaza el pack.
            val caja = cajaContenidoDecodificada(file)
            val autonoma = ValidacionAutonoma.validarArchivos(
                file, null, cajaContenido = caja
            )
            ValidacionAutonoma.registrar(context, autonoma)
            val rechazantes = autonoma.motivosRechazo.filter {
                it.startsWith("Estructura") || it.startsWith("Animación") ||
                    it.startsWith("Tamaño") || it.startsWith("Centrado")
            }
            if (rechazantes.isNotEmpty()) {
                return Result(
                    false,
                    "«" + sticker.fileName + "» rechazado por validación " +
                        "autónoma: " + rechazantes.joinToString("; ")
                )
            }
            // Etapa real: el sticker existe y validó en esta ruta.
            AlmacenEtapas.registrar(
                context, sticker.fileName, EtapaWhatsApp.VALIDO,
                autonoma.resumen()
            )
        }
        val tray = File(dir, pack.trayFile ?: "tray.png")
        if (!tray.isFile || tray.length() == 0L) {
            return Result(false, "Falta la portada del pack (tray.png).")
        }
        if (!esPngReal(tray)) {
            return Result(false, "La portada no es un PNG real (firma inválida).")
        }
        if (tray.length() > TRAY_MAX_BYTES) {
            return Result(
                false,
                "La portada ocupa " + (tray.length() / 1024) +
                    " KB y el límite es 50 KB."
            )
        }
        val trayOptions = BitmapFactory.Options()
        trayOptions.inJustDecodeBounds = true
        BitmapFactory.decodeFile(tray.absolutePath, trayOptions)
        if (trayOptions.outWidth != 96 || trayOptions.outHeight != 96) {
            return Result(
                false,
                "La portada debe ser 96×96 (actual " +
                    trayOptions.outWidth + "×" + trayOptions.outHeight + ")."
            )
        }
        return Result(
            true,
            "Pack válido: " + count + " stickers, " +
                (if (animatedCount > 0) "animados" else "estáticos") +
                ", portada 96×96."
        )
    }

    /**
     * Caja del contenido no transparente decodificando el primer
     * fotograma. Null si no se puede decodificar (la validación lo deja
     * como NO VERIFICABLE, no como correcto).
     */
    private fun cajaContenidoDecodificada(file: File): IntArray? {
        val bitmap = try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val pixeles = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(
                pixeles, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height
            )
            ValidacionAutonoma.cajaContenidoDesdePixeles(
                pixeles, bitmap.width, bitmap.height
            )
        } catch (_: Exception) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    /** Firma RIFF/WEBP real. */
    @JvmStatic
    fun esWebpReal(file: File): Boolean = try {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            fourCC(header, 0, "RIFF") && fourCC(header, 8, "WEBP")
        }
    } catch (ignored: Exception) {
        false
    }

    /** Firma PNG real. */
    @JvmStatic
    fun esPngReal(file: File): Boolean = try {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(8)
            raf.readFully(header)
            header[0] == 0x89.toByte() && header[1] == 'P'.code.toByte() &&
                header[2] == 'N'.code.toByte() && header[3] == 'G'.code.toByte()
        }
    } catch (ignored: Exception) {
        false
    }

    /** Lee los chunks RIFF/WebP para saber si contiene animación (VP8X/ANIM). */
    @JvmStatic
    fun isAnimatedWebp(file: File): Boolean {
        try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(12)
                raf.readFully(header)
                if (!fourCC(header, 0, "RIFF") || !fourCC(header, 8, "WEBP")) return false
                val length = raf.length()
                var offset = 12L
                while (offset + 8 <= length) {
                    raf.seek(offset)
                    val chunk = ByteArray(8)
                    raf.readFully(chunk)
                    val id = String(chunk, 0, 4, StandardCharsets.US_ASCII)
                    val size = (chunk[4].toLong() and 0xFFL) or
                        ((chunk[5].toLong() and 0xFFL) shl 8) or
                        ((chunk[6].toLong() and 0xFFL) shl 16) or
                        ((chunk[7].toLong() and 0xFFL) shl 24)
                    if ("ANIM" == id) return true
                    if ("VP8X" == id && size >= 1) {
                        val flags = raf.read()
                        if ((flags and 0x02) != 0) return true
                    }
                    offset += 8 + size + (size and 1L)
                }
            }
        } catch (ignored: Exception) {
        }
        return false
    }

    /** Suma las duraciones ANMF de un WebP animado. Devuelve -1 si no se puede. */
    @JvmStatic
    fun animationDurationMs(file: File): Long {
        try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(12)
                raf.readFully(header)
                if (!fourCC(header, 0, "RIFF") || !fourCC(header, 8, "WEBP")) return -1
                val length = raf.length()
                var offset = 12L
                var total = 0L
                while (offset + 8 <= length) {
                    raf.seek(offset)
                    val chunk = ByteArray(8)
                    raf.readFully(chunk)
                    val id = String(chunk, 0, 4, StandardCharsets.US_ASCII)
                    val size = (chunk[4].toLong() and 0xFFL) or
                        ((chunk[5].toLong() and 0xFFL) shl 8) or
                        ((chunk[6].toLong() and 0xFFL) shl 16) or
                        ((chunk[7].toLong() and 0xFFL) shl 24)
                    if ("ANMF" == id && size >= 16) {
                        val frame = ByteArray(16)
                        raf.readFully(frame)
                        total += (frame[12].toLong() and 0xFFL) or
                            ((frame[13].toLong() and 0xFFL) shl 8) or
                            ((frame[14].toLong() and 0xFFL) shl 16)
                    }
                    offset += 8 + size + (size and 1L)
                }
                return total
            }
        } catch (ignored: Exception) {
            return -1
        }
    }

    private fun fourCC(data: ByteArray, offset: Int, value: String): Boolean {
        if (data.size < offset + 4) return false
        return data[offset] == value[0].code.toByte() &&
            data[offset + 1] == value[1].code.toByte() &&
            data[offset + 2] == value[2].code.toByte() &&
            data[offset + 3] == value[3].code.toByte()
    }
}
