package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Equivalencia funcional de PackValidator tras la migración a Kotlin.
 *
 * Usa WebP 512×512 reales generados con Bitmap y WebP animados sintéticos
 * con los chunks RIFF/VP8X/ANIM/ANMF que exige el parser.
 */
@RunWith(AndroidJUnit4::class)
class PackValidatorTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private var savedLastId: String? = null
    private var savedLastName: String? = null
    private var savedLastAnimated: Boolean = false
    private val createdIds = mutableListOf<String>()
    private val createdDirs = mutableListOf<File>()
    private val createdFiles = mutableListOf<File>()

    @Before
    fun snapshotAppState() {
        prefs = context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE)
        savedLastId = prefs.getString("last_pack_id", null)
        savedLastName = prefs.getString("last_pack_name", null)
        savedLastAnimated = prefs.getBoolean("last_pack_animated", false)
    }

    @After
    fun cleanup() {
        createdDirs.forEach { it.deleteRecursively() }
        createdFiles.forEach { it.delete() }
        val edit = prefs.edit()
        createdIds.forEach { edit.remove("pack:$it") }
        if (savedLastId == null) {
            edit.remove("last_pack_id").remove("last_pack_name").remove("last_pack_animated")
        } else {
            edit.putString("last_pack_id", savedLastId)
                .putString("last_pack_name", savedLastName)
                .putBoolean("last_pack_animated", savedLastAnimated)
        }
        edit.commit()
    }

    @Test
    fun packRealDeTresWebp512ConPortada96EsValido() {
        val pack = buildPack()
        val result = PackValidator.validate(context, pack)
        assertTrue(result.message, result.ok)
        assertTrue(result.message.contains("3 stickers"))
        assertTrue(result.message.contains("estáticos"))
    }

    @Test
    fun stickerDeOtroTamanoSeRechazaConMedidaReal() {
        val pack = buildPack()
        overwrite(File(StickerPackBuilder.dir(context, pack.id), "sticker_2.webp"),
            webp(256))
        val result = PackValidator.validate(context, pack)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("512×512"))
        assertTrue(result.message, result.message.contains("256"))
    }

    @Test
    fun menosDeTresStickersSeRechaza() {
        val pack = buildPack()
        while (pack.stickers.size >= 3) pack.stickers.removeAt(pack.stickers.size - 1)
        val result = PackValidator.validate(context, pack)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("entre 3 y 30"))
    }

    @Test
    fun portadaDeOtroTamanoSeRechaza() {
        val pack = buildPack()
        overwrite(File(StickerPackBuilder.dir(context, pack.id), "tray.png"), png(128))
        val result = PackValidator.validate(context, pack)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("96×96"))
    }

    @Test
    fun faltaUnStickerSeReportaConNombre() {
        val pack = buildPack()
        assertTrue(File(StickerPackBuilder.dir(context, pack.id), "sticker_1.webp").delete())
        val result = PackValidator.validate(context, pack)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("Falta el sticker sticker_1.webp"))
    }

    @Test
    fun mezclarWebpEstaticoYAnimadoSeRechaza() {
        val pack = buildPack()
        // WebP 512×512 real (decodificable) + chunks ANIM/ANMF con
        // duración legible (1000 ms): es un animado de verdad para el
        // parser, no un estático con la cabecera de animación a medias
        // (antes, sin ANMF, la duración era 0 y el rechazo salía por
        // duración ilegible en vez de por la mezcla).
        overwrite(File(StickerPackBuilder.dir(context, pack.id), "sticker_3.webp"),
            withAnimChunks(webp(512), 1000))
        val result = PackValidator.validate(context, pack)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("mezcla"))
    }

    @Test
    fun detectaAnimacionDuracionYArchivosQueNoSonWebp() {
        val animated = File(context.cacheDir, "anim_" + System.nanoTime() + ".webp")
        createdFiles.add(animated)
        animated.writeBytes(animatedWebp(1000, 1500))
        assertTrue(PackValidator.isAnimatedWebp(animated))
        assertTrue(PackValidator.animationDurationMs(animated) == 2500L)

        val still = File(context.cacheDir, "still_" + System.nanoTime() + ".webp")
        createdFiles.add(still)
        still.writeBytes(webp(512))
        assertFalse(PackValidator.isAnimatedWebp(still))
        assertTrue(PackValidator.animationDurationMs(still) == 0L)

        val png = File(context.cacheDir, "fake_" + System.nanoTime() + ".webp")
        createdFiles.add(png)
        png.writeBytes(png(96))
        assertFalse(PackValidator.isAnimatedWebp(png))
        assertTrue(PackValidator.animationDurationMs(png) == -1L)
    }

    private fun buildPack(): StickerPackBuilder.Pack {
        val source = File(context.cacheDir, "source_" + System.nanoTime() + ".webp")
        createdFiles.add(source)
        source.writeBytes(webp(512))
        val pack = try {
            StickerPackBuilder.buildFromWebpFile(context, source, "validacion")
        } catch (e: Exception) {
            throw AssertionError("No se pudo crear el pack de prueba: ${e.message}", e)
        }
        createdIds.add(pack.id)
        createdDirs.add(StickerPackBuilder.dir(context, pack.id))
        return pack
    }

    private fun overwrite(file: File, bytes: ByteArray) {
        file.writeBytes(bytes)
    }

    /**
     * Añade los chunks ANIM y ANMF (con su duración) a un WebP estático
     * y actualiza el tamaño RIFF.
     */
    private fun withAnimChunks(static: ByteArray, duracionMs: Int): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(static)
        writeChunk(body, "ANIM", ByteArray(6))
        val frame = ByteArray(16)
        frame[12] = (duracionMs and 0xFF).toByte()
        frame[13] = ((duracionMs shr 8) and 0xFF).toByte()
        frame[14] = ((duracionMs shr 16) and 0xFF).toByte()
        writeChunk(body, "ANMF", frame)
        val result = body.toByteArray()
        val riffSize = result.size - 8
        result[4] = (riffSize and 0xFF).toByte()
        result[5] = ((riffSize shr 8) and 0xFF).toByte()
        result[6] = ((riffSize shr 16) and 0xFF).toByte()
        result[7] = ((riffSize shr 24) and 0xFF).toByte()
        return result
    }

    private fun webp(size: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 120, 200))
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun png(size: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(0, 120, 255))
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    /** WebP animado mínimo pero válido para el parser de chunks. */
    private fun animatedWebp(vararg durationsMs: Int): ByteArray {
        val body = ByteArrayOutputStream()
        val vp8x = ByteArray(10)
        vp8x[0] = 0x02 // animation flag
        vp8x[4] = 0xFF.toByte(); vp8x[5] = 0x01; vp8x[6] = 0x00
        vp8x[7] = 0xFF.toByte(); vp8x[8] = 0x01; vp8x[9] = 0x00
        writeChunk(body, "VP8X", vp8x)
        writeChunk(body, "ANIM", ByteArray(6))
        durationsMs.forEach { duration ->
            val frame = ByteArray(16)
            frame[12] = (duration and 0xFF).toByte()
            frame[13] = ((duration shr 8) and 0xFF).toByte()
            frame[14] = ((duration shr 16) and 0xFF).toByte()
            writeChunk(body, "ANMF", frame)
        }
        val chunks = body.toByteArray()
        return ByteArrayOutputStream().use { out ->
            out.write("RIFF".toByteArray(Charsets.US_ASCII))
            out.write(le32(4 + chunks.size))
            out.write("WEBP".toByteArray(Charsets.US_ASCII))
            out.write(chunks)
            out.toByteArray()
        }
    }

    private fun writeChunk(out: ByteArrayOutputStream, id: String, data: ByteArray) {
        out.write(id.toByteArray(Charsets.US_ASCII))
        out.write(le32(data.size))
        out.write(data)
        if (data.size % 2 == 1) out.write(0)
    }

    private fun le32(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte()
    )
}
