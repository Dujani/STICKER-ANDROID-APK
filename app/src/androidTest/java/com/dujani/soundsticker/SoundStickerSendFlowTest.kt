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
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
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
        assertTrue(guion, guion.contains("Preparando sticker"))
        assertTrue(guion, guion.contains("--modo 'nativo'"))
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
    fun elLoteDeParesYaValidadosNoRecodificaElVideo() {
        val carpeta = File(context.cacheDir, "pares-validados")
        val resultado = File(context.cacheDir, "lote-pares.json")
        val guion = SoundStickerSendFlow.guionLoteDesdePares(
            "120363000000000000@g.us", carpeta, resultado, "Equipo", "grupo", "nativo"
        )
        assertTrue(guion, guion.contains("enviar-lote"))
        assertTrue(guion, guion.contains("--destino '${carpeta.absolutePath}'"))
        assertTrue(guion, guion.contains("--modo 'nativo'"))
        assertTrue(guion, guion.contains("--destino-nombre 'Equipo'"))
        assertTrue(guion, guion.contains("--destino-tipo 'grupo'"))
        assertFalse("No debe recodificar el vídeo", guion.contains("sticker audio lote"))
        assertFalse("No debe pedir números", guion.contains("--chat"))
        val archivo = SoundStickerSendFlow.escribirGuion(context, "prueba-lote-pares", guion)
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

    @Test
    fun elSelectorIncluyeContactosIndividualesYNoPreseleccionaElPropio() {
        val json = JSONObject()
            .put("ok", true)
            .put("yo", JSONObject()
                .put("jid", "5212821325108@s.whatsapp.net")
                .put("nombre", "Mi propio chat"))
            .put("individuales", JSONArray()
                .put(JSONObject()
                    .put("jid", "5215511112222@s.whatsapp.net")
                    .put("nombre", "Ana")
                    .put("telefono", "5215511112222")
                    .put("tipo", "individual"))
                .put(JSONObject()
                    .put("jid", "5215533334444@s.whatsapp.net")
                    .put("nombre", "Luis")
                    .put("tipo", "individual")))
            .put("grupos", JSONArray().put(JSONObject()
                .put("jid", "120363000000000000@g.us")
                .put("nombre", "Familia")))

        val lista = SoundStickerSendFlow.listaDestinos(json)
        assertEquals(4, lista.size)
        assertEquals("5215511112222@s.whatsapp.net", lista[0].jid)
        assertTrue(lista[0].nombre == "Ana" && !lista[0].esGrupo)
        assertEquals("120363000000000000@g.us", lista[3].jid)
        assertTrue(lista[3].esGrupo)
        // El chat propio existe como opción, pero jamás queda primero ni
        // seleccionado: los contactos reales van antes.
        assertEquals("5212821325108@s.whatsapp.net", lista[2].jid)
        assertTrue(lista[2].nombre == "Mi propio chat")
    }

    @Test
    fun elBuscadorFiltraPorNombreNumeroYTipo() {
        val lista = listOf(
            SoundStickerSendFlow.Destino(
                "5215511112222@s.whatsapp.net", "José Ramírez", false,
                "individual", "5215511112222"),
            SoundStickerSendFlow.Destino(
                "120363000000000000@g.us", "Familia", true, "grupo"),
            SoundStickerSendFlow.Destino(
                "5212821325108@s.whatsapp.net", "Mi propio chat", false,
                "individual", "5212821325108")
        )
        assertEquals("José Ramírez",
            SoundStickerSendFlow.filtrarDestinos(lista, "jose").single().nombre)
        assertEquals("Familia",
            SoundStickerSendFlow.filtrarDestinos(lista, "grupo").single().nombre)
        assertEquals("Mi propio chat",
            SoundStickerSendFlow.filtrarDestinos(lista, "2821325108").single().nombre)
        assertEquals(2,
            SoundStickerSendFlow.filtrarDestinos(lista, "chat").size)
        assertEquals(0,
            SoundStickerSendFlow.filtrarDestinos(lista, "inexistente").size)
    }

    @Test
    fun elGuionLlevaElDestinoElegidoYSuNombreAlResultado() {
        val webp = File(context.cacheDir, "sticker-destino.webp")
        val ogg = File(context.cacheDir, "sticker-destino.ogg")
        val resultado = File(context.cacheDir, "resultado-destino.json")
        val guion = SoundStickerSendFlow.guionIndividual(
            "120363000000000000@g.us", webp, ogg, resultado,
            "Familia", "grupo"
        )
        assertTrue(guion, guion.contains("--jid '120363000000000000@g.us'"))
        assertTrue(guion, guion.contains("--destino-nombre 'Familia'"))
        assertTrue(guion, guion.contains("--destino-tipo 'grupo'"))
        // El mismo JID aparece una sola vez en el comando de envío.
        assertEquals(1,
            Regex("--jid '120363000000000000@g\\.us'").findAll(guion).count())
    }

    @Test
    fun elGuionUsaAudioIntegradoPorDefectoYSeparadoComoAlternativa() {
        val webp = File(context.cacheDir, "modo.webp")
        val ogg = File(context.cacheDir, "modo.ogg")
        val resultado = File(context.cacheDir, "modo.json")
        val nativo = SoundStickerSendFlow.guionIndividual(
            "120363000000000000@g.us", webp, ogg, resultado
        )
        assertTrue(nativo, nativo.contains("--modo 'nativo'"))
        assertFalse(nativo, nativo.contains("--modo 'separado'"))

        val separado = SoundStickerSendFlow.guionIndividual(
            "120363000000000000@g.us", webp, ogg, resultado,
            "", "", "separado"
        )
        assertTrue(separado, separado.contains("--modo 'separado'"))
        assertFalse(separado, separado.contains("--modo 'nativo'"))
    }

    @Test
    fun modoValidoNuncaInventaUnTercerModo() {
        assertEquals("separado", SoundStickerSendFlow.modoValido(null))
        assertEquals("separado", SoundStickerSendFlow.modoValido(""))
        assertEquals("separado", SoundStickerSendFlow.modoValido("otro"))
        assertEquals("separado", SoundStickerSendFlow.modoValido("SEPARADO"))
        assertEquals("nativo", SoundStickerSendFlow.modoValido("nativo"))
    }

    @Test
    fun elModoSeparadoExigeLosDosMensajesYNoSePresentaComoIntegrado() {
        val completo = File(context.cacheDir, "separado-completo.json")
        completo.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "separado")
            .put("separado", true)
            .put("audioIntegrado", false)
            .put("operacionId", "ss_abc_1234")
            .put("messageId", "STICKER-1")
            .put("stickerMessageId", "STICKER-1")
            .put("audioMessageId", "AUDIO-2")
            .put("estado", "aceptado_por_servidor")
            .put("contenido", "sticker+audio_separado")
            .put("mensajes", org.json.JSONArray().put(JSONObject()
                .put("messageId", "STICKER-1")
                .put("stickerMessageId", "STICKER-1")
                .put("audioMessageId", "AUDIO-2")))
            .toString())
        val envio = SoundStickerSendFlow.leerEnvio(completo)!!
        assertTrue(envio.ok)
        assertTrue(envio.separado)
        assertFalse(envio.audioIntegrado)
        assertEquals("AUDIO-2", envio.audioMessageId)
        assertTrue(envio.entregaLegible.contains("2 mensajes"))
        assertFalse(envio.entregaLegible.contains("nativo"))

        val sinAudio = File(context.cacheDir, "separado-sin-audio.json")
        sinAudio.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "separado")
            .put("separado", true)
            .put("messageId", "STICKER-1")
            .put("stickerMessageId", "STICKER-1")
            .toString())
        assertFalse("Sin nota de voz no hay entrega",
            SoundStickerSendFlow.leerEnvio(sinAudio)!!.ok)

        val nativo = File(context.cacheDir, "nativo.json")
        nativo.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "nativo")
            .put("audioIntegrado", true)
            .put("messageId", "NATIVO-1")
            .put("mensajes", org.json.JSONArray().put(JSONObject()
                .put("messageId", "NATIVO-1")))
            .toString())
        val envioNativo = SoundStickerSendFlow.leerEnvio(nativo)!!
        assertTrue(envioNativo.ok)
        assertTrue(envioNativo.audioIntegrado)
        assertTrue(envioNativo.entregaLegible.contains("audio integrado"))
    }

    @Test
    fun elLoteSeparadoTomaLosIdsDelPrimerParYExigeAmbos() {
        val lote = File(context.cacheDir, "lote-separado.json")
        lote.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "separado")
            .put("separado", true)
            .put("enviados", 2)
            .put("fallidos", 0)
            .put("estado", "aceptado_por_servidor")
            .put("mensajes", JSONArray()
                .put(JSONObject()
                    .put("messageId", "S1")
                    .put("stickerMessageId", "S1")
                    .put("audioMessageId", "A1"))
                .put(JSONObject()
                    .put("messageId", "S2")
                    .put("stickerMessageId", "S2")
                    .put("audioMessageId", "A2")))
            .toString())
        val envio = SoundStickerSendFlow.leerEnvio(lote)!!
        assertTrue(envio.ok)
        assertTrue(envio.separado)
        assertEquals("S1", envio.stickerMessageId)
        assertEquals("A1", envio.audioMessageId)
        assertEquals(2, envio.enviados)

        val sinPares = File(context.cacheDir, "lote-separado-vacio.json")
        sinPares.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "separado")
            .put("separado", true)
            .put("enviados", 1)
            .put("fallidos", 0)
            .put("mensajes", JSONArray().put(JSONObject().put("messageId", "S1")))
            .toString())
        assertFalse(SoundStickerSendFlow.leerEnvio(sinPares)!!.ok)
    }

    @Test
    fun elResultadoDistingueAceptadoDeEntregado() {
        val aceptado = File(context.cacheDir, "aceptado.json")
        aceptado.writeText(JSONObject()
            .put("ok", true)
            .put("messageId", "M-ACEPTADO")
            .put("jid", "5215511112222@s.whatsapp.net")
            .put("destinoNombre", "Ana")
            .put("destinoTipo", "individual")
            .put("estado", "aceptado_por_servidor")
            .put("contenido", "audioStickerMessage")
            .toString())
        val envio = SoundStickerSendFlow.leerEnvio(aceptado)!!
        assertTrue(envio.ok)
        assertEquals("Ana", envio.destinoNombre)
        assertEquals("5215511112222@s.whatsapp.net", envio.jid)
        assertTrue(envio.estadoLegible.contains("Aceptado"))

        val entregado = File(context.cacheDir, "entregado.json")
        entregado.writeText(JSONObject()
            .put("ok", true)
            .put("messageId", "M-ENTREGADO")
            .put("estado", "entregado")
            .toString())
        assertTrue(SoundStickerSendFlow.leerEnvio(entregado)!!.estadoLegible
            .contains("Entregado"))

        val fallido = File(context.cacheDir, "fallido.json")
        fallido.writeText(JSONObject()
            .put("ok", true)
            .put("messageId", "M-FALLIDO")
            .put("estado", "fallido")
            .toString())
        assertFalse(SoundStickerSendFlow.leerEnvio(fallido)!!.ok)
    }

    @Test
    fun laSeleccionMultipleSeLeePorDestinatarioYNoPierdeElExito() {
        val multi = File(context.cacheDir, "seleccion-ok.json")
        val mensajesAna = JSONArray()
            .put(JSONObject()
                .put("nombre", "Prueba 10 s")
                .put("messageId", "S1")
                .put("stickerMessageId", "S1")
                .put("audioMessageId", "A1")
                .put("estado", "entregado"))
            .put(JSONObject()
                .put("nombre", "Prueba 30 s")
                .put("messageId", "S2")
                .put("stickerMessageId", "S2")
                .put("audioMessageId", "A2")
                .put("estado", "leido"))
        val mensajesGrupo = JSONArray()
            .put(JSONObject()
                .put("nombre", "Prueba 10 s")
                .put("messageId", "S3")
                .put("stickerMessageId", "S3")
                .put("audioMessageId", "A3")
                .put("estado", "entregado"))
            .put(JSONObject()
                .put("nombre", "Prueba 30 s")
                .put("messageId", "S4")
                .put("stickerMessageId", "S4")
                .put("audioMessageId", "A4")
                .put("estado", "entregado"))
        multi.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "separado")
            .put("totalDestinos", 2)
            .put("correctos", 2)
            .put("conFallos", 0)
            .put("totalMensajes", 4)
            .put("fallidos", 0)
            .put("destinos", JSONArray()
                .put(JSONObject()
                    .put("jid", "5215511112222@s.whatsapp.net")
                    .put("nombre", "Ana")
                    .put("tipo", "individual")
                    .put("ok", true)
                    .put("enviados", 2)
                    .put("fallidos", 0)
                    .put("mensajes", mensajesAna))
                .put(JSONObject()
                    .put("jid", "120363000000000000@g.us")
                    .put("nombre", "Familia")
                    .put("tipo", "grupo")
                    .put("ok", true)
                    .put("enviados", 2)
                    .put("fallidos", 0)
                    .put("mensajes", mensajesGrupo)))
            .toString())

        val envio = SoundStickerSendFlow.leerEnvio(multi)!!
        assertTrue("La selección correcta no debe leerse como fallo", envio.ok)
        assertEquals(2, envio.totalDestinos)
        assertEquals(2, envio.correctos)
        assertEquals(0, envio.conFallos)
        assertEquals(4, envio.enviados)
        assertEquals(0, envio.fallidos)
        assertEquals("S1", envio.messageId)
        assertEquals(2, envio.destinos.size)
        assertEquals("Ana", envio.destinos[0].nombre)
        assertEquals("individual", envio.destinos[0].tipo)
        assertEquals(2, envio.destinos[0].mensajes.size)
        assertEquals("A2", envio.destinos[0].mensajes[1].audioMessageId)
        assertTrue(envio.destinos[0].mensajes[1].estadoLegible.contains("Leído"))
        assertEquals("Familia", envio.destinos[1].nombre)
        assertEquals("grupo", envio.destinos[1].tipo)
    }

    @Test
    fun laSeleccionParcialMuestraCorrectosYFallidosPorDestinatario() {
        val parcial = File(context.cacheDir, "seleccion-parcial.json")
        parcial.writeText(JSONObject()
            .put("ok", false)
            .put("modo", "separado")
            .put("totalDestinos", 2)
            .put("correctos", 1)
            .put("conFallos", 1)
            .put("totalMensajes", 3)
            .put("fallidos", 1)
            .put("destinos", JSONArray()
                .put(JSONObject()
                    .put("jid", "5215511112222@s.whatsapp.net")
                    .put("nombre", "Ana")
                    .put("tipo", "individual")
                    .put("ok", true)
                    .put("enviados", 2)
                    .put("fallidos", 0)
                    .put("mensajes", JSONArray()
                        .put(JSONObject()
                            .put("messageId", "S1")
                            .put("stickerMessageId", "S1")
                            .put("audioMessageId", "A1")
                            .put("estado", "entregado"))
                        .put(JSONObject()
                            .put("messageId", "S2")
                            .put("stickerMessageId", "S2")
                            .put("audioMessageId", "A2")
                            .put("estado", "aceptado_por_servidor"))))
                .put(JSONObject()
                    .put("jid", "120363000000000000@g.us")
                    .put("nombre", "Familia")
                    .put("tipo", "grupo")
                    .put("ok", false)
                    .put("enviados", 1)
                    .put("fallidos", 1)
                    .put("mensajes", JSONArray()
                        .put(JSONObject()
                            .put("messageId", "S3")
                            .put("stickerMessageId", "S3")
                            .put("audioMessageId", "A3")
                            .put("estado", "entregado"))
                        .put(JSONObject()
                            .put("error", "rechazado por el servidor")))))
            .toString())

        val envio = SoundStickerSendFlow.leerEnvio(parcial)!!
        assertFalse("Una selección con fallos no puede declararse completa", envio.ok)
        assertEquals(1, envio.correctos)
        assertEquals(1, envio.conFallos)
        assertEquals(3, envio.enviados)
        assertEquals(1, envio.fallidos)
        assertTrue(envio.destinos[0].ok)
        assertFalse(envio.destinos[1].ok)
        assertEquals("Familia", envio.destinos[1].nombre)
        assertEquals("rechazado por el servidor",
            envio.destinos[1].mensajes[1].error)
        assertTrue(envio.destinos[1].mensajes[1].estadoLegible
            .contains("rechazado por el servidor"))
    }
}
