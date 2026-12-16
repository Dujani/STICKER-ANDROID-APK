package com.dujani.soundsticker

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Duración exacta seleccionada (2.65.15): stickers con movimiento y audio
 * integrado de 5/10/20/30 s deben durar exactamente 5000/10000/20000/
 * 30000 ms en el WebP (suma ANMF) y en el Ogg/Opus integrado, en cada
 * repetición. Antes el truncamiento por fotograma daba 4950/9900 ms y el
 * audio se alineaba a ese WebP acortado.
 */
@RunWith(AndroidJUnit4::class)
class DuracionExactaTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun intermedio(): File {
        val fuente = File("/sdcard/Download/p0_gollum.mp4")
        // Material real de Dujani, no va al repo ni se sustituye por
        // sintético (la prueba es sobre ese HE-AAC concreto): sin el
        // archivo se omite con causa, no se declara fallo ni éxito.
        assumeTrue(
            "Requiere el vídeo real en ${fuente.absolutePath} " +
                "(no forma parte del repositorio)",
            fuente.isFile
        )
        val ventana = System.currentTimeMillis() / (30 * 60 * 1000L)
        val destino = File(context.cacheDir, "vr120-intermedio-$ventana.mp4")
        if (!destino.isFile || destino.length() == 0L) {
            val temporal = File(context.cacheDir,
                "duracion-exacta-intermedio-${System.nanoTime()}.tmp.mp4")
            StickerTranscoder.transcode(
                context, Uri.fromFile(fuente), temporal, false,
                46_100_000L, 0L, null, CropSettings.center(), null)
            check(temporal.renameTo(destino)) { "no se pudo guardar el intermedio" }
        }
        return destino
    }

    @Test
    fun duracionesExactas5_10_20_30() {
        val intermedio = intermedio()
        val inicios = listOf(0L, 7_300L, 15_900L)
        for (segundos in listOf(5, 10, 20, 30)) {
            val exactoMs = segundos * 1000L
            for ((indice, inicioBase) in inicios.withIndex()) {
                val maxInicio = 46_030L - exactoMs - 100L
                val inicioMs = inicioBase.coerceAtMost(maxInicio)
                val segmento = StickerPlan.Segment(
                    1, segundos, inicioMs, inicioMs + exactoMs)
                val pack = StickerPackBuilder.buildAnimatedSegments(
                    context, intermedio,
                    "duracion-exacta-${segundos}s-${indice + 1}",
                    listOf(segmento), 0L, null)
                val dir = StickerPackBuilder.dir(context, pack.id)
                val webp = File(dir, pack.stickers[0].fileName)
                val webpMs = SoundStickerWriter.duracionMs(webp)
                assertEquals(
                    "WebP de $segundos s (inicio $inicioMs) debe durar " +
                        "exactamente $exactoMs ms",
                    exactoMs, webpMs)
                assertTrue("WebP ${webp.length()} > 510976",
                    webp.length() <= 510_976L)
                val oggTemp = File(context.cacheDir,
                    "duracion_exacta_${segundos}_${indice}_${System.nanoTime()}.ogg")
                val informe = OpusEncoder.encodeReport(
                    intermedio, oggTemp, inicioMs * 1000L, exactoMs * 1000L)
                assertTrue("OpusEncoder: ${informe.motivo}", informe.ok)
                val valido = OggOpusValidator.validar(oggTemp)
                assertTrue("Ogg inválido: ${valido.motivo}", valido.valido)
                assertEquals(
                    "audio de $segundos s debe durar exactamente $exactoMs ms",
                    exactoMs, valido.durationMs)
                val sound = SoundStickerWriter.create(
                    context, webp, oggTemp, pack.id, pack.name, pack.publisher,
                    "sound_sticker_1")
                val errorPar = SoundStickerWriter.validarPar(sound.webp, sound.ogg)
                assertTrue("par inválido: $errorPar", errorPar == null)
                val decodificado = AudioProbe.decodificarCompleto(sound.ogg)
                assertTrue("Ogg no decodifica: ${decodificado.error}",
                    decodificado.ok)
                assertTrue("Ogg mudo rms=${decodificado.rmsDbfs}",
                    decodificado.rmsDbfs > -40.0)
                Log.i("DuracionExacta",
                    "${segundos}s inicio=$inicioMs webpMs=$webpMs " +
                        "oggMs=${valido.durationMs} bytes=${webp.length()} " +
                        "rms=${decodificado.rmsDbfs}")
                oggTemp.delete()
            }
        }
    }
}
