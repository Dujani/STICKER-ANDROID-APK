package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Token tal como se pegue, formato real de longitud variable y mensajes
 * 403/400 según la causa que devuelve Telegram.
 */
class ConfigTelegramTest {

    private val token = "123456789:AAEabcdefghijklmnopqrstuvwxyz0123"

    @Test
    fun extraerToken_todasLasFormasDePegarlo() {
        assertEquals(token, TelegramBot.extraerToken(token))
        assertEquals(token, TelegramBot.extraerToken("bot$token"))
        assertEquals(
            token,
            TelegramBot.extraerToken(
                "https://api.telegram.org/bot$token/getMe"
            )
        )
        assertEquals(
            token,
            TelegramBot.extraerToken(
                "  https://api.telegram.org/bot$token/sendMessage  "
            )
        )
        assertNull(TelegramBot.extraerToken("sin token"))
        assertNull(TelegramBot.extraerToken(""))
    }

    @Test
    fun formatoToken_longitudVariable() {
        assertTrue(TelegramBot.formatoTokenValido(token))
        // ID y secreto de otras longitudes reales también valen.
        assertTrue(
            TelegramBot.formatoTokenValido("98765:AAH-abc_def1234567890XYZ")
        )
        assertFalse(TelegramBot.formatoTokenValido("123:corto"))
        assertFalse(TelegramBot.formatoTokenValido("sin-formato"))
        assertFalse(TelegramBot.formatoTokenValido("bot$token"))
    }

    @Test
    fun mensajeError_403SegunCausa() {
        fun error(desc: String) =
            TelegramBot.mensajeError(TelegramBot.ResultadoApi.Error(403, desc))
        assertTrue(
            error("Forbidden: bot was blocked by the user")
                .contains("bloqueado")
        )
        assertTrue(
            error("Forbidden: not enough rights to send text messages")
                .contains("permiso de publicación")
        )
        assertTrue(
            error("Forbidden: bot is not a member of the channel chat")
                .contains("ya no está")
        )
        assertTrue(
            TelegramBot.mensajeError(
                TelegramBot.ResultadoApi.Error(400, "Bad Request: chat not found")
            ).contains("DETECTAR CHATS")
        )
    }
}
