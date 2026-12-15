package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ningún peso ni estilo de TEMAS → TIPOGRAFÍA queda sin aplicar: si la
 * familia no trae la variante real, la base más cercana más la síntesis
 * (negrita/inclinación) cubren la elección guardada.
 */
class TipografiaSintesisTest {

    @Test
    fun familiaSoloRegular_todosLosPesosTienenBase() {
        val pesos = listOf(400)
        for (pedido in listOf(200, 300, 400, 500, 600, 700, 800, 900)) {
            assertEquals(400, SintesisTipografica.pesoBase(pesos, pedido))
        }
    }

    @Test
    fun pesoBase_eligeElRealMasCercanoYEnEmpateElLigero() {
        val pesos = listOf(300, 400, 700, 900)
        assertEquals(300, SintesisTipografica.pesoBase(pesos, 200))
        assertEquals(400, SintesisTipografica.pesoBase(pesos, 500))
        // Empate 400/700 para 550: base ligera, la síntesis engorda.
        assertEquals(400, SintesisTipografica.pesoBase(pesos, 550))
        assertEquals(700, SintesisTipografica.pesoBase(pesos, 800))
        assertEquals(900, SintesisTipografica.pesoBase(pesos, 900))
        assertEquals(400, SintesisTipografica.pesoBase(emptyList(), 700))
    }

    @Test
    fun varianteBase_cursivaSoloSiLaFamiliaLaTrae() {
        assertEquals(
            SintesisTipografica.Variante(400, false),
            SintesisTipografica.varianteBase(listOf(400), false, 900, true)
        )
        assertEquals(
            SintesisTipografica.Variante(700, true),
            SintesisTipografica.varianteBase(
                listOf(400, 700), true, 700, true
            )
        )
    }

    @Test
    fun negritaSintetica_soloCuandoLaBaseEsLigeraYSePidePesado() {
        assertTrue(SintesisTipografica.negritaSintetica(400, 600))
        assertTrue(SintesisTipografica.negritaSintetica(400, 900))
        assertFalse(SintesisTipografica.negritaSintetica(400, 500))
        assertFalse(SintesisTipografica.negritaSintetica(700, 900))
        assertFalse(SintesisTipografica.negritaSintetica(400, 200))
    }

    @Test
    fun inclinacionSintetica_soloSiFaltaCursivaReal() {
        assertEquals(
            SintesisTipografica.INCLINACION_CURSIVA,
            SintesisTipografica.inclinacionSintetica(false, true)
        )
        assertEquals(0f, SintesisTipografica.inclinacionSintetica(true, true))
        assertEquals(0f, SintesisTipografica.inclinacionSintetica(false, false))
    }

    @Test
    fun elegirDescargada_prefiereCercaniaDePesoYCursiva() {
        val descargadas = listOf(
            SintesisTipografica.Variante(400, false),
            SintesisTipografica.Variante(700, false)
        )
        assertEquals(
            SintesisTipografica.Variante(700, false),
            SintesisTipografica.elegirDescargada(descargadas, 900, true)
        )
        assertEquals(
            SintesisTipografica.Variante(400, false),
            SintesisTipografica.elegirDescargada(descargadas, 200, false)
        )
        assertNull(
            SintesisTipografica.elegirDescargada(emptyList(), 400, false)
        )
    }

    @Test
    fun esExacta_detectaCuandoNoHaceFaltaSintesis() {
        assertTrue(
            SintesisTipografica.esExacta(
                SintesisTipografica.Variante(700, true), 700, true
            )
        )
        assertFalse(
            SintesisTipografica.esExacta(
                SintesisTipografica.Variante(400, false), 700, true
            )
        )
    }
}
