package com.dujani.soundsticker

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/**
 * Pipeline real de sound stickers: plan 1/3/5/10, duraciones mixtas,
 * codificación Opus por segmento, política de desajuste de duración y hash
 * EXIF leído del propio WebP (incluido el escape «\/» de org.json).
 */
@RunWith(AndroidJUnit4::class)
class AudioPairPipelineTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun plan(duracionMs: Long, vararg duraciones: Int): StickerPlan =
        StickerPlan.build(duracionMs, 0, duracionMs, duraciones.toList())

    @Test
    fun planGeneraUnoTresCincoYDiezStickers() {
        val casos = mapOf(
            5_000L to 1,
            15_000L to 3,
            25_000L to 5,
            50_000L to 10
        )
        for ((duracion, esperados) in casos) {
            val plan = plan(duracion, 5)
            assertEquals("5 s sobre $duracion ms", esperados, plan.segments.size)
            assertTrue(plan.segments.all { it.durationSeconds == 5 })
            // Segmentos consecutivos, sin huecos ni solapamientos.
            plan.segments.zipWithNext { a, b ->
                assertEquals(a.endMs, b.startMs)
            }
        }
    }

    @Test
    fun planAceptaDuracionesMixtasRespetandoElOrden() {
        val plan = plan(25_000L, 10, 5)
        assertEquals(3, plan.segments.size)
        assertEquals(listOf(10, 10, 5), plan.segments.map { it.durationSeconds })
        assertEquals(25_000L, plan.usedMs)
        assertEquals(0L, plan.leftoverMs)
    }

    @Test
    fun cadaSegmentoProduceOpus48kMonoYCompletaSilencio() {
        val video = copiarActivo("audio_asset_6s.mp4")
        val cache = File(context.cacheDir, "audio-pipeline-${System.nanoTime()}")
        cache.mkdirs()

        val primero = File(cache, "seg_1.ogg")
        assertTrue(OpusEncoder.encode(video, primero, 0L, 2_500_000L))
        val info1 = AudioProbe.inspeccionar(primero)
        assertEquals("audio/opus", info1.codec)
        assertEquals(48_000, info1.sampleRate)
        assertEquals(1, info1.channels)
        assertTrue(AudioProbe.recorreCompleto(primero, 2_500L))

        val segundo = File(cache, "seg_2.ogg")
        assertTrue(OpusEncoder.encode(video, segundo, 2_500_000L, 2_500_000L))
        val info2 = AudioProbe.inspeccionar(segundo)
        assertEquals("audio/opus", info2.codec)
        assertEquals(48_000, info2.sampleRate)
        assertEquals(1, info2.channels)
        assertTrue(AudioProbe.recorreCompleto(segundo, 2_500L))

        cache.deleteRecursively()
    }

    @Test
    fun audioCortoSeCompletaConSilencioHastaLaDuracionPedida() {
        val video = copiarActivo("audio_asset_6s.mp4")
        val cache = File(context.cacheDir, "audio-pad-${System.nanoTime()}")
        cache.mkdirs()
        val salida = File(cache, "relleno.ogg")
        // En el segundo 5 solo queda ~1 s de audio; se piden 4 s y la política
        // documentada completa el resto con silencio.
        assertTrue(OpusEncoder.encode(video, salida, 5_000_000L, 4_000_000L))
        val duracion = AudioProbe.duracionMs(salida)
        assertTrue("duración=$duracion", Math.abs(duracion - 4_000L) <= 250L)
        assertTrue(AudioProbe.recorreCompleto(salida, 4_000L))
        cache.deleteRecursively()
    }

    @Test
    fun segmentoQueEmpiezaDespuesDelAudioNoSeDeclaraValido() {
        val video = copiarActivo("audio_asset_6s.mp4")
        val cache = File(context.cacheDir, "audio-vacio-${System.nanoTime()}")
        cache.mkdirs()
        val salida = File(cache, "sin_audio.ogg")
        assertFalse(OpusEncoder.encode(video, salida, 7_000_000L, 2_000_000L))
        cache.deleteRecursively()
    }

    @Test
    fun reintentarSobrescribeElMismoArchivoSinAcumularAudio() {
        val video = copiarActivo("audio_asset_6s.mp4")
        val cache = File(context.cacheDir, "audio-retry-${System.nanoTime()}")
        cache.mkdirs()
        val salida = File(cache, "retry.ogg")
        assertTrue(OpusEncoder.encode(video, salida, 1_000_000L, 2_000_000L))
        val primero = salida.length()
        assertTrue(OpusEncoder.encode(video, salida, 1_000_000L, 2_000_000L))
        assertEquals(primero, salida.length())
        assertEquals(1, AudioProbe.inspeccionar(salida).channels)
        assertTrue(AudioProbe.recorreCompleto(salida, 2_000L))
        cache.deleteRecursively()
    }

    @Test
    fun audioMasCortoDeLoPedidoNoPasaLaVerificacionDeRecorrido() {
        val video = copiarActivo("audio_asset_6s.mp4")
        val cache = File(context.cacheDir, "audio-corto-${System.nanoTime()}")
        cache.mkdirs()
        val salida = File(cache, "corto.ogg")
        assertTrue(OpusEncoder.encode(video, salida, 0L, 1_000_000L))
        assertFalse(AudioProbe.recorreCompleto(salida, 5_000L))
        cache.deleteRecursively()
    }

    @Test
    fun exifDeclaraElMismoHashAunqueBase64LleveBarra() {
        val webp = copiarActivo("anim_test.webp")
        val cache = File(context.cacheDir, "exif-${System.nanoTime()}")
        cache.mkdirs()
        val ogg = File(cache, "hash.ogg")
        // Se busca un contenido cuyo SHA-256 Base64 contenga «/» para cubrir
        // exactamente el caso que org.json escapa como «\/».
        var encontrado = false
        for (i in 0 until 50_000) {
            val bytes = "hash-$i".toByteArray()
            val hash = Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(bytes),
                Base64.NO_WRAP
            )
            if (hash.contains('/')) {
                ogg.writeBytes(bytes)
                encontrado = true
                break
            }
        }
        assertTrue("No se encontró un hash con «/»", encontrado)
        val pair = SoundStickerWriter.create(
            context, webp, ogg, "test.pack", "Prueba EXIF", "SoundStickerStudio",
            "test_exif_${System.nanoTime()}"
        )
        val declarado = SoundStickerWriter.sha256Declarado(pair.webp)
        assertNotNull(declarado)
        assertEquals(pair.sha256, declarado)
        assertTrue(SoundStickerWriter.esAnimado(pair.webp))
        pair.webp.delete()
        pair.ogg.delete()
        cache.deleteRecursively()
    }

    private fun copiarActivo(nombre: String): File {
        val destino = File(context.cacheDir, "asset-$nombre")
        instrumentation.context.assets.open(nombre).use { entrada ->
            destino.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        return destino
    }
}
