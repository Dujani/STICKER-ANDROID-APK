package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.65.94: predicción del bitrate inicial del optimizador y medición
 * de complejidad. Material sintético etiquetado: fotogramas planos
 * (complejidad 0) y fotogramas con desplazamiento continuo.
 */
class Ajustes26594Test {

    private val objetivo = 510_976 - 2048

    @Test
    fun materialEstaticoConservaLaFormulaHistorica() {
        // 20 s, nivel 7 (factor 0,86), complejidad 0: mismo bitrate
        // que la fórmula anterior objetivo·8·0,90·factor/segundos.
        val esperado = (objetivo * 8.0 * 0.90 / 20.0 * 0.86).toInt()
        val predicho = WebpOptimizer.predecirBitrate(
            objetivo, 20.0, 0.86, 0.0, 0.0
        )
        assertTrue(kotlin.math.abs(predicho - esperado) <= 1)
    }

    @Test
    fun materialComplejoBajaElBitrateInicial() {
        val estatico = WebpOptimizer.predecirBitrate(
            objetivo, 20.0, 0.86, 0.0, 0.0
        )
        val complejo = WebpOptimizer.predecirBitrate(
            objetivo, 20.0, 0.86, 12.0, 0.0
        )
        val muyComplejo = WebpOptimizer.predecirBitrate(
            objetivo, 30.0, 0.50, 30.0, 0.0
        )
        // Complejidad alta: ~62 % del histórico, sin bajar del suelo.
        assertTrue(complejo < estatico * 0.70)
        assertTrue(complejo > estatico * 0.55)
        assertTrue(muyComplejo >= 12_000)
    }

    @Test
    fun ratioAprendidoMandaSobreLaComplejidad() {
        // Si el nivel sobrepasó un 40 % (ratio 1,4), el bitrate nace
        // corregido para caber en el 97 % del objetivo en un intento:
        // bytes predichos = bitrate·segundos/8·ratio ≈ 0,97·objetivo.
        val bps = WebpOptimizer.predecirBitrate(
            objetivo, 20.0, 0.86, 0.0, 1.4
        )
        val bytesPredichos = bps * 20.0 / 8.0 * 1.4
        assertTrue(
            kotlin.math.abs(bytesPredichos - objetivo * 0.97) <
                objetivo * 0.01
        )
        // Ratio imposible se acota, nunca bitrate absurdo.
        val acotado = WebpOptimizer.predecirBitrate(
            objetivo, 5.0, 1.0, 0.0, 99.0
        )
        assertTrue(acotado in 12_000..1_200_000)
    }

    @Test
    fun ratioDeIntentoSeMideYSeAcota() {
        // 500000 bytes a 200 kbps en 20 s: promesa 500000, ratio 1.
        assertEquals(
            1.0, WebpOptimizer.ratioDeIntento(500_000, 200_000, 20.0),
            0.001
        )
        assertEquals(
            0.0, WebpOptimizer.ratioDeIntento(0, 200_000, 20.0), 0.0
        )
        assertTrue(
            WebpOptimizer.ratioDeIntento(10_000_000, 12_000, 30.0) <= 3.0
        )
    }

    @Test
    fun complejidadPlanaEsCeroYConMovimientoCrece() {
        val plano = ByteArray(512 * 512 + 256 * 256 * 2) { 82 }
        val quietos = listOf(plano, plano.copyOf(), plano.copyOf())
        assertEquals(
            0.0, AnimatedWebpEncoder.medirComplejidad(quietos), 0.001
        )
        val movidos = (0 until 10).map { semilla ->
            ByteArray(512 * 512 + 256 * 256 * 2) { i ->
                ((i + semilla * 37) and 0xFF).toByte()
            }
        }
        assertTrue(AnimatedWebpEncoder.medirComplejidad(movidos) > 6.0)
        assertEquals(
            0.0,
            AnimatedWebpEncoder.medirComplejidad(listOf(plano)),
            0.0
        )
    }
}
