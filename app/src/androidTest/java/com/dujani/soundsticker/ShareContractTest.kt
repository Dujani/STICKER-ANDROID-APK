package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/**
 * Contrato de compartición con WhatsApp.
 *
 * WhatsApp rechaza ACTION_SEND_MULTIPLE («No se puede compartir más de 1
 * archivo»), así que un pack debe salir como un único .wastickers. Estas
 * pruebas verifican ese contrato y que el único archivo tenga URI, ClipData y
 * permiso de lectura.
 */
@RunWith(AndroidJUnit4::class)
class ShareContractTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private var savedLastId: String? = null
    private var savedLastName: String? = null
    private var savedLastAnimated: Boolean = false
    private val createdIds = mutableListOf<String>()
    private val createdFiles = mutableListOf<File>()

    @Before
    fun snapshot() {
        prefs = context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE)
        savedLastId = prefs.getString("last_pack_id", null)
        savedLastName = prefs.getString("last_pack_name", null)
        savedLastAnimated = prefs.getBoolean("last_pack_animated", false)
    }

    @After
    fun cleanup() {
        createdFiles.forEach { it.delete() }
        createdIds.forEach {
            StickerPackBuilder.dir(context, it).deleteRecursively()
        }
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
    fun packCompletoEsUnSoloWastickersConTresStickers() {
        val pack = buildPack()
        val file = StickerPackShare.write(context, pack).also { createdFiles.add(it) }

        // Nombre único por compartido (sufijo temporal): nunca sobrescribe
        // el .wastickers anterior, que otra app puede estar leyendo.
        assertTrue(file.name, file.name.startsWith("${pack.name}-"))
        assertTrue(file.name, file.name.endsWith(".wastickers"))
        val segundo = StickerPackShare.write(context, pack)
            .also { createdFiles.add(it) }
        assertFalse("Cada compartido debe ser un archivo distinto",
            segundo.name == file.name)
        assertTrue("El primer compartido no debe pisarse", file.isFile)
        ZipFile(file).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toSet()
            assertTrue(names.contains("manifest.json"))
            assertTrue(names.contains("tray.png"))
            assertTrue(names.contains("sticker_1.webp"))
            assertTrue(names.contains("sticker_2.webp"))
            assertTrue(names.contains("sticker_3.webp"))
            val manifest = JSONObject(
                zip.getInputStream(zip.getEntry("manifest.json"))
                    .readBytes().toString(Charsets.UTF_8)
            )
            assertEquals(pack.id, manifest.getString("identifier"))
            assertEquals(3, manifest.getJSONArray("stickers").length())
            assertFalse(manifest.getBoolean("animated_sticker_pack"))
        }
    }

    @Test
    fun seleccionEsUnSoloWastickersConSoloLosElegidos() {
        val pack = buildPack()
        val chosen = pack.stickers.take(2)
        val file = StickerPackShare.writeSubset(context, pack, chosen)
            .also { createdFiles.add(it) }

        // Sufijo de selección + sufijo único anti-sobrescritura.
        assertTrue(file.name, file.name.contains("-sel2-"))
        assertTrue(file.name, file.name.endsWith(".wastickers"))
        ZipFile(file).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            assertTrue(names.contains("sticker_1.webp"))
            assertTrue(names.contains("sticker_2.webp"))
            // WhatsApp exige mínimo 3: la selección de 2 se rellena
            // repitiendo el primer elegido, nunca con el no elegido
            // (sticker_3 del pack original no viaja; el tercer hueco es
            // una copia del primero).
            assertTrue(names.contains("sticker_3.webp"))
            val primero = zip.getInputStream(zip.getEntry("sticker_1.webp"))
                .readBytes()
            val tercero = zip.getInputStream(zip.getEntry("sticker_3.webp"))
                .readBytes()
            assertTrue("El relleno debe repetir el primer elegido",
                primero.contentEquals(tercero))
            val manifest = JSONObject(
                zip.getInputStream(zip.getEntry("manifest.json"))
                    .readBytes().toString(Charsets.UTF_8)
            )
            assertEquals(3, manifest.getJSONArray("stickers").length())
            assertTrue(manifest.getString("identifier").startsWith("${pack.id}.sel."))
            assertTrue(manifest.getString("name").contains("(selección)"))
        }
    }

    @Test
    fun envioUnicoTieneUriClipDataYPermisoDeLectura() {
        val pack = buildPack()
        val file = StickerPackShare.write(context, pack).also { createdFiles.add(it) }

        val intent = WhatsAppIntegrationManager.buildSingleFileIntent(
            context, file, StickerPackShare.MIME
        )
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals(StickerPackShare.MIME, intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertNotNull(stream)
        assertNotNull(intent.clipData)
        assertEquals(1, intent.clipData!!.itemCount)
        assertEquals(stream, intent.clipData!!.getItemAt(0).uri)
        assertEquals("content", stream!!.scheme)
        // El receptor puede abrir el contenido del URI.
        context.contentResolver.openInputStream(stream!!)!!.use {
            assertTrue(it.read() >= 0)
        }
    }

    @Test
    fun videoMimeNoMienteConArchivosRenombrados() {
        val png = File(context.cacheDir, "falso_" + System.nanoTime() + ".mp4")
        createdFiles.add(png)
        png.writeBytes(png96())
        assertNull(WhatsAppIntegrationManager.videoMimeFor(png))

        val ftyp = File(context.cacheDir, "cabecera_" + System.nanoTime() + ".mp4")
        createdFiles.add(ftyp)
        ftyp.writeBytes(byteArrayOf(0, 0, 0, 24) +
            "ftypisom".toByteArray(Charsets.US_ASCII) + ByteArray(4))
        assertEquals("video/mp4", WhatsAppIntegrationManager.videoMimeFor(ftyp))

        assertNull(WhatsAppIntegrationManager.videoMimeFor(File(context.cacheDir,
            "no_existe_" + System.nanoTime() + ".mp4")))
    }

    private fun buildPack(): StickerPackBuilder.Pack {
        val source = File(context.cacheDir, "share_" + System.nanoTime() + ".webp")
        createdFiles.add(source)
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(40, 140, 220))
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, out)
            source.writeBytes(out.toByteArray())
        }
        bitmap.recycle()
        val pack = StickerPackBuilder.buildFromWebpFile(context, source, "contrato")
        createdIds.add(pack.id)
        return pack
    }

    private fun png96(): ByteArray {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(0, 120, 255))
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }
}
