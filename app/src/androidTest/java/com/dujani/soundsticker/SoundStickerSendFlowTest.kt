package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Envío automático de sound stickers: guiones y confirmación real.
 *
 * No se envía nada a WhatsApp en las pruebas. Se verifica que la ruta nueva
 * no pide números ni comandos, usa --jid y solo declara éxito cuando el JSON
 * del motor contiene un messageId.
 */
@RunWith(AndroidJUnit4::class)
class SoundStickerSendFlowTest {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec

    @Before
    fun preparar() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
    }

    @Test
    fun elGuionIndividualUsaJidYNoPideNumerosNiComandos() {
        val webp = File(context.cacheDir, "sticker.webp")
        val ogg = File(context.cacheDir, "sticker.ogg")
        val resultado = File(context.cacheDir, "resultado.json")
        val guion = SoundStickerSendFlow.guionIndividual(
            "120363000000000000@g.us", webp, ogg, resultado
        )

        assertTrue(guion, guion.contains("--jid '120363000000000000@g.us'"))
        assertTrue(guion, guion.contains("enviar-audio"))
        assertTrue(guion, guion.contains("--resultado"))
        assertTrue(guion, guion.contains("STICKER_HOME/bin/sticker.sh"))
        assertTrue(guion, guion.contains("Comprobando conexión con WhatsApp"))
        assertTrue(guion, guion.contains("Procesando audio y movimiento"))
        assertTrue(guion, guion.contains("Esperando confirmación de envío"))
        assertFalse("No debe pedir números", guion.contains("--to"))
        assertFalse("No debe pedir números", guion.contains("--chat"))
        assertFalse("No debe pedir un número manual", guion.contains("<NUMERO>"))
        assertFalse("No debe pedir comandos", guion.contains("npm install"))
        assertFalse("No debe pedir Termux", guion.contains("~/src/"))

        val archivo = SoundStickerSendFlow.escribirGuion(context, "prueba-individual", guion)
        val syntax = ProcessBuilder("/system/bin/sh", "-n", archivo.absolutePath)
            .redirectErrorStream(true)
            .start()
        val salida = syntax.inputStream.bufferedReader().readText()
        assertEquals(salida, 0, syntax.waitFor())
    }

    @Test
    fun elGuionDePackConservaAudioYMovimientoPorElemento() {
        val video = File(context.cacheDir, "video.mp4")
        val pares = File(context.cacheDir, "pares")
        val resultado = File(context.cacheDir, "lote.json")
        val guion = SoundStickerSendFlow.guionLote(
            "120363000000000000@g.us", video, 5, 6, pares, resultado
        )

        assertTrue(guion, guion.contains("sticker audio lote"))
        assertTrue(guion, guion.contains("--duracion 5"))
        assertTrue(guion, guion.contains("--cantidad 6"))
        assertTrue(guion, guion.contains("enviar-lote"))
        assertTrue(guion, guion.contains("STICKER_HOME/bin/sticker.sh"))
        assertTrue(guion, guion.contains("--jid '120363000000000000@g.us'"))
        assertTrue(guion, guion.contains("--resultado"))
        assertFalse("No debe convertir el pack a estático", guion.contains("estatico"))
        assertFalse("No debe pedir números", guion.contains("--chat"))
        assertFalse("No debe pedir números", guion.contains("<NUMERO>"))

        val archivo = SoundStickerSendFlow.escribirGuion(context, "prueba-lote", guion)
        val syntax = ProcessBuilder("/system/bin/sh", "-n", archivo.absolutePath)
            .redirectErrorStream(true)
            .start()
        val salida = syntax.inputStream.bufferedReader().readText()
        assertEquals(salida, 0, syntax.waitFor())
    }

    @Test
    fun soloHayExitoConMessageIdReal() {
        val ok = File(context.cacheDir, "ok.json")
        ok.writeText(JSONObject()
            .put("ok", true)
            .put("messageId", "3EB0A1B2C3D4E5F6")
            .put("jid", "120363000000000000@g.us")
            .toString())
        val envio = SoundStickerSendFlow.leerEnvio(ok)
        assertNotNull(envio)
        assertTrue(envio!!.ok)
        assertEquals("3EB0A1B2C3D4E5F6", envio.messageId)
        assertEquals(1, envio.enviados)

        val sinId = File(context.cacheDir, "sin-id.json")
        sinId.writeText(JSONObject().put("ok", true).toString())
        assertFalse(SoundStickerSendFlow.leerEnvio(sinId)!!.ok)

        val error = File(context.cacheDir, "error.json")
        error.writeText(JSONObject()
            .put("ok", false)
            .put("error", "WhatsApp rechazó el sound sticker")
            .toString())
        val fallo = SoundStickerSendFlow.leerEnvio(error)
        assertFalse(fallo!!.ok)
        assertEquals("WhatsApp rechazó el sound sticker", fallo.error)
    }

    @Test
    fun elLoteSoloSeConfirmaSiTodosTienenMessageId() {
        val ok = File(context.cacheDir, "lote-ok.json")
        val mensajes = JSONArray()
            .put(JSONObject().put("archivo", "sticker_01.webp").put("messageId", "M1"))
            .put(JSONObject().put("archivo", "sticker_02.webp").put("messageId", "M2"))
        ok.writeText(JSONObject()
            .put("ok", true)
            .put("enviados", 2)
            .put("fallidos", 0)
            .put("mensajes", mensajes)
            .toString())
        val envio = SoundStickerSendFlow.leerEnvio(ok)
        assertTrue(envio!!.ok)
        assertEquals(2, envio.enviados)
        assertEquals("M1", envio.messageId)

        val parcial = File(context.cacheDir, "lote-parcial.json")
        parcial.writeText(JSONObject()
            .put("ok", false)
            .put("enviados", 1)
            .put("fallidos", 1)
            .put("mensajes", JSONArray()
                .put(JSONObject().put("messageId", "M1"))
                .put(JSONObject().put("error", "rechazado")))
            .toString())
        assertFalse(SoundStickerSendFlow.leerEnvio(parcial)!!.ok)
    }
}
