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
 * Sound sticker nativo: generación con el FFmpeg interno y protocolo 134.
 *
 * No hay una cuenta de WhatsApp vinculada en el emulador, así que el envío
 * real no se simula. Lo que sí se verifica de verdad:
 *  · la CLI genera el par WebP + OGG con el FFmpeg empaquetado;
 *  · sin sesión falla con código 3 y no dice «enviado»;
 *  · el mensaje protobuf lleva el campo 134 con el audio dentro.
 */
@RunWith(AndroidJUnit4::class)
class SoundStickerCliTest {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec
    private lateinit var home: java.io.File

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
        // Nunca se toca la sesión real vinculada del usuario.
        home = EntornoPrueba.crear(context, spec, "sound-sticker")
    }

    private class Resultado(val codigo: Int, val salida: String)

    private fun sticker(vararg args: String): Resultado {
        val process = EntornoPrueba.proceso(spec, home, *args).start()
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

    private fun parMasReciente(): Pair<File, File>? {
        val salida = File(home, "salida")
        val dir = salida.listFiles()?.filter { it.isDirectory }
            ?.maxByOrNull { it.lastModified() } ?: return null
        val webp = dir.listFiles()?.firstOrNull { it.extension == "webp" } ?: return null
        val ogg = dir.listFiles()?.firstOrNull { it.extension == "ogg" } ?: return null
        return webp to ogg
    }

    @Test
    fun generarYEnviarSinSesionCreaElParYFallaSinMentir() {
        val video = copiarPrueba("prueba.mp4")
        val r = sticker(
            "whatsapp", "enviar-audio",
            "--video", video.absolutePath,
            "--chat", "5215500000000",
            "--duracion", "1",
            "--calidad", "baja"
        )
        assertEquals(r.salida, 3, r.codigo)
        assertTrue(r.salida, r.salida.contains("GENERANDO SOUND STICKER CON FFMPEG INTERNO"))
        assertTrue(r.salida, r.salida.contains("No hay una sesión de WhatsApp vinculada."))
        assertFalse(r.salida, r.salida.contains("SOUND STICKER ENVIADO"))

        val par = parMasReciente()
        assertTrue("No se generó el par WebP + OGG", par != null)
        val (webp, ogg) = par!!
        assertTrue("WebP vacío", webp.length() > 0)
        assertTrue("OGG vacío", ogg.length() > 0)
        assertTrue("El WebP no es RIFF/WebP", webp.readBytes().take(4).toByteArray().decodeToString() == "RIFF")
        assertTrue("El OGG no empieza por OggS", ogg.readBytes().take(4).toByteArray().decodeToString() == "OggS")

        webp.parentFile?.deleteRecursively()
    }

    @Test
    fun sinDestinoFallaAntesDeGenerar() {
        val r = sticker("whatsapp", "enviar-audio", "--video", "VIDEO.mp4")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("Indica un destinatario"))
    }

    @Test
    fun sinFuenteFallaConAyudaConcreta() {
        val r = sticker(
            "whatsapp", "enviar-audio",
            "--chat", "5215500000000"
        )
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("Falta --video"))
    }

    @Test
    fun archivoInexistenteDevuelveCodigo2() {
        val r = sticker(
            "whatsapp", "enviar-audio",
            "--webp", File(context.cacheDir, "no-existe.webp").absolutePath,
            "--ogg", File(context.cacheDir, "no-existe.ogg").absolutePath,
            "--chat", "5215500000000"
        )
        assertEquals(r.salida, 2, r.codigo)
        assertTrue(r.salida, r.salida.contains("No se encontró"))
    }

    @Test
    fun laAyudaDocumentaElEnvioSinZip() {
        val r = sticker("ayuda", "whatsapp")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("sticker whatsapp enviar-audio"))
        assertTrue(r.salida, r.salida.contains("campo 134"))
        assertTrue(r.salida, r.salida.contains("No crea ni envía ningún ZIP"))
        assertTrue(r.salida, r.salida.contains("destinos"))
        assertTrue(r.salida, r.salida.contains("--jid"))
    }

    @Test
    fun destinosSinSesionNoInventaChatsNiGrupos() {
        val r = sticker("whatsapp", "destinos")
        assertEquals(r.salida, 3, r.codigo)
        assertTrue(r.salida, r.salida.contains("No hay una sesión de WhatsApp vinculada."))
        assertFalse(r.salida, r.salida.contains("DESTINOS DISPONIBLES"))
    }

    @Test
    fun elDestinoPorJidSeAceptaSinPedirNumero() {
        val r = sticker("whatsapp", "enviar-audio", "--jid", "120363000000000000@g.us")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("Falta --video <archivo> o el par --webp/--ogg."))
        assertFalse(r.salida, r.salida.contains("Indica un destinatario"))
    }

    @Test
    fun elLoteAsociaUnAudioDistintoACadaSticker() {
        val video = copiarPrueba("prueba.mp4")
        val audios = File(context.cacheDir, "audios-lote")
        audios.mkdirs()
        val audio = copiarPrueba("prueba.mp3")
        audio.copyTo(File(audios, "01.mp3"), overwrite = true)
        audio.copyTo(File(audios, "02.mp3"), overwrite = true)

        val salida = File(context.cacheDir, "lote-salida")
        salida.deleteRecursively()
        val r = sticker(
            "audio", "lote",
            "--video", video.absolutePath,
            "--audio-dir", audios.absolutePath,
            "--duracion", "2",
            "--destino", salida.absolutePath,
            "--calidad", "baja"
        )
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("LOTE DE SOUND STICKERS"))
        assertTrue(r.salida, r.salida.contains("Stickers: 2"))
        assertTrue(r.salida, r.salida.contains("audio: 01.mp3"))
        assertTrue(r.salida, r.salida.contains("audio: 02.mp3"))

        for (n in 1..2) {
            val webp = File(salida, "sticker_%02d.webp".format(n))
            val ogg = File(salida, "sticker_%02d.ogg".format(n))
            assertTrue("Falta ${webp.name}", webp.isFile && webp.length() > 0)
            assertTrue("Falta ${ogg.name}", ogg.isFile && ogg.length() > 0)
            assertEquals("RIFF", webp.readBytes().take(4).toByteArray().decodeToString())
            assertEquals("OggS", ogg.readBytes().take(4).toByteArray().decodeToString())
        }
        salida.deleteRecursively()
        audios.deleteRecursively()
    }

    @Test
    fun enviarLoteSinSesionFallaSinMentir() {
        val dir = File(context.cacheDir, "lote-envio")
        dir.mkdirs()
        File(dir, "sticker_01.webp").writeBytes(ByteArray(32))
        File(dir, "sticker_01.ogg").writeBytes(ByteArray(32))
        try {
            val r = sticker(
                "whatsapp", "enviar-lote",
                "--destino", dir.absolutePath,
                "--chat", "5215500000000"
            )
            // La validación del par precede a la sesión: un par roto se
            // bloquea con código 2 y nunca se envía mudo en silencio.
            assertEquals(r.salida, 2, r.codigo)
            assertTrue(r.salida, r.salida.contains("no tiene audio íntegro"))
            assertFalse(r.salida, r.salida.contains("ENVIADO"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun laAyudaDocumentaElLoteYElEnvio() {
        val audio = sticker("ayuda", "audio")
        assertEquals(audio.salida, 0, audio.codigo)
        assertTrue(audio.salida, audio.salida.contains("sticker audio lote"))
        assertTrue(audio.salida, audio.salida.contains("--audio-dir"))

        val wa = sticker("ayuda", "whatsapp")
        assertEquals(wa.salida, 0, wa.codigo)
        assertTrue(wa.salida, wa.salida.contains("sticker whatsapp enviar-lote"))
        assertTrue(wa.salida, wa.salida.contains("--chat yo"))
    }

    @Test
    fun elDestinoPropioSinSesionFallaSinMentir() {
        val video = copiarPrueba("prueba.mp4")
        val r = sticker(
            "whatsapp", "enviar-audio",
            "--video", video.absolutePath,
            "--chat", "yo",
            "--duracion", "1",
            "--calidad", "baja"
        )
        assertEquals(r.salida, 3, r.codigo)
        assertTrue(r.salida, r.salida.contains("No hay una sesión de WhatsApp vinculada."))
        assertFalse(r.salida, r.salida.contains("ENVIADO"))
    }

    @Test
    fun elMensajeLlevaElCampo134ConAudioDentro() {
        val script = File(spec.home, "node/protocolo-prueba.mjs")
        InstrumentationRegistry.getInstrumentation().context.assets
            .open("sound-sticker-protocol.mjs")
            .use { entrada -> script.outputStream().use { entrada.copyTo(it) } }

        val nodo = File(spec.nativeLib, "libnode.so")
        assertTrue("Falta el Node.js empaquetado", nodo.canExecute())

        val pb = ProcessBuilder(nodo.absolutePath, script.absolutePath)
        pb.redirectErrorStream(true)
        pb.directory(File(spec.home, "node"))
        val env = pb.environment()
        env.clear()
        for (entry in spec.env) {
            val i = entry.indexOf('=')
            if (i > 0) env[entry.substring(0, i)] = entry.substring(i + 1)
        }
        val process = pb.start()
        val salida = process.inputStream.bufferedReader().readText().trim()
        val codigo = process.waitFor()

        assertEquals(salida, 0, codigo)
        assertTrue(salida, salida.contains("PROTOCOLO_OK"))
        assertTrue(salida, salida.contains("campo134=134"))
        assertTrue(salida, salida.contains("audio=audio/ogg; codecs=opus"))
        assertTrue(salida, salida.contains("animado=true"))
        assertTrue(salida, salida.contains("tamano=512x512"))
    }
}
