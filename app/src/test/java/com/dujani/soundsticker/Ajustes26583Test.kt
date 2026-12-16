package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ajustes26583Test {

    @Test
    fun estadosActivadosConConfiguracionReal() {
        val config = ConfigTelegram(
            chatId = 123L,
            tokenIv = "iv",
            tokenCifrado = "cifrado",
            consentimiento = true,
            ultimoEnvioMs = 1_700_000_000_000L
        )
        val texto = TelegramBot.textoEstadosConfiguracion(
            config, 1_800_000_000_000L
        )
        val lineas = texto.lines()
        assertEquals(3, lineas.size)
        assertEquals("CONFIGURACIÓN: ACTIVADA", lineas[0])
        assertEquals("ENVÍO PRINCIPAL: ACTIVADA", lineas[1])
        assertTrue(
            lineas[2].startsWith("INFORMES DE ERRORES: ACTIVADA · ")
        )
        // Fecha y hora del último envío, no la de la comprobación.
        assertTrue(lineas[2].contains("2023-11-14"))
    }

    @Test
    fun estadosDesactivadosSinConfiguracion() {
        val texto = TelegramBot.textoEstadosConfiguracion(
            ConfigTelegram(), 1_700_000_000_000L
        )
        val lineas = texto.lines()
        assertEquals("CONFIGURACIÓN: DESACTIVADA", lineas[0])
        assertEquals("ENVÍO PRINCIPAL: DESACTIVADA", lineas[1])
        assertTrue(
            lineas[2].startsWith(
                "INFORMES DE ERRORES: DESACTIVADA · "
            )
        )
    }

    @Test
    fun dominioActivoSinTokenActivaTodo() {
        val texto = TelegramBot.textoEstadosConfiguracion(
            ConfigTelegram(), 1_700_000_000_000L,
            envioDominioActivo = true
        )
        assertTrue(texto.contains("CONFIGURACIÓN: ACTIVADA"))
        assertTrue(texto.contains("ENVÍO PRINCIPAL: ACTIVADA"))
        assertTrue(texto.contains("INFORMES DE ERRORES: ACTIVADA"))
    }

    @Test
    fun tokenSinDestinoNoActivaNada() {
        val config = ConfigTelegram(
            tokenIv = "iv", tokenCifrado = "cifrado"
        )
        val texto = TelegramBot.textoEstadosConfiguracion(
            config, 1_700_000_000_000L
        )
        assertTrue(texto.contains("CONFIGURACIÓN: DESACTIVADA"))
        assertTrue(texto.contains("ENVÍO PRINCIPAL: DESACTIVADA"))
        assertTrue(texto.contains("INFORMES DE ERRORES: DESACTIVADA"))
    }
}
