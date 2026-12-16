/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Barra de progreso real del estilo activo.
 *
 * - `LINE`: línea fina continua.
 * - `SEGMENTS`: bloques separados que se rellenan según el nivel.
 * - `NEON`: línea con halo y borde luminoso.
 *
 * Se usa como `progressDrawable` de un `ProgressBar`: el nivel 0..10000 que
 * entrega Android se traduce directamente en la fracción pintada.
 */
class StyleProgressDrawable @JvmOverloads constructor(
    val mode: Int,
    private val fill: Int,
    private val track: Int,
    private val density: Float,
    /** Contorno global (intensidad/grosor/color de la personalización). */
    private val outline: Int = 0,
    private val outlineWidthPx: Float = 0f,
    /**
     * Alto fijo de la pista en px (0 = todo el alto de los límites). Con
     * alto fijo la pista se dibuja centrada verticalmente, para que el
     * centro del círculo del SeekBar quede sobre su eje.
     */
    private val trackHeightPx: Float = 0f
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var level = 10000

    override fun onLevelChange(nivel: Int): Boolean {
        level = nivel.coerceIn(0, 10000)
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        rect.set(bounds)
        if (trackHeightPx > 0f && rect.height() > trackHeightPx) {
            val centro = rect.centerY()
            rect.top = centro - trackHeightPx / 2f
            rect.bottom = centro + trackHeightPx / 2f
        }
        val pista = RectF(rect)
        val fraction = level / 10000f
        when (mode) {
            StyleVisuals.PROGRESS_SEGMENTS -> drawSegments(canvas, fraction)
            StyleVisuals.PROGRESS_NEON -> drawNeon(canvas, fraction)
            else -> drawLine(canvas, fraction)
        }
        if (outlineWidthPx > 0f) {
            rect.set(pista)
            val inset = outlineWidthPx / 2f
            rect.inset(inset, inset)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = outlineWidthPx
            paint.color = outline
            val radius = rect.height() / 2f
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun drawLine(canvas: Canvas, fraction: Float) {
        val radius = rect.height() / 2f
        paint.style = Paint.Style.FILL
        paint.color = track
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.color = fill
        val derecha = rect.left + rect.width() * fraction
        rect.right = derecha.coerceAtLeast(rect.left + if (fraction > 0f) radius else 0f)
        canvas.drawRoundRect(rect, radius, radius, paint)
    }

    private fun drawSegments(canvas: Canvas, fraction: Float) {
        val bloques = 12
        val hueco = 2f * density
        val ancho = (rect.width() - hueco * (bloques - 1)) / bloques
        val radius = rect.height() / 2f
        val rellenos = fraction * bloques
        paint.style = Paint.Style.FILL
        for (i in 0 until bloques) {
            val left = rect.left + i * (ancho + hueco)
            rect.set(left, rect.top, left + ancho, rect.bottom)
            paint.color = if (i < rellenos) fill else track
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    private fun drawNeon(canvas: Canvas, fraction: Float) {
        val radius = rect.height() / 2f
        paint.style = Paint.Style.FILL
        paint.color = track
        canvas.drawRoundRect(rect, radius, radius, paint)
        val derecha = rect.left + rect.width() * fraction
        if (derecha <= rect.left) return
        // Halo exterior y núcleo brillante.
        paint.color = (fill and 0x00FFFFFF) or 0x55000000
        rect.right = derecha
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.color = fill
        paint.style = Paint.Style.STROKE
        paint.strokeWidth =
            OutlineIntensity.ancho(1.5f) * density
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.FILL
        rect.top += 1.5f * density
        rect.bottom -= 1.5f * density
        canvas.drawRoundRect(rect, radius / 2f, radius / 2f, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
