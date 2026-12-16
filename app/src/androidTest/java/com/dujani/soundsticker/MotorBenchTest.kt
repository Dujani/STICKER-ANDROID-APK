package com.dujani.soundsticker

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Banco de medidas del motor Java (no forma parte de la suite funcional).
 * Escribe los tiempos reales en files/bench-motor.json para poder compararlos
 * antes y después de una optimización.
 */
@RunWith(AndroidJUnit4::class)
class MotorBenchTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun ms(block: () -> Unit): Long {
        val t0 = System.nanoTime()
        block()
        return (System.nanoTime() - t0) / 1_000_000
    }

    private fun fuente(): File {
        val dir = File(context.filesDir, "motion")
        return dir.listFiles { f -> f.name.endsWith(".mp4") && f.length() > 1_000_000 }
            ?.maxByOrNull { it.length() }
            ?: File(context.filesDir, "motion/motion_30s_20261204_200349.mp4")
    }

    @Test
    fun medirMotor() {
        val src = fuente()
        assumeTrue("Sin vídeo motion real en files/motion: banco omitido", src.isFile)
        val out = File(context.filesDir, "bench-motor")
        out.mkdirs()
        val informe = JSONObject()
        informe.put("fuente", src.name)
        informe.put("fuenteBytes", src.length())
        val filas = JSONArray()

        for (segundos in intArrayOf(10, 20, 30)) {
            val mp4 = File(out, "base_${segundos}s.mp4")
            val webp = File(out, "sticker_${segundos}s.webp")
            val tTx = ms {
                StickerTranscoder.transcode(
                    context, Uri.fromFile(src), mp4, false,
                    segundos * 1_000_000L, 0L, CropSettings.center(), null
                )
            }
            val fila = JSONObject()
            fila.put("escenario", "${segundos}s")
            fila.put("transcodeMs", tTx)
            fila.put("mp4Bytes", mp4.length())
            // El banco mide; si un escenario no cabe en el límite del perfil
            // se anota el error en vez de tumbar la suite funcional.
            val tWebp = ms {
                try {
                    WebpOptimizer.optimizar(
                        context, mp4, 0L, segundos * 1_000_000L, webp,
                        WebpOptimizer.leerAjustes(context), null
                    )
                } catch (e: Exception) {
                    fila.put("error", e.message ?: e.javaClass.simpleName)
                }
            }
            fila.put("webpMs", tWebp)
            fila.put("webpBytes", if (webp.isFile) webp.length() else 0L)
            filas.put(fila)
            mp4.delete()
            webp.delete()
        }

        // Pack animado: 3 segmentos de 10 s sobre la base de 30 s.
        val base30 = File(out, "base_30s.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(src), base30, false,
            30_000_000L, 0L, CropSettings.center(), null
        )
        val tPack = ms {
            val pack = StickerPackBuilder.buildAnimated(
                context, base30, "bench.mp4", 10, 30, 3, null
            )
            File(StickerPackBuilder.dir(context, pack.id), "sticker_1.webp").delete()
        }
        informe.put("pack3x10Ms", tPack)
        base30.delete()

        informe.put("filas", filas)
        File(context.filesDir, "bench-motor.json").writeText(informe.toString(2))
    }
}
