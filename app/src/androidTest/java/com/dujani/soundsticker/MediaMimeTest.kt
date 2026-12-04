package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * El MIME que se anuncia debe corresponder al contenido real.
 *
 * Estas pruebas cubren los formatos que antes caían en application/octet-stream
 * (MP3, M4A, WAV, PDF) y los archivos renombrados que WhatsApp mostraría como
 * BIN o rechazaría por no poder reproducirlos.
 */
@RunWith(AndroidJUnit4::class)
class MediaMimeTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private val created = mutableListOf<File>()

    @After
    fun cleanup() {
        created.forEach { it.delete() }
    }

    private fun file(name: String, bytes: ByteArray): File {
        val f = File(context.cacheDir, "mime_" + System.nanoTime() + "_" + name)
        f.writeBytes(bytes)
        created.add(f)
        return f
    }

    private fun mp3(): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00) + ByteArray(200)

    private fun mp4(): ByteArray =
        byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray(Charsets.US_ASCII) + ByteArray(16)

    private fun webp(): ByteArray =
        "RIFF".toByteArray(Charsets.US_ASCII) + byteArrayOf(36, 0, 0, 0) +
            "WEBPVP8 ".toByteArray(Charsets.US_ASCII) + ByteArray(64)

    private fun png(): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(64)

    private fun ogg(): ByteArray =
        "OggS".toByteArray(Charsets.US_ASCII) + ByteArray(64)

    @Test
    fun extensionesConocidasNoCaenEnBinario() {
        assertEquals("audio/mpeg", MediaMime.forName("voz.mp3"))
        assertEquals("audio/ogg", MediaMime.forName("voz.ogg"))
        assertEquals("audio/ogg", MediaMime.forName("voz.opus"))
        assertEquals("audio/mp4", MediaMime.forName("voz.m4a"))
        assertEquals("audio/wav", MediaMime.forName("voz.wav"))
        assertEquals("audio/aac", MediaMime.forName("voz.aac"))
        assertEquals("audio/flac", MediaMime.forName("voz.flac"))
        assertEquals("video/mp4", MediaMime.forName("clip.mp4"))
        assertEquals("video/webm", MediaMime.forName("clip.webm"))
        assertEquals("image/webp", MediaMime.forName("sticker.webp"))
        assertEquals("application/pdf", MediaMime.forName("lista.pdf"))
        assertEquals("application/x-sticker-whatsapp", MediaMime.forName("pack.stk"))
        assertEquals("application/wastickers", MediaMime.forName("pack.wastickers"))
        assertEquals("application/zip", MediaMime.forName("pack.zip"))
    }

    @Test
    fun firmaBinariaMandaSobreLaExtension() {
        assertEquals("audio/mpeg", MediaMime.sniff(file("real.mp3", mp3())))
        assertEquals("video/mp4", MediaMime.sniff(file("real.mp4", mp4())))
        assertEquals("image/webp", MediaMime.sniff(file("real.webp", webp())))
        assertEquals("image/png", MediaMime.sniff(file("real.png", png())))
        assertEquals("audio/ogg", MediaMime.sniff(file("real.ogg", ogg())))
    }

    @Test
    fun archivoRenombradoNoSeAnunciaComoVideoNiComoBinario() {
        val falsoMp4 = file("falso.mp4", png())
        assertThrows(IllegalArgumentException::class.java) {
            MediaMime.validated(falsoMp4, MediaMime.MP4)
        }
        // Aunque no se declare tipo, la extensión .mp4 tampoco puede imponerse
        // sobre un contenido PNG: se rechaza en lugar de anunciar video/mp4.
        assertThrows(IllegalArgumentException::class.java) {
            MediaMime.validated(falsoMp4, MediaMime.UNKNOWN)
        }
        // Con un nombre neutro, el contenido real (PNG) prevalece.
        val neutro = file("falso.bin", png())
        assertEquals(MediaMime.PNG, MediaMime.validated(neutro, MediaMime.UNKNOWN))
    }

    @Test
    fun mp3SeAnunciaComoAudioMpegYNoComoBinario() {
        val f = file("voz.mp3", mp3())
        assertEquals(MediaMime.MP3, MediaMime.validated(f, MediaMime.UNKNOWN))
        assertEquals(MediaMime.MP3, MediaMime.validated(f, MediaMime.MP3))
    }

    @Test
    fun stkConocidoUsaSuMimePropioAunqueSeaUnZip() {
        val f = file("pack.stk", byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64))
        assertEquals(MediaMime.STK, MediaMime.validated(f, MediaMime.STK))
        assertEquals(MediaMime.STK, MediaMime.forFile(f))
    }

    @Test
    fun intencionDeCompartirLlevaElMimeReal() {
        val mp3 = file("voz.mp3", mp3())
        val intent = WhatsAppIntegrationManager.buildSingleFileIntent(
            context, mp3, MediaMime.UNKNOWN
        )
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals(MediaMime.MP3, intent.type)

        val stk = file("pack.stk", byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64))
        assertEquals(
            MediaMime.STK,
            WhatsAppIntegrationManager.buildSingleFileIntent(
                context, stk, MediaMime.STK
            ).type
        )
    }

    @Test
    fun fileProviderDevuelveElMismoMimeQueLaIntencion() {
        val mp3 = file("voz_provider.mp3", mp3())
        val uri = StickerPackShare.uriFor(context, mp3)
        assertEquals(MediaMime.MP3, context.contentResolver.getType(uri))
        assertTrue(uri.toString().startsWith("content://"))
    }
}
