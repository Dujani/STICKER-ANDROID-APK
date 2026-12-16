package com.dujani.soundsticker

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Prueba decisiva P0 con el vídeo real de Dujani (Gollum, HE-AAC 44,1 kHz
 * estéreo, 46 s, audio audible en los 9 segmentos de 5 s).
 * Se copia a /sdcard/Download/p0_gollum.mp4 antes de ejecutar; no forma
 * parte del repositorio.
 */
@RunWith(AndroidJUnit4::class)
class P0VideoRealTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun nueveSegmentosConAudioReal() {
        val fuente = File("/sdcard/Download/p0_gollum.mp4")
        // Material real de Dujani, no va al repo ni se sustituye por
        // sintético (la prueba es sobre ese HE-AAC concreto): sin el
        // archivo se omite con causa, no se declara fallo ni éxito.
        assumeTrue(
            "Requiere el vídeo real en ${fuente.absolutePath} " +
                "(no forma parte del repositorio)",
            fuente.isFile
        )

        // Ruta real de la app: MP4 intermedio de 45 s y Ogg por segmento.
        val intermedio = File(context.cacheDir, "p0-intermedio-${System.nanoTime()}.mp4")
        val resultado = StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), intermedio, false,
            45_000_000L, 0L, null
        )
        Log.i("P0VideoReal", "intermedio durUs=${resultado.durationUs} " +
            "peak=${resultado.audioPeak} bytes=${intermedio.length()}")

        val fallos = StringBuilder()
        val detalle = StringBuilder()
        for (i in 0 until 9) {
            val oggIntermedio = File(context.cacheDir, "p0-seg${i + 1}-intermedio.ogg")
            val repIntermedio = OpusEncoder.encodeReport(
                intermedio, oggIntermedio, i * 5_000_000L, 5_000_000L)
            val oggDirecto = File(context.cacheDir, "p0-seg${i + 1}-directo.ogg")
            val repDirecto = OpusEncoder.encodeReport(
                fuente, oggDirecto, i * 5_000_000L, 5_000_000L)
            Log.i("P0VideoReal", "segmento ${i + 1}: intermedio ok=${repIntermedio.ok} " +
                "rms=${repIntermedio.rmsDbfs} pico=${repIntermedio.peak} " +
                "silencio=${repIntermedio.silencioOrigen} motivo=${repIntermedio.motivo} | " +
                "directo ok=${repDirecto.ok} rms=${repDirecto.rmsDbfs} " +
                "pico=${repDirecto.peak} silencio=${repDirecto.silencioOrigen} " +
                "motivo=${repDirecto.motivo}")
            detalle.append("seg${i+1} intermedio rms=${repIntermedio.rmsDbfs} pico=${repIntermedio.peak} directo rms=${repDirecto.rmsDbfs} pico=${repDirecto.peak}; ")
            if (!repIntermedio.ok || repIntermedio.silencioOrigen ||
                repIntermedio.rmsDbfs < -40.0) {
                fallos.append("segmento ${i + 1} intermedio rms=")
                    .append(repIntermedio.rmsDbfs).append(" motivo=")
                    .append(repIntermedio.motivo).append("; ")
            }
            if (!repDirecto.ok || repDirecto.silencioOrigen ||
                repDirecto.rmsDbfs < -40.0) {
                fallos.append("segmento ${i + 1} directo rms=")
                    .append(repDirecto.rmsDbfs).append(" motivo=")
                    .append(repDirecto.motivo).append("; ")
            }
        }
        val salida = File(context.getExternalFilesDir(null), "p0_resultados.txt")
        salida.writeText("detalle: $detalle\nfallos: $fallos\n")
        assertTrue("detalle: $detalle fallos P0: $fallos", fallos.isEmpty())
    }
}
