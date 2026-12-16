/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Centro y zoom de recorte para fotogramas y vídeo.
 *
 * centerX / centerY están normalizados (0..1) dentro del fotograma original.
 * zoom = 1 usa el cuadrado más grande posible; zoom > 1 acerca la imagen.
 *
 * Migrado de Java a Kotlin conservando los campos públicos (`@JvmField`) que
 * usan `MainActivity`, `CropEditorView`, `CropGuideView` y `StickerTranscoder`.
 */
class CropSettings(
    @JvmField var centerX: Float,
    @JvmField var centerY: Float,
    @JvmField var zoom: Float
) {
    init {
        clamp()
    }

    fun copy(): CropSettings = CropSettings(centerX, centerY, zoom)

    fun isDefault(): Boolean =
        abs(centerX - 0.5f) < 0.001f &&
            abs(centerY - 0.5f) < 0.001f &&
            abs(zoom - 1f) < 0.001f

    fun clampFor(width: Int, height: Int): CropSettings {
        if (width <= 0 || height <= 0) return this
        val side = min(width, height) / max(1f, zoom)
        val halfX = side / 2f / width
        val halfY = side / 2f / height
        centerX = max(halfX, min(1f - halfX, centerX))
        centerY = max(halfY, min(1f - halfY, centerY))
        return this
    }

    fun sourceRect(width: Int, height: Int): Rect {
        val result = Rect()
        sourceRectInto(width, height, result)
        return result
    }

    /** Igual que [sourceRect] sin asignar (ni copiar el ajuste): onDraw. */
    fun sourceRectInto(width: Int, height: Int, out: Rect) {
        // Réplica exacta de copy().clampFor(width, height) sobre locales:
        // clamp() del constructor y después clampFor.
        var cx = centerX
        var cy = centerY
        var z = max(1f, min(3f, zoom))
        if (cx.isNaN()) cx = 0.5f
        if (cy.isNaN()) cy = 0.5f
        cx = max(0f, min(1f, cx))
        cy = max(0f, min(1f, cy))
        if (width > 0 && height > 0) {
            val lado = min(width, height) / max(1f, z)
            val halfX = lado / 2f / width
            val halfY = lado / 2f / height
            cx = max(halfX, min(1f - halfX, cx))
            cy = max(halfY, min(1f - halfY, cy))
        }
        val side = min(width, height) / max(1f, z)
        var left = (cx * width - side / 2f).roundToInt()
        var top = (cy * height - side / 2f).roundToInt()
        val roundedSide = side.roundToInt()
        left = max(0, min(width - roundedSide, left))
        top = max(0, min(height - roundedSide, top))
        val right = min(width, left + roundedSide)
        val bottom = min(height, top + roundedSide)
        out.set(left, top, right, bottom)
    }

    private fun clamp() {
        zoom = max(1f, min(3f, zoom))
        if (centerX.isNaN()) centerX = 0.5f
        if (centerY.isNaN()) centerY = 0.5f
        centerX = max(0f, min(1f, centerX))
        centerY = max(0f, min(1f, centerY))
    }

    companion object {
        @JvmStatic
        fun center(): CropSettings = CropSettings(0.5f, 0.5f, 1f)
    }
}
