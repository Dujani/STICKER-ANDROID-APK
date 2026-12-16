/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.animation.LinearInterpolator
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Bordes con color animado, continuo e infinito.
 *
 * · Un único animador global mueve la fase de color; cada borde se dibuja con
 *   un desfase propio para que no todos cambien al mismo tiempo.
 * · La fase se renueva al abrir la actividad (`nuevaSesion`), de modo que cada
 *   apertura empieza en una variación distinta.
 * · El animador se detiene en `onPause` y no consume CPU con la app oculta.
 * · Con «reducir movimiento» activo se conserva un color fijo, sin animación.
 */
object AnimatedBorders {

    private val bordes: MutableSet<GlowingBorderDrawable> =
        Collections.newSetFromMap(WeakHashMap<GlowingBorderDrawable, Boolean>())

    @Volatile private var fase = 0f
    @Volatile private var desfase = 0f
    private var animador: ValueAnimator? = null
    private var visibles = 0
    private var ultimaActualizacion = 0L
    private var semilla = 0f

    /** Nueva variación para esta apertura de la aplicación. */
    fun nuevaSesion() {
        desfase = (System.nanoTime() / 1_000_000L % 3600L).toFloat() / 10f
        fase = desfase
        semilla = 0f
        invalidarTodos()
    }

    fun semilla(): Float {
        semilla += 47.137f
        if (semilla > 360f) semilla -= 360f
        return semilla
    }

    fun registrar(borde: GlowingBorderDrawable) {
        bordes.add(borde)
    }

    fun iniciar() {
        visibles++
        if (visibles > 1) return
        if (!ValueAnimator.areAnimatorsEnabled() ||
            !AnimacionesUi.activas()
        ) {
            invalidarTodos()
            return
        }
        if (animador != null) return
        animador = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 24_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animacion ->
                if (!AnimacionesUi.activas()) {
                    // Apagadas en Apariencia con el animador vivo: se
                    // detiene y los bordes quedan en su color base.
                    animador?.cancel()
                    animador = null
                    invalidarTodos()
                    return@addUpdateListener
                }
                val ahora = SystemClock.uptimeMillis()
                // 30 fps es suficiente para un cambio de tono lento y evita
                // redibujar la interfaz en cada fotograma de 120 Hz.
                if (ahora - ultimaActualizacion < 33L) return@addUpdateListener
                ultimaActualizacion = ahora
                fase = (desfase + (animacion.animatedValue as Float)) % 360f
                invalidarTodos()
            }
            start()
        }
    }

    fun detener() {
        if (visibles > 0) visibles--
        if (visibles > 0) return
        animador?.cancel()
        animador = null
    }

    /**
     * Color de borde para la fase actual. Mantiene el tono base como punto de
     * partida y gira suavemente alrededor de la rueda de color con saturación
     * y brillo controlados para no romper la estética oscura.
     */
    fun colorPara(base: Int, semillaBorde: Float): Int {
        if (!ValueAnimator.areAnimatorsEnabled() ||
            !AnimacionesUi.activas()
        ) return base
        val hsv = FloatArray(3)
        Color.colorToHSV(base, hsv)
        val tono = (hsv[0] + fase * 0.55f + semillaBorde) % 360f
        val saturacion = max(0.45f, min(0.85f, hsv[1] * 0.85f + 0.18f))
        val brillo = max(0.78f, min(1f, hsv[2] + 0.16f))
        return Color.HSVToColor(
            min(255, max(150, Color.alpha(base))),
            floatArrayOf(tono, saturacion, brillo)
        )
    }

    private fun invalidarTodos() {
        val iterador = bordes.iterator()
        while (iterador.hasNext()) {
            val borde = iterador.next()
            if (borde == null) {
                iterador.remove()
                continue
            }
            // Si la vista ya no está visible, no se redibuja: ahorra GPU.
            val visible = (borde.callback as? android.view.View)?.isShown != false
            if (visible) borde.invalidateSelf()
        }
    }
}

/**
 * `GradientDrawable` que conserva todo el comportamiento nativo (relleno,
 * degradado, esquinas, outline para ripple) y añade un contorno animado.
 */
class GlowingBorderDrawable : GradientDrawable() {

    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private var anchoBorde = 0f
    private var radioPx = 0f
    private var colorBase = Color.WHITE
    private var semillaBorde = 0f
    private var animar = true
    private var alfa = 255

    init {
        AnimatedBorders.registrar(this)
    }

    fun configurar(
        anchoPx: Float,
        radio: Float,
        base: Int,
        animado: Boolean,
        semilla: Float
    ) {
        anchoBorde = anchoPx
        radioPx = radio
        colorBase = base
        animar = animado
        semillaBorde = semilla
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        if (anchoBorde <= 0f) return
        val limites = bounds
        if (limites.isEmpty) return
        pincel.strokeWidth = anchoBorde
        pincel.color = if (animar) {
            AnimatedBorders.colorPara(colorBase, semillaBorde)
        } else {
            colorBase
        }
        pincel.alpha = alfa
        val inset = anchoBorde / 2f
        val rect = RectF(
            limites.left + inset,
            limites.top + inset,
            limites.right - inset,
            limites.bottom - inset
        )
        if (rect.width() <= 0f || rect.height() <= 0f) return
        canvas.drawRoundRect(rect, radioPx, radioPx, pincel)
    }

    override fun setAlpha(alpha: Int) {
        super.setAlpha(alpha)
        this.alfa = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        super.setColorFilter(colorFilter)
        pincel.colorFilter = colorFilter
    }
}
