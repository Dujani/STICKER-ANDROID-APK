package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Equivalencia funcional de PackTypeDetector tras la migración a Kotlin. */
@RunWith(AndroidJUnit4::class)
class PackTypeDetectorTest {

    @Test
    fun packNuloEsInvalidoYSinEtiqueta() {
        assertFalse(PackTypeDetector.isValid(null))
        assertFalse(PackTypeDetector.isAnimated(null))
        assertFalse(PackTypeDetector.isImage(null))
        assertEquals("SIN PACK", PackTypeDetector.label(null))
    }

    @Test
    fun etiquetaYValidezSegunTipoReal() {
        val images = StickerPackBuilder.Pack()
        images.id = "test.images"
        stubs(images)
        assertTrue(PackTypeDetector.isValid(images))
        assertTrue(PackTypeDetector.isImage(images))
        assertFalse(PackTypeDetector.isAnimated(images))
        assertEquals("PACK DE IMÁGENES", PackTypeDetector.label(images))

        val videos = StickerPackBuilder.Pack()
        videos.id = "test.videos"
        videos.animated = true
        stubs(videos)
        assertTrue(PackTypeDetector.isValid(videos))
        assertTrue(PackTypeDetector.isAnimated(videos))
        assertFalse(PackTypeDetector.isImage(videos))
        assertTrue(PackTypeDetector.label(videos).contains("PACK DE VÍDEOS"))
    }

    @Test
    fun packSinStickersNoEsValido() {
        val empty = StickerPackBuilder.Pack()
        empty.id = "test.empty"
        assertFalse(PackTypeDetector.isValid(empty))
    }

    private fun stubs(pack: StickerPackBuilder.Pack) {
        repeat(3) { index ->
            pack.stickers.add(
                StickerPackBuilder.StickerFile(
                    "sticker_${index + 1}.webp", "😀", "Prueba"
                )
            )
        }
    }
}
