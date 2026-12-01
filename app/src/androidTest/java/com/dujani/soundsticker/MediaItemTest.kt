package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Equivalencia funcional de MediaItem tras la migración a Kotlin. */
@RunWith(AndroidJUnit4::class)
class MediaItemTest {

    @Test
    fun constructorDeVideoConservaTodosLosCampos() {
        val file = File("/tmp/video.mp4")
        val item = MediaItem(file, "video.mp4", "video/mp4", 4200L, true)
        assertSame(file, item.file)
        assertEquals("video.mp4", item.name)
        assertEquals("video/mp4", item.mime)
        assertEquals(4200L, item.durationMs)
        assertTrue(item.hasAudio)
        assertNull(item.audioFile)
        assertFalse(item.soundSticker)
    }

    @Test
    fun constructorDeSoundStickerMarcaElParWebpOgg() {
        val webp = File("/tmp/sticker.webp")
        val ogg = File("/tmp/sticker.ogg")
        val item = MediaItem(webp, ogg, "sticker", 9800L)
        assertSame(webp, item.file)
        assertSame(ogg, item.audioFile)
        assertEquals("application/x-whatsapp-sound-sticker", item.mime)
        assertEquals(9800L, item.durationMs)
        assertTrue(item.hasAudio)
        assertTrue(item.soundSticker)
    }
}
