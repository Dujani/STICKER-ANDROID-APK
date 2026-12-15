package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Críticos C2: identidad autorizada fija y vinculación de un solo uso. */
class AuditoriaCriticosTest {

    @Test
    fun destinoSoloSiLoRevelaElPropietario() {
        val privadoPropio = TelegramBot.ChatInfo(777, "DUJANI", "private")
        val privadoAjeno = TelegramBot.ChatInfo(888, "OTRO", "private", 888)
        val grupoPropio = TelegramBot.ChatInfo(-100, "GRUPO", "supergroup", 777)
        val grupoAjeno = TelegramBot.ChatInfo(-200, "GRUPO2", "supergroup", 999)
        val canalSinRemitente = TelegramBot.ChatInfo(-300, "CANAL", "channel")
        assertTrue(Vinculacion.destinoAutorizado(privadoPropio, 777))
        assertTrue(Vinculacion.destinoAutorizado(grupoPropio, 777))
        assertFalse(Vinculacion.destinoAutorizado(privadoAjeno, 777))
        assertFalse(Vinculacion.destinoAutorizado(grupoAjeno, 777))
        assertFalse(Vinculacion.destinoAutorizado(canalSinRemitente, 777))
        // Sin identidad fijada no se acepta ningún destino nuevo.
        assertFalse(Vinculacion.destinoAutorizado(privadoPropio, 0))
        assertFalse(Vinculacion.destinoAutorizado(grupoPropio, 0))
    }

    @Test
    fun codigoVinculacionHashCaducidadYFormato() {
        val codigo = "ABCD-2345"
        val config = ConfigTelegram(
            botId = 42,
            codigoVinculacionHash = Vinculacion.hashCodigo(42, codigo),
            codigoVinculacionExpiraMs = 10_000
        )
        assertTrue(
            Vinculacion.codigoCorrecto(config, "/vincular ABCD-2345", 5_000)
        )
        assertTrue(
            Vinculacion.codigoCorrecto(
                config, "/vincular@MiBot abcd2345", 5_000
            )
        )
        assertFalse(
            Vinculacion.codigoCorrecto(config, "/vincular WXYZ-9876", 5_000)
        )
        assertFalse(
            Vinculacion.codigoCorrecto(config, "/vincular ABCD-2345", 10_000)
        )
        assertFalse(Vinculacion.codigoCorrecto(config, "hola", 5_000))
        // El hash depende del bot: no sirve para otro bot.
        val otroBot = config.copy(botId = 43)
        assertFalse(
            Vinculacion.codigoCorrecto(otroBot, "/vincular ABCD-2345", 5_000)
        )
    }

    @Test
    fun codigoGeneradoTieneFormatoLegible() {
        repeat(20) {
            val codigo = Vinculacion.generarCodigo()
            assertEquals(9, codigo.length)
            assertEquals("-", codigo.substring(4, 5))
            assertEquals(8, Vinculacion.normalizar(codigo).length)
        }
    }
}
