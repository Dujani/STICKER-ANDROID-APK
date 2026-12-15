package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rediseño en columnas del Diagnóstico: 24 áreas 3×8, INTEGRIDAD
 * 2×2, historial de envíos con cantidad y fecha en una celda y
 * colores de filtro conforme a la gravedad.
 */
class RejillaDiagnosticoTest {

    @Test
    fun veinticuatroAreasEnTresColumnasOchoFilas() {
        val filas = filasDe(3, (1..24).toList())
        assertEquals(8, filas.size)
        assertTrue(filas.all { it.size == 3 })
        assertEquals((1..24).toList(), filas.flatten())
    }

    @Test
    fun integridadEnDosColumnasDosFilas() {
        val filas = filasDe(
            2,
            listOf(
                "integridad-app", "integridad-archivos",
                "componentes", "modificaciones"
            )
        )
        assertEquals(2, filas.size)
        assertTrue(filas.all { it.size == 2 })
    }

    @Test
    fun historialUneCantidadYFechaEnUnaCelda() {
        val envios = enviosHistorial(
            listOf(
                "1734296400000\tENVIADO\t3 informe(s)",
                "1734296460000\tENVIADO\t1 informe(s)"
            )
        )
        assertEquals(2, envios.size)
        assertTrue(envios[0].startsWith("1 informe(s) · "))
        assertTrue(envios[0].endsWith("· ENVIADO"))
        assertTrue(envios[1].startsWith("3 informe(s) · "))
    }

    @Test
    fun historialPartidoEnDosLineasSeUne() {
        val envios = enviosHistorial(
            listOf(
                "1 informe(s)",
                "1734296460000\tENVIADO\t"
            )
        )
        assertEquals(1, envios.size)
        assertTrue(envios[0].startsWith("1 informe(s) · "))
        assertTrue(envios[0].endsWith("· ENVIADO"))
    }

    @Test
    fun colorDeFiltroConformeALaGravedad() {
        assertEquals(
            ColoresEstadoDiagnostico.ERROR,
            colorTipo(TipoHallazgo.VULNERABILIDAD_CONFIRMADA)
        )
        assertEquals(
            ColoresEstadoDiagnostico.ERROR,
            colorTipo(TipoHallazgo.ERROR_OPERATIVO)
        )
        assertEquals(
            ColoresEstadoDiagnostico.AVISO,
            colorTipo(TipoHallazgo.SOSPECHA)
        )
        assertEquals(
            ColoresEstadoDiagnostico.PENDIENTE,
            colorTipo(TipoHallazgo.INFORMATIVO)
        )
    }
}
