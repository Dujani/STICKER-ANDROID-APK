package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Regresión P0: línea de tiempo PCM, TOC/granule y validador estricto. */
@RunWith(AndroidJUnit4::class)
class P0RegresionTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun lineaDeTiempoHuecoSolapeYNoMonotono() {
        val timeline = PcmTimeline(48_000)
        val tono = FloatArray(24_000) { 0.5f }
        // Segunda mitad primero (PTS no monótono), luego primera mitad.
        timeline.addFloat(tono, tono.size, 48_000, 500_000L)
        timeline.addFloat(tono, tono.size, 48_000, 0L)
        assertEquals(0, timeline.missingSamples())
        assertTrue(timeline.rmsDbfs() > -10.0)

        val conHueco = PcmTimeline(48_000)
        conHueco.addFloat(tono, tono.size, 48_000, 0L)
        assertEquals(24_000, conHueco.missingSamples())
        assertEquals(500L, conHueco.missingMs())
        // Ventanas: primera audible, segunda silenciosa.
        val ventanas = conHueco.windowRmsDbfs(250)
        assertTrue(ventanas[0] > -10.0)
        assertTrue(ventanas[3] < -50.0)
    }

    @Test
    fun tocOpusDuraciones() {
        // CELT 20 ms, 1 trama: config 31 -> TOC 0xF8.
        assertEquals(960, OpusPacket.durationSamples(byteArrayOf(0xF8.toByte(), 1), 0, 2))
        // CELT 2,5 ms: config 28 -> TOC 0xE0.
        assertEquals(120, OpusPacket.durationSamples(byteArrayOf(0xE0.toByte(), 1), 0, 2))
        // Code 3 con 3 tramas de 20 ms.
        assertEquals(2880, OpusPacket.durationSamples(
            byteArrayOf(0xFB.toByte(), 3, 1), 0, 3))
        assertEquals(-1, OpusPacket.durationSamples(ByteArray(0), 0, 0))
    }

    @Test
    fun oggGranuleConPreSkipYValidadorEstricto() {
        // Antes exigía /sdcard/Download/p0_gollum.mp4 y si faltaba
        // retornaba en silencio (verde sin probar nada). Esta prueba
        // no usa FFmpeg: OpusEncoder es MediaCodec del sistema, así
        // que corre también en x86_64 con el asset sintético de 60 s
        // (tono audible en el tramo 20-25 s, igual que en el real).
        val fuente = File(context.cacheDir, "p0-regresion-fuente.mp4")
        instrumentation.context.assets.open("audio_segmentos_12x5.mp4")
            .use { entrada ->
                fuente.outputStream().use { salida -> entrada.copyTo(salida) }
            }
        val ogg = File(context.cacheDir, "p0-regresion-${System.nanoTime()}.ogg")
        val informe = OpusEncoder.encodeReport(fuente, ogg, 20_000_000L, 5_000_000L)
        assertTrue(informe.motivo, informe.ok)
        val valido = OggOpusValidator.validar(ogg)
        assertTrue(valido.motivo, valido.valido)
        assertTrue("duración ${valido.durationMs}",
            kotlin.math.abs(valido.durationMs - 5_000L) <= 20L)
        val decoded = AudioProbe.decodificarCompleto(ogg)
        assertTrue(decoded.error, decoded.ok)
        assertTrue("muestras ${decoded.samples}",
            kotlin.math.abs(decoded.samples - 240_000L) <= 960L)
        assertFalse(informe.silencioOrigen)
    }
}
