package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2.65.147: diagnóstico sin líneas cortadas y fuentes descargables que
 * descargan y se aplican todas (variantes alternativas, etiqueta
 * DESCARGAR pulsable y recomposición al terminar la descarga).
 */
class Ajustes265147Test {

    private fun fuente(nombre: String): String = listOf(
        File("src/main/java/com/dujani/soundsticker/$nombre"),
        File("app/src/main/java/com/dujani/soundsticker/$nombre")
    ).first { it.isFile }.readText()

    @Test
    fun candidatos_incluyeAlternativaCursivaYNormal() {
        val c = SintesisTipografica.candidatosDescarga(listOf(400), 400, false)
        assertEquals(SintesisTipografica.Variante(400, false), c.first())
        assertTrue(c.contains(SintesisTipografica.Variante(400, true)))
    }

    @Test
    fun candidatos_normalizaPesosVariables() {
        val c = SintesisTipografica.candidatosDescarga(
            listOf(1, 100, 900, 1000), 900, false
        )
        assertTrue(c.all { it.peso in 100..900 && it.peso % 100 == 0 })
    }

    @Test
    fun descargarEsPulsableYLaInterfazObservaDescargas() {
        assertTrue(
            fuente("TypographyPanel.kt")
                .contains("clickable(enabled = accionable)")
        )
        assertTrue(
            fuente("Appearance.kt")
                .contains("AppearanceStore.fuentes.collectAsState()")
        )
    }

    @Test
    fun diagnosticoConAltoDeLineaSinRecorte() {
        val d = fuente("DiagnosticoActivity.kt")
        assertTrue(d.contains("lineHeight = fsp(tamano * 1.5f)"))
        assertTrue(d.contains("lineHeight = fsp(18f)"))
    }
}
