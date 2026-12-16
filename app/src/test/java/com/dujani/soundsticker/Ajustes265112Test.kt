package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Ajustes265112Test {

    @Test
    fun bateriaBajaSinCargarDifiereTrabajoPesado() {
        assertTrue(LogicaBateria.diferirTrabajoPesado(false, 15, false))
        assertTrue(LogicaBateria.diferirTrabajoPesado(false, 5, false))
        assertFalse(LogicaBateria.diferirTrabajoPesado(false, 16, false))
        assertFalse(LogicaBateria.diferirTrabajoPesado(false, 80, false))
    }

    @Test
    fun ahorroActivoDifiereAunqueHayaBateria() {
        assertTrue(LogicaBateria.diferirTrabajoPesado(true, 80, false))
    }

    @Test
    fun cargandoNuncaDifiere() {
        assertFalse(LogicaBateria.diferirTrabajoPesado(true, 5, true))
        assertFalse(LogicaBateria.diferirTrabajoPesado(false, 5, true))
    }

    @Test
    fun nivelDesconocidoNoDifiereSinAhorro() {
        assertFalse(LogicaBateria.diferirTrabajoPesado(false, -1, false))
    }

    private fun fuente(ruta: String): String {
        val candidatos = listOf(File(ruta), File("app/$ruta"), File("../$ruta"))
        return candidatos.firstOrNull { it.isFile }?.readText()
            ?: error("No se encontró $ruta")
    }

    @Test
    fun trabajosPeriodicosRespetanBateriaBaja() {
        val diag = fuente(
            "src/main/java/com/dujani/soundsticker/" +
                "DiagnosticoAutomaticoWorker.kt"
        )
        assertTrue(diag.contains("setRequiresBatteryNotLow(true)"))
        assertTrue(diag.contains("LogicaBateria.diferirTrabajoPesado"))
        val tel = fuente(
            "src/main/java/com/dujani/soundsticker/TelegramWorker.kt"
        )
        assertTrue(tel.contains("setRequiresBatteryNotLow(true)"))
        val arranque = fuente(
            "src/main/java/com/dujani/soundsticker/ArranqueJob.kt"
        )
        assertTrue(arranque.contains("LATENCIA_CORAZON_MS = 15"))
        assertTrue(arranque.contains("setPeriodic(30 * 60 * 1000L"))
    }
}
