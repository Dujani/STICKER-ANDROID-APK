package com.dujani.soundsticker

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ZipSlipTest {

    @Test
    fun maliciousPathsStayInsidePackDirectory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cache = File(context.cacheDir, "zipslip_${System.currentTimeMillis()}")
        assertTrue(cache.mkdirs() || cache.isDirectory)
        val zipFile = File(cache, "malicious.zip")

        val sticker = webp(512)
        val tray = webp(96)
        val manifest = JSONObject().apply {
            put("format", UniversalZip.FORMAT)
            put("version", UniversalZip.VERSION)
            put("identifier", "com.dujani.soundsticker.zipslip.${System.currentTimeMillis()}")
            put("name", "ZIP Slip Test")
            put("publisher", "Test")
            put("tray_image_file", "tray.png")
            put("animated_sticker_pack", false)
            put("stickers", JSONArray().apply {
                listOf("../../evil1.webp", "../evil2.webp", "evil3.webp").forEach { path ->
                    put(JSONObject().apply {
                        put("image_file", path)
                        put("emojis", JSONArray().put("🧪"))
                        put("accessibility_text", "test")
                    })
                }
            })
        }

        ZipOutputStream(FileOutputStream(zipFile)).use { out ->
            fun entry(name: String, data: ByteArray) {
                out.putNextEntry(ZipEntry(name))
                out.write(data)
                out.closeEntry()
            }
            entry("manifest.json", manifest.toString().toByteArray())
            entry("tray.png", tray)
            entry("../../evil1.webp", sticker)
            entry("../evil2.webp", sticker)
            entry("evil3.webp", sticker)
            entry("../outside.txt", "no debe salir".toByteArray())
        }

        val pack = try {
            PackImporter.importZip(context, zipFile, "zipslip-test")
        } catch (e: Exception) {
            // Un rechazo también es seguro.
            null
        }

        // Ningún archivo puede aparecer fuera de la carpeta del pack.
        assertFalse(File(context.filesDir, "evil1.webp").exists())
        assertFalse(File(context.filesDir, "evil2.webp").exists())
        assertFalse(File(context.filesDir.parentFile, "evil1.webp").exists())
        assertFalse(File(context.filesDir.parentFile, "outside.txt").exists())

        if (pack != null) {
            val dir = StickerPackBuilder.dir(context, pack.id)
            assertTrue(File(dir, "evil1.webp").isFile)
            assertTrue(File(dir, "evil2.webp").isFile)
            assertTrue(File(dir, "evil3.webp").isFile)
            dir.deleteRecursively()
        }
        cache.deleteRecursively()
    }

    private fun webp(size: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, stream)
        bitmap.recycle()
        return stream.toByteArray()
    }
}
