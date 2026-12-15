package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Altos A1/A2/A3/A7: lógica pura. */
class AuditoriaAltosTest {

    @Test
    fun minimizarQuitaRutasCorreosYNumeros() {
        val texto = "Fallo en /storage/emulated/0/DCIM/video.mp4 " +
            "de ana@example.com tel +52 55 1234 5678 fin"
        val limpio = ServicioInformes.minimizar(texto)
        assertFalse(limpio.contains("/storage"))
        assertFalse(limpio.contains("ana@example.com"))
        assertFalse(limpio.contains("1234"))
        assertTrue(limpio.contains("[ruta]"))
        assertTrue(limpio.contains("[correo]"))
    }

    @Test
    fun comandoSoloParaEsteBot() {
        assertEquals(
            "/estado",
            TelegramBot.comandoParaEsteBot("/estado@MiBot", "MiBot")
        )
        assertEquals(
            "/estado", TelegramBot.comandoParaEsteBot("/estado", "MiBot")
        )
        assertNull(
            TelegramBot.comandoParaEsteBot("/estado@OtroBot", "MiBot")
        )
        assertNull(TelegramBot.comandoParaEsteBot("hola", "MiBot"))
    }

    @Test
    fun frecuenciaDeComandosLimitada() {
        val id = 424242L
        assertTrue(
            TelegramBot.comandoPermitidoPorFrecuencia(id, 100_000)
        )
        assertFalse(
            TelegramBot.comandoPermitidoPorFrecuencia(id, 101_000)
        )
        assertTrue(
            TelegramBot.comandoPermitidoPorFrecuencia(id, 106_000)
        )
        assertTrue(
            TelegramBot.comandoPermitidoPorFrecuencia(id + 1, 101_000)
        )
    }

    @Test
    fun tokenIgualTiempoConstante() {
        assertTrue(OrdenesTerminalFondo.tokenIgual("abc", "abc"))
        assertFalse(OrdenesTerminalFondo.tokenIgual("abc", "abd"))
        assertFalse(OrdenesTerminalFondo.tokenIgual("", "abc"))
    }

    @Test
    fun mimePermitidoYNombresAcotados() {
        assertEquals("video/mp4", UniversalZip.mimePermitido("a.MP4"))
        assertEquals("image/webp", UniversalZip.mimePermitido("a.webp"))
        assertNull(UniversalZip.mimePermitido("a.apk"))
        assertNull(UniversalZip.mimePermitido("a.html"))
        assertEquals(120, UniversalZip.nombreAcotado("x".repeat(200)).length)
        assertEquals("Medio importado", UniversalZip.nombreAcotado("  "))
    }
}
