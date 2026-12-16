package com.dujani.soundsticker

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Regresión 2.65.6: centrado elegido aplicado a vídeo/fotograma/movimiento/
 * movimiento+audio y serie larga de stickers con audio íntegro.
 *
 * Medio sintético `centrado_audio_36s.mp4`: 360×640, mitad superior roja,
 * mitad inferior azul, tono continuo de 440 Hz durante 36 s. El recorte
 * cuadrado superior debe salir rojo y el inferior azul; si el eje Y se
 * invierte o la caché devuelve un pack viejo, los colores salen cruzados.
 */
@RunWith(AndroidJUnit4::class)
class AudioCentradoSerieTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun copiarActivo(nombre: String, destino: String): File {
        val file = File(context.cacheDir, destino)
        instrumentation.context.assets.open(nombre).use { entrada ->
            file.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        return file
    }

    /** Fracción de píxeles rojos (0..1) y azules de un bitmap. */
    private fun fraccionRoja(bitmap: Bitmap): Double {
        var rojos = 0
        var azules = 0
        val paso = 8
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val b = p and 0xFF
                if (r > 150 && b < 110) rojos++
                if (b > 150 && r < 110) azules++
                x += paso
            }
            y += paso
        }
        val total = rojos + azules
        return if (total == 0) -1.0 else rojos.toDouble() / total
    }

    private fun fotogramaDeVideo(file: File): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            return retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw AssertionError("Sin fotograma en ${file.name}")
        } finally {
            retriever.release()
        }
    }

    // Recorte cuadrado pegado arriba: centro Y = 180/640; pegado abajo: 460/640.
    private val cropArriba = CropSettings(0.5f, 180f / 640f, 1f)
    private val cropAbajo = CropSettings(0.5f, 460f / 640f, 1f)

    @Test
    fun centradoDeVideoRespetaArribaYAbajo() {
        val fuente = copiarActivo("centrado_audio_36s.mp4", "centrado-video-${System.nanoTime()}.mp4")
        val dir = File(context.cacheDir, "centrado-${System.nanoTime()}").apply { mkdirs() }
        val arriba = File(dir, "arriba.mp4")
        val abajo = File(dir, "abajo.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), arriba, false,
            2_000_000L, 0L, null, cropArriba.copy(), null
        )
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), abajo, false,
            2_000_000L, 0L, null, cropAbajo.copy(), null
        )
        val rojoArriba = fraccionRoja(fotogramaDeVideo(arriba))
        val rojoAbajo = fraccionRoja(fotogramaDeVideo(abajo))
        assertTrue("crop arriba debe ser rojo, fracción=$rojoArriba", rojoArriba > 0.75)
        assertTrue("crop abajo debe ser azul, fracción roja=$rojoAbajo", rojoAbajo < 0.25)
        dir.deleteRecursively(); fuente.delete()
    }

    @Test
    fun centradoDeFotogramaNoDevuelvePackViejoDeCache() {
        val fuente = copiarActivo("centrado_audio_36s.mp4", "centrado-frame-${System.nanoTime()}.mp4")
        val times = listOf(1_000L, 2_000L, 3_000L)
        val cropsArriba = times.associateWith { cropArriba.copy() }
        val cropsAbajo = times.associateWith { cropAbajo.copy() }
        val packArriba = StickerPackBuilder.buildFromFrames(
            context, Uri.fromFile(fuente), times, "centrado", cropsArriba, null
        )
        val packAbajo = StickerPackBuilder.buildFromFrames(
            context, Uri.fromFile(fuente), times, "centrado", cropsAbajo, null
        )
        assertNotEquals("cambiar el centrado debe crear un pack nuevo",
            packArriba.id, packAbajo.id)
        val bmpArriba = BitmapFactory.decodeFile(
            File(StickerPackBuilder.dir(context, packArriba.id), "sticker_1.webp").absolutePath)
        val bmpAbajo = BitmapFactory.decodeFile(
            File(StickerPackBuilder.dir(context, packAbajo.id), "sticker_1.webp").absolutePath)
        assertTrue("fotograma arriba rojo=${fraccionRoja(bmpArriba)}",
            fraccionRoja(bmpArriba) > 0.75)
        assertTrue("fotograma abajo rojo=${fraccionRoja(bmpAbajo)}",
            fraccionRoja(bmpAbajo) < 0.25)
        fuente.delete()
    }

    @Test
    fun serieDeSeisStickersConAudioIntegroYCentrado() {
        // Flujo real: transcodificar el intermedio con el centrado elegido,
        // cortar 6 segmentos animados de 5 s y generar el Ogg de cada uno.
        val fuente = copiarActivo("centrado_audio_36s.mp4", "serie-${System.nanoTime()}.mp4")
        val dir = File(context.cacheDir, "serie-${System.nanoTime()}").apply { mkdirs() }
        val intermedio = File(dir, "motion_${System.nanoTime()}.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), intermedio, false,
            30_000_000L, 0L, null, cropArriba.copy(), null
        )
        val plan = StickerPlan.build(36_000L, 0, 36_000L, listOf(5))
        assertTrue("segmentos=${plan.segments.size}", plan.segments.size >= 6)
        val segmentos = plan.segments.take(6)
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, intermedio, "serie", segmentos, 0L, null
        )
        assertEquals(6, pack.stickers.size)
        val packDir = StickerPackBuilder.dir(context, pack.id)
        val fracciones = mutableListOf<Double>()
        for (i in 0 until 6) {
            val webp = File(packDir, pack.stickers[i].fileName)
            val bmp = BitmapFactory.decodeFile(webp.absolutePath)
            fracciones.add(fraccionRoja(bmp))
            val inicioMs = pack.segmentStartsMs[i]
            val duracionMs = SoundStickerWriter.duracionMs(webp)
                .takeIf { it > 0 } ?: pack.segmentDurationsMs[i].toLong()
            val ogg = File(dir, "audio_${i + 1}.ogg")
            assertTrue("sticker ${i + 1}: OpusEncoder falló",
                OpusEncoder.encode(intermedio, ogg, inicioMs * 1000L, duracionMs * 1000L))
            val valido = OggOpusValidator.validar(ogg)
            assertTrue("sticker ${i + 1}: ${valido.motivo}", valido.valido)
            assertTrue("sticker ${i + 1}: duración Ogg=${valido.durationMs} esperada≈$duracionMs",
                Math.abs(valido.durationMs - duracionMs) <= 300L)
            assertTrue("sticker ${i + 1}: recorrido incompleto",
                AudioProbe.recorreCompleto(ogg, duracionMs))
            val sound = SoundStickerWriter.create(
                context, webp, ogg, pack.id, pack.name, pack.publisher,
                "serie_test_${System.nanoTime()}_$i"
            )
            assertEquals("sticker ${i + 1}: hash EXIF",
                sound.sha256, SoundStickerWriter.sha256Declarado(sound.webp))
            sound.webp.delete(); sound.ogg.delete()
        }
        // El color se comprueba al final para que un fallo de centrado no
        // oculte el resultado de audio de los 6 stickers.
        fracciones.forEachIndexed { i, fraccion ->
            assertTrue("sticker ${i + 1} centrado arriba rojo=$fraccion", fraccion > 0.75)
        }
        dir.deleteRecursively(); fuente.delete()
    }

    @Test
    fun seisCreacionesSeguidasConservanElAudioDeTodas() {
        // Como crear stickers uno tras otro en la app: cada creación
        // transcodifica, genera su pack animado y su par de audio. Al final,
        // los pares de la primera creación deben seguir íntegros (ni la
        // limpieza de packs viejos ni la sobrescritura de shared/ pueden
        // dejarla sin audio).
        val fuente = copiarActivo("centrado_audio_36s.mp4", "secuencial-${System.nanoTime()}.mp4")
        val dir = File(context.cacheDir, "secuencial-${System.nanoTime()}").apply { mkdirs() }
        val plan = StickerPlan.build(36_000L, 0, 36_000L, listOf(5))
        val segmentos = plan.segments.take(3)
        val pares = mutableListOf<Pair<File, File>>()
        for (creacion in 1..6) {
            val intermedio = File(dir, "motion_${System.currentTimeMillis()}_$creacion.mp4")
            StickerTranscoder.transcode(
                context, Uri.fromFile(fuente), intermedio, false,
                15_000_000L, 0L, null, cropArriba.copy(), null
            )
            val pack = StickerPackBuilder.buildAnimatedSegments(
                context, intermedio, "secuencial", segmentos, 0L, null
            )
            val packDir = StickerPackBuilder.dir(context, pack.id)
            for (i in 0 until 3) {
                val webp = File(packDir, pack.stickers[i].fileName)
                val duracionMs = SoundStickerWriter.duracionMs(webp)
                    .takeIf { it > 0 } ?: pack.segmentDurationsMs[i].toLong()
                val ogg = File(dir, "audio_${creacion}_$i.ogg")
                assertTrue("creación $creacion sticker ${i + 1}: OpusEncoder falló",
                    OpusEncoder.encode(intermedio, ogg,
                        pack.segmentStartsMs[i] * 1000L, duracionMs * 1000L))
                val sound = SoundStickerWriter.create(
                    context, webp, ogg, pack.id, pack.name, pack.publisher,
                    "sound_sticker_${i + 1}"
                )
                // Igual que la app: el par queda junto al pack.
                val webpEnPack = File(packDir, sound.webp.name)
                val oggEnPack = File(packDir, sound.ogg.name)
                sound.webp.copyTo(webpEnPack, overwrite = true)
                sound.ogg.copyTo(oggEnPack, overwrite = true)
                pares.add(webpEnPack to oggEnPack)
            }
        }
        assertEquals(18, pares.size)
        pares.forEachIndexed { indice, (webp, ogg) ->
            assertTrue("par ${indice + 1}: WebP desapareció", webp.isFile && webp.length() > 0)
            assertTrue("par ${indice + 1}: Ogg desapareció", ogg.isFile && ogg.length() > 0)
            assertEquals("par ${indice + 1}: hash EXIF no coincide con su Ogg",
                SoundStickerWriter.sha256Base64(ogg),
                SoundStickerWriter.sha256Declarado(webp))
            val valido = OggOpusValidator.validar(ogg)
            assertTrue("par ${indice + 1}: ${valido.motivo}", valido.valido)
            assertTrue("par ${indice + 1}: duración=${valido.durationMs}",
                valido.durationMs in 4_500..5_500)
        }
        dir.deleteRecursively(); fuente.delete()
    }

    @Test
    fun recrearMovimientoConOtroCentradoNoDevuelvePackViejo() {
        // Mismo archivo intermedio (mismo nombre) con contenido nuevo: la
        // clave de caché no puede ignorar que el medio cambió de centrado.
        val fuente = copiarActivo("centrado_audio_36s.mp4", "recrear-${System.nanoTime()}.mp4")
        val dir = File(context.cacheDir, "recrear-${System.nanoTime()}").apply { mkdirs() }
        val intermedio = File(dir, "motion_mismo_nombre.mp4")
        val plan = StickerPlan.build(36_000L, 0, 36_000L, listOf(5))
        val segmentos = plan.segments.take(3)

        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), intermedio, false,
            15_000_000L, 0L, null, cropArriba.copy(), null
        )
        val packArriba = StickerPackBuilder.buildAnimatedSegments(
            context, intermedio, "recrear", segmentos, 0L, null
        )
        // Se regenera el intermedio con el centrado contrario, mismo nombre.
        Thread.sleep(1100)
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), intermedio, false,
            15_000_000L, 0L, null, cropAbajo.copy(), null
        )
        val packAbajo = StickerPackBuilder.buildAnimatedSegments(
            context, intermedio, "recrear", segmentos, 0L, null
        )
        assertNotEquals("recrear con otro centrado debe crear un pack nuevo",
            packArriba.id, packAbajo.id)
        val bmp = BitmapFactory.decodeFile(
            File(StickerPackBuilder.dir(context, packAbajo.id), "sticker_1.webp").absolutePath)
        assertTrue("movimiento recreado abajo rojo=${fraccionRoja(bmp)}",
            fraccionRoja(bmp) < 0.25)
        dir.deleteRecursively(); fuente.delete()
    }
}
