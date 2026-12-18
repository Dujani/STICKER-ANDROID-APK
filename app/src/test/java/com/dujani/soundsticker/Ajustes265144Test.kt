package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2.65.144: interfaz Cabina Espacial completa (diseño 2), sin
 * reintroducir los 24 diseños retirados en la 2.65.143.
 */
class Ajustes265144Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    @Test
    fun cabinaEnTodaLaAplicacion() {
        for (nombre in listOf(
            "MainActivity.kt", "FileCenterActivity.kt",
            "DiagnosticoActivity.kt", "TerminalActivity.kt",
            "ThemePresetActivity.kt", "StickerFinderActivity.kt",
            "Mp4ResultActivity.kt", "SourceDurationActivity.kt",
            "DebugActivity.kt", "dashboard/DashboardActivity.kt"
        )) {
            assertTrue(nombre, fuente(nombre).contains("CabinaShell("))
        }
        // Diálogos y menús de envío también.
        assertTrue(fuente("LabUi.kt").contains("CABINA ·"))
        assertTrue(fuente("SendMenuUi.kt").contains("CabinaMarcoMenu"))
    }

    @Test
    fun persistenciaYOriginalPorDefecto() {
        val cabina = fuente("CabinaEspacial.kt")
        assertTrue(cabina.contains("getBoolean(CLAVE, false)"))
        assertTrue(cabina.contains(".commit()"))
        assertTrue(cabina.contains("IconoLaboratorioAnimado("))
        assertTrue(cabina.contains("VOLVER"))
        val app = fuente("SoundStickerApplication.kt")
        assertTrue(app.contains("CabinaStore.cargar(this)"))
        val temas = fuente("ThemePresetActivity.kt")
        assertTrue(temas.contains("APLICAR CABINA ESPACIAL"))
        assertTrue(temas.contains("VOLVER A LA INTERFAZ ORIGINAL"))
        assertFalse(temas.contains("DISEÑOS FUTURISTAS"))
    }
}
