package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Extracción real de textos de packs (.zip), stickers (.webp) y lotes.
 *
 * Los archivos de prueba se construyen en el propio dispositivo: un WebP
 * generado con FFmpeg y un ZIP con contents.json. No se simulan resultados:
 * la CLI lee los bytes y devuelve lo que encuentra.
 */
@RunWith(AndroidJUnit4::class)
class TextosCliTest {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
    }

    private class Resultado(val codigo: Int, val salida: String)

    private fun sticker(vararg args: String): Resultado {
        val pb = ProcessBuilder(
            "/system/bin/sh",
            File(spec.home, "bin/sticker.sh").absolutePath,
            *args
        )
        pb.redirectErrorStream(true)
        pb.directory(File(spec.home))
        val env = pb.environment()
        env.clear()
        for (entry in spec.env) {
            val i = entry.indexOf('=')
            if (i > 0) env[entry.substring(0, i)] = entry.substring(i + 1)
        }
        val process = pb.start()
        val salida = process.inputStream.bufferedReader().readText().trim()
        return Resultado(process.waitFor(), salida)
    }

    private fun copiarPrueba(nombre: String): File {
        val destino = File(context.cacheDir, nombre)
        InstrumentationRegistry.getInstrumentation().context.assets
            .open(nombre)
            .use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        return destino
    }

    private fun crearPackZip(): File {
        val zip = File(context.cacheDir, "pack-textos.zip")
        val figura = copiarPrueba("figura.webp").readBytes()
        val contents = """
            {
              "identifier": "com.prueba.textos",
              "name": "Pack de prueba",
              "publisher": "Laboratorio de Stickers",
              "animated_sticker_pack": false,
              "tray_image_file": "tray.png",
              "stickers": [
                {
                  "image_file": "sticker_01.webp",
                  "emojis": ["🎉", "🔊"],
                  "accessibility_text": "Celebración con sonido"
                }
              ]
            }
        """.trimIndent().toByteArray()
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("contents.json"))
            z.write(contents)
            z.closeEntry()
            z.putNextEntry(ZipEntry("sticker_01.webp"))
            z.write(figura)
            z.closeEntry()
        }
        return zip
    }

    /** Añade un chunk EXIF con el JSON que usan WhatsApp y Sticker.ly. */
    private fun webpConExif(): File {
        val base = copiarPrueba("figura.webp").readBytes()
        val json = (
            "{\"sticker-pack-id\":\"com.prueba.exif\"," +
                "\"sticker-pack-name\":\"Pack EXIF\"," +
                "\"sticker-pack-publisher\":\"Autor EXIF\"," +
                "\"sound-sha256\":\"deadbeef\"}"
            ).toByteArray()
        val exif = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + json
        val relleno = if (exif.size % 2 == 1) byteArrayOf(0) else byteArrayOf()
        val cabecera = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        cabecera.put("EXIF".toByteArray(Charsets.ISO_8859_1))
        cabecera.putInt(exif.size)
        val salida = base + cabecera.array() + exif + relleno
        val tamano = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(salida.size - 8).array()
        tamano.copyInto(salida, 4)
        val archivo = File(context.cacheDir, "figura-exif.webp")
        archivo.writeBytes(salida)
        return archivo
    }

    @Test
    fun extraeNombreEditorEmojisYTextoDelPack() {
        val zip = crearPackZip()
        val r = sticker("texto", "extraer", zip.absolutePath, "--formato", "json")
        assertEquals(r.salida, 0, r.codigo)

        val json = JSONObject(r.salida)
        val pack = json.getJSONObject("pack")
        assertEquals("Pack de prueba", pack.getString("nombre"))
        assertEquals("Laboratorio de Stickers", pack.getString("editor"))
        assertEquals("com.prueba.textos", pack.getString("id"))

        val stickers = json.getJSONArray("stickers")
        assertEquals(1, stickers.length())
        val sticker = stickers.getJSONObject(0)
        assertEquals("sticker_01.webp", sticker.getString("archivo"))
        assertEquals("Celebración con sonido", sticker.getString("texto"))
        val emojis = sticker.getJSONArray("emojis")
        assertEquals(2, emojis.length())
        assertEquals("🎉", emojis.getString(0))
        assertEquals("estático", sticker.getString("tipo"))
        assertEquals(64, sticker.getInt("ancho"))
        assertEquals(64, sticker.getInt("alto"))
    }

    @Test
    fun extraeElPackYElAudioDesdeElExifDeUnWebp() {
        val webp = webpConExif()
        val r = sticker("texto", "extraer", webp.absolutePath, "--formato", "json")
        assertEquals(r.salida, 0, r.codigo)

        val json = JSONObject(r.salida)
        val pack = json.getJSONObject("pack")
        assertEquals("Pack EXIF", pack.getString("nombre"))
        assertEquals("Autor EXIF", pack.getString("editor"))
        assertEquals("com.prueba.exif", pack.getString("id"))
        val sticker = json.getJSONArray("stickers").getJSONObject(0)
        assertEquals("deadbeef", sticker.getString("audio_sha256"))
        assertEquals(64, sticker.getInt("ancho"))
    }

    @Test
    fun extraeUnaCarpetaCompletaYGuardaElInforme() {
        val carpeta = File(context.cacheDir, "lote-textos")
        carpeta.mkdirs()
        crearPackZip().copyTo(File(carpeta, "pack.zip"), overwrite = true)
        copiarPrueba("figura.webp").copyTo(File(carpeta, "suelto.webp"), overwrite = true)
        val destino = File(context.cacheDir, "informe-textos.json")
        destino.delete()

        val r = sticker(
            "texto", "lote", carpeta.absolutePath,
            "--formato", "json",
            "--destino", destino.absolutePath
        )
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("Archivos: 2"))
        assertTrue(r.salida, r.salida.contains("Guardado:"))
        assertTrue("No se creó el informe", destino.isFile)

        val lista = JSONArray(destino.readText())
        assertEquals(2, lista.length())
        destino.delete()
        carpeta.deleteRecursively()
    }

    @Test
    fun extraeCadenasLegiblesDeUnStk() {
        val archivo = File(context.cacheDir, "pack.stk")
        val texto = "Pack de prueba STK"
        val bytes = texto.toByteArray()
        // Campo 1, longitud delimitada: 0x0a, longitud, cadena UTF-8.
        archivo.writeBytes(byteArrayOf(0x0a, bytes.size.toByte()) + bytes)

        val r = sticker("texto", "extraer", archivo.absolutePath, "--formato", "json")
        assertEquals(r.salida, 0, r.codigo)
        val json = JSONObject(r.salida)
        assertEquals("stk", json.getString("formato"))
        val textos = json.getJSONArray("textos")
        assertEquals(1, textos.length())
        assertEquals(texto, textos.getJSONObject(0).getString("texto"))
        assertTrue(
            r.salida,
            r.salida.contains("protobuf sin esquema público")
        )
    }

    @Test
    fun unArchivoInexistenteFallaConCodigo2() {
        val r = sticker("texto", "extraer", "/no/existe/pack.zip")
        assertEquals(r.salida, 2, r.codigo)
        assertTrue(r.salida, r.salida.contains("No existe el archivo"))
    }

    @Test
    fun laAyudaDocumentaTextosYFormatos() {
        val r = sticker("ayuda", "texto")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("sticker texto extraer"))
        assertTrue(r.salida, r.salida.contains("sticker texto lote"))
        assertTrue(r.salida, r.salida.contains(".stk"))
        assertTrue(r.salida, r.salida.contains("contents.json"))
    }

    @Test
    fun unFormatoDesconocidoFallaConCodigo1() {
        val zip = crearPackZip()
        val r = sticker(
            "texto", "extraer", zip.absolutePath,
            "--formato", "xml"
        )
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("Formato no válido"))
    }
}
