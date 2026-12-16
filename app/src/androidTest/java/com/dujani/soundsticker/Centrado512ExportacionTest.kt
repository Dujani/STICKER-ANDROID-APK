package com.dujani.soundsticker

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Centrado 512×512 en exportación real (2.65.7): vista previa = exportado
 * en las tres modalidades y en todos los formatos.
 *
 * Medio sintético 640×360 por cuadrantes: TL rojo, TR verde, BL azul,
 * BR amarillo, marcador blanco en (430,60)-(490,120), tono 440 Hz, 36 s.
 * Recorte TR (centro 75 %/25 %, zoom 1) => rect 280..640 × 0..360: verde
 * dominante arriba, amarillo abajo, marcador centrado en x≈0.50.
 */
@RunWith(AndroidJUnit4::class)
class Centrado512ExportacionTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private val cropTR = CropSettings(0.75f, 0.25f, 1f)
    private val cropBL = CropSettings(0.25f, 0.75f, 1f)
    private val cropTL = CropSettings(0.25f, 0.25f, 1f)
    private val cropBR = CropSettings(0.75f, 0.75f, 1f)

    private fun fuente(nombre: String): File {
        val file = File(context.cacheDir, nombre)
        instrumentation.context.assets.open("centrado_cuadrantes_36s.mp4").use { e ->
            file.outputStream().use { s -> e.copyTo(s) }
        }
        return file
    }

    /** Fracciones [rojo, verde, azul, amarillo, blanco] muestreando la imagen. */
    private fun fracciones(bitmap: Bitmap): DoubleArray {
        val conteo = DoubleArray(5)
        var total = 0
        var y = 4
        while (y < bitmap.height) {
            var x = 4
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                when {
                    r > 180 && g > 180 && b > 180 -> conteo[4]++
                    r > 150 && g < 110 && b < 110 -> conteo[0]++
                    g > 120 && r < 110 && b < 110 -> conteo[1]++
                    b > 150 && r < 110 && g < 110 -> conteo[2]++
                    r > 180 && g > 180 && b < 110 -> conteo[3]++
                }
                total++
                x += 8
            }
            y += 8
        }
        return DoubleArray(5) { conteo[it] / total }
    }

    private fun centroideBlanco(bitmap: Bitmap): Pair<Double, Double> {
        var sx = 0.0; var sy = 0.0; var n = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                if (((p shr 16) and 0xFF) > 180 && ((p shr 8) and 0xFF) > 180 &&
                    (p and 0xFF) > 180
                ) {
                    sx += x; sy += y; n++
                }
                x += 4
            }
            y += 4
        }
        assertTrue("marcador blanco no encontrado", n > 20)
        return (sx / n / bitmap.width) to (sy / n / bitmap.height)
    }

    private fun fotogramaVideo(file: File, tiempoUs: Long): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val ancho = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
            val alto = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
            assertEquals("ancho MP4", 512, ancho)
            assertEquals("alto MP4", 512, alto)
            return retriever.getFrameAtTime(
                tiempoUs, MediaMetadataRetriever.OPTION_CLOSEST
            ) ?: throw AssertionError("Sin fotograma en ${file.name}")
        } finally {
            retriever.release()
        }
    }

    private fun stickerDePack(pack: StickerPackBuilder.Pack, indice: Int = 0): Bitmap =
        BitmapFactory.decodeFile(
            File(StickerPackBuilder.dir(context, pack.id),
                pack.stickers[indice].fileName).absolutePath
        )

    @Test
    fun soloFotogramaNoTocaElVideo() {
        val fuente = fuente("centrado-a-${System.nanoTime()}.mp4")
        val config = StickerTransformConfig(
            CropSettings.center(), null, mapOf(1_000L to cropTR.copy())
        )
        val pack = StickerPackBuilder.buildFromFrames(
            context, Uri.fromFile(fuente), listOf(1_000L, 2_000L, 3_000L),
            "solo-fotograma", config, null
        )
        val bmp = stickerDePack(pack)
        assertEquals(512, bmp.width); assertEquals(512, bmp.height)
        val f = fracciones(bmp)
        assertTrue("fotograma TR verde=${f[1]} amarillo=${f[3]} rojo=${f[0]}",
            f[1] > 0.35 && f[0] < 0.08)
        val (cx, cy) = centroideBlanco(bmp)
        assertTrue("marcador x=$cx y=$cy", cx in 0.42..0.58 && cy in 0.17..0.33)

        // El vídeo sigue centrado: MP4 con la misma config no usa el crop
        // del fotograma (rect central 140..500: rojo y verde arriba).
        val mp4 = File(context.cacheDir, "centrado-a.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), mp4, false,
            2_000_000L, 0L, config, null
        )
        val fv = fracciones(fotogramaVideo(mp4, 500_000L))
        assertTrue("vídeo centrado rojo=${fv[0]} verde=${fv[1]}",
            fv[0] > 0.15 && fv[1] > 0.15)
        fuente.delete(); mp4.delete()
    }

    @Test
    fun soloVideoAplicaAAnimadoSinAudioYAFotogramas() {
        val fuente = fuente("centrado-b-${System.nanoTime()}.mp4")
        val config = StickerTransformConfig(cropTR.copy(), null, null)

        // Fotograma sin ajuste propio hereda el encuadre del vídeo (B).
        val packFrames = StickerPackBuilder.buildFromFrames(
            context, Uri.fromFile(fuente), listOf(1_000L, 2_000L, 3_000L),
            "solo-video-frames", config, null
        )
        val ff = fracciones(stickerDePack(packFrames))
        assertTrue("fotograma heredado verde=${ff[1]} rojo=${ff[0]}",
            ff[1] > 0.35 && ff[0] < 0.08)

        // WebP animado sin audio desde el intermedio 512×512 centrado.
        val intermedio = File(context.cacheDir, "centrado-b-motion.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), intermedio, false,
            5_000_000L, 0L, config, null
        )
        val plan = StickerPlan.build(5_000L, 0, 5_000L, listOf(5))
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, intermedio, "solo-video", plan.segments, 0L, null
        )
        val bmp = stickerDePack(pack)
        assertEquals(512, bmp.width)
        val f = fracciones(bmp)
        assertTrue("animado TR verde=${f[1]} rojo=${f[0]}",
            f[1] > 0.35 && f[0] < 0.08)
        val (cx, _) = centroideBlanco(bmp)
        assertTrue("marcador animado x=$cx", cx in 0.42..0.58)
        fuente.delete(); intermedio.delete()
    }

    @Test
    fun fotogramasYVideoSinDobleAplicacion() {
        val fuente = fuente("centrado-c-${System.nanoTime()}.mp4")
        // Fotograma BL (azul) + vídeo TR (verde): cada salida usa el suyo.
        val config = StickerTransformConfig(
            cropTR.copy(), null, mapOf(1_000L to cropBL.copy())
        )
        val pack = StickerPackBuilder.buildFromFrames(
            context, Uri.fromFile(fuente), listOf(1_000L, 2_000L, 3_000L),
            "ambos", config, null
        )
        val f = fracciones(stickerDePack(pack))
        assertTrue("fotograma BL azul=${f[2]} verde=${f[1]}",
            f[2] > 0.35 && f[1] < 0.08)

        val mp4 = File(context.cacheDir, "centrado-c.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), mp4, false,
            2_000_000L, 0L, config, null
        )
        val fv = fracciones(fotogramaVideo(mp4, 500_000L))
        assertTrue("vídeo TR verde=${fv[1]} azul=${fv[2]}",
            fv[1] > 0.35 && fv[2] < 0.08)
        fuente.delete(); mp4.delete()
    }

    @Test
    fun zoomCoincideConVistaPrevia() {
        val fuente = fuente("centrado-zoom-${System.nanoTime()}.mp4")
        // Zoom 2 sobre el marcador: lado 180, marcador 60 => ~11 % del área.
        val zoom = CropSettings(460f / 640f, 90f / 360f, 2f)
        val config = StickerTransformConfig(
            CropSettings.center(), null, mapOf(1_000L to zoom)
        )
        val pack = StickerPackBuilder.buildFromFrames(
            context, Uri.fromFile(fuente), listOf(1_000L, 2_000L, 3_000L),
            "zoom", config, null
        )
        val bmp = stickerDePack(pack)
        val f = fracciones(bmp)
        val (cx, cy) = centroideBlanco(bmp)
        assertTrue("zoom blanco=${f[4]} centro=($cx,$cy)",
            f[4] > 0.07 && cx in 0.42..0.58 && cy in 0.42..0.58)
        fuente.delete()
    }

    private fun animadoConAudio(segundos: Int) {
        val fuente = fuente("centrado-audio$segundos-${System.nanoTime()}.mp4")
        val config = StickerTransformConfig(cropTR.copy(), null, null)
        val intermedio = File(context.cacheDir, "centrado-audio$segundos.mp4")
        StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), intermedio, false,
            segundos * 1_000_000L, 0L, config, null
        )
        val plan = StickerPlan.build(
            segundos * 1000L, 0, segundos * 1000L, listOf(segundos)
        )
        assertEquals(1, plan.segments.size)
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, intermedio, "audio$segundos", plan.segments, 0L, null
        )
        val packDir = StickerPackBuilder.dir(context, pack.id)
        val webp = File(packDir, pack.stickers[0].fileName)
        val bmp = BitmapFactory.decodeFile(webp.absolutePath)
        val f = fracciones(bmp)
        assertTrue("animado ${segundos}s TR verde=${f[1]} rojo=${f[0]}",
            f[1] > 0.35 && f[0] < 0.08)
        val duracionWebp = SoundStickerWriter.duracionMs(webp)
        assertTrue("duración WebP ${segundos}s=$duracionWebp",
            Math.abs(duracionWebp - segundos * 1000L) <= 500L)
        val ogg = File(context.cacheDir, "centrado-audio$segundos.ogg")
        assertTrue("OpusEncoder ${segundos}s",
            OpusEncoder.encode(intermedio, ogg, 0L, duracionWebp * 1000L))
        val sound = SoundStickerWriter.create(
            context, webp, ogg, pack.id, pack.name, pack.publisher,
            "sound_sticker_1"
        )
        val webpEnPack = File(packDir, sound.webp.name)
        val oggEnPack = File(packDir, sound.ogg.name)
        sound.webp.copyTo(webpEnPack, overwrite = true)
        sound.ogg.copyTo(oggEnPack, overwrite = true)
        assertNull("par ${segundos}s",
            SoundStickerWriter.validarPar(webpEnPack, oggEnPack))
        fuente.delete(); intermedio.delete(); ogg.delete()
    }

    @Test
    fun webpConAudio20SegundosCentrado() = animadoConAudio(20)

    @Test
    fun webpConAudio30SegundosCentrado() = animadoConAudio(30)

    @Test
    fun mp4ConClavesInterpolaElEncuadre() {
        val fuente = fuente("centrado-claves-${System.nanoTime()}.mp4")
        val track = MotionTrack()
        track.put(0L, cropTL.copy())
        track.put(10_000L, cropBR.copy())
        val config = StickerTransformConfig(cropTL.copy(), track, null)
        val mp4 = File(context.cacheDir, "centrado-claves.mp4")
        val resultado = StickerTranscoder.transcode(
            context, Uri.fromFile(fuente), mp4, false,
            10_000_000L, 0L, config, null
        )
        assertEquals(512, resultado.width)
        assertEquals(512, resultado.height)
        val inicio = fracciones(fotogramaVideo(mp4, 500_000L))
        assertTrue("clave inicial TL rojo=${inicio[0]} amarillo=${inicio[3]}",
            inicio[0] > 0.35 && inicio[3] < 0.08)
        val fin = fracciones(fotogramaVideo(mp4, 9_500_000L))
        assertTrue("clave final BR amarillo=${fin[3]} rojo=${fin[0]}",
            fin[3] > 0.35 && fin[0] < 0.08)
        // Audio AAC conservado y sincronizado en duración.
        val info = AudioProbe.inspeccionar(mp4)
        assertTrue("MP4 con audio: ${info.error}", info.tieneAudio)
        assertTrue("duración MP4=${info.durationMs}",
            info.durationMs in 9_000..11_000)
        fuente.delete(); mp4.delete()
    }
}
