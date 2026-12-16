package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Test

/** Barra de carga 0-100 al elegir modo: unos 5 segundos. */
class CargaModoTest {

    @Test
    fun duraUnosCincoSegundos() {
        assertEquals(5_000L, CargaModo.DURACION_MS)
    }

    @Test
    fun porcentajeDeCeroACien() {
        assertEquals(0, CargaModo.porcentaje(0L))
        assertEquals(0, CargaModo.porcentaje(-1_000L))
        assertEquals(50, CargaModo.porcentaje(2_500L))
        assertEquals(99, CargaModo.porcentaje(4_999L))
        assertEquals(100, CargaModo.porcentaje(5_000L))
        assertEquals(100, CargaModo.porcentaje(60_000L))
    }
}
