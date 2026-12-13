package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Motor definitivo: recorte exacto por PTS y detección de silencio de
 * origen. Un tramo mudo del vídeo debe reportarse como silencio de origen,
 * no como «audio validado» a secas ni como fallo de integración.
 */
@RunWith(AndroidJUnit4::class)
class MotorAudioDefinitivoTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun asset(nombre: String): File {
        val f = File(context.cacheDir, "motor-$nombre")
        instrumentation.context.assets.open(nombre).use { e ->
            f.outputStream().use { s -> e.copyTo(s) }
        }
        return f
    }

    private fun wavSilencio(segundos: Int): File {
        val rate = 48_000
        val muestras = rate * segundos
        val datos = muestras * 2
        val buf = ByteBuffer.allocate(44 + datos).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()); buf.putInt(36 + datos)
        buf.put("WAVEfmt ".toByteArray()); buf.putInt(16)
        buf.putShort(1); buf.putShort(1); buf.putInt(rate); buf.putInt(rate * 2)
        buf.putShort(2); buf.putShort(16)
        buf.put("data".toByteArray()); buf.putInt(datos)
        val f = File(context.cacheDir, "motor-silencio-${System.nanoTime()}.wav")
        f.writeBytes(buf.array())
        return f
    }

    @Test
    fun segmentoConTonoNoEsSilencioYRecorteExacto() {
        val fuente = asset("audio_segmentos_12x5.mp4")
        val ogg = File(context.cacheDir, "motor-tono-${System.nanoTime()}.ogg")
        // Inicio no alineado a segmento: el recorte por PTS debe dar 5 s.
        val informe = OpusEncoder.encodeReport(fuente, ogg, 22_500_000L, 5_000_000L)
        assertTrue("encodeReport: ${informe.motivo}", informe.ok)
        assertFalse("tono marcado como silencio RMS=${informe.rmsDbfs}",
            informe.silencioOrigen)
        val valido = OggOpusValidator.validar(ogg)
        assertTrue(valido.motivo, valido.valido)
        assertTrue("duración ${valido.durationMs} ms",
            kotlin.math.abs(valido.durationMs - 5_000L) <= 60L)
    }

    @Test
    fun silencioDeOrigenSeReportaSinFallar() {
        val fuente = wavSilencio(5)
        val ogg = File(context.cacheDir, "motor-mudo-${System.nanoTime()}.ogg")
        val informe = OpusEncoder.encodeReport(fuente, ogg, 0L, 5_000_000L)
        assertTrue("encodeReport silencio: ${informe.motivo}", informe.ok)
        assertTrue("silencio no detectado RMS=${informe.rmsDbfs} pico=${informe.peak}",
            informe.silencioOrigen)
    }
}
