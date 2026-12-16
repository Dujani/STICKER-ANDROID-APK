package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Regresión P1 2.65.11: exportar no borra el tray.png real; manifest,
 * stk.json y sound_sticker.json declaran TODOS los pares; importar copia
 * y valida los pares (no quedan mudos); generaciones concurrentes no se
 * pisan en shared/; la caché de packs no reutiliza un pack corrupto.
 */
@RunWith(AndroidJUnit4::class)
class P1CorreccionesTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun fuente(): File {
        val cruda = File(context.cacheDir, "p1-fuente.mp4")
        if (!cruda.isFile) {
            instrumentation.context.assets.open("audio_segmentos_30x5.mp4").use { entrada ->
                cruda.outputStream().use { salida -> entrada.copyTo(salida) }
            }
        }
        val intermedio = File(context.cacheDir, "p1-intermedio.mp4")
        if (!intermedio.isFile) {
            StickerTranscoder.transcode(
                context, android.net.Uri.fromFile(cruda), intermedio, false,
                30_000_000L, 0L, null, CropSettings.center(), null)
        }
        return intermedio
    }

    private fun packConPares(): Pair<StickerPackBuilder.Pack, List<SoundStickerWriter.SoundSticker>> {
        val fuente = fuente()
        val segmentos = (0 until 3).map { i ->
            StickerPlan.Segment(i + 1, 5, i * 5000L, (i + 1) * 5000L)
        }
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, fuente, "p1-pack", segmentos, 0L, null)
        val dir = StickerPackBuilder.dir(context, pack.id)
        val sonidos = mutableListOf<SoundStickerWriter.SoundSticker>()
        for (i in 0 until 3) {
            val webp = File(dir, pack.stickers[i].fileName)
            val webpMs = SoundStickerWriter.duracionMs(webp)
            val oggTemp = File(context.cacheDir, "p1_${i}_${System.nanoTime()}.ogg")
            check(OpusEncoder.encode(fuente, oggTemp, i * 5_000_000L, webpMs * 1000L)) {
                "OpusEncoder falló en $i"
            }
            val sound = SoundStickerWriter.create(
                context, webp, oggTemp, pack.id, pack.name, pack.publisher,
                "sound_sticker_${i + 1}")
            val webpEnPack = File(dir, sound.webp.name)
            val oggEnPack = File(dir, sound.ogg.name)
            sound.webp.copyTo(webpEnPack, overwrite = true)
            sound.ogg.copyTo(oggEnPack, overwrite = true)
            sound.webp = webpEnPack
            sound.ogg = oggEnPack
            oggTemp.delete()
            assertNull(SoundStickerWriter.validarPar(webpEnPack, oggEnPack))
            sonidos.add(sound)
        }
        return pack to sonidos
    }

    @Test
    fun exportarNoBorraTrayYDeclaraTodosLosParesEImportaConAudio() {
        val (pack, sonidos) = packConPares()
        val dir = StickerPackBuilder.dir(context, pack.id)
        val tray = File(dir, "tray.png")
        assertTrue("el pack debe tener tray.png", tray.isFile && tray.length() > 0)

        val zip = UniversalZip.write(context, pack, null, null, sonidos)
        assertTrue("exportar ZIP borró el tray.png real", tray.isFile)
        ZipFile(zip).use { zf ->
            val manifest = JSONObject(
                zf.getInputStream(zf.getEntry("manifest.json")).readBytes()
                    .toString(Charsets.UTF_8))
            assertEquals(3, manifest.getJSONArray("sound_stickers").length())
            val soundJson = JSONObject(
                zf.getInputStream(zf.getEntry("sound_sticker.json")).readBytes()
                    .toString(Charsets.UTF_8))
            assertEquals(3, soundJson.getJSONArray("sound_stickers").length())
            for (i in 1..3) {
                assertTrue(zf.getEntry("sound_sticker_$i.webp") != null)
                assertTrue(zf.getEntry("sound_sticker_$i.ogg") != null)
            }
        }

        val stk = UniversalZip.writeStkPackage(context, pack, null, null, sonidos[0])
        assertTrue("exportar STK borró el tray.png real", tray.isFile)
        ZipFile(stk).use { zf ->
            val stkJson = JSONObject(
                zf.getInputStream(zf.getEntry("stk.json")).readBytes()
                    .toString(Charsets.UTF_8))
            assertEquals(3, stkJson.getJSONArray("sound_stickers").length())
        }

        // Reimportar con otro identificador: los pares deben copiarse y
        // validar junto al pack importado, no perderse (mudos).
        val reimportado = File(context.cacheDir, "p1-reimport-${System.nanoTime()}.zip")
        ZipFile(zip).use { origen ->
            ZipOutputStream(reimportado.outputStream()).use { salida ->
                val entradas = origen.entries()
                while (entradas.hasMoreElements()) {
                    val entrada = entradas.nextElement()
                    var datos = origen.getInputStream(entrada).readBytes()
                    if (entrada.name == "manifest.json") {
                        val manifest = JSONObject(datos.toString(Charsets.UTF_8))
                        manifest.put("identifier",
                            "com.dujani.soundsticker.pack.p1import." + System.nanoTime())
                        datos = manifest.toString().toByteArray(Charsets.UTF_8)
                    }
                    salida.putNextEntry(ZipEntry(entrada.name))
                    salida.write(datos)
                    salida.closeEntry()
                }
            }
        }
        val importado = PackImporter.importZip(context, reimportado, "test://p1")
        val dirImportado = StickerPackBuilder.dir(context, importado.id)
        for (i in 1..3) {
            val webp = File(dirImportado, "sound_sticker_$i.webp")
            val ogg = File(dirImportado, "sound_sticker_$i.ogg")
            assertTrue("falta par importado $i", webp.isFile && ogg.isFile)
            assertNull("par importado $i inválido",
                SoundStickerWriter.validarPar(webp, ogg))
        }
    }

    @Test
    fun generacionesConcurrentesNoSePisan() {
        val (pack, _) = packConPares()
        val dir = StickerPackBuilder.dir(context, pack.id)
        val fuente = fuente()
        val resultados = arrayOfNulls<SoundStickerWriter.SoundSticker>(2)
        val errores = arrayOfNulls<Exception>(2)
        val hilos = (0 until 2).map { idx ->
            Thread {
                try {
                    val webp = File(dir, pack.stickers[idx].fileName)
                    val webpMs = SoundStickerWriter.duracionMs(webp)
                    val oggTemp = File(context.cacheDir,
                        "p1_conc_${idx}_${System.nanoTime()}.ogg")
                    check(OpusEncoder.encode(
                        fuente, oggTemp, idx * 5_000_000L, webpMs * 1000L))
                    // Mismo baseName a propósito: antes se pisaban en shared/.
                    resultados[idx] = SoundStickerWriter.create(
                        context, webp, oggTemp, pack.id, pack.name,
                        pack.publisher, "sound_sticker_1")
                    oggTemp.delete()
                } catch (e: Exception) {
                    errores[idx] = e
                }
            }
        }
        hilos.forEach { it.start() }
        hilos.forEach { it.join(120_000) }
        assertTrue("errores concurrentes: ${errores.toList()}",
            errores.all { it == null })
        val a = resultados[0]!!
        val b = resultados[1]!!
        assertNotEquals(a.webp.absolutePath, b.webp.absolutePath)
        assertNotEquals(a.sha256, b.sha256)
        assertNull(SoundStickerWriter.validarPar(a.webp, a.ogg))
        assertNull(SoundStickerWriter.validarPar(b.webp, b.ogg))
    }

    @Test
    fun cacheNoReutilizaPackCorrupto() {
        val fuente = fuente()
        val segmento = listOf(StickerPlan.Segment(1, 5, 12_345L, 17_345L))
        val primero = StickerPackBuilder.buildAnimatedSegments(
            context, fuente, "p1-cache", segmento, 0L, null)
        val segundo = StickerPackBuilder.buildAnimatedSegments(
            context, fuente, "p1-cache", segmento, 0L, null)
        assertEquals("caché íntegra debe reutilizarse", primero.id, segundo.id)
        val dir = StickerPackBuilder.dir(context, primero.id)
        assertTrue(File(dir, primero.stickers[0].fileName).delete())
        val tercero = StickerPackBuilder.buildAnimatedSegments(
            context, fuente, "p1-cache", segmento, 0L, null)
        assertNotEquals("pack corrupto no debe reutilizarse",
            primero.id, tercero.id)
        val dirNuevo = StickerPackBuilder.dir(context, tercero.id)
        assertTrue(File(dirNuevo, tercero.stickers[0].fileName).isFile)
    }
}
