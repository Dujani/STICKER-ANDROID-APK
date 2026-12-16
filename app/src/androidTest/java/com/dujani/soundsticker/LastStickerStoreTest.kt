package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Referencia persistente del último sticker creado.
 *
 * Se comprueba con archivos reales en el almacenamiento de la app: la
 * referencia sobrevive a una nueva lectura de preferencias («reinicio»),
 * rechaza archivos inexistentes y no degrada un audio perdido a un WebP
 * silencioso.
 */
@RunWith(AndroidJUnit4::class)
class LastStickerStoreTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var packPrefs: SharedPreferences
    private lateinit var storePrefs: SharedPreferences
    private var savedId: String? = null
    private var savedName: String? = null
    private var savedAnimated = false
    private var savedStore: String? = null
    private var savedDurable: ByteArray? = null
    private val creados = ArrayList<File>()

    /** Archivo durable que manda sobre el espejo en preferencias. */
    private fun archivoDurable(): File =
        File(context.filesDir, "last_sticker_store.json")

    @Before
    fun preparar() {
        packPrefs = context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE)
        storePrefs = context.getSharedPreferences("last_sticker_store", Context.MODE_PRIVATE)
        savedId = packPrefs.getString("last_pack_id", null)
        savedName = packPrefs.getString("last_pack_name", null)
        savedAnimated = packPrefs.getBoolean("last_pack_animated", false)
        savedStore = storePrefs.getString("ultimo", null)
        savedDurable = archivoDurable().takeIf { it.isFile }?.readBytes()
        packPrefs.edit().remove("last_pack_id").remove("last_pack_name")
            .remove("last_pack_animated").apply()
        LastStickerStore.clear(context)
    }

    @After
    fun restaurar() {
        val edit = packPrefs.edit()
        if (savedId == null) edit.remove("last_pack_id") else edit.putString("last_pack_id", savedId)
        if (savedName == null) edit.remove("last_pack_name") else edit.putString("last_pack_name", savedName)
        edit.putBoolean("last_pack_animated", savedAnimated).apply()
        if (savedStore == null) {
            storePrefs.edit().remove("ultimo").apply()
        } else {
            storePrefs.edit().putString("ultimo", savedStore).apply()
        }
        // El registro durable también se restaura: si quedara el de la
        // prueba, apuntaría a un pack ya borrado en la app real.
        val durable = archivoDurable()
        if (savedDurable == null) {
            durable.delete()
        } else {
            durable.writeBytes(savedDurable!!)
        }
        for (dir in creados) dir.deleteRecursively()
    }

    private fun pack(nombre: String): StickerPackBuilder.Pack {
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 160, 90))
        val pack = StickerPackBuilder.buildFromBitmap(context, bitmap, nombre)
        bitmap.recycle()
        creados.add(StickerPackBuilder.dir(context, pack.id))
        return pack
    }

    @Test
    fun laReferenciaPersisteYApuntAlArchivoReal() {
        val pack = pack("reinicio")
        val resuelto = LastStickerStore.resolve(context)
        assertNotNull("Debe existir una referencia tras crear el pack", resuelto)
        assertEquals(pack.id, resuelto!!.pack.id)
        assertEquals(LastStickerStore.KIND_STATIC, resuelto.kind)
        val webp = resuelto.webp(context)
        assertNotNull(webp)
        assertTrue("El WebP referenciado debe existir", webp!!.isFile)
        assertTrue("El WebP debe tener contenido", webp.length() > 0)

        // Simula reinicio: la nueva lectura solo usa preferencias.
        val recargado = LastStickerStore.load(context)
        assertNotNull("La referencia debe sobrevivir al reinicio", recargado)
        assertEquals(pack.id, recargado!!.packId)
        assertEquals(webp.name, recargado.stickerFile)
    }

    @Test
    fun unArchivoInexistenteNoReemplazaAlUltimoValido() {
        val pack = pack("valido")
        val antes = LastStickerStore.load(context)
        assertNotNull(antes)
        LastStickerStore.record(context, pack, "no_existe.webp", null, null, null)
        val despues = LastStickerStore.load(context)
        assertNotNull(despues)
        assertEquals("El registro inválido no debe pisar al último válido",
            antes!!.stickerFile, despues!!.stickerFile)
        assertTrue(File(StickerPackBuilder.dir(context, pack.id),
            despues.stickerFile).isFile)
    }

    @Test
    fun unAudioPerdidoNoSeConvierteEnStickerSilencioso() {
        val pack = pack("audio")
        val webp = File(StickerPackBuilder.dir(context, pack.id),
            pack.stickers.last().fileName)
        assertTrue(webp.isFile)
        val registro = JSONObject()
            .put("pack", pack.id)
            .put("sticker", webp.name)
            .put("webp", webp.absolutePath)
            .put("ogg", "sound_sticker_1.ogg")
            .put("oggPath", "")
            .put("kind", LastStickerStore.KIND_AUDIO)
            .put("savedAt", System.currentTimeMillis())
        // Como hace record(): el registro vive en el archivo durable y en
        // el espejo de preferencias. Escribir solo el espejo dejaba vivo
        // el registro estático anterior del archivo durable.
        archivoDurable().writeText(registro.toString())
        storePrefs.edit().putString("ultimo", registro.toString()).commit()

        // El Ogg no existe: no hay par válido y no debe devolverse el WebP
        // silencioso del mismo pack.
        assertNull("Un audio perdido no puede degradarse a silencioso",
            LastStickerStore.resolve(context))
    }

    @Test
    fun elRegistroSoloApuntaAArchivosAbribles() {
        pack("abrible")
        val resuelto = LastStickerStore.resolve(context)!!
        val webp = resuelto.webp(context)!!
        assertTrue(webp.canRead())
        assertFalse(SoundStickerWriter.esAnimado(webp))
    }

    @Test
    fun elParDeAudioRealSeConservaYPersiste() {
        val video = copiarActivo("audio_asset_6s.mp4")
        // Par real como el del flujo de creación: WebP ANIMADO de 5 s
        // cortado del vídeo y su Ogg de 5 s. Antes se inyectaba el EXIF
        // sobre el WebP estático de un pack de bitmap: validarPar lo
        // rechazaba (no animado, duración 0) y record() conservaba el
        // registro estático anterior, así que resolve() devolvía
        // «static» en vez de «audio».
        val segmento = StickerPlan.Segment(1, 5, 0L, 5_000L)
        val pack = StickerPackBuilder.buildAnimatedSegments(
            context, video, "audio-real", listOf(segmento), 0L, null
        )
        creados.add(StickerPackBuilder.dir(context, pack.id))
        val dir = StickerPackBuilder.dir(context, pack.id)
        val webpAnimado = File(dir, pack.stickers.last().fileName)
        assertEquals(
            "El WebP animado debe durar exactamente 5000 ms",
            5_000L, SoundStickerWriter.duracionMs(webpAnimado)
        )

        val ogg = File(context.cacheDir, "par_${System.nanoTime()}.ogg")
        val informe = OpusEncoder.encodeReport(video, ogg, 0L, 5_000_000L)
        assertTrue("El Ogg debe codificarse de verdad: ${informe.motivo}",
            informe.ok)
        val par = SoundStickerWriter.create(
            context, webpAnimado, ogg,
            pack.id, pack.name, pack.publisher, "sound_sticker_1"
        )
        val errorPar = SoundStickerWriter.validarPar(par.webp, par.ogg)
        assertTrue("El par debe validar antes de registrarlo: $errorPar",
            errorPar == null)
        // El par validado se copia junto al pack, que es donde lo busca el
        // registro persistente.
        File(dir, par.webp.name).writeBytes(par.webp.readBytes())
        File(dir, par.ogg.name).writeBytes(par.ogg.readBytes())
        par.webp.delete()
        par.ogg.delete()
        ogg.delete()

        LastStickerStore.record(context, pack, par.webp.name,
            File(dir, par.ogg.name), video, LastStickerStore.KIND_AUDIO)

        val resuelto = LastStickerStore.resolve(context)
        assertNotNull("El par con audio debe resolverse tras la creación", resuelto)
        assertEquals(LastStickerStore.KIND_AUDIO, resuelto!!.kind)
        assertTrue("El par debe conservar su audio", resuelto.conAudio())
        assertTrue(resuelto.sound.webp.isFile)
        assertTrue(resuelto.sound.ogg.isFile)
        assertEquals(par.webp.name, resuelto.sticker.fileName)
        assertNotNull("La referencia persistente debe incluir el medio", resuelto.media)
    }

    private fun copiarActivo(nombre: String): File {
        val destino = File(context.cacheDir, "last-store-$nombre")
        InstrumentationRegistry.getInstrumentation().context.assets.open(nombre).use { entrada ->
            destino.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        return destino
    }
}
