package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Pruebas reales de la CLI `sticker`: se ejecuta el mismo guion que usa la
 * terminal, con el mismo entorno, y se comprueban mensajes, validaciones y
 * códigos de salida. No hay resultados simulados.
 */
@RunWith(AndroidJUnit4::class)
class StickerCliTest {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec

    @Before
    fun preparar() {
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

    @Test
    fun ayudaGeneralEstaEnEspanolYListaLosComandos() {
        val r = sticker("ayuda")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("Laboratorio de Stickers"))
        assertTrue(r.salida, r.salida.contains("sticker audio analizar"))
        assertTrue(r.salida, r.salida.contains("sticker video convertir"))
        assertTrue(r.salida, r.salida.contains("sticker audio enviar"))
        assertTrue(r.salida, r.salida.contains("CÓDIGOS DE SALIDA"))
        assertTrue(r.salida, r.salida.contains("--duracion"))
        assertFalse("La ayuda no debe estar en inglés", r.salida.contains("USAGE"))
    }

    @Test
    fun ayudaContextualPorTema() {
        assertTrue(sticker("ayuda", "audio").salida.contains("sticker audio — operaciones de audio"))
        assertTrue(sticker("ayuda", "video").salida.contains("sticker video — operaciones de vídeo"))
        assertTrue(sticker("ayuda", "enviar").salida.contains("sticker audio enviar"))
        assertTrue(sticker("ayuda", "diagnostico").salida.contains("estado real del entorno"))
    }

    @Test
    fun comandoInexistenteDevuelveCodigoDeUso() {
        val r = sticker("inventado")
        assertEquals(1, r.codigo)
        assertTrue(r.salida, r.salida.contains("El comando no existe: inventado"))
        assertTrue(r.salida, r.salida.contains("sticker ayuda"))
    }

    @Test
    fun parametroDesconocidoSeRechaza() {
        val r = sticker("audio", "convertir", "/tmp/x.mp3", "--inventado")
        assertEquals(1, r.codigo)
        assertTrue(r.salida, r.salida.contains("Parámetro no reconocido: --inventado"))
    }

    @Test
    fun archivoAusenteSeInformaEnEspanol() {
        val r = sticker("audio", "analizar", "/no/existe.mp4")
        assertEquals(2, r.codigo)
        assertTrue(r.salida, r.salida.contains("No se encontró el archivo indicado."))
    }

    @Test
    fun diagnosticoEjecutaNodeRealYReportaEntorno() {
        val r = sticker("diagnostico")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("DIAGNÓSTICO DEL ENTORNO"))
        assertTrue(r.salida, r.salida.contains("aarch64"))
        assertTrue(r.salida, r.salida.contains("Android:"))
        assertTrue(r.salida, r.salida.contains("Node.js:"))
        assertFalse("Node.js debe estar disponible", r.salida.contains("Node.js:          NO DISPONIBLE"))
        assertTrue("Debe mostrar una versión real", Regex("Node.js:\\s+v\\d+\\.").containsMatchIn(r.salida))
        assertTrue(r.salida, r.salida.contains("FFmpeg:"))
        assertTrue(r.salida, r.salida.contains("TAREAS"))
    }

    @Test
    fun estadoDeAudioSinTareasEsHonesto() {
        val r = sticker("audio", "estado")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("TAREAS DEL MOTOR DE AUDIO"))
        assertTrue(r.salida, r.salida.contains("No hay tareas en ejecución."))
    }

    @Test
    fun registrosMuestraHistorialYValidaLineas() {
        sticker("ayuda")
        val r = sticker("audio", "registros", "--lineas", "5")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("REGISTROS (últimas 5 líneas)"))

        val malo = sticker("audio", "registros", "--lineas", "muchas")
        assertEquals(1, malo.codigo)
        assertTrue(malo.salida, malo.salida.contains("debe ser un número entero"))
    }

    @Test
    fun cancelarTareaInexistenteFallaConCodigoDeArchivo() {
        val r = sticker("audio", "cancelar", "tarea-que-no-existe")
        assertEquals(2, r.codigo)
        assertTrue(r.salida, r.salida.contains("No existe la tarea indicada."))
    }

    @Test
    fun enviarSinSesionDeWhatsAppNoSimulaExito() {
        val archivo = File(context.filesDir, "terminal/ultimo-sticker.webp")
        archivo.parentFile?.mkdirs()
        archivo.writeBytes(ByteArray(32))
        File(context.filesDir, "terminal/ultimo").writeText(archivo.absolutePath)
        try {
            val r = sticker("audio", "enviar", "--chat", "Contacto")
            assertEquals(r.salida, 3, r.codigo)
            assertTrue(r.salida, r.salida.contains("No hay una sesión de WhatsApp vinculada."))
            assertFalse(r.salida, r.salida.contains("ENVIADO"))
        } finally {
            archivo.delete()
            File(context.filesDir, "terminal/ultimo").delete()
        }
    }

    @Test
    fun enviarSinStickerGeneradoNoInventaUnArchivo() {
        File(context.filesDir, "terminal/ultimo").delete()
        val r = sticker("audio", "enviar", "--chat", "Contacto")
        assertEquals(r.salida, 4, r.codigo)
        assertTrue(r.salida, r.salida.contains("No hay ningún sticker generado para enviar."))
    }

    @Test
    fun crearSinDuracionNoInventaElResultado() {
        val video = File(context.cacheDir, "clip.mp4").apply { writeBytes(ByteArray(16)) }
        try {
            val r = sticker("audio", "crear", video.absolutePath)
            assertEquals(1, r.codigo)
            assertTrue(r.salida, r.salida.contains("Falta --duracion"))
        } finally {
            video.delete()
        }
    }

    @Test
    fun conversionesInformanLaDependenciaRealDeFfmpeg() {
        val archivo = File(context.cacheDir, "audio.mp3").apply { writeBytes(ByteArray(8)) }
        try {
            val r = sticker("audio", "convertir", archivo.absolutePath, "--formato", "opus")
            val ffmpegEmpaquetado =
                File(spec.nativeLib, "libffmpeg.so").exists() ||
                    File("/system/bin/ffmpeg").exists()
            if (ffmpegEmpaquetado) {
                // Cuando FFmpeg esté empaquetado la operación debe ejecutarse.
                assertTrue(r.codigo == 0 || r.codigo == 4)
            } else {
                assertEquals(3, r.codigo)
                assertTrue(r.salida, r.salida.contains("FFmpeg no está disponible."))
            }
        } finally {
            archivo.delete()
        }
    }

    @Test
    fun formatoDeAudioIncompatibleSeRechaza() {
        val archivo = File(context.cacheDir, "audio.mp3").apply { writeBytes(ByteArray(8)) }
        try {
            val r = sticker("audio", "convertir", archivo.absolutePath, "--formato", "webp")
            assertEquals(1, r.codigo)
            assertTrue(r.salida, r.salida.contains("El formato de audio no es compatible: webp"))
        } finally {
            archivo.delete()
        }
    }
}
