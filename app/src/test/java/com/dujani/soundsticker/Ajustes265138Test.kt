package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Ajustes265138Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    @Test
    fun candadoDialogoCaducaYForzarNuncaEsMudo() {
        val v = VigilanteActualizacionGlobal
        v.dialogoCerrado()
        assertTrue(v.intentarMarcarDialogoVisible(1_000L))
        // Dentro de la caducidad no se duplica la ventana.
        assertFalse(v.intentarMarcarDialogoVisible(2_000L))
        // Caducado: un candado pegado ya no bloquea el botón.
        assertTrue(
            v.intentarMarcarDialogoVisible(
                1_000L + v.CADUCIDAD_DIALOGO_MS + 1L
            )
        )
        // Pulsación expresa de VER Y DESCARGAR: siempre reserva.
        assertTrue(v.forzarDialogoVisible(5_000L))
        v.dialogoCerrado()
        assertFalse(v.hayDialogoVisible())
    }

    @Test
    fun bannerFuerzaYErrorVisible() {
        val java = fuente("MainActivityControlador.java")
        assertTrue(java.contains("showUpdateDialog(actualizacionInfo, true)"))
        assertTrue(java.contains("No se pudo abrir la descarga"))
        val ui = fuente("MainDialogsUi.kt")
        assertTrue(ui.contains("forzarDialogoVisible()"))
    }

}
