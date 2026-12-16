package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Ajustes265119Test {

    @Test
    fun seleccionaSoloDelMismoFormato() {
        var sel = SeleccionMismoFormato.alternar(
            emptyList(), null, "a.zip", "zip"
        )!!
        sel = SeleccionMismoFormato.alternar(sel, "zip", "b.zip", "zip")!!
        assertEquals(listOf("a.zip", "b.zip"), sel)
        // Otro formato: rechazado, seleccion intacta.
        assertNull(
            SeleccionMismoFormato.alternar(sel, "zip", "c.webp", "webp")
        )
        assertNull(
            SeleccionMismoFormato.alternar(sel, "zip", "d.mp4", "mp4")
        )
    }

    @Test
    fun tocarDeNuevoDeseleccionaYLiberaElFormato() {
        var sel = SeleccionMismoFormato.alternar(
            emptyList(), null, "a.webp", "webp"
        )!!
        sel = SeleccionMismoFormato.alternar(sel, "webp", "a.webp", "webp")!!
        assertTrue(sel.isEmpty())
        // Sin seleccion, cualquier formato puede empezar.
        sel = SeleccionMismoFormato.alternar(sel, null, "b.zip", "zip")!!
        assertEquals(listOf("b.zip"), sel)
    }

    private fun webp(animado: Boolean): ByteArray {
        // RIFF/WEBP + VP8X con bandera de animacion si toca.
        val vp8x = ByteArray(18)
        "VP8X".toByteArray().copyInto(vp8x, 0)
        vp8x[4] = 10
        if (animado) vp8x[8] = 0x02
        val cuerpo = "WEBP".toByteArray() + vp8x
        val riff = ByteArray(8)
        "RIFF".toByteArray().copyInto(riff, 0)
        riff[4] = cuerpo.size.toByte()
        return riff + cuerpo
    }

    @Test
    fun detectaTipoEnWebpYComprimido() {
        val dir = Files.createTempDirectory("tipo").toFile()
        try {
            val animado = File(dir, "sound_sticker_1.webp")
            animado.writeBytes(webp(true))
            assertEquals(
                TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO,
                DetectorTipoArchivo.detectar(animado)
            )
            File(dir, "sound_sticker_1.ogg").writeBytes(byteArrayOf(1, 2, 3))
            assertEquals(
                TipoArchivoGuardado.CON_AUDIO,
                DetectorTipoArchivo.detectar(animado)
            )
            val estatico = File(dir, "fijo.webp")
            estatico.writeBytes(webp(false))
            assertEquals(
                TipoArchivoGuardado.ESTATICO,
                DetectorTipoArchivo.detectar(estatico)
            )
            val zip = File(dir, "pack.zip")
            ZipOutputStream(FileOutputStream(zip)).use { out ->
                out.putNextEntry(ZipEntry("sound_sticker_1.webp"))
                out.write(webp(true))
                out.closeEntry()
                out.putNextEntry(ZipEntry("sound_sticker_1.ogg"))
                out.write(byteArrayOf(1, 2, 3))
                out.closeEntry()
            }
            assertEquals(
                TipoArchivoGuardado.CON_AUDIO,
                DetectorTipoArchivo.detectar(zip)
            )
            val zipEstatico = File(dir, "fijos.zip")
            ZipOutputStream(FileOutputStream(zipEstatico)).use { out ->
                out.putNextEntry(ZipEntry("a.webp"))
                out.write(webp(false))
                out.closeEntry()
            }
            assertEquals(
                TipoArchivoGuardado.ESTATICO,
                DetectorTipoArchivo.detectar(zipEstatico)
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun fuente(ruta: String): String {
        val candidatos = listOf(File(ruta), File("app/$ruta"), File("../$ruta"))
        return candidatos.firstOrNull { it.isFile }?.readText()
            ?: error("No se encontro $ruta")
    }

    @Test
    fun centroDetectaSeleccionEnMenuAvanzado() {
        val centro = fuente(
            "src/main/java/com/dujani/soundsticker/FileCenterActivity.kt"
        )
        assertTrue(centro.contains("SeleccionMismoFormato.alternar"))
        assertTrue(centro.contains("SELECCIONADO"))
        assertTrue(centro.contains("menuSeleccionOpen"))
        assertTrue(centro.contains("COMPARTIR SELECCIÓN"))
        assertTrue(centro.contains("GUARDAR SELECCIÓN EN DESCARGAS"))
        assertTrue(centro.contains("MOVER SELECCIÓN A LA PAPELERA"))
    }
}
