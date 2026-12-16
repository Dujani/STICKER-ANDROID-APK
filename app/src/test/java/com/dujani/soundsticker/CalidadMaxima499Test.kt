package com.dujani.soundsticker

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Búsqueda automática de máxima calidad en 499 KB: la puntuación
 * premia MS-SSIM medido y, a igualdad práctica, fluidez y 512×512.
 */
class CalidadMaxima499Test {

    private fun intento(fps: Int, escala: Int, msSsim: Double) =
        WebpOptimizer.Intento().apply {
            this.fps = fps
            this.escala = escala
            this.msSsim = msSsim
        }

    @Test
    fun fluidezYResolucionPesanEnLaEleccion() {
        val fluido = intento(15, 512, 0.900)
        val lento = intento(5, 256, 0.905)
        // +0.005 de MS-SSIM no compensa perder fluidez y resolución.
        assertTrue(WebpOptimizer.puntaje(fluido) >
            WebpOptimizer.puntaje(lento))
        val muchoMejor = intento(5, 256, 0.950)
        assertTrue(WebpOptimizer.puntaje(muchoMejor) >
            WebpOptimizer.puntaje(fluido))
    }
}
