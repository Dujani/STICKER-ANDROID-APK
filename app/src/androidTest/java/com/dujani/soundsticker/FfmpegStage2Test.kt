package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Etapa 2: FFmpeg/FFprobe LGPL empaquetados y ejecutados de verdad.
 *
 * Los archivos de entrada son material real (MP4 H.264/AAC y MP3) incluido en
 * los assets de prueba; no se simula ninguna salida.
 */
@RunWith(AndroidJUnit4::class)
class FfmpegStage2Test {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec
    private lateinit var media: File

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
        media = File(File(context.filesDir, "terminal"), "media").apply { mkdirs() }
        copiarAsset("prueba.mp4")
        copiarAsset("prueba.mp3")
    }

    private fun copiarAsset(nombre: String) {
        val destino = File(media, nombre)
        if (destino.exists()) return
        InstrumentationRegistry.getInstrumentation().context.assets.open(nombre).use { entrada ->
            destino.outputStream().use { salida -> entrada.copyTo(salida) }
        }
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
        // Estas pruebas miden la generación real con FFmpeg; no deben pasar
        // por la caché de pares/WebP de ejecuciones anteriores.
        env["STICKER_SIN_CACHE"] = "1"
        val process = pb.start()
        val salida = process.inputStream.bufferedReader().readText().trim()
        return Resultado(process.waitFor(), salida)
    }

    @Test
    fun ffmpegYFfprobeSeEjecutanConLicenciaLgpl() {
        val r = sticker("diagnostico")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("ffmpeg version"))
        assertTrue("Licencia inesperada:\n${r.salida}", r.salida.contains("Licencia FFmpeg:  LGPL"))
    }

    @Test
    fun analizarUnMp4RealInformaPistasYResolucion() {
        val r = sticker("audio", "analizar", File(media, "prueba.mp4").absolutePath)
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("Contenedor: mov,mp4"))
        assertTrue(r.salida, r.salida.contains("Resolución: 640 × 480 px"))
        assertTrue(r.salida, r.salida.contains("Códec: h264"))
        assertTrue(r.salida, r.salida.contains("Códec: aac"))
        assertTrue(r.salida, r.salida.contains("Frecuencia de muestreo: 44100 Hz"))
    }

    @Test
    fun extraerConservaLaPistaDeAudioSinRecodificar() {
        val salida = File(media, "prueba.audio.m4a")
        salida.delete()
        val r = sticker("audio", "extraer", File(media, "prueba.mp4").absolutePath)
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("Códec conservado: aac"))
        assertTrue("No se creó el m4a", salida.isFile && salida.length() > 0)
    }

    @Test
    fun convertirVideoGeneraWebpAnimado512x512a15Fps() {
        val webp = File(media, "prueba.webp")
        webp.delete()
        val r = sticker(
            "video", "convertir", File(media, "prueba.mp4").absolutePath,
            "--formato", "webp", "--duracion", "4"
        )
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("Resolución: 512 × 512 px"))
        assertTrue("No se creó el WebP", webp.isFile && webp.length() > 0)
        assertTrue("Supera el límite de WhatsApp", webp.length() <= 500 * 1024)

        val inspeccion = sticker("video", "analizar", webp.absolutePath)
        assertEquals(inspeccion.salida, 0, inspeccion.codigo)
        assertTrue(inspeccion.salida, inspeccion.salida.contains("512 × 512 px"))
        assertTrue(inspeccion.salida, inspeccion.salida.contains("15/1"))
    }

    @Test
    fun crearGeneraElParWebpYOpusYSeValida() {
        val webp = File(media, "prueba.webp")
        val ogg = File(media, "prueba.ogg")
        webp.delete()
        ogg.delete()
        val r = sticker(
            "audio", "crear",
            "--video", File(media, "prueba.mp4").absolutePath,
            "--duracion", "4"
        )
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("SOUND STICKER GENERADO"))
        assertTrue("No se creó el WebP", webp.isFile && webp.length() > 0)
        assertTrue("No se creó el OGG", ogg.isFile && ogg.length() > 0)

        val validacion = sticker("audio", "validar")
        assertEquals(validacion.salida, 0, validacion.codigo)
        assertTrue(validacion.salida, validacion.salida.contains("Códec Opus"))
        assertTrue(validacion.salida, validacion.salida.contains("Frecuencia 48000 Hz"))
        assertTrue(validacion.salida, validacion.salida.contains("Mono"))
        assertTrue(validacion.salida, validacion.salida.contains("válido"))

        val informe = sticker("audio", "informe-calidad")
        assertEquals(informe.salida, 0, informe.codigo)
        assertTrue(informe.salida, informe.salida.contains("INFORME DE CALIDAD"))
    }

    @Test
    fun crearAlineaLaDuracionDelAudioConLaAnimacion() {
        val webp = File(media, "prueba.webp")
        val ogg = File(media, "prueba.ogg")
        webp.delete()
        ogg.delete()
        val r = sticker(
            "audio", "crear",
            "--video", File(media, "prueba.mp4").absolutePath,
            "--audio", File(media, "prueba.mp3").absolutePath,
            "--duracion", "10"
        )
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("Alineando el audio a la animación"))

        val analisis = sticker("audio", "analizar", ogg.absolutePath)
        assertEquals(analisis.salida, 0, analisis.codigo)
        val duracion = Regex("Duración: ([0-9.]+) s")
            .find(analisis.salida)?.groupValues?.get(1)?.toDouble()
        assertTrue("No se pudo leer la duración del OGG:\n${analisis.salida}", duracion != null)
        // El vídeo dura 4 s y el MP3 3 s: el audio debe rellenarse hasta 4 s.
        assertTrue(
            "El audio dura $duracion s; debería alinearse con los 4 s del vídeo",
            duracion!! in 3.8..4.2
        )
    }

    @Test
    fun sinSobrescribirNoSeDestruyeUnResultadoExistente() {
        val webp = File(media, "prueba.webp")
        webp.delete()
        val primera = sticker(
            "video", "convertir", File(media, "prueba.mp4").absolutePath,
            "--formato", "webp", "--duracion", "4"
        )
        assertEquals(primera.salida, 0, primera.codigo)
        val tamano = webp.length()

        val segunda = sticker(
            "video", "convertir", File(media, "prueba.mp4").absolutePath,
            "--formato", "webp", "--duracion", "4"
        )
        assertEquals(segunda.salida, 4, segunda.codigo)
        assertTrue(segunda.salida, segunda.salida.contains("El archivo de destino ya existe."))
        assertEquals("El archivo existente se modificó", tamano, webp.length())
    }
}
