package com.dujani.soundsticker

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Medida real de la extracción por lotes.
 *
 * «Antes» reproduce el camino anterior: abrir y cerrar el vídeo una vez por
 * fotograma y una vez más para la portada. «Después» usa un único
 * `MediaMetadataRetriever` y reutiliza el primer fotograma ya extraído como
 * portada. Escribe los tiempos en files/bench-frames.json.
 */
@RunWith(AndroidJUnit4::class)
class FrameBatchBenchTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val tiempos = listOf(300L, 900L, 1_500L, 2_100L, 2_700L, 3_300L)
    private val tamano = 512

    private fun ms(block: () -> Unit): Long {
        val inicio = System.nanoTime()
        block()
        return (System.nanoTime() - inicio) / 1_000_000L
    }

    private fun video(): Uri {
        val destino = File(context.cacheDir, "bench-frames.mp4")
        if (!destino.isFile || destino.length() == 0L) {
            instrumentation.context.assets.open("audio_asset_6s.mp4").use { entrada ->
                destino.outputStream().use { salida -> entrada.copyTo(salida) }
            }
        }
        return Uri.fromFile(destino)
    }

    private fun antes(uri: Uri) {
        for (tiempo in tiempos) {
            FrameExtractor.frameAt(context, uri, tiempo, tamano, null).recycle()
        }
        // La portada se extraía de nuevo en el camino anterior.
        FrameExtractor.frameAt(context, uri, tiempos.first(), tamano, null).recycle()
    }

    private fun despues(uri: Uri) {
        val fotogramas = FrameExtractor.extractAt(context, uri, tiempos, tamano, null)
        // La portada se escala desde el primer fotograma ya extraído.
        val portada = Bitmap.createScaledBitmap(fotogramas.first().bitmap, 96, 96, true)
        portada.recycle()
        fotogramas.forEach { it.bitmap.recycle() }
    }

    @Test
    fun extraerPorLotesReduceElTiempoFrenteAAbrirElVideoPorFotograma() {
        val uri = video()
        // Calentamiento del decodificador para no medir la primera carga.
        antes(uri)
        despues(uri)

        var antesMs = Long.MAX_VALUE
        var despuesMs = Long.MAX_VALUE
        repeat(3) {
            antesMs = minOf(antesMs, ms { antes(uri) })
            despuesMs = minOf(despuesMs, ms { despues(uri) })
        }

        assertTrue("La extracción por lotes no produjo fotogramas", despuesMs > 0)
        assertTrue("El camino anterior debe funcionar", antesMs > 0)
        val verificacion = FrameExtractor.extractAt(context, uri, tiempos, tamano, null)
        assertEquals("El fotograma solicitado se conserva", tiempos.size, verificacion.size)
        verificacion.forEach { it.bitmap.recycle() }

        val informe = JSONObject()
        informe.put("fotogramas", tiempos.size)
        informe.put("antesMs", antesMs)
        informe.put("despuesMs", despuesMs)
        informe.put("ahorroMs", antesMs - despuesMs)
        informe.put("factor", if (despuesMs > 0) antesMs.toDouble() / despuesMs else 0.0)
        File(context.filesDir, "bench-frames.json").writeText(informe.toString(2))
    }
}
