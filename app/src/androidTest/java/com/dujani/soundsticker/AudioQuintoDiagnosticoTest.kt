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
 * Diagnóstico 2.65.8: patrón «desde el quinto sticker el audio se corta».
 * Pack de 30 segmentos y 30 creaciones secuenciales individuales en la
 * misma sesión, midiendo CADA sticker: duración WebP/Ogg, hash EXIF,
 * validación de par y RMS de cada mitad del audio decodificado (un corte
 * a la mitad rellenado con silencio pasa la duración pero no el RMS).
 */
@RunWith(AndroidJUnit4::class)
class AudioQuintoDiagnosticoTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private data class Stats(val muestras: Int, val rms1: Double, val rms2: Double, val freq: Double)

    private fun statsOgg(ogg: File): Stats {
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
            decoder = MediaCodec.createDecoderByType(format!!.getString(MediaFormat.KEY_MIME)!!)
            val canales = if (format!!.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                maxOf(1, format!!.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
            } else 1
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            val pcm = mutableListOf<Double>()
            var entradaFin = false
            var salidaFin = false
            var vueltas = 0
            while (!salidaFin && vueltas++ < 100_000) {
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
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) salidaFin = true
                }
            }
            if (pcm.isEmpty()) return Stats(0, 0.0, 0.0, 0.0)
            val mitad = pcm.size / 2
            fun rms(desde: Int, hasta: Int): Double {
                if (hasta <= desde) return 0.0
                var suma = 0.0
                for (i in desde until hasta) suma += pcm[i] * pcm[i]
                return sqrt(suma / (hasta - desde))
            }
            var mejor = 0.0
            var mejorPotencia = -1.0
            for (candidata in 300..1050 step 25) {
                val w = 2.0 * Math.PI * candidata / 48_000.0
                val coeficiente = 2.0 * Math.cos(w)
                var s1 = 0.0; var s2 = 0.0
                for (muestra in pcm) {
                    val s0 = muestra + coeficiente * s1 - s2
                    s2 = s1; s1 = s0
                }
                val potencia = s1 * s1 + s2 * s2 - coeficiente * s1 * s2
                if (potencia > mejorPotencia) {
                    mejorPotencia = potencia; mejor = candidata.toDouble()
                }
            }
            return Stats(pcm.size, rms(0, mitad), rms(mitad, pcm.size), mejor)
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            decoder?.release()
            extractor.release()
        }
    }

    private fun intermedio(): File {
        val fuente = File(context.cacheDir, "quinto-fuente-${System.nanoTime()}.mp4")
        instrumentation.context.assets.open("audio_segmentos_12x5.mp4").use { entrada ->
            fuente.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        val intermedio = File(context.cacheDir, "quinto-motion-${System.nanoTime()}.mp4")
        StickerTranscoder.transcode(
            context, android.net.Uri.fromFile(fuente), intermedio, false,
            60_000_000L, 0L, null, CropSettings.center(), null
        )
        fuente.delete()
        return intermedio
    }

    /** Igual que prepareMotionAudioZip para un sticker del pack. */
    private fun parDelPack(
        pack: StickerPackBuilder.Pack, indice: Int, media: File
    ): Pair<File, File> {
        val dir = StickerPackBuilder.dir(context, pack.id)
        val webp = File(dir, pack.stickers[indice].fileName)
        val inicioMs = pack.segmentStartsMs[indice]
        val duracionWebp = SoundStickerWriter.duracionMs(webp)
        val oggTemp = File(context.cacheDir,
            "quinto_${pack.id.hashCode()}_${indice + 1}_${System.nanoTime()}.ogg")
        check(OpusEncoder.encode(media, oggTemp,
            inicioMs * 1000L, maxOf(300_000L, duracionWebp * 1000L))) {
            "OpusEncoder falló sticker ${indice + 1}"
        }
        val sound = SoundStickerWriter.create(
            context, webp, oggTemp, pack.id, pack.name, pack.publisher,
            "sound_sticker_${indice + 1}"
        )
        val webpEnPack = File(dir, sound.webp.name)
        val oggEnPack = File(dir, sound.ogg.name)
        sound.webp.copyTo(webpEnPack, overwrite = true)
        sound.ogg.copyTo(oggEnPack, overwrite = true)
        oggTemp.delete()
        return webpEnPack to oggEnPack
    }

    private fun fila(etiqueta: String, webp: File, ogg: File): String {
        if (!webp.isFile || !ogg.isFile) {
            return "$etiqueta FALTA webp=${webp.isFile} ogg=${ogg.isFile}"
        }
        val durWebp = SoundStickerWriter.duracionMs(webp)
        val valido = OggOpusValidator.validar(ogg)
        val error = SoundStickerWriter.validarPar(webp, ogg)
        val stats = statsOgg(ogg)
        return "$etiqueta webpMs=$durWebp webpKB=${webp.length() / 1024} " +
            "oggMs=${valido.durationMs} oggKB=${ogg.length() / 1024} " +
            "muestras=${stats.muestras} rms1=%.3f rms2=%.3f freq=%.0f par=%s"
                .format(stats.rms1, stats.rms2, stats.freq, error ?: "OK")
    }

    @Test
    fun pack30YSecuencial30ConAudioIntegro() {
        val media = intermedio()
        val tabla = StringBuilder()
        val fallos = mutableListOf<String>()

        // Ruta A: pack de 30 segmentos de 2 s.
        val plan = StickerPlan.build(60_000L, 0, 60_000L, listOf(2))
        check(plan.segments.size == 30) { "plan=${plan.segments.size}" }
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, media, "quinto30", plan.segments, 0L, null
        )
        for (i in 0 until 30) {
            val (webp, ogg) = parDelPack(pack, i, media)
            val fila = fila("PACK %02d/30".format(i + 1), webp, ogg)
            tabla.appendLine(fila)
            val stats = statsOgg(ogg)
            if (stats.rms1 < 0.05 || stats.rms2 < 0.05) {
                fallos.add("PACK ${i + 1} rms1=${stats.rms1} rms2=${stats.rms2}")
            }
            if (SoundStickerWriter.validarPar(webp, ogg) != null) {
                fallos.add("PACK ${i + 1} par inválido")
            }
        }
        // Al final del pack, todos los pares siguen presentes e íntegros.
        val dirPack = StickerPackBuilder.dir(context, pack.id)
        for (i in 1..30) {
            val webp = File(dirPack, "sound_sticker_$i.webp")
            val ogg = File(dirPack, "sound_sticker_$i.ogg")
            if (!webp.isFile || !ogg.isFile) fallos.add("PACK final falta par $i")
        }

        // Ruta B: 30 creaciones secuenciales individuales, misma sesión.
        val paresSecuenciales = mutableListOf<Pair<File, File>>()
        for (i in 0 until 30) {
            val segmento = plan.segments[i]
            val packI = StickerPackBuilder.buildAnimatedSegments(
                context, media, "quinto-seq-${i + 1}", listOf(segmento), 0L, null
            )
            val par = parDelPack(packI, 0, media)
            paresSecuenciales.add(par)
            val fila = fila("SEQ %02d/30".format(i + 1), par.first, par.second)
            tabla.appendLine(fila)
            val stats = statsOgg(par.second)
            if (stats.rms1 < 0.05 || stats.rms2 < 0.05) {
                fallos.add("SEQ ${i + 1} rms1=${stats.rms1} rms2=${stats.rms2}")
            }
        }
        // Tras crear los 30, el primero sigue existiendo con su audio.
        for ((indice, par) in paresSecuenciales.withIndex()) {
            if (!par.first.isFile || !par.second.isFile) {
                fallos.add("SEQ final falta par ${indice + 1} (borrado tras crear los demás)")
            } else if (SoundStickerWriter.validarPar(par.first, par.second) != null) {
                fallos.add("SEQ final par ${indice + 1} inválido")
            }
        }

        Log.i("AudioQuinto", tabla.toString())
        media.delete()
        assertTrue("TABLA:\n$tabla\nFALLOS: $fallos", fallos.isEmpty())
    }

    @Test
    fun pack30x5ConRecorteAudioIntegroEnTodos() {
        // Ruta real de Dujani: vídeo largo, recorte inicial, segmentos 5 s.
        val fuente = File(context.cacheDir, "quinto30x5-${System.nanoTime()}.mp4")
        instrumentation.context.assets.open("audio_segmentos_30x5.mp4").use { entrada ->
            fuente.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        val trimMs = 5_000L
        val plan = StickerPlan.build(155_000L, trimMs, 155_000L, listOf(5))
        check(plan.segments.size == 30) { "plan=${plan.segments.size}" }
        val media = File(context.cacheDir, "quinto30x5-motion-${System.nanoTime()}.mp4")
        StickerTranscoder.transcode(
            context, android.net.Uri.fromFile(fuente), media, false,
            plan.usedMs * 1000L, trimMs * 1000L, null, CropSettings.center(), null
        )
        fuente.delete()
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, media, "quinto30x5", plan.segments, trimMs, null
        )
        val tabla = StringBuilder()
        val fallos = mutableListOf<String>()
        for (i in 0 until 30) {
            val (webp, ogg) = parDelPack(pack, i, media)
            tabla.appendLine(fila("P30x5 %02d/30".format(i + 1), webp, ogg))
            val stats = statsOgg(ogg)
            if (stats.rms1 < 0.05 || stats.rms2 < 0.05) {
                fallos.add("${i + 1} rms1=${stats.rms1} rms2=${stats.rms2}")
            }
            // Tono del segmento i+1 del medio (recorte de 5 s: segmento 2..31,
            // el último reutiliza el tono 30 por el límite del medio).
            val esperada = 325.0 + 25.0 * i
            if (kotlin.math.abs(stats.freq - esperada) > 40.0) {
                fallos.add("${i + 1} freq=${stats.freq} esperada=$esperada")
            }
            if (SoundStickerWriter.validarPar(webp, ogg) != null) {
                fallos.add("${i + 1} par inválido")
            }
        }
        Log.i("AudioQuinto", tabla.toString())
        media.delete()
        assertTrue("TABLA:\n$tabla\nFALLOS: $fallos", fallos.isEmpty())
    }
}
