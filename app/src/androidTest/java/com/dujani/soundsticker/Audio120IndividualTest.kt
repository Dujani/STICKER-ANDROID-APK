package com.dujani.soundsticker

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.sqrt

/**
 * Batería 2.65.8: 120 generaciones INDIVIDUALES (30×5 s, 30×10 s, 30×20 s,
 * 30×30 s), una a una en la misma sesión: crear pack de un segmento,
 * integrar su audio, validar el par y decodificar el Ogg completo
 * (RMS por mitades) antes de pasar al siguiente. Detecta en qué número
 * aparece degradación por recursos/estado compartido. Cada escenario
 * deja su matriz CSV en filesDir/audio120-<duracion>s.csv.
 */
@RunWith(AndroidJUnit4::class)
class Audio120IndividualTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun rmsMitades(ogg: File): Pair<Double, Double> {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(ogg.absolutePath)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i; format = f; break
                }
            }
            check(track >= 0) { "sin pista en ${ogg.name}" }
            extractor.selectTrack(track)
            decoder = MediaCodec.createDecoderByType(
                format!!.getString(MediaFormat.KEY_MIME)!!
            )
            val canales = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                maxOf(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
            } else 1
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var suma1 = 0.0; var n1 = 0L
            var suma2 = 0.0; var n2 = 0L
            // Primera pasada: contar muestras para partir por la mitad real.
            val pcm = mutableListOf<Double>()
            var entradaFin = false
            var salidaFin = false
            var vueltas = 0
            while (!salidaFin && vueltas++ < 200_000) {
                if (!entradaFin) {
                    val idx = decoder.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buffer = decoder.getInputBuffer(idx)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(idx, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            entradaFin = true
                        } else {
                            decoder.queueInputBuffer(idx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val out = decoder.dequeueOutputBuffer(info, 10_000)
                if (out >= 0) {
                    if (info.size > 0) {
                        val buffer = decoder.getOutputBuffer(out)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        var indice = 0
                        while (buffer.remaining() >= 2) {
                            val muestra = buffer.short.toInt()
                            if (indice % canales == 0) pcm.add(muestra / 32768.0)
                            indice++
                        }
                    }
                    decoder.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        salidaFin = true
                    }
                }
            }
            val mitad = pcm.size / 2
            for (i in pcm.indices) {
                if (i < mitad) { suma1 += pcm[i] * pcm[i]; n1++ }
                else { suma2 += pcm[i] * pcm[i]; n2++ }
            }
            return (if (n1 > 0) sqrt(suma1 / n1) else 0.0) to
                (if (n2 > 0) sqrt(suma2 / n2) else 0.0)
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            decoder?.release()
            extractor.release()
        }
    }

    private fun escenario(segundos: Int) {
        val cruda = File(context.cacheDir, "audio120-fuente.mp4")
        if (!cruda.isFile) {
            instrumentation.context.assets.open("audio_segmentos_30x5.mp4").use { entrada ->
                cruda.outputStream().use { salida -> entrada.copyTo(salida) }
            }
        }
        // Igual que la app: intermedio 512x512 con centrado una vez; cada
        // generación individual parte de ese intermedio sin compartir
        // temporales ni codificadores con las demás.
        val fuente = File(context.cacheDir, "audio120-intermedio.mp4")
        if (!fuente.isFile) {
            StickerTranscoder.transcode(
                context, android.net.Uri.fromFile(cruda), fuente, false,
                155_000_000L, 0L, null, CropSettings.center(), null
            )
        }
        val csv = StringBuilder(
            "escenario,numero,audio_esperado_ms,audio_real_ms,webp_ms,codec," +
                "tamano_webp,tamano_ogg,integracion,reproduccion,sincronia,validacion,error\n"
        )
        val fallos = mutableListOf<String>()
        val pares = mutableListOf<Pair<File, File>>()
        val inicioTotal = System.currentTimeMillis()
        for (i in 1..30) {
            val t0 = System.currentTimeMillis()
            var error = ""
            var webpMs = 0L
            var oggMs = 0L
            var webpBytes = 0L
            var oggBytes = 0L
            var rms1 = 0.0
            var rms2 = 0.0
            try {
                // Desplazamiento de 100 ms por generación: evita la caché de
                // packs y obliga a generar de verdad cada sticker.
                val inicioMs = (i - 1) * 100L
                val segmento = StickerPlan.Segment(
                    1, segundos, inicioMs, inicioMs + segundos * 1000L
                )
                val pack = StickerPackBuilder.buildAnimatedSegments(
                    context, fuente, "audio120-${segundos}s-$i",
                    listOf(segmento), 0L, null
                )
                val dir = StickerPackBuilder.dir(context, pack.id)
                val webp = File(dir, pack.stickers[0].fileName)
                webpMs = SoundStickerWriter.duracionMs(webp)
                val oggTemp = File(context.cacheDir,
                    "audio120_${segundos}_${i}_${System.nanoTime()}.ogg")
                check(OpusEncoder.encode(
                    fuente, oggTemp, inicioMs * 1000L, webpMs * 1000L
                )) { "OpusEncoder devolvió false" }
                val sound = SoundStickerWriter.create(
                    context, webp, oggTemp, pack.id, pack.name, pack.publisher,
                    "sound_sticker_1"
                )
                val webpEnPack = File(dir, sound.webp.name)
                val oggEnPack = File(dir, sound.ogg.name)
                sound.webp.copyTo(webpEnPack, overwrite = true)
                sound.ogg.copyTo(oggEnPack, overwrite = true)
                oggTemp.delete()
                pares.add(webpEnPack to oggEnPack)
                webpBytes = webpEnPack.length()
                oggBytes = oggEnPack.length()
                val valido = OggOpusValidator.validar(oggEnPack)
                oggMs = valido.durationMs
                val errorPar = SoundStickerWriter.validarPar(webpEnPack, oggEnPack)
                val rms = rmsMitades(oggEnPack)
                rms1 = rms.first; rms2 = rms.second
                when {
                    errorPar != null -> error = errorPar
                    webpMs != segundos * 1000L ->
                        error = "duración WebP $webpMs ms"
                    oggMs != webpMs ->
                        error = "audio $oggMs ms != sticker $webpMs ms"
                    rms1 < 0.03 || rms2 < 0.03 ->
                        error = "RMS bajo rms1=$rms1 rms2=$rms2"
                }
            } catch (e: Exception) {
                error = "${e.javaClass.simpleName}: ${e.message}"
            }
            val ok = error.isEmpty()
            if (!ok) fallos.add("$i: $error")
            csv.appendLine(
                "${segundos}s,$i,${segundos * 1000},$oggMs,$webpMs,audio/opus," +
                    "$webpBytes,$oggBytes,${if (ok) "OK" else "FALLO"}," +
                    "${if (rms1 >= 0.03 && rms2 >= 0.03) "OK" else "FALLO"}," +
                    "${if (oggMs == webpMs) "OK" else "FALLO"}," +
                    "${if (ok) "OK" else "FALLO"},${error.replace(',', ';')}"
            )
            Log.i("Audio120",
                "STICKER %02d/30 %ds webpMs=%d oggMs=%d rms1=%.3f rms2=%.3f %s %dms"
                    .format(i, segundos, webpMs, oggMs, rms1, rms2,
                        if (ok) "OK" else "FALLO $error",
                        System.currentTimeMillis() - t0))
        }
        // Tras las 30 generaciones, todos los pares siguen existiendo.
        for ((indice, par) in pares.withIndex()) {
            if (!par.first.isFile || !par.second.isFile) {
                fallos.add("final: falta par ${indice + 1} (borrado)")
            }
        }
        val archivoCsv = File(context.filesDir, "audio120-${segundos}s.csv")
        archivoCsv.writeText(csv.toString())
        Log.i("Audio120", "ESCENARIO ${segundos}s total " +
            "${System.currentTimeMillis() - inicioTotal} ms fallos=$fallos csv=${archivoCsv.absolutePath}")
        assertTrue("Escenario ${segundos}s fallos: $fallos\n$csv", fallos.isEmpty())
    }

    @Test fun escenario30x5s() = escenario(5)
    @Test fun escenario30x10s() = escenario(10)
    @Test fun escenario30x20s() = escenario(20)
    @Test fun escenario30x30s() = escenario(30)
}
