package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ajustes265106Test {

    private fun identidad(nombre: String, sistema: String, version: String) =
        IdentidadWhatsApp(
            id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = nombre, sistema = sistema, version = version
        )

    @Test
    fun sistemaYVersionVaciosSonValidosSinInventarNada() {
        val r = WhatsAppIdentidad.normalizar(identidad("Prueba", "", ""))
        assertTrue(r.isSuccess)
        assertEquals("", r.getOrThrow().sistema)
        assertEquals("", r.getOrThrow().version)
        assertEquals("Prueba", WhatsAppIdentidad.vistaPrevia(identidad("Prueba", "", "")))
    }

    @Test
    fun versionConTextoSeAplicaTalCual() {
        val r = WhatsAppIdentidad.normalizar(identidad("Prueba", "1", "1.0"))
        assertTrue(r.isSuccess)
        assertEquals("1.0", r.getOrThrow().version)
        assertEquals("Prueba (1)", WhatsAppIdentidad.vistaPrevia(identidad("Prueba", "1", "1.0")))
    }

    @Test
    fun nombreVacioEsElUnicoRequerido() {
        // Los textos de ejemplo de los campos son solo pista visual:
        // con el nombre vacío no hay identidad que anunciar todavía.
        assertTrue(WhatsAppIdentidad.normalizar(identidad("", "", "")).isFailure)
    }
}
