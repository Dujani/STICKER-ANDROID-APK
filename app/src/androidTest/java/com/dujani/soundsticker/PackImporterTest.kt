package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Equivalencia funcional del importador de packs (migrado de Java a Kotlin).
 *
 * Usa archivos ZIP reales: manifest.json, portada PNG 96×96 y tres WebP
 * 512×512, igual que un .wastickers de WhatsApp. También comprueba que una
 * ruta maliciosa («ZIP Slip») nunca escribe fuera de la carpeta del pack.
 */
@RunWith(AndroidJUnit4::class)
class PackImporterTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private val createdDirs = mutableListOf<File>()
    private val createdFiles = mutableListOf<File>()
    private lateinit var packPrefs: SharedPreferences
    private var savedLastId: String? = null
    private var savedLastName: String? = null
    private var savedLastAnimated: Boolean = false

    @Before
    fun snapshotAppState() {
        // Importar un pack lo registra en las preferencias reales de la app.
        // Se guardan y restauran para que las pruebas no cambien el último pack.
        packPrefs = context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE)
        savedLastId = packPrefs.getString("last_pack_id", null)
        savedLastName = packPrefs.getString("last_pack_name", null)
        savedLastAnimated = packPrefs.getBoolean("last_pack_animated", false)
    }

    @After
    fun cleanup() {
        val edit = packPrefs.edit()
        createdDirs.forEach {
            edit.remove("pack:" + it.name)
            it.deleteRecursively()
        }
        createdFiles.forEach { it.delete() }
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
    fun importaZipRealConTresStickers() {
        val id = "com.dujani.test.pack." + System.nanoTime()
        val zip = buildPackZip(
            identifier = id,
            name = "Pack de prueba",
            imageFiles = listOf("sticker_1.webp", "sticker_2.webp", "sticker_3.webp")
        )

        val pack = PackImporter.importZip(context, zip, "test://pack")

        assertEquals("Pack de prueba", pack.name)
        assertEquals("Test Publisher", pack.publisher)
        assertEquals(3, pack.stickers.size)
        assertFalse(pack.animated)
        assertEquals("sticker_1.webp", pack.stickers[0].fileName)
        assertEquals("😀", pack.stickers[0].emoji)

        val dir = StickerPackBuilder.dir(context, id)
        createdDirs.add(dir)
        assertTrue("La carpeta del pack debe existir", dir.isDirectory)
        assertTrue(File(dir, "tray.png").isFile)
        listOf("sticker_1.webp", "sticker_2.webp", "sticker_3.webp").forEach {
            assertTrue("Falta $it en el pack importado", File(dir, it).isFile)
        }
    }

    @Test
    fun rutaMaliciosaNoEscapaDeLaCarpetaDelPack() {
        val id = "com.dujani.test.slip." + System.nanoTime()
        val zip = buildPackZip(
            identifier = id,
            name = "Pack Slip",
            imageFiles = listOf(
                "../../evil_slip.webp",
                "../evil_slip_2.webp",
                "sticker_ok.webp"
            )
        )

        val pack = PackImporter.importZip(context, zip, "test://slip")

        val dir = StickerPackBuilder.dir(context, id)
        createdDirs.add(dir)
        assertEquals(3, pack.stickers.size)
        assertTrue(File(dir, "evil_slip.webp").isFile)
        assertTrue(File(dir, "evil_slip_2.webp").isFile)
        assertFalse(
            "El ZIP Slip no debe escribir fuera del pack",
            File(context.filesDir, "evil_slip.webp").exists()
        )
        assertFalse(
            "El ZIP Slip no debe escribir fuera del pack",
            File(context.filesDir, "evil_slip_2.webp").exists()
        )
        assertFalse(
            "El ZIP Slip no debe escribir en la carpeta padre",
            File(File(context.filesDir, "stickerpacks"), "evil_slip.webp").exists()
        )
    }

    @Test
    fun zipSinManifestFallaConErrorClaro() {
        val zip = File(context.cacheDir, "sin_manifest_" + System.nanoTime() + ".zip")
        createdFiles.add(zip)
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("tray.png"))
            out.write(png96())
            out.closeEntry()
        }

        val error = assertThrows(IOException::class.java) {
            PackImporter.importZip(context, zip, "test://sin-manifest")
        }
        assertTrue(error.message!!.contains("manifest.json"))
    }

    @Test
    fun zipConMenosDeTresStickersFalla() {
        val id = "com.dujani.test.short." + System.nanoTime()
        val zip = buildPackZip(
            identifier = id,
            name = "Pack corto",
            imageFiles = listOf("solo_uno.webp", "solo_dos.webp")
        )

        val error = assertThrows(IOException::class.java) {
            PackImporter.importZip(context, zip, "test://corto")
        }
        // El importador admite packs propios de más de 30, así que su
        // mensaje no es el «entre 3 y 30» de WhatsApp: dice el conteo
        // real y el mínimo exigido.
        assertTrue(error.message!!, error.message!!.contains("2 stickers"))
        assertTrue(error.message!!, error.message!!.contains("mínimo 3"))
        createdDirs.add(StickerPackBuilder.dir(context, id))
    }

    private fun buildPackZip(
        identifier: String,
        name: String,
        imageFiles: List<String>
    ): File {
        val zip = File(
            context.cacheDir,
            "pack_" + System.nanoTime() + ".wastickers"
        )
        createdFiles.add(zip)
        val stickers = imageFiles.joinToString(",") { file ->
            """{"image_file":"$file","emojis":["😀"],"accessibility_text":"Prueba"}"""
        }
        val manifest = """
            {
              "identifier": "$identifier",
              "name": "$name",
              "publisher": "Test Publisher",
              "tray_image_file": "tray.png",
              "animated_sticker_pack": false,
              "stickers": [$stickers]
            }
        """.trimIndent()

        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("manifest.json"))
            out.write(manifest.toByteArray(Charsets.UTF_8))
            out.closeEntry()
            out.putNextEntry(ZipEntry("tray.png"))
            out.write(png96())
            out.closeEntry()
            imageFiles.forEachIndexed { index, file ->
                // El ZIP guarda solo el nombre base; el manifiesto usa la ruta
                // con «../» para comprobar que el importador la neutraliza.
                out.putNextEntry(ZipEntry(file.substringAfterLast('/')))
                out.write(webp512(index))
                out.closeEntry()
            }
        }
        return zip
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

    private fun webp512(index: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(20 + index * 40, 90, 160))
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }
}
