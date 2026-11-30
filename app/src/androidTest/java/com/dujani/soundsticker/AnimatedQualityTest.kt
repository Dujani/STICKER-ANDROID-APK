package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Calidad del sticker en movimiento.
 *
 * El presupuesto de WhatsApp es 500 KB por sticker. La escalera debe empezar
 * cerca de llenar ese presupuesto (antes se quedaba en 400 kbps fijos, así que
 * un sticker de 5 s solo usaba ~250 KB) y bajar hasta un mínimo codificable.
 */
@RunWith(AndroidJUnit4::class)
class AnimatedQualityTest {

    @Test
    fun resolucionYFpsDeAltaDefinicion() {
        assertEquals(512, AnimatedWebpEncoder.SIZE)
        assertEquals(15, AnimatedWebpEncoder.FPS)
        assertEquals(66, AnimatedWebpEncoder.FRAME_DURATION_MS)
        assertEquals(500_000, AnimatedWebpEncoder.MAX_BYTES)
    }

    @Test
    fun cincoSegundosAprovechaCasiTodoElPresupuesto() {
        val ladder = AnimatedWebpEncoder.qualityBitrateLadder(5_000_000L)
        // 500000 B × 8 × 0,95 / 5 s ≈ 760 kbps.
        assertTrue("bitrate inicial ${ladder[0]}", ladder[0] in 740_000..780_000)
        assertTrue(ladder[0] < 1_200_000)
        assertTrue(ladder.size >= 4)
        assertEquals(30_000, ladder.last())
    }

    @Test
    fun diezSegundosUsaElPresupuestoCompletoSinPasarse() {
        val five = AnimatedWebpEncoder.qualityBitrateLadder(5_000_000L)
        val ten = AnimatedWebpEncoder.qualityBitrateLadder(10_000_000L)
        assertTrue(ten[0] in 360_000..400_000)
        assertTrue(ten[0] < five[0])
        // 10 s × bitrate / 8 debe caber en 500 KB.
        assertTrue(ten[0].toLong() * 10 / 8 < AnimatedWebpEncoder.MAX_BYTES)
    }

    @Test
    fun segmentosMuyCortosNoSuperanElTopeDeSeguridad() {
        assertEquals(1_200_000, AnimatedWebpEncoder.qualityBitrateLadder(500_000L)[0])
        assertEquals(1_200_000, AnimatedWebpEncoder.qualityBitrateLadder(1_000_000L)[0])
    }

    @Test
    fun escaleraSiempreDesciendeYTerminaEnMinimo() {
        for (duration in longArrayOf(300_000L, 2_000_000L, 5_000_000L,
            10_000_000L, 30_000_000L)) {
            val ladder = AnimatedWebpEncoder.qualityBitrateLadder(duration)
            assertTrue("vacía para $duration", ladder.isNotEmpty())
            assertEquals(30_000, ladder.last())
            for (index in 1 until ladder.size) {
                assertTrue("no desciende en $duration: ${ladder.toList()}",
                    ladder[index] < ladder[index - 1])
            }
            assertTrue(ladder.all { it > 0 })
        }
    }
}
