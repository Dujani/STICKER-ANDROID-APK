package com.dujani.soundsticker

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile
import kotlin.random.Random

/**
 * Regresión 2.65.7: «NOMBRE ALEATORIO» bajo «GUARDAR NOMBRE Y ENVIAR» y
 * audio íntegro en TODOS los stickers de un pack grande (12×5 s, tono
 * distinto por segmento: 300, 350, …, 850 Hz).
 */
@RunWith(AndroidJUnit4::class)
class NombreAleatorioAudioPackTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun nombreAleatorioRellenaSoloVaciosYRespetaPersonalizados() {
        val actuales = listOf("", "Mi nombre", "", "Otro nombre", "")
        val (resultado, aplicados) = NombresAleatorios.aplicar(
            actuales, emptyMap(), "", Random(42)
        )
        assertEquals("Mi nombre", resultado[1])
        assertEquals("Otro nombre", resultado[3])
        assertTrue(resultado.all { it.isNotBlank() })
        assertEquals("nombres distintos", resultado.size, resultado.toSet().size)
        assertEquals(setOf(0, 2, 4), aplicados.keys)

        // Segunda pulsación: regenera los aleatorios, no los personalizados.
        val (regenerados, _) = NombresAleatorios.aplicar(
            resultado, aplicados, "", Random(7)
        )
        assertEquals("Mi nombre", regenerados[1])
        assertEquals("Otro nombre", regenerados[3])
        assertTrue(regenerados.all { it.isNotBlank() })
        assertEquals(regenerados.size, regenerados.toSet().size)

        // Si la persona edita un aleatorio, pasa a ser personalizado.
        val editados = regenerados.toMutableList().also { it[0] = "Editado por mí" }
        val (trasEditar, _) = NombresAleatorios.aplicar(
            editados, aplicados, "", Random(9)
        )
        assertEquals("Editado por mí", trasEditar[0])

        // Con «Nombre para todos» no se sobrescribe nada.
        val (conComun, _) = NombresAleatorios.aplicar(
            actuales, emptyMap(), "Para todos", Random(1)
        )
        assertEquals(actuales, conComun)
    }

    /** Tono dominante (Goertzel, canal 0) entre los candidatos del medio. */
    private fun frecuenciaOgg(ogg: File): Double {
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
            assertTrue("sin pista de audio en ${ogg.name}", track >= 0)
            extractor.selectTrack(track)
            decoder = MediaCodec.createDecoderByType(
                format!!.getString(MediaFormat.KEY_MIME)!!
            )
            val canales = if (format!!.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                maxOf(1, format!!.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
            } else 1
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            val pcm = mutableListOf<Double>()
            var entradaFin = false
            var salidaFin = false
            while (!salidaFin) {
                if (!entradaFin) {
                    val idx = decoder.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buffer = decoder.getInputBuffer(idx)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            entradaFin = true
                        } else {
                            decoder.queueInputBuffer(
                                idx, 0, size, extractor.sampleTime, 0
                            )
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
                            if (indice % canales == 0) {
                                pcm.add(muestra / 32768.0)
                            }
                            indice++
                        }
                    }
                    decoder.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        salidaFin = true
                    }
                }
            }
            assertTrue("sin muestras en ${ogg.name}", pcm.isNotEmpty())
            var mejor = 0.0
            var mejorPotencia = -1.0
            for (candidata in 300..850 step 50) {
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
            return mejor
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            decoder?.release()
            extractor.release()
        }
    }

    @Test
    fun packDeDoceStickersConAudioIntegroEnTodos() {
        val fuente = File(context.cacheDir, "segmentos12-${System.nanoTime()}.mp4")
        instrumentation.context.assets.open("audio_segmentos_12x5.mp4").use { entrada ->
            fuente.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        // Igual que la app: primero el intermedio 512×512 con el centrado,
        // después los segmentos animados desde ese intermedio.
        val intermedio = File(context.cacheDir, "segmentos12-motion.mp4")
        StickerTranscoder.transcode(
            context, android.net.Uri.fromFile(fuente), intermedio, false,
            60_000_000L, 0L, null, CropSettings.center(), null
        )
        val plan = StickerPlan.build(60_000L, 0, 60_000L, listOf(5))
        assertEquals(12, plan.segments.size)
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, intermedio, "segmentos12", plan.segments, 0L, null
        )
        assertEquals(12, pack.stickers.size)
        val packDir = StickerPackBuilder.dir(context, pack.id)

        // Igual que prepareMotionAudioZip: audio de duración exacta del
        // sticker, par guardado junto al pack y revalidado en su sitio.
        val hashes = mutableSetOf<String>()
        var primero: SoundStickerWriter.SoundSticker? = null
        for (i in 0 until 12) {
            val webp = File(packDir, pack.stickers[i].fileName)
            val duracionWebp = SoundStickerWriter.duracionMs(webp)
            assertTrue("sticker ${i + 1} duración WebP=$duracionWebp",
                duracionWebp in 4_500..5_500)
            val oggTemp = File(context.cacheDir, "seg12_${i + 1}.ogg")
            assertTrue("sticker ${i + 1}: OpusEncoder falló",
                OpusEncoder.encode(
                    intermedio, oggTemp,
                    pack.segmentStartsMs[i] * 1000L, duracionWebp * 1000L
                ))
            val sound = SoundStickerWriter.create(
                context, webp, oggTemp, pack.id, pack.name, pack.publisher,
                "sound_sticker_${i + 1}"
            )
            val webpEnPack = File(packDir, sound.webp.name)
            val oggEnPack = File(packDir, sound.ogg.name)
            sound.webp.copyTo(webpEnPack, overwrite = true)
            sound.ogg.copyTo(oggEnPack, overwrite = true)
            sound.webp = webpEnPack
            sound.ogg = oggEnPack
            if (primero == null) primero = sound

            val error = SoundStickerWriter.validarPar(webpEnPack, oggEnPack)
            assertNull("sticker ${i + 1}: $error", error)
            val oggValido = OggOpusValidator.validar(oggEnPack)
            assertTrue(
                "sticker ${i + 1}: audio=${oggValido.durationMs} ms " +
                    "sticker=$duracionWebp ms",
                Math.abs(oggValido.durationMs - duracionWebp) <= 60L
            )
            assertTrue("sticker ${i + 1}: hash repetido",
                hashes.add(SoundStickerWriter.sha256Base64(oggEnPack)))
            // Correspondencia segmento↔audio: tono esperado 300+50·i Hz.
            val frecuencia = frecuenciaOgg(oggEnPack)
            val esperada = 300.0 + 50.0 * i
            assertTrue(
                "sticker ${i + 1}: frecuencia=$frecuencia esperada≈$esperada",
                Math.abs(frecuencia - esperada) < 40.0
            )
            oggTemp.delete()
        }
        assertEquals(12, hashes.size)

        // Nombres aleatorios aplicados como en el diálogo: el par sigue
        // íntegro (el hash EXIF no se pierde al renombrar).
        val nombres = NombresAleatorios.generar(12, random = Random(3))
        assertEquals(12, nombres.toSet().size)
        for (i in 1..12) {
            val webp = File(packDir, "sound_sticker_$i.webp")
            val ogg = File(packDir, "sound_sticker_$i.ogg")
            SoundStickerWriter.aplicarNombre(
                webp, nombres[i - 1], SoundStickerWriter.AUTOR_VISIBLE, pack.id
            )
            assertEquals(nombres[i - 1], SoundStickerWriter.nombreDeclarado(webp))
            assertNull("sticker $i tras renombrar",
                SoundStickerWriter.validarPar(webp, ogg))
        }

        // ZIP pasando solo el primer par (como hacían PackSendController y
        // shareMotionStk): debe incluir los 12 pares, no uno.
        val zip = UniversalZip.write(context, pack, intermedio, intermedio.name, primero)
        ZipFile(zip).use { zf ->
            val entradas = zf.entries().toList().map { it.name }
            assertEquals("WebP con audio en ZIP", 12,
                entradas.count { it.matches(Regex("sound_sticker_\\d+\\.webp")) })
            assertEquals("Ogg en ZIP", 12,
                entradas.count { it.matches(Regex("sound_sticker_\\d+\\.ogg")) })
            val manifest = zf.getInputStream(zf.getEntry("manifest.json"))
                .bufferedReader().readText()
            assertEquals("sound_stickers en manifest", 12,
                org.json.JSONObject(manifest)
                    .getJSONArray("sound_stickers").length())
        }
        assertNotEquals(0L, zip.length())
        fuente.delete(); intermedio.delete()
    }
}
