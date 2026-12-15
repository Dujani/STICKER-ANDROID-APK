package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tanda A de la auditoría final: plan de envío persistente sin duplicados
 * en troceado, offset de getUpdates y troceado de mensajes.
 */
class TandaATest {

    @Test
    fun planEnvio_serializaYRecuperaProgreso() {
        val plan = ColaInformes.PlanEnvio(
            claves = listOf("a|1", "b|2"),
            mensajes = listOf("resumen\ncon saltos", "REGISTRO TÉCNICO\nx"),
            mensajeActual = 1,
            trozoActual = 2,
            creadoMs = 1234L
        )
        val recuperado = ColaInformes.deserializarPlan(
            ColaInformes.serializarPlan(plan)
        )
        assertEquals(plan, recuperado)
        assertFalse(recuperado!!.terminado)
        assertTrue(plan.copy(mensajeActual = 2).terminado)
    }

    @Test
    fun planEnvio_filtraSecretosYRechazaBasura() {
        val plan = ColaInformes.PlanEnvio(
            claves = listOf("a|1"),
            mensajes = listOf(
                "fallo 123456789:AAEabcdefghijklmnopqrstuvwxyz0123"
            )
        )
        val texto = ColaInformes.serializarPlan(plan)
        val recuperado = ColaInformes.deserializarPlan(texto)!!
        assertFalse(recuperado.mensajes.first().contains("AAEabc"))
        assertNull(ColaInformes.deserializarPlan("basura"))
        assertNull(ColaInformes.deserializarPlan(""))
    }

    @Test
    fun siguienteOffset_consumeLoVisto() {
        assertEquals(0L, TelegramBot.siguienteOffset(0L, emptyList()))
        assertEquals(11L, TelegramBot.siguienteOffset(0L, listOf(7L, 10L, 8L)))
        assertEquals(11L, TelegramBot.siguienteOffset(11L, listOf(3L)))
        assertEquals(21L, TelegramBot.siguienteOffset(11L, listOf(20L)))
    }

    @Test
    fun trozos_respetaLimiteTelegram() {
        assertEquals(listOf(""), TelegramBot.trozos(""))
        assertEquals(listOf("hola"), TelegramBot.trozos("hola"))
        val largo = "x".repeat(4096 * 2 + 5)
        val partes = TelegramBot.trozos(largo)
        assertEquals(3, partes.size)
        assertTrue(partes.all { it.length <= 4096 })
        assertEquals(largo, partes.joinToString(""))
    }
}
