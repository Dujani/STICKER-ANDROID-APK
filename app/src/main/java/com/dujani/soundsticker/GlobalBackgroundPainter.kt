/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Escena precalculada de un efecto. Las posiciones son normalizadas (0..1)
 * para que el mismo motor sirva a cualquier tamaño de pantalla, tanto en
 * Compose como en las pantallas Views.
 */
class BackgroundScene(
    val effect: String,
    val elements: List<Element>
) {
    data class Element(
        val x: Float,
        val y: Float,
        val tamano: Float,
        val velocidad: Float,
        val fase: Float,
        val profundidad: Float,
        val giro: Float,
        val variante: Int,
        val color: Int
    )
}

object BackgroundSceneFactory {

    fun crear(ajustes: BackgroundSettings): BackgroundScene {
        val densidad = ajustes.density.coerceIn(0.2f, 2.5f)
        val azar = Random(
            (ajustes.effect.hashCode() * 31 + (densidad * 100).toInt() * 17).toLong()
        )
        val lista = mutableListOf<BackgroundScene.Element>()

        fun agregar(
            cantidad: Int,
            tamMin: Float,
            tamMax: Float,
            variante: Int = 0,
            yMin: Float = 0f,
            yMax: Float = 1f,
            colorMax: Int = 5,
            profMin: Float = 0.45f,
            profMax: Float = 1.25f
        ) {
            repeat(max(1, (cantidad * densidad).toInt())) {
                lista += BackgroundScene.Element(
                    x = azar.nextFloat(),
                    y = yMin + azar.nextFloat() * (yMax - yMin),
                    tamano = tamMin + azar.nextFloat() * (tamMax - tamMin),
                    velocidad = 0.55f + azar.nextFloat() * 0.9f,
                    fase = azar.nextFloat() * 6.2831855f,
                    profundidad = profMin + azar.nextFloat() * (profMax - profMin),
                    giro = azar.nextFloat() * 360f,
                    variante = if (variante == 0) azar.nextInt(3) else variante,
                    color = azar.nextInt(colorMax.coerceAtLeast(1))
                )
            }
        }

        when (ajustes.effect) {
            "particulas" -> agregar(92, 1.2f, 4.6f)
            "matrix" -> agregar(20, 7f, 13f, variante = 0, yMin = 0f, yMax = 0.2f)
            "galaxia" -> {
                agregar(135, 0.9f, 3.4f, profMin = 0.3f, profMax = 1.1f)
                agregar(7, 60f, 130f, variante = 1, profMin = 0.3f, profMax = 0.8f)
            }
            "nebulosa" -> {
                // 1 = nube de gas, 2 = nucleo brillante/filamento,
                // 3 = estrella con destello, 4 = estrella de campo.
                agregar(11, 90f, 220f, variante = 1, colorMax = 5)
                agregar(8, 40f, 110f, variante = 2, colorMax = 5)
                agregar(16, 1.6f, 3.6f, variante = 3, colorMax = 3)
                agregar(150, 0.7f, 2.4f, variante = 4, profMin = 0.25f, profMax = 1.1f)
            }
            "circuitos" -> agregar(12, 8f, 18f)
            "estrellas" -> {
                agregar(120, 1.4f, 5.2f)
                agregar(10, 8f, 18f, variante = 1)
            }
            "nevada" -> agregar(95, 3.2f, 10.5f)
            "lluvia" -> agregar(130, 3f, 10f)
            "ondas" -> agregar(6, 40f, 90f, variante = 0, colorMax = 4)
            "halloween" -> {
                agregar(17, 12f, 34f, variante = 0, yMin = 0.05f, yMax = 0.95f)
                agregar(26, 1.2f, 3.4f, variante = 1, colorMax = 3)
            }
            "dia_muertos" -> {
                agregar(11, 24f, 52f, variante = 0, yMin = 0.08f, yMax = 0.9f)
                agregar(46, 3.5f, 9f, variante = 1, colorMax = 4)
                agregar(30, 1.2f, 3.2f, variante = 2, colorMax = 3)
            }
            "primavera" -> {
                agregar(20, 12f, 30f, variante = 0, colorMax = 5)
                agregar(42, 3.5f, 8f, variante = 1, colorMax = 5)
                agregar(9, 10f, 22f, variante = 2, colorMax = 4)
                agregar(28, 1.1f, 3f, variante = 3, colorMax = 3)
            }
            "verano" -> {
                agregar(28, 7f, 24f, variante = 0, colorMax = 4)
                agregar(7, 70f, 150f, variante = 1, colorMax = 3)
                agregar(8, 30f, 70f, variante = 2, colorMax = 3)
                agregar(36, 1.2f, 3.2f, variante = 3, colorMax = 3)
            }
            "otono" -> agregar(58, 9f, 24f, colorMax = 5)
            "invierno" -> {
                agregar(85, 2.4f, 7.8f, variante = 0)
                agregar(10, 34f, 80f, variante = 1, colorMax = 3)
                agregar(24, 1.1f, 2.8f, variante = 2, colorMax = 3)
            }
            "navidad" -> {
                agregar(72, 2.4f, 7.2f, variante = 0)
                agregar(18, 4f, 11f, variante = 1, colorMax = 4)
                agregar(9, 18f, 34f, variante = 2, colorMax = 5)
                agregar(22, 1.4f, 3.4f, variante = 3, colorMax = 4)
                // Pinitos verdes con esferas rojas y estrellita parpadeante.
                agregar(14, 15f, 30f, variante = 4, colorMax = 3)
            }
            "ano_nuevo" -> {
                agregar(120, 5f, 13f, variante = 0, colorMax = 6)
                agregar(7, 44f, 96f, variante = 1, colorMax = 5)
                agregar(30, 1.4f, 3.6f, variante = 2, colorMax = 5)
            }
            "san_valentin" -> {
                agregar(28, 11f, 32f, colorMax = 4)
                agregar(20, 1.4f, 3.6f, variante = 1, colorMax = 3)
            }
            "san_patricio" -> {
                agregar(30, 12f, 30f, colorMax = 3)
                agregar(32, 1.4f, 3.8f, variante = 1, colorMax = 3)
            }
            "pascua" -> {
                agregar(15, 20f, 42f, variante = 0, colorMax = 5)
                agregar(7, 26f, 46f, variante = 1, yMin = 0.68f, yMax = 0.95f, colorMax = 4)
                agregar(16, 10f, 24f, variante = 2, colorMax = 5)
                agregar(20, 1.2f, 3.2f, variante = 3, colorMax = 3)
            }
            "independencia_mx" -> {
                agregar(100, 5f, 13f, variante = 0, colorMax = 3)
                agregar(10, 30f, 60f, variante = 1, yMin = 0f, yMax = 0.18f, colorMax = 3)
                agregar(28, 1.4f, 3.6f, variante = 2, colorMax = 3)
            }
            "espacio" -> {
                // Variante 4 = estrella. Con la variante por defecto (0)
                // `agregar` sortea 0..2 y la mayoría de estrellas se
                // dibujaban como planetas: decenas de planetitas con halo
                // apareciendo por toda la pantalla = parpadeo general.
                agregar(170, 0.8f, 3.2f, variante = 4, profMin = 0.25f, profMax = 1.15f)
                agregar(1, 96f, 132f, variante = 1, yMin = 0.12f, yMax = 0.28f)
                agregar(5, 22f, 46f, variante = 2, yMin = 0.2f, yMax = 0.9f)
                agregar(10, 1.2f, 2.8f, variante = 3, colorMax = 3)
            }
            "cyberpunk" -> {
                // 0 = estrella, 1/3 = lluvia, 2 = rascacielos.
                agregar(80, 1.0f, 3.2f, variante = 0, profMin = 0.3f, profMax = 1.1f)
                agregar(26, 3f, 8f, variante = 1, colorMax = 4)
                agregar(24, 20f, 48f, variante = 2, colorMax = 6)
                agregar(14, 2f, 5f, variante = 3, colorMax = 3)
            }
            "fuego" -> {
                agregar(95, 1.4f, 4.8f, colorMax = 4, profMin = 0.2f, profMax = 1.2f)
                agregar(18, 26f, 64f, variante = 1, yMin = 0.55f, yMax = 1f, colorMax = 4)
                agregar(30, 1f, 3.2f, variante = 2, colorMax = 3)
                agregar(8, 3f, 6f, variante = 3, yMin = 0.7f, yMax = 1f, colorMax = 2)
            }
            "oceano" -> {
                agregar(80, 1.2f, 4.2f, profMin = 0.2f, profMax = 1.1f)
                agregar(7, 70f, 150f, variante = 1, yMin = 0.55f, yMax = 0.95f, colorMax = 4)
                agregar(18, 12f, 30f, variante = 2, colorMax = 3)
                agregar(26, 1.2f, 3.4f, variante = 3, colorMax = 3)
            }
            "naturaleza" -> {
                agregar(26, 10f, 26f, variante = 0, colorMax = 5)
                agregar(44, 2.2f, 5.6f, variante = 1, colorMax = 4)
                agregar(26, 1f, 2.7f, variante = 2, colorMax = 2)
                agregar(12, 2.4f, 5f, variante = 3, colorMax = 2)
            }
            "aurora" -> {
                agregar(130, 0.8f, 2.6f, variante = 4, profMin = 0.2f, profMax = 1f)
                agregar(10, 90f, 190f, variante = 1, colorMax = 5)
                agregar(7, 120f, 240f, variante = 2, colorMax = 4)
                agregar(16, 1.4f, 3.4f, variante = 3, colorMax = 3)
            }
            else -> agregar(32, 1.2f, 4.2f)
        }

        return BackgroundScene(ajustes.effect, lista)
    }
}

/**
 * Motor de dibujo único. Lo usan el componente Compose
 * `GlobalAnimatedBackground` y la vista `GlobalBackgroundView`; no hay dos
 * implementaciones visuales que puedan divergir.
 */
class BackgroundRenderer {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val camino = Path()
    private val rect = RectF()

    private var anchoShader = -1
    private var altoShader = -1
    private var colorShader = 0
    private var shader: Shader? = null

    private var intensidad = 1f
    private var opacidad = 1f
    private var escalaTamano = 1f
    private var profundidadGlobal = 1f
    private var direccion = BackgroundSettings.DIRECCION_ABAJO
    private var densidadPx = 1f
    private var primario = Color.CYAN
    private var secundario = Color.GREEN
    private var paleta = ThemeManager.Palette()

    fun dibujar(
        canvas: Canvas,
        ancho: Float,
        alto: Float,
        tiempo: Float,
        ajustes: BackgroundSettings,
        palette: ThemeManager.Palette,
        escena: BackgroundScene,
        densidad: Float
    ) {
        if (ancho <= 0f || alto <= 0f) return
        paleta = palette
        intensidad = ajustes.intensity.coerceIn(0.2f, 2f)
        opacidad = ajustes.opacity.coerceIn(0.1f, 1f)
        escalaTamano = ajustes.size.coerceIn(0.4f, 2f)
        profundidadGlobal = ajustes.depth.coerceIn(0.2f, 2f)
        direccion = ajustes.direction
        densidadPx = densidad.coerceAtLeast(0.5f)
        primario = if (ajustes.colorPrimary != 0) ajustes.colorPrimary else palette.accent
        secundario = if (ajustes.colorSecondary != 0) ajustes.colorSecondary else palette.green

        pintarFondo(canvas, ancho, alto, palette)
        if (!ajustes.enabled) return

        val t = tiempo * ajustes.speed.coerceIn(0.1f, 3f)
        when (escena.effect) {
            "particulas" -> particulas(canvas, ancho, alto, t, escena)
            "matrix" -> matrix(canvas, ancho, alto, t, escena)
            "galaxia" -> galaxia(canvas, ancho, alto, t, escena)
            "nebulosa" -> nebulosa(canvas, ancho, alto, t, escena)
            "circuitos" -> circuitos(canvas, ancho, alto, t, escena)
            "estrellas" -> estrellas(canvas, ancho, alto, t, escena)
            "nevada" -> nevada(canvas, ancho, alto, t, escena)
            "lluvia" -> lluvia(canvas, ancho, alto, t, escena)
            "ondas" -> ondas(canvas, ancho, alto, t, escena)
            "halloween" -> halloween(canvas, ancho, alto, t, escena)
            "dia_muertos" -> diaMuertos(canvas, ancho, alto, t, escena)
            "primavera" -> primavera(canvas, ancho, alto, t, escena)
            "verano" -> verano(canvas, ancho, alto, t, escena)
            "otono" -> otono(canvas, ancho, alto, t, escena)
            "invierno" -> invierno(canvas, ancho, alto, t, escena)
            "navidad" -> navidad(canvas, ancho, alto, t, escena)
            "ano_nuevo" -> anoNuevo(canvas, ancho, alto, t, escena)
            "san_valentin" -> sanValentin(canvas, ancho, alto, t, escena)
            "san_patricio" -> sanPatricio(canvas, ancho, alto, t, escena)
            "pascua" -> pascua(canvas, ancho, alto, t, escena)
            "independencia_mx" -> independencia(canvas, ancho, alto, t, escena)
            "espacio" -> espacio(canvas, ancho, alto, t, escena)
            "cyberpunk" -> cyberpunk(canvas, ancho, alto, t, escena)
            "fuego" -> fuego(canvas, ancho, alto, t, escena)
            "oceano" -> oceano(canvas, ancho, alto, t, escena)
            "naturaleza" -> naturaleza(canvas, ancho, alto, t, escena)
            "aurora" -> aurora(canvas, ancho, alto, t, escena)
            else -> malla(canvas, ancho, alto, t, escena)
        }
    }

    // --------------------------------------------------------------- fondo

    private fun pintarFondo(
        canvas: Canvas,
        ancho: Float,
        alto: Float,
        palette: ThemeManager.Palette
    ) {
        val clave = palette.bg * 31 + primario
        if (shader == null || anchoShader != ancho.toInt() ||
            altoShader != alto.toInt() || colorShader != clave
        ) {
            val oscuro = Color.luminance(palette.bg) < 0.5f
            val arriba = mezclar(palette.bg, primario, 0.10f)
            val abajo = if (oscuro) {
                mezclar(palette.bg, Color.BLACK, 0.36f)
            } else {
                mezclar(palette.bg, Color.WHITE, 0.42f)
            }
            shader = LinearGradient(
                0f, 0f, ancho, alto,
                intArrayOf(arriba, palette.bg, abajo),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            anchoShader = ancho.toInt()
            altoShader = alto.toInt()
            colorShader = clave
        }
        p.style = Paint.Style.FILL
        p.shader = shader
        canvas.drawRect(0f, 0f, ancho, alto, p)
        p.shader = null
    }

    // ------------------------------------------------------------ clásicos

    private fun malla(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val paso = w / 12f
        trazo.color = conAlfa(primario, 0.055f)
        trazo.strokeWidth = 1f * densidadPx
        for (i in 0..12) {
            canvas.drawLine(i * paso, 0f, i * paso, h, trazo)
        }
        var y = 0f
        while (y <= h) {
            canvas.drawLine(0f, y, w, y, trazo)
            y += paso
        }
        for (el in e.elements) {
            val px = envolver(el.x + t * el.velocidad * 0.012f) * w
            val py = envolver(el.y + t * el.velocidad * 0.03f) * h
            p.style = Paint.Style.FILL
            p.color = conAlfa(primario, 0.20f + 0.18f * el.profundidad)
            canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
        }
        val scan = envolver(t * 0.035f) * h
        trazo.color = conAlfa(primario, 0.28f)
        trazo.strokeWidth = 2f * densidadPx
        canvas.drawLine(0f, scan, w, scan, trazo)
    }

    private fun particulas(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            val px = envolver(el.x + sin(t * 0.18f * el.velocidad + el.fase) * 0.035f) * w
            val py = envolver(el.y + t * el.velocidad * 0.022f * signoY()) * h
            val radio = el.tamano * densidadPx * escalaTamano * (0.55f + el.profundidad * 0.45f)
            p.style = Paint.Style.FILL
            p.color = conAlfa(colorElemento(el.color), 0.25f + 0.55f * el.profundidad)
            canvas.drawCircle(px, py, radio, p)
        }
    }

    private fun matrix(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val columnas = max(8, e.elements.size)
        val paso = w / columnas
        p.style = Paint.Style.FILL
        p.textSize = 12f * densidadPx * escalaTamano
        for (i in 0 until columnas) {
            val el = e.elements[i % e.elements.size]
            val base = el.y
            for (segmento in 0 until 9) {
                val avance = t * (0.08f + el.velocidad * 0.05f) + base + segmento * 0.105f
                val py = envolver(avance) * h
                val alfa = (0.10f + 0.42f * (1f - segmento / 9f)) * el.profundidad
                p.color = conAlfa(secundario, alfa)
                canvas.drawText(
                    if ((i + segmento) % 3 == 0) "1" else "0",
                    i * paso + paso * 0.35f,
                    py,
                    p
                )
            }
        }
    }

    private fun galaxia(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val cx = w * 0.52f
        val cy = h * 0.42f
        for (el in e.elements) {
            if (el.variante == 1) {
                val radio = el.tamano * densidadPx * escalaTamano
                p.style = Paint.Style.FILL
                p.shader = RadialGradient(
                    envolver(el.x + sin(t * 0.04f + el.fase) * 0.02f) * w,
                    envolver(el.y + cos(t * 0.03f + el.fase) * 0.02f) * h,
                    radio,
                    intArrayOf(
                        conAlfa(colorElemento(el.color), 0.13f),
                        Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(
                    envolver(el.x + sin(t * 0.04f + el.fase) * 0.02f) * w,
                    envolver(el.y + cos(t * 0.03f + el.fase) * 0.02f) * h,
                    radio, p
                )
                p.shader = null
            } else {
                val angulo = t * 0.018f * el.velocidad + el.fase
                val dx = (el.x - 0.5f)
                val dy = (el.y - 0.5f)
                val rx = dx * cos(angulo) - dy * sin(angulo)
                val ry = dx * sin(angulo) + dy * cos(angulo)
                val px = cx + rx * w * 1.15f
                val py = cy + ry * h * 1.15f
                // Titileo suave de rango estrecho: nunca apaga la
                // estrella ni oscila el brillo de la pantalla.
                val brillo = 0.70f + 0.30f * sin(t * 0.45f + el.fase)
                estrella(
                    canvas, px, py,
                    el.tamano * densidadPx * escalaTamano * (0.6f + el.profundidad),
                    colorElemento(el.color), 0.55f * brillo
                )
            }
        }
    }

    /**
     * Nebulosa realista: grandes nubes de gas rosas y magentas con
     * azul electrico y turquesa en los bordes, filamentos y remolinos,
     * nucleos brillantes blanco-rosados, cavidades oscuras y estrellas
     * blancas/azuladas con halo. Las nubes se mueven lento y majestuoso;
     * solo las estrellas titilan, suave y de rango estrecho: la
     * nebulosa no parpadea.
     */
    private fun nebulosa(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        // Velo de espacio profundo sobre el degradado base.
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                conAlfa(0xFF12041F.toInt(), 0.55f),
                conAlfa(0xFF1B0530.toInt(), 0.35f),
                conAlfa(0xFF02121F.toInt(), 0.55f)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null

        val coloresGas = intArrayOf(
            0xFFFF2E9A.toInt(), // magenta dominante
            0xFFFF7AC8.toInt(), // rosa
            0xFF2E6BFF.toInt(), // azul electrico
            0xFF19E3D2.toInt(), // turquesa
            0xFF7B2EFF.toInt()  // violeta
        )

        // Nubes grandes: dos capas de degradado radial por nube con
        // deriva lenta y remolino (desplazamiento circular muy lento).
        for (el in e.elements) {
            if (el.variante != 1) continue
            val deriva = t * 0.004f * el.velocidad
            val px = envolver(el.x + deriva +
                sin(t * 0.021f + el.fase) * 0.018f) * w
            val py = envolver(el.y +
                cos(t * 0.017f + el.fase) * 0.016f) * h
            val radio = el.tamano * densidadPx * escalaTamano *
                (0.75f + el.profundidad * 0.55f)
            val color = mezclar(coloresGas[el.color % coloresGas.size], primario, 0.12f)
            // Halo exterior difuso.
            p.shader = RadialGradient(
                px, py, radio,
                intArrayOf(
                    conAlfa(color, 0.16f),
                    conAlfa(color, 0.07f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio, p)
            // Corazon mas denso, desplazado como un remolino.
            val gx = px + cos(t * 0.03f + el.fase) * radio * 0.22f
            val gy = py + sin(t * 0.03f + el.fase) * radio * 0.16f
            p.shader = RadialGradient(
                gx, gy, radio * 0.55f,
                intArrayOf(
                    conAlfa(mezclar(color, Color.WHITE, 0.35f), 0.20f),
                    conAlfa(color, 0.08f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(gx, gy, radio * 0.55f, p)
            p.shader = null
        }

        // Filamentos: arcos luminosos que bordean las nubes.
        for (el in e.elements) {
            if (el.variante != 2) continue
            val px = envolver(el.x + sin(t * 0.015f + el.fase) * 0.012f) * w
            val py = envolver(el.y + cos(t * 0.013f + el.fase) * 0.012f) * h
            val radio = el.tamano * densidadPx * escalaTamano
            val color = coloresGas[(el.color + 1) % coloresGas.size]
            val giro = el.giro + t * 1.2f * el.velocidad
            // Nucleo brillante blanco-rosado.
            p.shader = RadialGradient(
                px, py, radio * 0.62f,
                intArrayOf(
                    conAlfa(0xFFFFF0F7.toInt(), 0.30f),
                    conAlfa(mezclar(color, Color.WHITE, 0.45f), 0.14f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio * 0.62f, p)
            p.shader = null
            // Filamentos curvos con resplandor (trazo ancho tenue +
            // trazo fino brillante), sin oscilacion de alfa.
            for (f in 0 until 3) {
                val desfase = f * 47f
                camino.reset()
                rect.set(
                    px - radio, py - radio * 0.62f,
                    px + radio, py + radio * 0.62f
                )
                camino.addArc(rect, giro + desfase, 118f)
                trazo.color = conAlfa(color, 0.10f)
                trazo.strokeWidth = 7f * densidadPx * escalaTamano
                canvas.drawPath(camino, trazo)
                trazo.color = conAlfa(mezclar(color, Color.WHITE, 0.55f), 0.30f)
                trazo.strokeWidth = 1.6f * densidadPx * escalaTamano
                canvas.drawPath(camino, trazo)
            }
        }

        // Cavidades oscuras: polvo frio que recorta las nubes.
        for (el in e.elements) {
            if (el.variante != 1 || el.color % 3 != 0) continue
            val px = envolver(el.x + 0.13f +
                sin(t * 0.011f + el.fase) * 0.010f) * w
            val py = envolver(el.y + 0.09f) * h
            val radio = el.tamano * densidadPx * escalaTamano * 0.42f
            p.shader = RadialGradient(
                px, py, radio,
                intArrayOf(
                    conAlfa(0xFF05010D.toInt(), 0.42f),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio, p)
            p.shader = null
        }

        // Estrellas de campo y con destello: titileo suave y estrecho.
        for (el in e.elements) {
            if (el.variante != 3 && el.variante != 4) continue
            val px = envolver(el.x + t * 0.0016f * el.velocidad) * w
            val py = el.y * h
            val titileo = 0.72f + 0.28f * sin(t * 0.40f * el.velocidad + el.fase)
            val colorEstrella = when (el.color % 3) {
                0 -> Color.WHITE
                1 -> 0xFFBBDEFB.toInt()
                else -> 0xFFFFE3F2.toInt()
            }
            val radio = el.tamano * densidadPx * escalaTamano *
                (0.45f + el.profundidad * 0.55f) *
                if (el.variante == 3) 1.25f else 0.8f
            estrellaRealista(
                canvas, px, py, radio, colorEstrella,
                (if (el.variante == 3) 0.95f else 0.62f) * titileo *
                    (0.45f + 0.55f * el.profundidad)
            )
        }
    }

    private fun circuitos(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val filas = max(5, e.elements.size / 2)
        for (fila in 0 until filas) {
            val el = e.elements[fila % e.elements.size]
            val yBase = (0.08f + fila * 0.11f) * h
            camino.reset()
            camino.moveTo(0f, yBase)
            var x = 0f
            var y = yBase
            val segmentos = 5
            for (s in 0 until segmentos) {
                x += w / segmentos
                val objetivo = yBase + sin(el.fase + s * 1.7f + fila) * h * 0.055f
                camino.lineTo(x, y)
                camino.lineTo(x, objetivo)
                y = objetivo
            }
            trazo.color = conAlfa(primario, 0.13f + 0.05f * el.profundidad)
            trazo.strokeWidth = 1.3f * densidadPx
            canvas.drawPath(camino, trazo)
            val pulso = envolver(t * (0.06f + el.velocidad * 0.03f) + el.x)
            p.style = Paint.Style.FILL
            p.color = conAlfa(secundario, 0.55f)
            canvas.drawCircle(pulso * w, yBase + sin(pulso * 12f) * h * 0.02f,
                2.6f * densidadPx * escalaTamano, p)
        }
        val scan = envolver(t * 0.03f) * h
        trazo.color = conAlfa(primario, 0.22f)
        trazo.strokeWidth = 2f * densidadPx
        canvas.drawLine(0f, scan, w, scan, trazo)
    }

    private fun estrellas(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            val px = envolver(el.x + sin(t * 0.05f + el.fase) * 0.012f) * w
            val py = envolver(el.y + cos(t * 0.04f + el.fase) * 0.012f) * h
            val brillo = 0.70f + 0.30f * sin(t * 0.42f * el.velocidad + el.fase)
            val radio = el.tamano * densidadPx * escalaTamano *
                (if (el.variante == 1) 1.35f else 0.55f + el.profundidad * 0.4f)
            estrella(canvas, px, py, radio, colorElemento(el.color), 0.55f * brillo)
        }
    }

    private fun nevada(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            val px = envolver(
                el.x + sin(t * 0.25f * el.velocidad + el.fase) * 0.045f +
                    direccionX() * t * 0.006f
            ) * w
            val py = envolver(el.y + t * el.velocidad * 0.035f * signoY()) * h
            copo(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                conAlfa(Color.WHITE, 0.30f + 0.55f * el.profundidad),
                el.giro + t * 14f * el.velocidad)
        }
    }

    private fun lluvia(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val viento = direccionX() * 0.12f
        for (el in e.elements) {
            val px = envolver(el.x + t * 0.006f * viento) * w
            val py = envolver(el.y + t * el.velocidad * 0.12f * signoY()) * h
            val largo = el.tamano * densidadPx * escalaTamano
            trazo.color = conAlfa(primario, 0.20f + 0.40f * el.profundidad)
            trazo.strokeWidth = (1f + el.profundidad) * densidadPx * 0.8f
            canvas.drawLine(px, py, px + viento * largo, py + largo, trazo)
        }
    }

    private fun ondas(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val bandas = max(4, e.elements.size)
        for (i in 0 until bandas) {
            val el = e.elements[i % e.elements.size]
            val base = h * (0.25f + i * 0.17f)
            val amplitud = h * (0.025f + 0.02f * el.profundidad)
            camino.reset()
            camino.moveTo(0f, base)
            var x = 0f
            val paso = w / 80f
            while (x <= w) {
                val y = base + sin(x / w * 6.2831855f * (1.1f + el.variedad()) +
                    t * (0.7f + el.velocidad * 0.3f) + el.fase) * amplitud
                camino.lineTo(x, y)
                x += paso
            }
            camino.lineTo(w, h)
            camino.lineTo(0f, h)
            camino.close()
            p.style = Paint.Style.FILL
            p.color = conAlfa(colorElemento(el.color), 0.055f + 0.035f * el.profundidad)
            canvas.drawPath(camino, p)
            camino.reset()
            camino.moveTo(0f, base)
            x = 0f
            while (x <= w) {
                val y = base + sin(x / w * 6.2831855f * (1.1f + el.variedad()) +
                    t * (0.7f + el.velocidad * 0.3f) + el.fase) * amplitud
                camino.lineTo(x, y)
                x += paso
            }
            trazo.color = conAlfa(colorElemento(el.color), 0.18f + 0.20f * el.profundidad)
            trazo.strokeWidth = (1.2f + el.profundidad) * densidadPx
            canvas.drawPath(camino, trazo)
        }
    }

    // ------------------------------------------------------ efectos visuales

    /**
     * Espacio realista: nebulosa tenue, estrellas con temperatura de color y
     * parpadeo intermitente con destellos, planetas con sombreado esférico,
     * terminador y anillos, cometas con doble cola y un satélite que cruza
     * en diagonal de esquina a esquina alternando el sentido.
     */
    private fun espacio(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        p.style = Paint.Style.FILL
        // Nebulosa profunda: velos de gas muy tenues detrás de todo.
        for (el in e.elements) {
            if (el.variante != 3) continue
            val px = el.x * w
            val py = el.y * h
            val radio = min(w, h) * (0.16f + el.profundidad * 0.16f)
            val gas = when (el.color % 3) {
                0 -> 0xFF3949AB.toInt()
                1 -> 0xFF6A1B9A.toInt()
                else -> 0xFF00695C.toInt()
            }
            p.shader = RadialGradient(
                px, py, radio,
                intArrayOf(conAlfa(gas, 0.13f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio, p)
            p.shader = null
        }
        // Estrellas: núcleo, halo y destello en cruz cuando parpadean fuerte.
        for (el in e.elements) {
            if (el.variante != 4) continue
            val px = el.x * w
            val py = envolver(el.y + t * el.velocidad * 0.0025f * signoY()) * h
            // Titileo suave y continuo (sin saltos de alfa que se lean
            // como parpadeo de pantalla): solo la estrella respira.
            val onda = sin(t * (0.38f + el.velocidad * 0.30f) + el.fase)
            val destello = max(0f, onda).let { it * it * it }
            val brillo = 0.52f + 0.20f * onda + 0.28f * destello
            val colorEstrella = when (el.color % 4) {
                0 -> Color.WHITE
                1 -> 0xFFFFE0B2.toInt()
                2 -> 0xFFBBDEFB.toInt()
                else -> 0xFFFFCDD2.toInt()
            }
            estrellaRealista(
                canvas, px, py,
                el.tamano * densidadPx * escalaTamano * (0.42f + 0.30f * el.profundidad),
                colorEstrella, brillo * (0.35f + 0.60f * el.profundidad)
            )
        }
        // Planetas menores repartidos, cada uno de un tipo distinto.
        for (el in e.elements) {
            if (el.variante != 2) continue
            val px = envolver(el.x + t * el.velocidad * 0.0016f) * w
            val py = el.y * h + sin(t * 0.22f + el.fase) * h * 0.008f
            planetaRealista(
                canvas, px, py,
                el.tamano * densidadPx * escalaTamano * 0.34f,
                el.color % 5 + 1, t, el.fase
            )
        }
        // Planeta principal anillado.
        val planeta = e.elements.firstOrNull { it.variante == 1 }
        if (planeta != null) {
            val px = planeta.x * w
            val py = planeta.y * h + sin(t * 0.18f + planeta.fase) * h * 0.010f
            planetaRealista(
                canvas, px, py,
                planeta.tamano * densidadPx * escalaTamano * 0.55f,
                0, t, planeta.fase
            )
        }
        // Cometas periódicos con cola de iones y cola de polvo.
        cometa(canvas, w, h, t, 0.13f, 1f)
        cometa(canvas, w, h, t, 0.58f, -1f)
        // Satélite diagonal de esquina a esquina, alternando sentido.
        satelite(canvas, w, h, t)
    }

    /** Estrella con halo suave, núcleo brillante y puntas de difracción. */
    private fun estrellaRealista(
        canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, alfa: Float
    ) {
        if (r <= 0f || alfa <= 0.01f) return
        p.style = Paint.Style.FILL
        if (r > 1.1f * densidadPx) {
            p.shader = RadialGradient(
                cx, cy, r * 3.2f,
                intArrayOf(conAlfa(color, alfa * 0.55f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r * 3.2f, p)
            p.shader = null
        }
        p.color = conAlfa(color, alfa)
        canvas.drawCircle(cx, cy, r, p)
        p.color = conAlfa(Color.WHITE, alfa * 0.95f)
        canvas.drawCircle(cx, cy, r * 0.45f, p)
        if (alfa > 0.62f) {
            val largo = r * (3.0f + 3.5f * (alfa - 0.62f))
            trazo.strokeWidth = max(0.7f, r * 0.22f)
            for (i in 0 until 4) {
                val f = i / 4f
                trazo.color = conAlfa(color, alfa * (1f - f) * 0.55f)
                val a = largo * f
                val b = largo * (f + 0.25f)
                canvas.drawLine(cx - b, cy, cx - a, cy, trazo)
                canvas.drawLine(cx + a, cy, cx + b, cy, trazo)
                canvas.drawLine(cx, cy - b, cx, cy - a, trazo)
                canvas.drawLine(cx, cy + a, cx, cy + b, trazo)
            }
        }
    }

    /**
     * Planeta esférico: halo atmosférico, superficie según el tipo (gaseoso
     * anillado, rocoso con cráteres, oceánico con continentes y nubes,
     * bandeado con mancha, helado con grietas, nuboso), terminador que
     * oscurece el lado nocturno y luz de borde. Los anillos pasan por detrás
     * en la mitad superior y por delante en la inferior.
     */
    private fun planetaRealista(
        canvas: Canvas, cx: Float, cy: Float, r: Float, tipo: Int, t: Float, fase: Float
    ) {
        if (r <= 2f) return
        val claro: Int
        val base: Int
        val oscuro: Int
        val atmosfera: Int
        when (tipo) {
            1 -> { // Rocoso rojizo.
                claro = 0xFFFFAB91.toInt(); base = 0xFFBF5B36.toInt()
                oscuro = 0xFF4E1F10.toInt(); atmosfera = 0xFFFF8A65.toInt()
            }
            2 -> { // Oceánico con continentes.
                claro = 0xFF90CAF9.toInt(); base = 0xFF1565C0.toInt()
                oscuro = 0xFF06264D.toInt(); atmosfera = 0xFF64B5F6.toInt()
            }
            3 -> { // Gaseoso bandeado.
                claro = 0xFFFFE0B2.toInt(); base = 0xFFC68B4E.toInt()
                oscuro = 0xFF5D3A17.toInt(); atmosfera = 0xFFFFCC80.toInt()
            }
            4 -> { // Helado.
                claro = 0xFFE1F5FE.toInt(); base = 0xFF7FB6C9.toInt()
                oscuro = 0xFF274B5C.toInt(); atmosfera = 0xFFB3E5FC.toInt()
            }
            5 -> { // Nuboso dorado.
                claro = 0xFFFFF3C4.toInt(); base = 0xFFD9A441.toInt()
                oscuro = 0xFF6B4210.toInt(); atmosfera = 0xFFFFE082.toInt()
            }
            else -> { // Gaseoso anillado principal.
                claro = mezclar(0xFFD7CCC8.toInt(), primario, 0.28f)
                base = mezclar(0xFF8D7B68.toInt(), primario, 0.34f)
                oscuro = mezclar(0xFF33261A.toInt(), primario, 0.20f)
                atmosfera = mezclar(0xFFBCAAA4.toInt(), secundario, 0.35f)
            }
        }
        // Halo atmosférico.
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, r * 1.45f,
            intArrayOf(conAlfa(atmosfera, 0.30f), Color.TRANSPARENT),
            floatArrayOf(0.68f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.45f, p)
        p.shader = null
        val anillado = tipo == 0 || tipo == 4
        if (anillado) anilloPlaneta(canvas, cx, cy, r, atmosfera, false)
        // Esfera con luz desde arriba a la izquierda.
        p.shader = RadialGradient(
            cx - r * 0.38f, cy - r * 0.42f, r * 1.95f,
            intArrayOf(
                conAlfa(claro, 0.96f), conAlfa(base, 0.96f),
                conAlfa(oscuro, 0.97f)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, p)
        p.shader = null
        // Detalles de superficie recortados al disco.
        canvas.withSave {
            camino.reset()
            camino.addCircle(cx, cy, r, Path.Direction.CW)
            canvas.clipPath(camino)
            val deriva = sin(t * 0.05f + fase) * r * 0.16f
            when (tipo) {
                0, 3, 5 -> {
                    // Bandas horizontales onduladas que se desplazan despacio.
                    for (i in 0 until 7) {
                        val by = cy - r + (i + 0.5f) * (2f * r / 7f)
                        val tono = if (i % 2 == 0) claro else oscuro
                        p.color = conAlfa(tono, if (tipo == 5) 0.20f else 0.30f)
                        camino.reset()
                        camino.moveTo(cx - r, by)
                        var x = cx - r
                        while (x <= cx + r) {
                            camino.lineTo(
                                x,
                                by + sin((x - cx) / r * 3.1f + t * 0.25f + i * 1.7f) * r * 0.045f
                            )
                            x += r / 6f
                        }
                        camino.lineTo(cx + r, by + r * 0.30f)
                        camino.lineTo(cx - r, by + r * 0.30f)
                        camino.close()
                        canvas.drawPath(camino, p)
                    }
                    if (tipo == 3) {
                        // Gran mancha tormentosa.
                        p.color = conAlfa(0xFFC63D1E.toInt(), 0.75f)
                        rect.set(
                            cx + deriva - r * 0.10f, cy + r * 0.16f,
                            cx + deriva + r * 0.42f, cy + r * 0.44f
                        )
                        canvas.drawOval(rect, p)
                        p.color = conAlfa(0xFFFF8A65.toInt(), 0.55f)
                        rect.set(
                            cx + deriva + r * 0.02f, cy + r * 0.23f,
                            cx + deriva + r * 0.32f, cy + r * 0.37f
                        )
                        canvas.drawOval(rect, p)
                    }
                }
                1 -> {
                    // Llanuras oscuras, cráteres con sombra y casquete polar.
                    p.color = conAlfa(oscuro, 0.38f)
                    for (i in 0 until 5) {
                        val bx = cx + sin(fase + i * 2.39f) * r * 0.62f + deriva
                        val by = cy + cos(fase * 1.3f + i * 1.71f) * r * 0.55f
                        canvas.drawCircle(bx, by, r * (0.16f + 0.05f * (i % 3)), p)
                    }
                    for (i in 0 until 7) {
                        val bx = cx + sin(fase * 2.1f + i * 1.93f) * r * 0.72f
                        val by = cy + cos(fase + i * 2.57f) * r * 0.68f
                        val cr = r * (0.05f + 0.035f * (i % 3))
                        p.color = conAlfa(oscuro, 0.55f)
                        canvas.drawCircle(bx + cr * 0.35f, by + cr * 0.35f, cr, p)
                        p.color = conAlfa(claro, 0.40f)
                        canvas.drawCircle(bx - cr * 0.25f, by - cr * 0.25f, cr * 0.8f, p)
                    }
                    p.color = conAlfa(Color.WHITE, 0.80f)
                    rect.set(cx - r * 0.42f, cy - r * 1.02f, cx + r * 0.42f, cy - r * 0.72f)
                    canvas.drawOval(rect, p)
                }
                2 -> {
                    // Continentes y nubes en espiral.
                    for (i in 0 until 6) {
                        val bx = cx + sin(fase + i * 2.17f) * r * 0.60f + deriva
                        val by = cy + cos(fase * 1.7f + i * 1.53f) * r * 0.58f
                        p.color = conAlfa(
                            if (i % 2 == 0) 0xFF2E7D32.toInt() else 0xFF9E9D24.toInt(),
                            0.78f
                        )
                        canvas.drawCircle(bx, by, r * 0.24f, p)
                        canvas.drawCircle(bx + r * 0.16f, by + r * 0.08f, r * 0.16f, p)
                        canvas.drawCircle(bx - r * 0.12f, by + r * 0.13f, r * 0.13f, p)
                    }
                    trazo.color = conAlfa(Color.WHITE, 0.55f)
                    trazo.strokeWidth = max(1f, r * 0.09f)
                    for (i in 0 until 5) {
                        val by = cy - r * 0.7f + i * r * 0.34f
                        camino.reset()
                        camino.moveTo(cx - r * 0.85f, by)
                        camino.quadTo(
                            cx + deriva, by - r * 0.16f,
                            cx + r * 0.85f, by + sin(t * 0.3f + i) * r * 0.05f
                        )
                        canvas.drawPath(camino, trazo)
                    }
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(Color.WHITE, 0.85f)
                    rect.set(cx - r * 0.45f, cy - r * 1.04f, cx + r * 0.45f, cy - r * 0.74f)
                    canvas.drawOval(rect, p)
                }
                else -> {
                    // Grietas y placas de hielo.
                    trazo.color = conAlfa(Color.WHITE, 0.55f)
                    trazo.strokeWidth = max(0.8f, r * 0.035f)
                    for (i in 0 until 6) {
                        val y0 = cy - r * 0.75f + i * r * 0.30f
                        camino.reset()
                        camino.moveTo(cx - r * 0.9f, y0)
                        camino.lineTo(cx - r * 0.3f + deriva, y0 + r * 0.10f)
                        camino.lineTo(cx + r * 0.25f, y0 - r * 0.06f)
                        camino.lineTo(cx + r * 0.9f, y0 + r * 0.08f)
                        canvas.drawPath(camino, trazo)
                    }
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFF4FC3F7.toInt(), 0.30f)
                    for (i in 0 until 4) {
                        canvas.drawCircle(
                            cx + sin(fase + i * 2.8f) * r * 0.55f,
                            cy + cos(fase + i * 2.1f) * r * 0.55f,
                            r * 0.20f, p
                        )
                    }
                }
            }
            // Terminador: el lado nocturno cae en sombra suave.
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(
                cx - r * 0.25f, cy - r * 0.35f, cx + r * 1.05f, cy + r * 0.55f,
                intArrayOf(
                    Color.TRANSPARENT,
                    conAlfa(Color.BLACK, 0.28f),
                    conAlfa(Color.BLACK, 0.78f)
                ),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(cx - r, cy - r, cx + r, cy + r, p)
            p.shader = null
        }
        // Luz de borde atmosférica en el lado iluminado.
        trazo.color = conAlfa(atmosfera, 0.65f)
        trazo.strokeWidth = max(1f, r * 0.045f)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(rect, 150f, 150f, false, trazo)
        if (anillado) anilloPlaneta(canvas, cx, cy, r, atmosfera, true)
    }

    /** Anillos con varias bandas; mitad trasera o delantera según [frente]. */
    private fun anilloPlaneta(
        canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, frente: Boolean
    ) {
        canvas.withRotation(-14f, cx, cy) {
            for (i in 0 until 4) {
                val rx = r * (1.38f + i * 0.17f)
                val ry = rx * 0.30f
                trazo.color = conAlfa(
                    if (i % 2 == 0) color else Color.WHITE,
                    if (frente) 0.52f - i * 0.09f else 0.34f - i * 0.06f
                )
                trazo.strokeWidth = max(1f, r * (0.085f - i * 0.014f))
                rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
                if (frente) canvas.drawArc(rect, 4f, 172f, false, trazo)
                else canvas.drawArc(rect, 184f, 172f, false, trazo)
            }
        }
    }

    /** Cometa con cabeza brillante, cola de iones recta y cola de polvo curva. */
    private fun cometa(
        canvas: Canvas, w: Float, h: Float, t: Float, desfase: Float, sentido: Float
    ) {
        val ciclo = envolver(t / 17f + desfase)
        if (ciclo > 0.40f) return
        val avance = ciclo / 0.40f
        val hx = if (sentido > 0f) w * (-0.06f + avance * 1.12f)
        else w * (1.06f - avance * 1.12f)
        val hy = h * (0.08f + avance * 0.42f)
        val dirX = sentido
        val dirY = 0.42f * h / max(w, 1f)
        val norma = max(0.001f, kotlin.math.sqrt(dirX * dirX + dirY * dirY))
        val ux = dirX / norma
        val uy = dirY / norma
        val aparicion = sin(avance * Math.PI).toFloat().coerceIn(0f, 1f)
        val largo = min(w, h) * 0.42f * escalaTamano
        // Cola de polvo: curva cálida y ancha.
        for (i in 0 until 22) {
            val f = i / 22f
            val curva = f * f * largo * 0.16f
            val tx = hx - ux * largo * f - uy * curva
            val ty = hy - uy * largo * f + ux * curva
            p.style = Paint.Style.FILL
            p.color = conAlfa(0xFFFFE0B2.toInt(), aparicion * (1f - f) * 0.20f)
            canvas.drawCircle(tx, ty, (1f + f * 9f) * densidadPx * 0.55f, p)
        }
        // Cola de iones: recta, azulada y fina.
        trazo.strokeWidth = 1.6f * densidadPx
        for (i in 0 until 16) {
            val f = i / 16f
            val f2 = (i + 1) / 16f
            trazo.color = conAlfa(0xFF82B1FF.toInt(), aparicion * (1f - f) * 0.60f)
            canvas.drawLine(
                hx - ux * largo * 1.15f * f, hy - uy * largo * 1.15f * f,
                hx - ux * largo * 1.15f * f2, hy - uy * largo * 1.15f * f2,
                trazo
            )
        }
        // Coma y núcleo.
        p.style = Paint.Style.FILL
        val coma = 13f * densidadPx * escalaTamano
        p.shader = RadialGradient(
            hx, hy, coma,
            intArrayOf(
                conAlfa(Color.WHITE, aparicion * 0.95f),
                conAlfa(0xFF90CAF9.toInt(), aparicion * 0.45f),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(hx, hy, coma, p)
        p.shader = null
        p.color = conAlfa(Color.WHITE, aparicion)
        canvas.drawCircle(hx, hy, 2.4f * densidadPx, p)
    }

    /**
     * Satélite que de vez en cuando cruza por el medio en diagonal, de una
     * esquina a la esquina superior contraria, alternando el sentido en cada
     * pasada: derecha→superior izquierda, izquierda→superior derecha, …
     */
    private fun satelite(canvas: Canvas, w: Float, h: Float, t: Float) {
        val periodo = 34f
        val cicloTotal = t / periodo
        val pasada = floor(cicloTotal.toDouble()).toLong()
        val ciclo = (cicloTotal - pasada).toFloat()
        if (ciclo > 0.42f) return
        val avance = ciclo / 0.42f
        val desdeDerecha = pasada % 2L == 0L
        val x0 = if (desdeDerecha) w * 1.10f else -w * 0.10f
        val x1 = if (desdeDerecha) -w * 0.10f else w * 1.10f
        val y0 = h * 0.80f
        val y1 = h * 0.06f
        val cx = x0 + (x1 - x0) * avance
        val cy = y0 + (y1 - y0) * avance + sin(avance * Math.PI * 2).toFloat() * h * 0.012f
        val angulo = Math.toDegrees(
            atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
        ).toFloat()
        val s = min(w, h) * 0.052f * escalaTamano
        canvas.withTranslation(cx, cy) {
            canvas.withRotation(angulo) {
                // Paneles solares azules con celdas.
                for (lado in intArrayOf(-1, 1)) {
                    val px0 = if (lado < 0) -s * 2.55f else s * 0.62f
                    val px1 = if (lado < 0) -s * 0.62f else s * 2.55f
                    p.style = Paint.Style.FILL
                    p.shader = LinearGradient(
                        px0, -s * 0.52f, px1, s * 0.52f,
                        intArrayOf(
                            conAlfa(0xFF1565C0.toInt(), 0.92f),
                            conAlfa(0xFF42A5F5.toInt(), 0.92f),
                            conAlfa(0xFF0D2E5C.toInt(), 0.92f)
                        ),
                        null, Shader.TileMode.CLAMP
                    )
                    rect.set(px0, -s * 0.52f, px1, s * 0.52f)
                    canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, p)
                    p.shader = null
                    trazo.color = conAlfa(0xFFBBDEFB.toInt(), 0.55f)
                    trazo.strokeWidth = max(0.7f, s * 0.035f)
                    for (i in 1 until 4) {
                        val gx = px0 + (px1 - px0) * i / 4f
                        canvas.drawLine(gx, -s * 0.52f, gx, s * 0.52f, trazo)
                    }
                    canvas.drawLine(px0, 0f, px1, 0f, trazo)
                    rect.set(px0, -s * 0.52f, px1, s * 0.52f)
                    trazo.color = conAlfa(0xFFCFD8DC.toInt(), 0.80f)
                    canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, trazo)
                }
                // Brazos hacia los paneles.
                trazo.color = conAlfa(0xFFB0BEC5.toInt(), 0.90f)
                trazo.strokeWidth = max(1f, s * 0.10f)
                canvas.drawLine(-s * 0.62f, 0f, -s * 0.30f, 0f, trazo)
                canvas.drawLine(s * 0.30f, 0f, s * 0.62f, 0f, trazo)
                // Cuerpo metálico con sección dorada.
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(
                    -s * 0.42f, -s * 0.55f, s * 0.42f, s * 0.55f,
                    intArrayOf(
                        conAlfa(0xFFECEFF1.toInt(), 0.97f),
                        conAlfa(0xFF90A4AE.toInt(), 0.97f),
                        conAlfa(0xFF455A64.toInt(), 0.97f)
                    ),
                    null, Shader.TileMode.CLAMP
                )
                rect.set(-s * 0.42f, -s * 0.55f, s * 0.42f, s * 0.55f)
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, p)
                p.shader = null
                p.color = conAlfa(0xFFFFB300.toInt(), 0.88f)
                rect.set(-s * 0.42f, s * 0.08f, s * 0.42f, s * 0.55f)
                canvas.drawRoundRect(rect, s * 0.14f, s * 0.14f, p)
                trazo.color = conAlfa(0xFF37474F.toInt(), 0.65f)
                trazo.strokeWidth = max(0.7f, s * 0.04f)
                rect.set(-s * 0.42f, -s * 0.55f, s * 0.42f, s * 0.55f)
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, trazo)
                // Antena parabólica y mástil.
                trazo.color = conAlfa(0xFFECEFF1.toInt(), 0.90f)
                trazo.strokeWidth = max(1f, s * 0.07f)
                canvas.drawLine(0f, -s * 0.55f, 0f, -s * 0.95f, trazo)
                rect.set(-s * 0.34f, -s * 1.28f, s * 0.34f, -s * 0.72f)
                canvas.drawArc(rect, 25f, 130f, false, trazo)
                p.style = Paint.Style.FILL
                p.color = conAlfa(Color.WHITE, 0.95f)
                canvas.drawCircle(0f, -s * 0.98f, s * 0.07f, p)
                // Baliza roja parpadeante con halo.
                val baliza = max(0f, sin(t * 5.2f)).let { it * it }
                if (baliza > 0.04f) {
                    p.shader = RadialGradient(
                        s * 0.42f, -s * 0.55f, s * 0.55f,
                        intArrayOf(conAlfa(0xFFFF1744.toInt(), baliza * 0.85f), Color.TRANSPARENT),
                        null, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(s * 0.42f, -s * 0.55f, s * 0.55f, p)
                    p.shader = null
                    p.color = conAlfa(0xFFFF1744.toInt(), baliza)
                    canvas.drawCircle(s * 0.42f, -s * 0.55f, s * 0.09f, p)
                }
            }
        }
    }

    /**
     * Cyberpunk realista: ciudad nocturna con edificios y ventanas que se
     * encienden, letreros de neón, calle mojada con reflejos, lluvia fina y
     * un vehículo volador ocasional, bajo un sol con neblina.
     */
    /**
     * Cyberpunk futurista realista: rascacielos de formas variadas
     * (torres afiladas, escalonadas, con cupula y agujas) en tres
     * capas, ventanales y franjas de luz estables, neon multicolor
     * con resplandor, hologramas, varias naves voladoras cruzando
     * con luces y estelas, reflejos en calle mojada y neblina
     * luminosa. Nada simple y sin parpadeo de pantalla: las ventanas
     * no se encienden/apagan con el tiempo.
     */
    private fun cyberpunk(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val horizonte = h * 0.74f
        val neon = intArrayOf(
            0xFF00E5FF.toInt(), 0xFFFF2E9A.toInt(), 0xFFFFEA00.toInt(),
            0xFF00FF9D.toInt(), 0xFFB388FF.toInt(), 0xFFFF6D00.toInt()
        )
        // Luna/planeta gigante con anillo tras las torres.
        val lunaX = w * 0.72f
        val lunaY = h * 0.20f
        val lunaR = min(w, h) * 0.16f
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            lunaX, lunaY, lunaR * 2.4f,
            intArrayOf(conAlfa(neon[0], 0.20f), conAlfa(neon[1], 0.07f), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(lunaX, lunaY, lunaR * 2.4f, p)
        p.shader = RadialGradient(
            lunaX - lunaR * 0.35f, lunaY - lunaR * 0.35f, lunaR * 1.25f,
            intArrayOf(
                conAlfa(0xFFE8F6FF.toInt(), 0.92f),
                conAlfa(0xFF8FA8C8.toInt(), 0.88f),
                conAlfa(0xFF2A3550.toInt(), 0.92f)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(lunaX, lunaY, lunaR, p)
        p.shader = null
        // Anillo inclinado.
        canvas.withRotation(-14f, lunaX, lunaY) {
            trazo.color = conAlfa(neon[0], 0.35f)
            trazo.strokeWidth = 5f * densidadPx
            rect.set(lunaX - lunaR * 1.7f, lunaY - lunaR * 0.34f,
                lunaX + lunaR * 1.7f, lunaY + lunaR * 0.34f)
            canvas.drawArc(rect, 8f, 164f, false, trazo)
            trazo.color = conAlfa(neon[1], 0.45f)
            trazo.strokeWidth = 1.8f * densidadPx
            canvas.drawArc(rect, 8f, 164f, false, trazo)
        }

        // Estrellas tenues sobre la ciudad (titileo suave y estrecho).
        for (el in e.elements) {
            if (el.variante != 0) continue
            val px = el.x * w
            val py = el.y * horizonte * 0.72f
            val titileo = 0.88f + 0.12f * sin(t * 0.5f + el.fase)
            p.style = Paint.Style.FILL
            p.color = conAlfa(Color.WHITE, 0.30f * el.profundidad * titileo)
            canvas.drawCircle(px, py, el.tamano * 0.32f * densidadPx, p)
        }

        // Tres capas de rascacielos futuristas.
        for (capa in 0 until 3) {
            for (el in e.elements) {
                if (el.variante != 2) continue
                if (el.color % 3 != capa) continue
                val escalaCapa = 0.55f + capa * 0.34f
                val bw = el.tamano * densidadPx * escalaTamano * escalaCapa * 1.15f
                val bh = el.tamano * densidadPx * escalaTamano *
                    (1.6f + el.profundidad * 2.6f) * escalaCapa
                val bx = el.x * w - bw / 2f
                val base = horizonte + capa * h * 0.045f
                val cima = base - bh
                val colorNeon = neon[(el.color + capa) % neon.size]
                val cuerpo = mezclar(paleta.card, Color.BLACK, 0.38f + capa * 0.20f)
                // Silueta segun forma: afilada, escalonada, cupula, aguja.
                camino.reset()
                when (el.color % 4) {
                    0 -> { // torre afilada
                        camino.moveTo(bx, base)
                        camino.lineTo(bx + bw * 0.16f, cima + bh * 0.10f)
                        camino.lineTo(bx + bw * 0.50f, cima)
                        camino.lineTo(bx + bw * 0.84f, cima + bh * 0.10f)
                        camino.lineTo(bx + bw, base)
                    }
                    1 -> { // escalonada
                        camino.moveTo(bx, base)
                        camino.lineTo(bx, cima + bh * 0.34f)
                        camino.lineTo(bx + bw * 0.22f, cima + bh * 0.34f)
                        camino.lineTo(bx + bw * 0.22f, cima + bh * 0.16f)
                        camino.lineTo(bx + bw * 0.40f, cima + bh * 0.16f)
                        camino.lineTo(bx + bw * 0.40f, cima)
                        camino.lineTo(bx + bw * 0.62f, cima)
                        camino.lineTo(bx + bw * 0.62f, cima + bh * 0.16f)
                        camino.lineTo(bx + bw * 0.80f, cima + bh * 0.16f)
                        camino.lineTo(bx + bw * 0.80f, cima + bh * 0.34f)
                        camino.lineTo(bx + bw, cima + bh * 0.34f)
                        camino.lineTo(bx + bw, base)
                    }
                    2 -> { // cupula
                        camino.moveTo(bx, base)
                        camino.lineTo(bx, cima + bh * 0.14f)
                        camino.quadTo(
                            bx + bw / 2f, cima - bh * 0.10f,
                            bx + bw, cima + bh * 0.14f
                        )
                        camino.lineTo(bx + bw, base)
                    }
                    else -> { // aguja central
                        camino.moveTo(bx, base)
                        camino.lineTo(bx + bw * 0.08f, cima + bh * 0.18f)
                        camino.lineTo(bx + bw * 0.44f, cima + bh * 0.18f)
                        camino.lineTo(bx + bw * 0.50f, cima - bh * 0.06f)
                        camino.lineTo(bx + bw * 0.56f, cima + bh * 0.18f)
                        camino.lineTo(bx + bw * 0.92f, cima + bh * 0.18f)
                        camino.lineTo(bx + bw, base)
                    }
                }
                camino.close()
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(
                    bx, cima, bx + bw, base,
                    intArrayOf(
                        conAlfa(mezclar(cuerpo, colorNeon, 0.16f), 0.92f),
                        conAlfa(cuerpo, 0.95f)
                    ),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawPath(camino, p)
                p.shader = null
                // Contorno de neon en los bordes (resplandor + linea).
                trazo.color = conAlfa(colorNeon, 0.16f + capa * 0.07f)
                trazo.strokeWidth = 4.5f * densidadPx
                canvas.drawPath(camino, trazo)
                trazo.color = conAlfa(colorNeon, 0.38f + capa * 0.16f)
                trazo.strokeWidth = 1.2f * densidadPx
                canvas.drawPath(camino, trazo)
                // Ventanales estables (sin encendido temporal).
                val cols = max(2, (bw / (8f * densidadPx)).toInt())
                val filas = max(3, (bh / (13f * densidadPx)).toInt())
                p.style = Paint.Style.FILL
                for (cxI in 0 until cols) {
                    for (fyI in 0 until filas) {
                        val semilla = sin(
                            (el.fase * 57f + cxI * 12.9898f + fyI * 78.233f).toDouble()
                        ).toFloat()
                        if (semilla < 0.18f) continue
                        val colorVentana = when {
                            semilla > 0.86f -> colorNeon
                            semilla > 0.62f -> 0xFFFFE082.toInt()
                            else -> 0xFFB3E5FC.toInt()
                        }
                        p.color = conAlfa(
                            colorVentana,
                            (0.30f + 0.42f * capa / 2f) * (0.55f + 0.45f * abs(semilla))
                        )
                        val vx = bx + bw * (cxI + 0.5f) / cols
                        val vy = cima + bh * (fyI + 0.5f) / filas
                        canvas.drawRect(
                            vx - 1.7f * densidadPx, vy - 2.6f * densidadPx,
                            vx + 1.7f * densidadPx, vy + 2.6f * densidadPx, p
                        )
                    }
                }
                // Franjas horizontales de luz.
                for (franja in 0 until 3) {
                    val fy = cima + bh * (0.24f + franja * 0.26f)
                    trazo.color = conAlfa(colorNeon, 0.20f)
                    trazo.strokeWidth = 4f * densidadPx
                    canvas.drawLine(bx + bw * 0.10f, fy, bx + bw * 0.90f, fy, trazo)
                    trazo.color = conAlfa(colorNeon, 0.62f)
                    trazo.strokeWidth = 1.3f * densidadPx
                    canvas.drawLine(bx + bw * 0.10f, fy, bx + bw * 0.90f, fy, trazo)
                }
                // Letrero vertical de neon con reflejo en la calle.
                if (capa == 2) {
                    val nx = bx + bw * 0.84f
                    trazo.color = conAlfa(colorNeon, 0.26f)
                    trazo.strokeWidth = 6f * densidadPx
                    canvas.drawLine(nx, cima + bh * 0.12f, nx, cima + bh * 0.62f, trazo)
                    trazo.color = conAlfa(mezclar(colorNeon, Color.WHITE, 0.45f), 0.90f)
                    trazo.strokeWidth = 1.9f * densidadPx
                    canvas.drawLine(nx, cima + bh * 0.12f, nx, cima + bh * 0.62f, trazo)
                    for (i in 0 until 6) {
                        val ry = base + (i + 0.5f) * (h - base) / 6f
                        val temblor = sin(t * 1.6f + i * 1.9f + el.fase) * 2.4f * densidadPx
                        trazo.color = conAlfa(colorNeon, 0.30f - i * 0.04f)
                        trazo.strokeWidth = 2.6f * densidadPx
                        canvas.drawLine(
                            nx - 5f * densidadPx + temblor, ry,
                            nx + 5f * densidadPx + temblor, ry, trazo
                        )
                    }
                }
                // Holograma sobre algunas torres cercanas.
                if (capa == 2 && el.color % 2 == 0) {
                    val hx = bx + bw / 2f
                    val hy = cima - bh * 0.10f
                    val hr = bw * 0.34f
                    trazo.color = conAlfa(colorNeon, 0.20f)
                    trazo.strokeWidth = 4f * densidadPx
                    canvas.drawCircle(hx, hy, hr, trazo)
                    trazo.color = conAlfa(colorNeon, 0.65f)
                    trazo.strokeWidth = 1.4f * densidadPx
                    canvas.drawCircle(hx, hy, hr, trazo)
                    val barrido = envolver(t * 0.05f + el.x) * 360f
                    canvas.drawArc(
                        hx - hr, hy - hr, hx + hr, hy + hr,
                        barrido, 70f, false, trazo
                    )
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(colorNeon, 0.10f)
                    canvas.drawCircle(hx, hy, hr, p)
                }
                // Baliza de aguja (pulso pequeno y suave, no parpadeo).
                if (bh > h * 0.34f) {
                    val pulso = 0.55f + 0.45f * sin(t * 1.1f + el.fase)
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFF1744.toInt(), 0.75f * pulso)
                    canvas.drawCircle(
                        bx + bw / 2f, cima - 3f * densidadPx,
                        2.1f * densidadPx, p
                    )
                }
            }
        }

        // Calle mojada con reflejos y rejilla en perspectiva.
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            0f, horizonte, 0f, h,
            intArrayOf(
                conAlfa(mezclar(paleta.bg, neon[1], 0.22f), 0.55f),
                conAlfa(Color.BLACK, 0.42f)
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, horizonte, w, h, p)
        p.shader = null
        trazo.strokeWidth = 1.1f * densidadPx
        for (i in 0..14) {
            val x = w * i / 14f
            trazo.color = conAlfa(neon[0], 0.14f)
            canvas.drawLine(w / 2f, horizonte, x, h, trazo)
        }
        val avance = envolver(t * 0.07f)
        for (i in 0 until 9) {
            val f = (i + avance) / 9f
            val y = horizonte + (h - horizonte) * f * f
            trazo.color = conAlfa(neon[1], 0.06f + 0.16f * f)
            canvas.drawLine(0f, y, w, y, trazo)
        }

        // Neblina luminosa baja, deriva lenta sin oscilacion de alfa.
        for (i in 0 until 3) {
            val ny = h * (0.60f + i * 0.11f)
            val nx = envolver(0.5f + sin(t * 0.016f + i * 2.1f) * 0.16f) * w
            p.shader = RadialGradient(
                nx, ny, w * 0.55f,
                intArrayOf(conAlfa(neon[i % neon.size], 0.07f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(nx, ny, w * 0.55f, p)
            p.shader = null
        }

        // Naves voladoras futuristas cruzando en ambos sentidos.
        for (nave in 0 until 5) {
            val direccionNave = if (nave % 2 == 0) 1f else -1f
            val velocidad = 0.020f + nave * 0.006f
            val ciclo = envolver(t * velocidad + nave * 0.23f)
            val nx = if (direccionNave > 0f) {
                w * (-0.14f + ciclo * 1.28f)
            } else {
                w * (1.14f - ciclo * 1.28f)
            }
            val ny = h * (0.10f + nave * 0.085f) +
                sin(t * 0.7f + nave * 1.7f) * h * 0.008f
            val escalaNave = (0.65f + nave * 0.16f) * densidadPx * escalaTamano
            val colorNave = neon[nave % neon.size]
            naveFuturista(canvas, nx, ny, escalaNave, direccionNave, colorNave, t + nave)
        }

        // Lluvia fina inclinada.
        trazo.strokeWidth = 1f * densidadPx
        for (el in e.elements) {
            if (el.variante != 1 && el.variante != 3) continue
            val px = envolver(el.x + t * el.velocidad * 0.008f) * w
            val py = envolver(el.y + t * el.velocidad * 0.13f) * h
            trazo.color = conAlfa(
                if (el.variante == 1) neon[0] else neon[1],
                0.10f + 0.20f * el.profundidad
            )
            canvas.drawLine(
                px, py,
                px - 3f * densidadPx, py + 10f * densidadPx * el.profundidad,
                trazo
            )
        }
    }

    /** Nave voladora futurista: casco, cupula, alas, motores y estela. */
    private fun naveFuturista(
        canvas: Canvas, cx: Float, cy: Float, escala: Float,
        direccionNave: Float, color: Int, t: Float
    ) {
        val largo = 34f * escala
        val alto = 9f * escala
        // Estela de luz tras los motores.
        for (i in 0 until 12) {
            val f = i / 12f
            trazo.color = conAlfa(color, (1f - f) * 0.42f)
            trazo.strokeWidth = (3.2f - f * 2.2f) * escala
            val x0 = cx - direccionNave * (largo * 0.52f + i * 7f * escala)
            val x1 = cx - direccionNave * (largo * 0.52f + (i + 1) * 7f * escala)
            canvas.drawLine(x0, cy + alto * 0.18f, x1, cy + alto * 0.18f, trazo)
        }
        // Alas traseras.
        camino.reset()
        camino.moveTo(cx - direccionNave * largo * 0.10f, cy)
        camino.lineTo(cx - direccionNave * largo * 0.46f, cy - alto * 1.15f)
        camino.lineTo(cx - direccionNave * largo * 0.30f, cy + alto * 0.10f)
        camino.close()
        p.style = Paint.Style.FILL
        p.color = conAlfa(mezclar(0xFF263238.toInt(), color, 0.35f), 0.95f)
        canvas.drawPath(camino, p)
        camino.reset()
        camino.moveTo(cx - direccionNave * largo * 0.10f, cy + alto * 0.30f)
        camino.lineTo(cx - direccionNave * largo * 0.44f, cy + alto * 1.25f)
        camino.lineTo(cx - direccionNave * largo * 0.28f, cy + alto * 0.42f)
        camino.close()
        canvas.drawPath(camino, p)
        // Casco afilado con degradado metalico.
        camino.reset()
        camino.moveTo(cx + direccionNave * largo * 0.62f, cy)
        camino.quadTo(
            cx + direccionNave * largo * 0.18f, cy - alto * 0.72f,
            cx - direccionNave * largo * 0.42f, cy - alto * 0.38f
        )
        camino.lineTo(cx - direccionNave * largo * 0.52f, cy + alto * 0.30f)
        camino.quadTo(
            cx, cy + alto * 0.78f,
            cx + direccionNave * largo * 0.62f, cy
        )
        camino.close()
        p.shader = LinearGradient(
            cx, cy - alto, cx, cy + alto,
            intArrayOf(
                conAlfa(0xFFECEFF1.toInt(), 0.97f),
                conAlfa(mezclar(0xFF546E7A.toInt(), color, 0.30f), 0.97f),
                conAlfa(0xFF102027.toInt(), 0.97f)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawPath(camino, p)
        p.shader = null
        trazo.color = conAlfa(color, 0.75f)
        trazo.strokeWidth = 1.2f * escala
        canvas.drawPath(camino, trazo)
        // Cupula luminosa.
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx + direccionNave * largo * 0.16f, cy - alto * 0.34f, alto * 0.85f,
            intArrayOf(
                conAlfa(Color.WHITE, 0.95f),
                conAlfa(color, 0.75f),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(
            cx + direccionNave * largo * 0.16f, cy - alto * 0.30f,
            alto * 0.62f, p
        )
        p.shader = null
        // Franja de luz del casco y motores.
        trazo.color = conAlfa(color, 0.90f)
        trazo.strokeWidth = 1.7f * escala
        canvas.drawLine(
            cx - direccionNave * largo * 0.40f, cy + alto * 0.22f,
            cx + direccionNave * largo * 0.42f, cy + alto * 0.10f, trazo
        )
        val pulsoMotor = 0.80f + 0.20f * sin(t * 2.2f)
        p.color = conAlfa(mezclar(color, Color.WHITE, 0.55f), 0.95f * pulsoMotor)
        canvas.drawCircle(
            cx - direccionNave * largo * 0.52f, cy + alto * 0.18f,
            2.6f * escala, p
        )
        p.color = conAlfa(0xFFFF1744.toInt(), 0.85f)
        canvas.drawCircle(
            cx - direccionNave * largo * 0.44f, cy - alto * 1.08f,
            1.5f * escala, p
        )
        p.color = conAlfa(0xFF00FF9D.toInt(), 0.85f)
        canvas.drawCircle(
            cx - direccionNave * largo * 0.42f, cy + alto * 1.18f,
            1.5f * escala, p
        )
    }

    /**
     * Fuego realista: leños con brasas, llamas en capas (rojo, naranja,
     * amarillo y núcleo casi blanco) con turbulencia, humo que asciende y
     * ascuas con halo que suben mecidas por el calor.
     */
    private fun fuego(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val pulso = 0.82f + 0.18f * sin(t * 1.9f) + 0.06f * sin(t * 4.7f)
        // Resplandor general del fuego.
        for (i in 0 until 3) {
            val cx = w * (0.20f + i * 0.30f)
            val radio = min(w, h) * (0.30f + i * 0.05f)
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                cx, h * 1.04f, radio * pulso,
                intArrayOf(
                    conAlfa(0xFFFF6D00.toInt(), 0.30f),
                    conAlfa(0xFFBF360C.toInt(), 0.10f),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, h * 1.04f, radio, p)
            p.shader = null
        }
        // Humo: volutas grises que suben, crecen y se desvanecen.
        for (i in 0 until 12) {
            val ciclo = envolver(t * 0.045f + i / 12f)
            val hx = w * (0.14f + (i % 5) * 0.18f) +
                sin(t * 0.5f + i * 1.7f + ciclo * 5f) * w * 0.035f
            val hy = h * (0.86f - ciclo * 0.72f)
            val radio = min(w, h) * (0.035f + ciclo * 0.11f)
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                hx, hy, radio,
                intArrayOf(
                    conAlfa(0xFF9E9E9E.toInt(), (1f - ciclo) * 0.16f),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(hx, hy, radio, p)
            p.shader = null
        }
        // Llamas en capas con turbulencia.
        val lenguas = 16
        for (i in 0 until lenguas) {
            val baseX = w * (i + 0.5f) / lenguas
            val semilla = i * 1.618f
            val alto = h * (0.13f + 0.07f * abs(sin(semilla)) +
                0.035f * sin(t * 2.3f + semilla * 3f) +
                0.018f * sin(t * 5.1f + semilla * 7f)) * pulso
            val ancho = w / lenguas * 0.95f
            val inclinacion = sin(t * 1.7f + semilla * 2f) * ancho * 0.45f +
                direccionX() * ancho * 0.5f
            llamaRealista(
                canvas, baseX, h * 1.01f, ancho, alto, inclinacion,
                mezclar(0xFFD84315.toInt(), primario, 0.18f), 0.42f
            )
            llamaRealista(
                canvas, baseX, h * 1.01f, ancho * 0.68f, alto * 0.78f,
                inclinacion * 0.8f, 0xFFFF6D00.toInt(), 0.55f
            )
            llamaRealista(
                canvas, baseX, h * 1.01f, ancho * 0.42f, alto * 0.55f,
                inclinacion * 0.6f, 0xFFFFB300.toInt(), 0.70f
            )
            llamaRealista(
                canvas, baseX, h * 1.01f, ancho * 0.20f, alto * 0.34f,
                inclinacion * 0.4f, 0xFFFFF8E1.toInt(), 0.85f
            )
        }
        // Leños oscuros con grietas de brasa palpitantes.
        for (i in 0 until 5) {
            val lx = w * (0.08f + i * 0.21f)
            val ly = h * (0.975f - (i % 2) * 0.018f)
            val largo = w * 0.24f
            val grueso = h * 0.030f
            canvas.withRotation(if (i % 2 == 0) -7f else 6f, lx + largo / 2f, ly) {
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(
                    lx, ly - grueso / 2f, lx, ly + grueso / 2f,
                    intArrayOf(
                        conAlfa(0xFF4E342E.toInt(), 0.95f),
                        conAlfa(0xFF1B100B.toInt(), 0.97f)
                    ),
                    null, Shader.TileMode.CLAMP
                )
                rect.set(lx, ly - grueso / 2f, lx + largo, ly + grueso / 2f)
                canvas.drawRoundRect(rect, grueso / 2f, grueso / 2f, p)
                p.shader = null
                trazo.strokeWidth = max(1f, grueso * 0.10f)
                for (g in 0 until 4) {
                    val gx = lx + largo * (0.18f + g * 0.22f)
                    trazo.color = conAlfa(
                        0xFFFF6D00.toInt(),
                        (0.35f + 0.45f * abs(sin(t * 2.8f + i + g * 1.9f)))
                    )
                    canvas.drawLine(gx, ly - grueso * 0.22f, gx + largo * 0.10f, ly + grueso * 0.18f, trazo)
                }
            }
        }
        // Ascuas con halo que suben y parpadean.
        for (el in e.elements) {
            val px = envolver(el.x + sin(t * 0.9f + el.fase) * 0.030f) * w
            val py = envolver(el.y - t * el.velocidad * 0.060f * (0.6f + el.profundidad)) * h
            val radio = el.tamano * densidadPx * escalaTamano * 0.30f
            val parpadeo = 0.55f + 0.45f * abs(sin(t * 3.1f + el.fase))
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                px, py, radio * 3.4f,
                intArrayOf(
                    conAlfa(0xFFFF9100.toInt(), parpadeo * 0.55f),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio * 3.4f, p)
            p.shader = null
            p.color = conAlfa(0xFFFFE082.toInt(), parpadeo)
            canvas.drawCircle(px, py, radio, p)
        }
    }

    /** Lengua de llama con punta curva y base ancha, degradado vertical. */
    private fun llamaRealista(
        canvas: Canvas, cx: Float, baseY: Float, ancho: Float, alto: Float,
        inclinacion: Float, color: Int, alfa: Float
    ) {
        if (alto <= 2f) return
        camino.reset()
        camino.moveTo(cx - ancho / 2f, baseY)
        camino.cubicTo(
            cx - ancho * 0.42f, baseY - alto * 0.38f,
            cx - ancho * 0.10f + inclinacion * 0.4f, baseY - alto * 0.68f,
            cx + inclinacion, baseY - alto
        )
        camino.cubicTo(
            cx + ancho * 0.22f + inclinacion * 0.5f, baseY - alto * 0.62f,
            cx + ancho * 0.45f, baseY - alto * 0.32f,
            cx + ancho / 2f, baseY
        )
        camino.close()
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            cx, baseY, cx + inclinacion, baseY - alto,
            intArrayOf(conAlfa(color, alfa), conAlfa(color, alfa * 0.12f)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(camino, p)
        p.shader = null
    }

    /**
     * Océano realista: rayos de luz que penetran desde la superficie, capas
     * de olas con crestas de espuma, burbujas con brillo especular, peces que
     * nadan, medusas que pulsan y plancton luminoso en la profundidad.
     */
    private fun oceano(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        // Profundidad: luz arriba, azul oscuro abajo.
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                conAlfa(mezclar(primario, 0xFF4FC3F7.toInt(), 0.55f), 0.30f),
                conAlfa(0xFF01579B.toInt(), 0.20f),
                conAlfa(0xFF02182E.toInt(), 0.55f)
            ),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // Rayos de luz diagonales que oscilan.
        for (i in 0 until 6) {
            val x0 = w * (0.06f + i * 0.17f) + sin(t * 0.22f + i * 1.3f) * w * 0.02f
            val anchoRayo = w * (0.035f + 0.02f * abs(sin(i * 2.1f)))
            val alfaRayo = 0.05f + 0.05f * abs(sin(t * 0.4f + i * 1.7f))
            camino.reset()
            camino.moveTo(x0, -h * 0.02f)
            camino.lineTo(x0 + anchoRayo, -h * 0.02f)
            camino.lineTo(x0 + anchoRayo + w * 0.20f, h * 0.78f)
            camino.lineTo(x0 + w * 0.20f, h * 0.78f)
            camino.close()
            p.shader = LinearGradient(
                x0, 0f, x0 + w * 0.20f, h * 0.78f,
                intArrayOf(conAlfa(0xFFE1F5FE.toInt(), alfaRayo), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(camino, p)
            p.shader = null
        }
        // Capas de olas con espuma en las crestas.
        val capas = 5
        for (capa in 0 until capas) {
            val baseY = h * (0.40f + capa * 0.14f)
            val amplitud = h * (0.024f + capa * 0.007f)
            val frecuencia = 1.3f + capa * 0.5f
            val velocidad = 0.35f + capa * 0.10f
            fun yOla(x: Float): Float = baseY +
                sin(x / w * 6.2831855f * frecuencia + t * velocidad + capa * 1.7f) * amplitud +
                sin(x / w * 6.2831855f * frecuencia * 2.7f - t * velocidad * 1.6f) * amplitud * 0.35f
            camino.reset()
            camino.moveTo(0f, h)
            var x = 0f
            while (x <= w) {
                camino.lineTo(x, yOla(x))
                x += w / 56f
            }
            camino.lineTo(w, h)
            camino.close()
            val color = mezclar(
                if (capa % 2 == 0) primario else secundario,
                0xFF0277BD.toInt(), 0.45f
            )
            p.color = conAlfa(color, 0.10f + capa * 0.040f)
            canvas.drawPath(camino, p)
            // Espuma: puntos y arcos donde la cresta está alta.
            p.style = Paint.Style.FILL
            var fx = 0f
            while (fx <= w) {
                val y = yOla(fx)
                val cresta = (baseY - y) / max(amplitud, 1f)
                if (cresta > 0.55f) {
                    p.color = conAlfa(Color.WHITE, 0.18f + 0.30f * cresta)
                    canvas.drawCircle(fx, y, (1.4f + capa * 0.5f) * densidadPx, p)
                    canvas.drawCircle(
                        fx + 5f * densidadPx, y + 2.5f * densidadPx,
                        1.1f * densidadPx, p
                    )
                }
                fx += w / 64f
            }
            trazo.color = conAlfa(Color.WHITE, 0.10f + capa * 0.028f)
            trazo.strokeWidth = 1.3f * densidadPx
            camino.reset()
            x = 0f
            while (x <= w) {
                if (x == 0f) camino.moveTo(x, yOla(x)) else camino.lineTo(x, yOla(x))
                x += w / 56f
            }
            canvas.drawPath(camino, trazo)
        }
        // Medusas que pulsan y derivan.
        for (i in 0 until 3) {
            val ciclo = envolver(t * 0.016f + i * 0.37f)
            val jx = w * (0.20f + i * 0.30f) + sin(t * 0.3f + i * 2.2f) * w * 0.03f
            val jy = h * (0.82f - ciclo * 0.55f)
            val pulso = 1f + 0.16f * sin(t * 2.2f + i * 2.1f)
            val jr = min(w, h) * 0.045f * escalaTamano
            val colorMedusa = if (i % 2 == 0) 0xFFF48FB1.toInt() else 0xFF80DEEA.toInt()
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                jx, jy - jr * 0.3f, jr * 1.6f,
                intArrayOf(conAlfa(colorMedusa, 0.55f), conAlfa(colorMedusa, 0.10f)),
                null, Shader.TileMode.CLAMP
            )
            rect.set(jx - jr * pulso, jy - jr * 0.95f, jx + jr * pulso, jy + jr * 0.55f)
            canvas.drawArc(rect, 180f, 180f, true, p)
            p.shader = null
            trazo.color = conAlfa(colorMedusa, 0.50f)
            trazo.strokeWidth = 1.4f * densidadPx
            for (tentaculo in 0 until 5) {
                val tx = jx + (tentaculo - 2) * jr * 0.34f
                camino.reset()
                camino.moveTo(tx, jy + jr * 0.10f)
                camino.quadTo(
                    tx + sin(t * 2.0f + tentaculo + i) * jr * 0.22f, jy + jr * 0.85f,
                    tx + sin(t * 1.6f + tentaculo * 1.4f) * jr * 0.30f, jy + jr * 1.65f
                )
                canvas.drawPath(camino, trazo)
            }
        }
        // Peces, burbujas y plancton según la variante del elemento.
        for (el in e.elements) {
            when (el.variante) {
                2 -> {
                    val haciaDerecha = el.color % 2 == 0
                    val avance = envolver(
                        el.x + t * el.velocidad * 0.020f * if (haciaDerecha) 1f else -1f
                    )
                    val px = avance * w
                    val py = el.y * h + sin(t * 1.3f + el.fase) * h * 0.012f
                    pez(
                        canvas, px, py,
                        el.tamano * densidadPx * escalaTamano * 0.55f,
                        haciaDerecha, t, el.fase,
                        mezclar(colorFiesta(el.color), 0xFF4FC3F7.toInt(), 0.35f)
                    )
                }
                1 -> Unit
                else -> {
                    val px = envolver(el.x + sin(t * 0.7f + el.fase) * 0.016f) * w
                    val py = envolver(el.y - t * el.velocidad * 0.034f) * h
                    val radio = el.tamano * densidadPx * escalaTamano * 0.34f
                    if (el.variante == 3) {
                        // Plancton luminoso.
                        val brillo = 0.4f + 0.6f * abs(sin(t * 1.8f + el.fase))
                        p.style = Paint.Style.FILL
                        p.color = conAlfa(0xFF84FFFF.toInt(), brillo * 0.55f)
                        canvas.drawCircle(px, py, radio * 0.55f, p)
                    } else {
                        // Burbuja con borde y brillo especular.
                        p.style = Paint.Style.FILL
                        p.color = conAlfa(0xFFE1F5FE.toInt(), 0.07f)
                        canvas.drawCircle(px, py, radio, p)
                        trazo.color = conAlfa(Color.WHITE, 0.16f + 0.30f * el.profundidad)
                        trazo.strokeWidth = 1.1f * densidadPx
                        canvas.drawCircle(px, py, radio, trazo)
                        p.color = conAlfa(Color.WHITE, 0.75f)
                        canvas.drawCircle(
                            px - radio * 0.38f, py - radio * 0.42f,
                            max(0.8f, radio * 0.20f), p
                        )
                    }
                }
            }
        }
    }

    /** Pez con cuerpo, aleta caudal que se mece, aleta dorsal y ojo. */
    private fun pez(
        canvas: Canvas, cx: Float, cy: Float, r: Float,
        haciaDerecha: Boolean, t: Float, fase: Float, color: Int
    ) {
        if (r <= 2f) return
        val dir = if (haciaDerecha) 1f else -1f
        val meneo = sin(t * 6.0f + fase) * r * 0.16f
        p.style = Paint.Style.FILL
        // Cola.
        camino.reset()
        camino.moveTo(cx - dir * r * 0.75f, cy)
        camino.lineTo(cx - dir * r * 1.35f, cy - r * 0.55f + meneo)
        camino.lineTo(cx - dir * r * 1.18f, cy + meneo * 0.6f)
        camino.lineTo(cx - dir * r * 1.35f, cy + r * 0.55f + meneo)
        camino.close()
        p.color = conAlfa(color, 0.55f)
        canvas.drawPath(camino, p)
        // Cuerpo con degradado.
        p.shader = LinearGradient(
            cx, cy - r * 0.55f, cx, cy + r * 0.55f,
            intArrayOf(
                conAlfa(mezclar(color, Color.WHITE, 0.35f), 0.80f),
                conAlfa(color, 0.80f),
                conAlfa(mezclar(color, Color.BLACK, 0.35f), 0.80f)
            ),
            null, Shader.TileMode.CLAMP
        )
        rect.set(cx - r, cy - r * 0.52f, cx + r, cy + r * 0.52f)
        canvas.drawOval(rect, p)
        p.shader = null
        // Aleta dorsal y pectoral.
        camino.reset()
        camino.moveTo(cx - dir * r * 0.25f, cy - r * 0.42f)
        camino.quadTo(cx + dir * r * 0.05f, cy - r * 0.95f, cx + dir * r * 0.35f, cy - r * 0.40f)
        camino.close()
        p.color = conAlfa(color, 0.60f)
        canvas.drawPath(camino, p)
        camino.reset()
        camino.moveTo(cx + dir * r * 0.15f, cy + r * 0.10f)
        camino.quadTo(
            cx - dir * r * 0.10f, cy + r * 0.55f + meneo * 0.4f,
            cx + dir * r * 0.38f, cy + r * 0.30f
        )
        camino.close()
        canvas.drawPath(camino, p)
        // Branquia y ojo.
        trazo.color = conAlfa(Color.BLACK, 0.30f)
        trazo.strokeWidth = max(0.8f, r * 0.05f)
        rect.set(cx + dir * r * 0.30f - r * 0.30f, cy - r * 0.45f, cx + dir * r * 0.30f + r * 0.30f, cy + r * 0.45f)
        canvas.drawArc(rect, if (haciaDerecha) -65f else 115f, 130f, false, trazo)
        p.style = Paint.Style.FILL
        p.color = conAlfa(Color.WHITE, 0.92f)
        canvas.drawCircle(cx + dir * r * 0.62f, cy - r * 0.14f, r * 0.13f, p)
        p.color = conAlfa(Color.BLACK, 0.92f)
        canvas.drawCircle(cx + dir * r * 0.65f, cy - r * 0.14f, r * 0.065f, p)
    }

    /**
     * Naturaleza realista: sol con rayos, colinas en capas, árboles con copa,
     * hierba que se mece con el viento, flores, hojas que caen girando,
     * mariposas y polen/luciérnagas brillando.
     */
    private fun naturaleza(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val suelo = h * 0.90f
        // Sol con halo y rayos que giran muy despacio.
        val solX = w * 0.20f
        val solY = h * 0.16f
        val solR = min(w, h) * 0.075f * escalaTamano
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            solX, solY, solR * 4.2f,
            intArrayOf(conAlfa(0xFFFFE082.toInt(), 0.40f), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(solX, solY, solR * 4.2f, p)
        p.shader = null
        trazo.color = conAlfa(0xFFFFD54F.toInt(), 0.30f)
        trazo.strokeWidth = 2.2f * densidadPx
        for (i in 0 until 12) {
            val ang = t * 0.05f + i * Math.PI / 6
            val r0 = solR * 1.35f
            val r1 = solR * (1.85f + 0.25f * sin(t * 0.8f + i * 1.7f))
            canvas.drawLine(
                solX + (cos(ang) * r0).toFloat(), solY + (sin(ang) * r0).toFloat(),
                solX + (cos(ang) * r1).toFloat(), solY + (sin(ang) * r1).toFloat(),
                trazo
            )
        }
        p.shader = RadialGradient(
            solX - solR * 0.3f, solY - solR * 0.3f, solR * 1.8f,
            intArrayOf(
                conAlfa(0xFFFFF8E1.toInt(), 0.95f),
                conAlfa(0xFFFFCA28.toInt(), 0.92f),
                conAlfa(0xFFFF8F00.toInt(), 0.90f)
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(solX, solY, solR, p)
        p.shader = null
        // Colinas en capas con verdes cada vez más oscuros.
        for (capa in 0 until 3) {
            val baseY = h * (0.66f + capa * 0.11f)
            camino.reset()
            camino.moveTo(0f, h)
            var x = 0f
            while (x <= w) {
                val y = baseY +
                    sin(x / w * 6.2831855f * (0.8f + capa * 0.35f) + capa * 2.1f) * h * 0.035f +
                    sin(x / w * 6.2831855f * 2.3f + capa) * h * 0.012f
                camino.lineTo(x, y)
                x += w / 48f
            }
            camino.lineTo(w, h)
            camino.close()
            p.color = conAlfa(
                mezclar(
                    mezclar(0xFF66BB6A.toInt(), secundario, 0.30f),
                    0xFF1B3A1E.toInt(), capa * 0.34f
                ),
                0.34f + capa * 0.20f
            )
            canvas.drawPath(camino, p)
        }
        // Árboles con tronco y copa de esferas de follaje.
        for (i in 0 until 7) {
            val tx = w * (0.06f + i * 0.15f) + sin(i * 2.7f) * w * 0.02f
            val escalaArbol = 0.75f + 0.45f * abs(sin(i * 1.9f + 0.6f))
            val troncoAlto = h * 0.085f * escalaArbol
            val baseArbol = suelo - h * 0.015f * (i % 3)
            p.style = Paint.Style.FILL
            p.color = conAlfa(0xFF3E2723.toInt(), 0.85f)
            camino.reset()
            camino.moveTo(tx - 3.2f * densidadPx * escalaArbol, baseArbol)
            camino.lineTo(tx - 1.4f * densidadPx * escalaArbol, baseArbol - troncoAlto)
            camino.lineTo(tx + 1.4f * densidadPx * escalaArbol, baseArbol - troncoAlto)
            camino.lineTo(tx + 3.2f * densidadPx * escalaArbol, baseArbol)
            camino.close()
            canvas.drawPath(camino, p)
            val copaY = baseArbol - troncoAlto
            val copaR = min(w, h) * 0.055f * escalaArbol * escalaTamano
            val balanceo = sin(t * 0.7f + i * 1.3f) * copaR * 0.05f
            for (bola in 0 until 6) {
                val bx = tx + balanceo + sin(bola * 2.4f + i) * copaR * 0.62f
                val by = copaY - copaR * 0.35f + cos(bola * 2.9f + i) * copaR * 0.42f
                p.color = conAlfa(
                    mezclar(0xFF2E7D32.toInt(), secundario, 0.25f + bola * 0.06f),
                    0.62f
                )
                canvas.drawCircle(bx, by, copaR * (0.55f + 0.10f * (bola % 3)), p)
            }
            p.color = conAlfa(0xFFA5D6A7.toInt(), 0.35f)
            canvas.drawCircle(tx + balanceo - copaR * 0.35f, copaY - copaR * 0.75f, copaR * 0.42f, p)
        }
        // Hierba: briznas curvas que se mecen con el viento.
        trazo.strokeWidth = 1.7f * densidadPx
        for (i in 0 until 110) {
            val x = w * i / 109f
            val alto = h * (0.030f + 0.050f * abs(sin(i * 1.7f + 0.4f)))
            val viento = sin(t * 1.25f + i * 0.21f) * w * 0.014f +
                direccionX() * w * 0.010f
            trazo.color = conAlfa(
                mezclar(0xFF43A047.toInt(), secundario, 0.30f),
                0.35f + 0.30f * (i % 3) / 2f
            )
            camino.reset()
            camino.moveTo(x, h)
            camino.quadTo(x + viento * 0.3f, h - alto * 0.6f, x + viento, h - alto)
            canvas.drawPath(camino, trazo)
        }
        // Hojas, polen, flores del suelo y mariposas.
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(el.x + t * el.velocidad * 0.016f) * w
                    val py = envolver(
                        el.y + t * el.velocidad * 0.014f * signoY() +
                            sin(t * 0.9f + el.fase) * 0.03f
                    ) * h
                    hoja(
                        canvas, px, py,
                        el.tamano * densidadPx * escalaTamano * 0.55f,
                        el.giro + t * 45f,
                        conAlfa(
                            mezclar(colorOtono(el.color), 0xFF66BB6A.toInt(), 0.45f),
                            0.62f
                        )
                    )
                }
                2 -> {
                    // Flor con tallo en el suelo.
                    val fx = el.x * w
                    val fy = suelo + (el.y * 0.10f) * h
                    val fr = el.tamano * densidadPx * escalaTamano * 0.42f
                    val balanceo = sin(t * 1.1f + el.fase) * fr * 0.35f
                    trazo.color = conAlfa(0xFF2E7D32.toInt(), 0.75f)
                    trazo.strokeWidth = 1.6f * densidadPx
                    camino.reset()
                    camino.moveTo(fx, fy + fr * 1.6f)
                    camino.quadTo(fx + balanceo * 0.4f, fy + fr * 0.8f, fx + balanceo, fy)
                    canvas.drawPath(camino, trazo)
                    flor(
                        canvas, fx + balanceo, fy, fr,
                        sin(t * 0.6f + el.fase) * 14f,
                        colorFiesta(el.color), el.color
                    )
                }
                3 -> {
                    val px = envolver(el.x + t * el.velocidad * 0.022f) * w
                    val py = (0.25f + el.y * 0.5f) * h +
                        sin(t * 1.6f + el.fase) * h * 0.035f
                    mariposa(
                        canvas, px, py,
                        el.tamano * densidadPx * escalaTamano * 1.5f,
                        sin(t * 9f + el.fase),
                        colorFiesta(el.color)
                    )
                }
                else -> {
                    val px = envolver(el.x + sin(t * 0.5f + el.fase) * 0.03f) * w
                    val py = envolver(el.y - t * el.velocidad * 0.010f) * h
                    val brillo = 0.35f + 0.65f * abs(sin(t * 2.2f + el.fase))
                    p.style = Paint.Style.FILL
                    p.shader = RadialGradient(
                        px, py, el.tamano * densidadPx * 1.8f,
                        intArrayOf(
                            conAlfa(0xFFFFF59D.toInt(), brillo * 0.65f),
                            Color.TRANSPARENT
                        ),
                        null, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(px, py, el.tamano * densidadPx * 1.8f, p)
                    p.shader = null
                    p.color = conAlfa(0xFFFFFDE7.toInt(), brillo * 0.9f)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * 0.32f, p)
                }
            }
        }
    }

    /** Color de aurora que recorre verdes, turquesas, morados y rosas. */
    private fun colorAurora(f: Float): Int {
        val paletaAurora = intArrayOf(
            0xFF00E676.toInt(), 0xFF1DE9B6.toInt(), 0xFF00B0FF.toInt(),
            0xFF7C4DFF.toInt(), 0xFFE040FB.toInt(), 0xFFFF4081.toInt(),
            0xFF69F0AE.toInt()
        )
        val pos = envolver(f) * paletaAurora.size
        val i = floor(pos.toDouble()).toInt() % paletaAurora.size
        val siguiente = paletaAurora[(i + 1) % paletaAurora.size]
        return mezclar(paletaAurora[i], siguiente, pos - floor(pos.toDouble()).toFloat())
    }

    /**
     * Aurora boreal realista: cielo estrellado, tres cortinas de luz con
     * rayos verticales y pliegues que se mueven, borde inferior brillante y
     * colores que cambian aleatoriamente con el tiempo entre verdes,
     * turquesas, morados y rosas, sobre colinas con pinos en silueta.
     */
    private fun aurora(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        p.style = Paint.Style.FILL
        for (el in e.elements) {
            if (el.variante != 4) continue
            val brillo = 0.55f + 0.35f * sin(t * 0.8f + el.fase)
            estrellaRealista(
                canvas, el.x * w, el.y * h,
                el.tamano * densidadPx * 0.42f,
                if (el.color % 3 == 0) 0xFFBBDEFB.toInt() else Color.WHITE,
                brillo * 0.70f
            )
        }
        // Cortinas de aurora, de la más lejana a la más cercana.
        for (cortina in 0 until 3) {
            val baseY = h * (0.30f + cortina * 0.15f)
            val altoCortina = h * (0.34f - cortina * 0.05f)
            val fase = t * (0.16f + cortina * 0.05f) + cortina * 2.3f
            fun bordeInferior(x: Float): Float = baseY +
                sin(x / w * 6.2831855f * 1.15f + fase * 2.0f) * h * 0.055f +
                sin(x / w * 6.2831855f * 2.9f - fase * 3.1f) * h * 0.028f +
                sin(x / w * 6.2831855f * 6.3f + fase * 5.0f) * h * 0.010f
            // Velo difuso de la cortina.
            camino.reset()
            var x = 0f
            while (x <= w) {
                val y = bordeInferior(x)
                if (x == 0f) camino.moveTo(x, y) else camino.lineTo(x, y)
                x += w / 56f
            }
            x = w
            while (x >= 0f) {
                camino.lineTo(x, bordeInferior(x) - altoCortina)
                x -= w / 56f
            }
            camino.close()
            val colorVelo = colorAurora(t * 0.008f + cortina * 0.30f)
            p.shader = LinearGradient(
                0f, baseY - altoCortina, 0f, baseY + h * 0.06f,
                intArrayOf(
                    Color.TRANSPARENT,
                    conAlfa(colorVelo, 0.10f + cortina * 0.04f),
                    conAlfa(colorVelo, 0.26f + cortina * 0.06f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 0.88f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(camino, p)
            p.shader = null
            // Rayos verticales con pliegues: brillo variable a lo ancho.
            val pasoRayo = max(3f * densidadPx, w / 110f)
            trazo.strokeWidth = pasoRayo * 0.92f
            var rx = 0f
            while (rx <= w) {
                val yBase = bordeInferior(rx)
                val pliegue = 0.45f + 0.55f * abs(
                    sin(rx / w * 6.2831855f * 7.0f - fase * 4.2f) *
                        sin(rx / w * 6.2831855f * 2.2f + fase * 1.7f)
                )
                val largo = altoCortina * (0.55f + 0.45f * pliegue)
                val inclinacion = sin(rx / w * 6.2831855f * 1.15f + fase * 2.0f) * w * 0.018f
                for (segmento in 0 until 4) {
                    val f0 = segmento / 4f
                    val f1 = (segmento + 1) / 4f
                    val colorRayo = colorAurora(
                        t * 0.011f + rx / w * 0.55f + cortina * 0.27f + f0 * 0.16f
                    )
                    trazo.color = conAlfa(
                        colorRayo,
                        pliegue * (0.34f - segmento * 0.075f) * (0.75f + cortina * 0.18f)
                    )
                    canvas.drawLine(
                        rx + inclinacion * f0, yBase - largo * f0,
                        rx + inclinacion * f1, yBase - largo * f1,
                        trazo
                    )
                }
                rx += pasoRayo
            }
            // Borde inferior brillante, el rasgo más reconocible de la aurora.
            for (pasada in 0 until 3) {
                trazo.color = conAlfa(
                    colorAurora(t * 0.010f + cortina * 0.30f + 0.08f),
                    0.16f + pasada * 0.16f
                )
                trazo.strokeWidth = (5.5f - pasada * 1.8f) * densidadPx
                camino.reset()
                x = 0f
                while (x <= w) {
                    val y = bordeInferior(x)
                    if (x == 0f) camino.moveTo(x, y) else camino.lineTo(x, y)
                    x += w / 56f
                }
                canvas.drawPath(camino, trazo)
            }
        }
        // Colinas y pinos en silueta bajo la aurora.
        camino.reset()
        camino.moveTo(0f, h)
        var x = 0f
        while (x <= w) {
            val y = h * 0.90f +
                sin(x / w * 6.2831855f * 1.4f + 1.2f) * h * 0.028f +
                sin(x / w * 6.2831855f * 3.7f) * h * 0.010f
            camino.lineTo(x, y)
            x += w / 48f
        }
        camino.lineTo(w, h)
        camino.close()
        p.style = Paint.Style.FILL
        p.color = conAlfa(mezclar(paleta.bg, Color.BLACK, 0.55f), 0.88f)
        canvas.drawPath(camino, p)
        for (i in 0 until 9) {
            val tx = w * (0.04f + i * 0.115f)
            val ty = h * 0.925f + sin(i * 2.3f) * h * 0.012f
            arbol(
                canvas, tx, ty,
                min(w, h) * (0.055f + 0.03f * abs(sin(i * 1.7f))) * escalaTamano,
                conAlfa(mezclar(paleta.bg, Color.BLACK, 0.70f), 0.92f)
            )
        }
        // Resplandor reflejado sobre la nieve/colina.
        p.shader = LinearGradient(
            0f, h * 0.86f, 0f, h,
            intArrayOf(
                conAlfa(colorAurora(t * 0.010f), 0.14f),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.86f, w, h, p)
        p.shader = null
    }

    // --------------------------------------------------------- festividades

    private fun halloween(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        // Luna.
        p.style = Paint.Style.FILL
        p.color = conAlfa(0xFFFFE8B0.toInt(), 0.65f)
        canvas.drawCircle(w * 0.83f, h * 0.15f, min(w, h) * 0.11f, p)
        p.color = conAlfa(0xFFD8C48A.toInt(), 0.30f)
        canvas.drawCircle(w * 0.79f, h * 0.12f, min(w, h) * 0.018f, p)
        canvas.drawCircle(w * 0.86f, h * 0.19f, min(w, h) * 0.012f, p)

        // Niebla baja.
        for (i in 0 until 3) {
            val px = envolver(0.2f + i * 0.3f + sin(t * 0.05f + i) * 0.08f) * w
            val py = h * (0.78f + 0.05f * sin(t * 0.1f + i))
            val radio = min(w, h) * (0.30f + i * 0.05f)
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                px, py, radio,
                intArrayOf(conAlfa(0xFFB8C6D0.toInt(), 0.07f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio, p)
            p.shader = null
        }

        // Siluetas de árboles.
        arbol(canvas, w * 0.08f, h * 0.98f, min(w, h) * 0.26f, conAlfa(Color.BLACK, 0.45f))
        arbol(canvas, w * 0.92f, h * 0.99f, min(w, h) * 0.34f, conAlfa(Color.BLACK, 0.55f))
        arbol(canvas, w * 0.62f, h * 1.0f, min(w, h) * 0.20f, conAlfa(Color.BLACK, 0.35f))

        for (el in e.elements) {
            if (el.variante == 1) {
                val px = envolver(el.x + t * 0.008f * el.velocidad) * w
                val py = envolver(el.y + t * 0.01f * signoY()) * h
                p.style = Paint.Style.FILL
                p.color = conAlfa(0xFFB07CFF.toInt(), 0.18f + 0.25f * el.profundidad)
                canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano * 0.4f, p)
                continue
            }
            val sentido = if (direccion == BackgroundSettings.DIRECCION_IZQUIERDA) -1f else 1f
            val px = envolver(
                el.x + t * el.velocidad * 0.045f * sentido +
                    sin(t * 0.4f + el.fase) * 0.03f
            ) * w
            val py = (
                el.y + sin(t * 0.8f * el.velocidad + el.fase) * 0.10f +
                    cos(t * 0.35f + el.fase) * 0.035f
                ).coerceIn(0.03f, 0.97f) * h
            val tam = el.tamano * densidadPx * escalaTamano * (0.55f + el.profundidad * 0.55f)
            murcielago(
                canvas, px, py, tam,
                sin(t * 9f * el.velocidad + el.fase),
                conAlfa(Color.BLACK, 0.55f + 0.30f * el.profundidad)
            )
        }
    }

    private fun diaMuertos(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        // Papel picado superior.
        papelPicado(canvas, w, h * 0.035f, 9, 0.030f, t, true)
        // Velas al pie.
        vela(canvas, w * 0.12f, h * 0.94f, min(w, h) * 0.06f, 0xFFFFB74D.toInt())
        vela(canvas, w * 0.88f, h * 0.95f, min(w, h) * 0.05f, 0xFFF48FB1.toInt())

        for (el in e.elements) {
            when (el.variante) {
                1 -> {
                    // Pétalos de cempasúchil.
                    val px = envolver(
                        el.x + sin(t * 0.3f * el.velocidad + el.fase) * 0.04f
                    ) * w
                    val py = envolver(el.y + t * el.velocidad * 0.025f * signoY()) * h
                    canvas.withRotation(el.giro + t * 30f * el.velocidad, px, py) {
                        p.style = Paint.Style.FILL
                        p.color = conAlfa(0xFFFFA726.toInt(), 0.45f + 0.35f * el.profundidad)
                        rect.set(px - el.tamano, py - el.tamano * 0.45f,
                            px + el.tamano, py + el.tamano * 0.45f)
                        canvas.drawOval(rect, p)
                    }
                }
                2 -> {
                    val px = envolver(el.x + t * 0.006f) * w
                    val py = envolver(el.y + sin(t * 0.4f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFD54F.toInt(), 0.25f + 0.35f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
                else -> {
                    val px = envolver(el.x + sin(t * 0.25f + el.fase) * 0.025f) * w
                    val py = (
                        el.y + sin(t * 0.5f * el.velocidad + el.fase) * 0.05f +
                            cos(t * 0.2f + el.fase) * 0.02f
                        ).coerceIn(0.10f, 0.90f) * h
                    val tam = el.tamano * densidadPx * escalaTamano *
                        (0.55f + el.profundidad * 0.5f)
                    calavera(canvas, px, py, tam, el.giro + sin(t * 0.4f + el.fase) * 9f,
                        el.color)
                }
            }
        }
    }

    private fun primavera(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(el.x + sin(t * 0.2f + el.fase) * 0.02f) * w
                    val py = (
                        el.y + sin(t * 0.35f * el.velocidad + el.fase) * 0.035f
                        ).coerceIn(0.03f, 0.97f) * h
                    flor(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        el.giro + t * 12f * el.velocidad, colorElemento(el.color), el.color)
                }
                1 -> {
                    val px = envolver(el.x + sin(t * 0.4f + el.fase) * 0.05f) * w
                    val py = envolver(el.y + t * el.velocidad * 0.025f * signoY()) * h
                    canvas.withRotation(el.giro + t * 45f, px, py) {
                        p.style = Paint.Style.FILL
                        p.color = conAlfa(colorElemento(el.color), 0.35f + 0.35f * el.profundidad)
                        rect.set(px - el.tamano, py - el.tamano * 0.42f,
                            px + el.tamano, py + el.tamano * 0.42f)
                        canvas.drawOval(rect, p)
                    }
                }
                2 -> {
                    val px = envolver(
                        el.x + t * el.velocidad * 0.02f +
                            sin(t * 0.5f + el.fase) * 0.04f
                    ) * w
                    val py = (
                        el.y + sin(t * 0.7f * el.velocidad + el.fase) * 0.07f
                        ).coerceIn(0.05f, 0.95f) * h
                    mariposa(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        sin(t * 7f + el.fase), colorElemento(el.color))
                }
                else -> {
                    val px = envolver(el.x + t * 0.01f) * w
                    val py = envolver(el.y + sin(t * 0.6f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFF59D.toInt(), 0.30f + 0.35f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
            }
        }
    }

    private fun verano(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        // Rayos de luz desde arriba.
        val origenX = w * 0.18f
        for (el in e.elements) {
            if (el.variante == 1) {
                val giro = -0.55f + el.x * 1.1f + sin(t * 0.08f + el.fase) * 0.05f
                canvas.withRotation(giro * 57.2958f, origenX, -h * 0.1f) {
                    camino.reset()
                    camino.moveTo(origenX - el.tamano * 0.3f, -h * 0.1f)
                    camino.lineTo(origenX + el.tamano * 0.3f, -h * 0.1f)
                    camino.lineTo(origenX + el.tamano * 1.3f, h * 1.1f)
                    camino.lineTo(origenX - el.tamano * 1.3f, h * 1.1f)
                    camino.close()
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFE082.toInt(), 0.035f + 0.02f * el.profundidad)
                    canvas.drawPath(camino, p)
                }
            } else if (el.variante == 0) {
                val px = envolver(el.x + sin(t * 0.25f + el.fase) * 0.03f) * w
                val py = envolver(el.y - t * el.velocidad * 0.018f) * h
                val radio = el.tamano * densidadPx * escalaTamano *
                    (0.55f + el.profundidad * 0.45f)
                trazo.color = conAlfa(0xFFB3E5FC.toInt(), 0.30f + 0.35f * el.profundidad)
                trazo.strokeWidth = 1.4f * densidadPx
                canvas.drawCircle(px, py, radio, trazo)
                p.style = Paint.Style.FILL
                p.color = conAlfa(Color.WHITE, 0.45f)
                canvas.drawCircle(px - radio * 0.3f, py - radio * 0.3f, radio * 0.18f, p)
            } else if (el.variante == 2) {
                hojaTropical(canvas, w, h, el, t)
            } else {
                val px = envolver(el.x + t * 0.008f) * w
                val py = envolver(el.y + sin(t * 0.5f + el.fase) * 0.02f) * h
                p.style = Paint.Style.FILL
                p.color = conAlfa(0xFFFFF176.toInt(), 0.22f + 0.30f * el.profundidad)
                canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
            }
        }
    }

    private fun otono(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val viento = direccionX()
        for (el in e.elements) {
            val px = envolver(
                el.x + t * el.velocidad * 0.012f * viento +
                    sin(t * 0.45f + el.fase) * 0.045f
            ) * w
            val py = envolver(el.y + t * el.velocidad * 0.035f * signoY()) * h
            hoja(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                el.giro + t * 55f * el.velocidad + sin(t * 2f + el.fase) * 18f,
                colorOtono(el.color))
        }
    }

    private fun invierno(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        // Escarcha en las esquinas.
        for (i in 0 until 4) {
            cristal(canvas, if (i % 2 == 0) 0f else w, if (i < 2) 0f else h,
                min(w, h) * (0.16f + i * 0.02f), conAlfa(0xFFB3E5FC.toInt(), 0.10f))
        }
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(
                        el.x + sin(t * 0.3f * el.velocidad + el.fase) * 0.04f
                    ) * w
                    val py = envolver(el.y + t * el.velocidad * 0.03f * signoY()) * h
                    copo(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        conAlfa(Color.WHITE, 0.30f + 0.50f * el.profundidad))
                }
                1 -> {
                    val px = envolver(el.x + sin(t * 0.05f + el.fase) * 0.01f) * w
                    val py = envolver(el.y + cos(t * 0.04f + el.fase) * 0.01f) * h
                    cristal(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        conAlfa(0xFFB3E5FC.toInt(), 0.16f + 0.20f * el.profundidad))
                }
                else -> {
                    val px = envolver(el.x + t * 0.006f) * w
                    val py = envolver(el.y + sin(t * 0.5f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFE1F5FE.toInt(), 0.25f + 0.30f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
            }
        }
    }

    private fun navidad(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(el.x + sin(t * 0.25f + el.fase) * 0.04f) * w
                    val py = envolver(el.y + t * el.velocidad * 0.03f * signoY()) * h
                    copo(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        conAlfa(Color.WHITE, 0.28f + 0.50f * el.profundidad))
                }
                1 -> {
                    val px = envolver(el.x + sin(t * 0.1f + el.fase) * 0.01f) * w
                    val py = envolver(el.y + cos(t * 0.08f + el.fase) * 0.01f) * h
                    val brillo = 0.5f + 0.5f * sin(t * 1.4f + el.fase)
                    estrella(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        0xFFFFF59D.toInt(), 0.35f + 0.55f * brillo)
                }
                2 -> {
                    val px = envolver(el.x + sin(t * 0.1f + el.fase) * 0.01f) * w
                    adorno(canvas, px, h * 0.02f, el.tamano * densidadPx * escalaTamano,
                        h * 0.16f + el.y * h * 0.16f, colorElemento(el.color))
                }
                4 -> {
                    // Pinito verde cayendo/flotando con balanceo.
                    val px = envolver(
                        el.x + sin(t * 0.35f * el.velocidad + el.fase) * 0.045f
                    ) * w
                    val py = envolver(
                        el.y + t * el.velocidad * 0.016f * signoY()
                    ) * h
                    pinoNavidad(
                        canvas, px, py,
                        el.tamano * densidadPx * escalaTamano *
                            (0.6f + el.profundidad * 0.5f),
                        sin(t * 0.9f + el.fase) * 7f,
                        0.5f + 0.5f * sin(t * 2.2f + el.fase),
                        el.color
                    )
                }
                else -> {
                    val px = envolver(el.x + t * 0.005f) * w
                    val py = envolver(el.y + sin(t * 0.6f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFF9C4.toInt(), 0.30f + 0.40f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
            }
        }
    }

    private fun anoNuevo(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(
                        el.x + sin(t * 0.6f + el.fase) * 0.035f
                    ) * w
                    val py = envolver(el.y + t * el.velocidad * 0.045f * signoY()) * h
                    canvas.withRotation(el.giro + t * 120f * el.velocidad, px, py) {
                        p.style = Paint.Style.FILL
                        p.color = conAlfa(colorFiesta(el.color), 0.55f + 0.35f * el.profundidad)
                        rect.set(px - el.tamano * 0.5f, py - el.tamano * 0.22f,
                            px + el.tamano * 0.5f, py + el.tamano * 0.22f)
                        canvas.drawRect(rect, p)
                    }
                }
                1 -> {
                    val fase = envolver(t * 0.11f + el.fase)
                    if (fase < 0.55f) {
                        fuegos(canvas, el.x * w, (0.12f + el.y * 0.45f) * h,
                            el.tamano * densidadPx * escalaTamano * (0.5f + fase),
                            (1f - fase / 0.55f), colorFiesta(el.color))
                    }
                }
                else -> {
                    val px = envolver(el.x + t * 0.008f) * w
                    val py = envolver(el.y + sin(t * 0.7f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFF59D.toInt(), 0.30f + 0.45f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
            }
        }
    }

    private fun sanValentin(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            if (el.variante == 1) {
                val px = envolver(el.x + t * 0.006f) * w
                val py = envolver(el.y + sin(t * 0.5f + el.fase) * 0.02f) * h
                p.style = Paint.Style.FILL
                p.color = conAlfa(0xFFFF80AB.toInt(), 0.20f + 0.30f * el.profundidad)
                canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                continue
            }
            val px = envolver(
                el.x + sin(t * 0.25f + el.fase) * 0.03f
            ) * w
            val py = envolver(
                el.y - t * el.velocidad * 0.018f +
                    sin(t * 0.4f + el.fase) * 0.03f
            ) * h
            val pulso = 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 0.8f + el.fase))
            corazonCupido(
                canvas, px, py,
                el.tamano * densidadPx * escalaTamano *
                    (0.6f + el.profundidad * 0.5f),
                colorCorazon(el.color), 0.35f + 0.55f * pulso,
                sin(t * 6f * el.velocidad + el.fase)
            )
        }
    }

    private fun sanPatricio(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            if (el.variante == 1) {
                val px = envolver(el.x + t * 0.008f) * w
                val py = envolver(el.y + sin(t * 0.5f + el.fase) * 0.02f) * h
                p.style = Paint.Style.FILL
                p.color = conAlfa(0xFF69F0AE.toInt(), 0.25f + 0.30f * el.profundidad)
                canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                continue
            }
            val px = envolver(
                el.x + sin(t * 0.2f + el.fase) * 0.025f
            ) * w
            val py = (
                el.y + sin(t * 0.4f * el.velocidad + el.fase) * 0.035f
                ).coerceIn(0.03f, 0.97f) * h
            trebol(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                el.giro + sin(t * 0.5f + el.fase) * 10f,
                conAlfa(0xFF00C853.toInt(), 0.40f + 0.40f * el.profundidad))
        }
    }

    private fun pascua(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(el.x + sin(t * 0.2f + el.fase) * 0.025f) * w
                    val py = (
                        el.y + sin(t * 0.4f * el.velocidad + el.fase) * 0.035f
                        ).coerceIn(0.05f, 0.95f) * h
                    huevo(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        el.giro + sin(t * 0.4f + el.fase) * 12f, el.color)
                }
                1 -> {
                    val px = envolver(el.x + sin(t * 0.15f + el.fase) * 0.015f) * w
                    val py = (el.y + sin(t * 0.5f + el.fase) * 0.012f) * h
                    conejo(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        colorElemento(el.color))
                }
                2 -> {
                    val px = envolver(el.x + sin(t * 0.25f + el.fase) * 0.02f) * w
                    val py = (
                        el.y + sin(t * 0.35f + el.fase) * 0.03f
                        ).coerceIn(0.04f, 0.96f) * h
                    flor(canvas, px, py, el.tamano * densidadPx * escalaTamano,
                        el.giro + t * 10f, colorElemento(el.color), el.color)
                }
                else -> {
                    val px = envolver(el.x + t * 0.01f) * w
                    val py = envolver(el.y + sin(t * 0.6f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFF59D.toInt(), 0.30f + 0.35f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
            }
        }
    }

    /**
     * Independencia de México: bandera sin asta ondeándose a pantalla
     * completa. Tres franjas verticales verde/blanco/rojo dibujadas por
     * columnas con ondulación de tela (desplazamiento + sombreado según la
     * pendiente de la onda) y el águila/escudo centrado en la franja
     * blanca siguiendo la misma ondulación (posición y giro). Sin asta.
     * Respeta intensidad, opacidad, tamaño y velocidad globales; el
     * confeti queda tenue sobre la bandera.
     */
    private fun independencia(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        fun onda(xNorm: Float): Float {
            val amp = h * 0.028f
            return amp * sin((xNorm * 2.2f - t * 0.55f) * 6.2832f) +
                amp * 0.45f * sin((xNorm * 4.7f - t * 0.9f) * 6.2832f + 1.3f)
        }
        fun pendiente(xNorm: Float): Float {
            val d = 0.01f
            return (onda(xNorm + d) - onda(xNorm - d)) / (2f * d * w)
        }
        val colores = intArrayOf(
            0xFF006847.toInt(), 0xFFFFFFFF.toInt(), 0xFFCE1126.toInt()
        )
        val columnas = 54
        val anchoCol = w / columnas
        p.style = Paint.Style.FILL
        for (i in 0 until columnas) {
            val x0 = i * anchoCol
            val x1 = x0 + anchoCol + 1f
            val centroNorm = (x0 + anchoCol / 2f) / w
            val franja = (centroNorm * 3f).toInt().coerceIn(0, 2)
            // Sombreado de tela: la luz sigue la pendiente de la onda.
            val luz = (pendiente(centroNorm) * 2.4f).coerceIn(-0.38f, 0.38f)
            val base = colores[franja]
            val sombreado = if (luz >= 0f) {
                mezclar(base, 0xFFFFFFFF.toInt(), luz)
            } else {
                mezclar(base, 0xFF000000.toInt(), -luz)
            }
            p.color = conAlfa(sombreado, 0.82f)
            val y0 = onda(x0 / w)
            val y1 = onda(x1 / w)
            camino.reset()
            camino.moveTo(x0, -h * 0.06f + y0)
            camino.lineTo(x1, -h * 0.06f + y1)
            camino.lineTo(x1, h * 1.06f + y1)
            camino.lineTo(x0, h * 1.06f + y0)
            camino.close()
            canvas.drawPath(camino, p)
        }
        // Águila centrada en la franja blanca, siguiendo la ondulación.
        val cx = w * 0.5f
        val cy = h * 0.5f + onda(0.5f)
        val giro = Math.toDegrees(
            kotlin.math.atan(pendiente(0.5f).toDouble())
        ).toFloat().coerceIn(-14f, 14f)
        val escala = (minOf(w, h) * 0.30f * escalaTamano)
            .coerceIn(60f, minOf(w, h) * 0.46f)
        canvas.withTranslation(cx, cy) {
            canvas.withRotation(giro) {
                canvas.withScale(escala / 100f, escala / 100f) {
                    dibujarAguilaMexicana(canvas)
                }
            }
        }
        // Confeti tenue sobre la bandera (elementos de la escena).
        for (el in e.elements) {
            if (el.variante != 0) continue
            val px = envolver(el.x + sin(t * 0.5f + el.fase) * 0.035f) * w
            val py = envolver(el.y + t * el.velocidad * 0.045f * signoY()) * h
            canvas.withRotation(el.giro + t * 110f * el.velocidad, px, py) {
                p.style = Paint.Style.FILL
                p.color = conAlfa(colorMexico(el.color), 0.30f + 0.25f * el.profundidad)
                rect.set(
                    px - el.tamano * 0.5f, py - el.tamano * 0.22f,
                    px + el.tamano * 0.5f, py + el.tamano * 0.22f
                )
                canvas.drawRect(rect, p)
            }
        }
    }

    /**
     * Águila mexicana estilizada en coordenadas locales (-100..100):
     * alas desplegadas con plumas, cuerpo, cabeza de perfil con pico,
     * serpiente en el pico/garra y nopal sobre piedra y agua. Es una
     * representación dibujada por código, no el escudo oficial exacto.
     */
    private fun dibujarAguilaMexicana(canvas: Canvas) {
        val cafe = 0xFF6D4C2F.toInt()
        val cafeOscuro = 0xFF4E3421.toInt()
        val dorado = 0xFFC99700.toInt()
        p.style = Paint.Style.FILL
        // Alas desplegadas (izquierda y derecha) con borde de plumas.
        for (lado in intArrayOf(-1, 1)) {
            camino.reset()
            camino.moveTo(lado * 8f, -18f)
            camino.cubicTo(
                lado * 38f, -52f, lado * 72f, -62f, lado * 96f, -58f
            )
            camino.cubicTo(
                lado * 84f, -38f, lado * 78f, -30f, lado * 88f, -22f
            )
            camino.cubicTo(
                lado * 74f, -18f, lado * 70f, -12f, lado * 78f, -4f
            )
            camino.cubicTo(
                lado * 58f, 0f, lado * 34f, 2f, lado * 14f, 10f
            )
            camino.close()
            p.color = conAlfa(cafe, 0.95f)
            canvas.drawPath(camino, p)
            // Líneas de plumas.
            trazo.color = conAlfa(cafeOscuro, 0.8f)
            trazo.strokeWidth = 2.2f
            for (f in 0 until 4) {
                camino.reset()
                camino.moveTo(lado * (16f + f * 6f), -14f + f * 5f)
                camino.cubicTo(
                    lado * (44f + f * 8f), -34f + f * 6f,
                    lado * (70f + f * 6f), -40f + f * 8f,
                    lado * (88f - f * 4f), -34f + f * 9f
                )
                canvas.drawPath(camino, trazo)
            }
        }
        // Cola.
        camino.reset()
        camino.moveTo(-14f, 26f)
        camino.lineTo(14f, 26f)
        camino.lineTo(20f, 52f)
        camino.lineTo(7f, 46f)
        camino.lineTo(0f, 54f)
        camino.lineTo(-7f, 46f)
        camino.lineTo(-20f, 52f)
        camino.close()
        p.color = conAlfa(cafeOscuro, 0.95f)
        canvas.drawPath(camino, p)
        // Cuerpo.
        camino.reset()
        camino.moveTo(-16f, -26f)
        camino.cubicTo(-22f, 4f, -14f, 26f, 0f, 34f)
        camino.cubicTo(14f, 26f, 22f, 4f, 16f, -26f)
        camino.cubicTo(6f, -34f, -6f, -34f, -16f, -26f)
        camino.close()
        p.color = conAlfa(cafe, 0.97f)
        canvas.drawPath(camino, p)
        trazo.color = conAlfa(dorado, 0.75f)
        trazo.strokeWidth = 1.8f
        for (f in 0 until 3) {
            camino.reset()
            camino.moveTo(-10f + f * 2f, -12f + f * 12f)
            camino.cubicTo(-3f, -6f + f * 12f, 3f, -6f + f * 12f, 10f - f * 2f, -12f + f * 12f)
            canvas.drawPath(camino, trazo)
        }
        // Cabeza de perfil mirando a su derecha, con pico dorado.
        p.color = conAlfa(0xFFF5EFE0.toInt(), 0.97f)
        canvas.drawCircle(10f, -42f, 13f, p)
        camino.reset()
        camino.moveTo(20f, -48f)
        camino.lineTo(38f, -40f)
        camino.lineTo(21f, -34f)
        camino.close()
        p.color = conAlfa(dorado, 0.97f)
        canvas.drawPath(camino, p)
        p.color = conAlfa(0xFF212121.toInt(), 0.95f)
        canvas.drawCircle(14f, -45f, 2.6f, p)
        // Serpiente verde desde el pico, ondulando.
        trazo.color = conAlfa(0xFF2E7D32.toInt(), 0.95f)
        trazo.strokeWidth = 5f
        camino.reset()
        camino.moveTo(34f, -38f)
        camino.cubicTo(52f, -26f, 40f, -8f, 56f, 4f)
        camino.cubicTo(66f, 12f, 58f, 24f, 46f, 26f)
        canvas.drawPath(camino, trazo)
        p.color = conAlfa(0xFF2E7D32.toInt(), 0.95f)
        canvas.drawCircle(36f, -38f, 4.5f, p)
        // Patas/garras sobre el nopal.
        trazo.color = conAlfa(dorado, 0.95f)
        trazo.strokeWidth = 3.4f
        for (lado in intArrayOf(-1, 1)) {
            camino.reset()
            camino.moveTo(lado * 8f, 30f)
            camino.lineTo(lado * 12f, 44f)
            canvas.drawPath(camino, trazo)
            for (g in -1..1) {
                camino.reset()
                camino.moveTo(lado * 12f, 44f)
                camino.lineTo(lado * 12f + g * 6f, 50f)
                canvas.drawPath(camino, trazo)
            }
        }
        // Nopal: pencas verdes con tunas rojas.
        p.color = conAlfa(0xFF2E7D32.toInt(), 0.95f)
        for ((nx, ny, nr) in listOf(
            Triple(0f, 66f, 17f), Triple(-24f, 60f, 12f),
            Triple(24f, 60f, 12f), Triple(-13f, 48f, 9f),
            Triple(13f, 48f, 9f)
        )) {
            rect.set(nx - nr * 0.62f, ny - nr, nx + nr * 0.62f, ny + nr)
            canvas.drawOval(rect, p)
        }
        p.color = conAlfa(0xFFCE1126.toInt(), 0.95f)
        for ((nx, ny) in listOf(
            -24f to 46f, 24f to 46f, 0f to 48f, -13f to 38f, 13f to 38f
        )) {
            canvas.drawCircle(nx, ny, 3.4f, p)
        }
        // Piedra y agua.
        camino.reset()
        camino.moveTo(-30f, 88f)
        camino.lineTo(-16f, 76f)
        camino.lineTo(16f, 76f)
        camino.lineTo(30f, 88f)
        camino.close()
        p.color = conAlfa(0xFF757575.toInt(), 0.95f)
        canvas.drawPath(camino, p)
        trazo.color = conAlfa(0xFF1565C0.toInt(), 0.85f)
        trazo.strokeWidth = 3f
        for (f in 0 until 2) {
            camino.reset()
            camino.moveTo(-42f, 92f + f * 7f)
            camino.cubicTo(-20f, 86f + f * 7f, 20f, 98f + f * 7f, 42f, 92f + f * 7f)
            canvas.drawPath(camino, trazo)
        }
        // Corona de laurel sencilla a los lados del nopal.
        trazo.color = conAlfa(0xFF558B2F.toInt(), 0.8f)
        trazo.strokeWidth = 2.6f
        for (lado in intArrayOf(-1, 1)) {
            camino.reset()
            camino.moveTo(lado * 34f, 90f)
            camino.cubicTo(lado * 52f, 70f, lado * 54f, 44f, lado * 44f, 24f)
            canvas.drawPath(camino, trazo)
        }
    }

    // ------------------------------------------------------------- auxiliares

    private fun signoY(): Float =
        if (direccion == BackgroundSettings.DIRECCION_ARRIBA) -1f else 1f

    private fun direccionX(): Float = when (direccion) {
        BackgroundSettings.DIRECCION_DERECHA -> 1f
        BackgroundSettings.DIRECCION_IZQUIERDA -> -1f
        else -> 0f
    }

    private fun BackgroundScene.Element.variedad(): Float =
        0.75f + (variante % 4) * 0.16f

    private fun envolver(v: Float): Float {
        val r = v % 1f
        return if (r < 0f) r + 1f else r
    }

    private fun conAlfa(color: Int, alfa: Float): Int {
        val a = (alfa * intensidad * opacidad * 255f).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun mezclar(a: Int, b: Int, f: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt()
    )

    private fun colorElemento(indice: Int): Int = when (indice % 6) {
        0 -> primario
        1 -> secundario
        2 -> paleta.amber
        3 -> paleta.section[3]
        4 -> paleta.red
        else -> paleta.text
    }

    private fun colorFiesta(indice: Int): Int = when (indice % 6) {
        0 -> 0xFFFF5252.toInt()
        1 -> 0xFFFFD740.toInt()
        2 -> 0xFF40C4FF.toInt()
        3 -> 0xFF69F0AE.toInt()
        4 -> 0xFFFF4081.toInt()
        else -> 0xFFB388FF.toInt()
    }

    private fun colorOtono(indice: Int): Int = when (indice % 5) {
        0 -> 0xFFFF7043.toInt()
        1 -> 0xFFFFB300.toInt()
        2 -> 0xFFD84315.toInt()
        3 -> 0xFFF9A825.toInt()
        else -> 0xFF8D6E63.toInt()
    }

    private fun colorCorazon(indice: Int): Int = when (indice % 4) {
        0 -> 0xFFFF4081.toInt()
        1 -> 0xFFFF1744.toInt()
        2 -> 0xFFFF80AB.toInt()
        else -> 0xFFF48FB1.toInt()
    }

    private fun colorMexico(indice: Int): Int = when (indice % 3) {
        0 -> 0xFF006847.toInt()
        1 -> 0xFFFFFFFF.toInt()
        else -> 0xFFCE1126.toInt()
    }

    private fun estrella(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        color: Int,
        alfa: Float
    ) {
        if (r <= 0f) return
        camino.reset()
        val puntas = 4
        val interno = r * 0.34f
        for (i in 0 until puntas * 2) {
            val ang = -Math.PI / 2 + i * Math.PI / puntas
            val radio = if (i % 2 == 0) r else interno
            val x = cx + (cos(ang) * radio).toFloat()
            val y = cy + (sin(ang) * radio).toFloat()
            if (i == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
        }
        camino.close()
        p.style = Paint.Style.FILL
        p.color = conAlfa(color, alfa)
        canvas.drawPath(camino, p)
    }

    private fun copo(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        color: Int,
        giro: Float = 0f
    ) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            trazo.color = color
            trazo.strokeWidth = max(0.8f, r * 0.13f)
            for (i in 0 until 6) {
                val ang = i * Math.PI / 3
                val dx = (cos(ang) * r).toFloat()
                val dy = (sin(ang) * r).toFloat()
                canvas.drawLine(cx, cy, cx + dx, cy + dy, trazo)
                // Dos niveles de ramitas en V: copo detallado, no una cruz.
                for (nivel in 0 until 2) {
                    val base = 0.38f + nivel * 0.30f
                    val largo = r * (0.34f - nivel * 0.10f)
                    val bx = cx + dx * base
                    val by = cy + dy * base
                    canvas.drawLine(
                        bx, by,
                        bx + (cos(ang + 0.85f) * largo).toFloat(),
                        by + (sin(ang + 0.85f) * largo).toFloat(), trazo
                    )
                    canvas.drawLine(
                        bx, by,
                        bx + (cos(ang - 0.85f) * largo).toFloat(),
                        by + (sin(ang - 0.85f) * largo).toFloat(), trazo
                    )
                }
                // Punta en rombo.
                p.style = Paint.Style.FILL
                p.color = color
                canvas.drawCircle(cx + dx, cy + dy, max(0.7f, r * 0.07f), p)
            }
            p.style = Paint.Style.FILL
            p.color = color
            canvas.drawCircle(cx, cy, max(0.8f, r * 0.10f), p)
        }
    }

    private fun cristal(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        if (r <= 0f) return
        trazo.color = color
        trazo.strokeWidth = max(0.8f, r * 0.035f)
        for (i in 0 until 6) {
            val ang = i * Math.PI / 3
            val dx = (cos(ang) * r).toFloat()
            val dy = (sin(ang) * r).toFloat()
            canvas.drawLine(cx, cy, cx + dx, cy + dy, trazo)
            canvas.drawLine(
                cx + dx * 0.62f, cy + dy * 0.62f,
                cx + dx * 0.62f + (cos(ang + 0.7f) * r * 0.20f).toFloat(),
                cy + dy * 0.62f + (sin(ang + 0.7f) * r * 0.20f).toFloat(),
                trazo
            )
            canvas.drawLine(
                cx + dx * 0.62f, cy + dy * 0.62f,
                cx + dx * 0.62f + (cos(ang - 0.7f) * r * 0.20f).toFloat(),
                cy + dy * 0.62f + (sin(ang - 0.7f) * r * 0.20f).toFloat(),
                trazo
            )
        }
    }

    private fun murcielago(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        aleteo: Float,
        color: Int
    ) {
        if (r <= 0f) return
        val ala = r * (0.55f + 0.45f * abs(aleteo))
        camino.reset()
        camino.moveTo(cx, cy)
        camino.quadTo(cx - r * 0.55f, cy - ala, cx - r * 1.35f, cy - r * 0.22f)
        camino.quadTo(cx - r * 0.95f, cy + r * 0.30f, cx - r * 0.45f, cy + r * 0.18f)
        camino.quadTo(cx - r * 0.20f, cy + r * 0.48f, cx, cy + r * 0.22f)
        camino.quadTo(cx + r * 0.20f, cy + r * 0.48f, cx + r * 0.45f, cy + r * 0.18f)
        camino.quadTo(cx + r * 0.95f, cy + r * 0.30f, cx + r * 1.35f, cy - r * 0.22f)
        camino.quadTo(cx + r * 0.55f, cy - ala, cx, cy)
        camino.close()
        p.style = Paint.Style.FILL
        p.color = color
        canvas.drawPath(camino, p)
        // Orejas.
        camino.reset()
        camino.moveTo(cx - r * 0.20f, cy - r * 0.05f)
        camino.lineTo(cx - r * 0.34f, cy - r * 0.42f)
        camino.lineTo(cx - r * 0.06f, cy - r * 0.20f)
        camino.close()
        camino.moveTo(cx + r * 0.20f, cy - r * 0.05f)
        camino.lineTo(cx + r * 0.34f, cy - r * 0.42f)
        camino.lineTo(cx + r * 0.06f, cy - r * 0.20f)
        camino.close()
        canvas.drawPath(camino, p)
        // Cuerpo y ojos rojos brillantes.
        rect.set(cx - r * 0.16f, cy - r * 0.22f, cx + r * 0.16f, cy + r * 0.34f)
        canvas.drawOval(rect, p)
        p.color = conAlfa(0xFFFF1744.toInt(), 0.95f)
        canvas.drawCircle(cx - r * 0.07f, cy - r * 0.06f, max(0.8f, r * 0.045f), p)
        canvas.drawCircle(cx + r * 0.07f, cy - r * 0.06f, max(0.8f, r * 0.045f), p)
    }

    private fun calavera(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        giro: Float,
        color: Int
    ) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            val hueso = 0xFFF5F0E6.toInt()
            p.style = Paint.Style.FILL
            p.color = conAlfa(hueso, 0.90f)
            canvas.drawCircle(cx, cy - r * 0.18f, r * 0.52f, p)
            rect.set(cx - r * 0.34f, cy + r * 0.02f, cx + r * 0.34f, cy + r * 0.58f)
            canvas.drawRoundRect(rect, r * 0.18f, r * 0.18f, p)
            // Cuencas.
            p.color = conAlfa(0xFF1A1020.toInt(), 0.92f)
            canvas.drawCircle(cx - r * 0.22f, cy - r * 0.18f, r * 0.16f, p)
            canvas.drawCircle(cx + r * 0.22f, cy - r * 0.18f, r * 0.16f, p)
            camino.reset()
            camino.moveTo(cx, cy + r * 0.02f)
            camino.lineTo(cx - r * 0.10f, cy + r * 0.20f)
            camino.lineTo(cx + r * 0.10f, cy + r * 0.20f)
            camino.close()
            canvas.drawPath(camino, p)
            // Dientes.
            trazo.color = conAlfa(0xFF1A1020.toInt(), 0.65f)
            trazo.strokeWidth = max(0.7f, r * 0.045f)
            for (i in -2..2) {
                canvas.drawLine(
                    cx + i * r * 0.11f, cy + r * 0.30f,
                    cx + i * r * 0.11f, cy + r * 0.52f, trazo
                )
            }
            // Decoración floral de cempasúchil.
            val colores = intArrayOf(
                0xFFFFA000.toInt(), 0xFFE91E63.toInt(), 0xFF7C4DFF.toInt()
            )
            for (i in 0 until 6) {
                val ang = i * Math.PI / 3 + giro * 0.02f
                val px = cx + (cos(ang) * r * 0.72f).toFloat()
                val py = cy - r * 0.12f + (sin(ang) * r * 0.55f).toFloat()
                p.color = conAlfa(colores[i % colores.size], 0.75f)
                canvas.drawCircle(px, py, r * 0.10f, p)
                p.color = conAlfa(0xFFFFF176.toInt(), 0.85f)
                canvas.drawCircle(px, py, r * 0.035f, p)
            }
            p.color = conAlfa(colores[color % colores.size], 0.9f)
            canvas.drawCircle(cx, cy - r * 0.48f, r * 0.09f, p)
        }
    }

    private fun flor(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        giro: Float,
        color: Int,
        indice: Int
    ) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            p.style = Paint.Style.FILL
            for (i in 0 until 5) {
                val ang = i * Math.PI * 2 / 5
                val px = cx + (cos(ang) * r * 0.52f).toFloat()
                val py = cy + (sin(ang) * r * 0.52f).toFloat()
                p.color = conAlfa(color, 0.55f)
                canvas.drawCircle(px, py, r * 0.38f, p)
            }
            p.color = conAlfa(if (indice % 2 == 0) 0xFFFFF176.toInt() else 0xFFFFB300.toInt(), 0.9f)
            canvas.drawCircle(cx, cy, r * 0.24f, p)
            p.color = conAlfa(0xFF8D6E00.toInt(), 0.55f)
            for (i in 0 until 5) {
                val ang = i * Math.PI * 2 / 5
                canvas.drawCircle(
                    cx + (cos(ang) * r * 0.11f).toFloat(),
                    cy + (sin(ang) * r * 0.11f).toFloat(),
                    r * 0.035f, p
                )
            }
        }
    }

    private fun mariposa(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        aleteo: Float,
        color: Int
    ) {
        if (r <= 0f) return
        val ala = r * (0.35f + 0.65f * abs(aleteo))
        p.style = Paint.Style.FILL
        p.color = conAlfa(color, 0.60f)
        rect.set(cx - ala, cy - r * 0.55f, cx, cy + r * 0.10f)
        canvas.drawOval(rect, p)
        rect.set(cx, cy - r * 0.55f, cx + ala, cy + r * 0.10f)
        canvas.drawOval(rect, p)
        rect.set(cx - ala * 0.75f, cy - r * 0.05f, cx, cy + r * 0.55f)
        canvas.drawOval(rect, p)
        rect.set(cx, cy - r * 0.05f, cx + ala * 0.75f, cy + r * 0.55f)
        canvas.drawOval(rect, p)
        // Manchas en las alas.
        p.color = conAlfa(Color.WHITE, 0.35f)
        canvas.drawCircle(cx - ala * 0.55f, cy - r * 0.22f, r * 0.10f, p)
        canvas.drawCircle(cx + ala * 0.55f, cy - r * 0.22f, r * 0.10f, p)
        p.color = conAlfa(0xFF3E2723.toInt(), 0.8f)
        rect.set(cx - r * 0.06f, cy - r * 0.45f, cx + r * 0.06f, cy + r * 0.45f)
        canvas.drawRoundRect(rect, r * 0.06f, r * 0.06f, p)
        // Antenas con puntita.
        trazo.color = conAlfa(0xFF3E2723.toInt(), 0.8f)
        trazo.strokeWidth = max(0.7f, r * 0.045f)
        canvas.drawLine(cx, cy - r * 0.42f, cx - r * 0.28f, cy - r * 0.72f, trazo)
        canvas.drawLine(cx, cy - r * 0.42f, cx + r * 0.28f, cy - r * 0.72f, trazo)
        canvas.drawCircle(cx - r * 0.28f, cy - r * 0.72f, r * 0.055f, p)
        canvas.drawCircle(cx + r * 0.28f, cy - r * 0.72f, r * 0.055f, p)
    }

    private fun hoja(canvas: Canvas, cx: Float, cy: Float, r: Float, giro: Float, color: Int) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            camino.reset()
            camino.moveTo(cx, cy - r * 0.65f)
            camino.quadTo(cx + r * 0.62f, cy - r * 0.10f, cx, cy + r * 0.65f)
            camino.quadTo(cx - r * 0.62f, cy - r * 0.10f, cx, cy - r * 0.65f)
            camino.close()
            p.style = Paint.Style.FILL
            p.color = conAlfa(color, 0.55f)
            canvas.drawPath(camino, p)
            trazo.color = conAlfa(0xFF3E2723.toInt(), 0.35f)
            trazo.strokeWidth = max(0.6f, r * 0.05f)
            canvas.drawLine(cx, cy - r * 0.6f, cx, cy + r * 0.6f, trazo)
        }
    }

    private fun hojaTropical(canvas: Canvas, w: Float, h: Float, el: BackgroundScene.Element, t: Float) {
        val px = (if (el.x < 0.5f) 0.06f else 0.94f) * w
        val py = (0.55f + el.y * 0.4f) * h
        val r = el.tamano * densidadPx * escalaTamano
        canvas.withRotation((if (el.x < 0.5f) -25f else 25f) + sin(t * 0.3f + el.fase) * 6f, px, py) {
            camino.reset()
            camino.moveTo(px, py + r * 0.7f)
            camino.quadTo(px - r * 0.55f, py, px, py - r * 0.8f)
            camino.quadTo(px + r * 0.55f, py, px, py + r * 0.7f)
            camino.close()
            p.style = Paint.Style.FILL
            p.color = conAlfa(0xFF2E7D32.toInt(), 0.28f + 0.15f * el.profundidad)
            canvas.drawPath(camino, p)
            trazo.color = conAlfa(0xFF66BB6A.toInt(), 0.35f)
            trazo.strokeWidth = 1.2f * densidadPx
            canvas.drawLine(px, py + r * 0.6f, px, py - r * 0.7f, trazo)
        }
    }

    private fun corazon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        color: Int,
        alfa: Float
    ) {
        if (r <= 0f) return
        camino.reset()
        camino.moveTo(cx, cy + r * 0.75f)
        camino.cubicTo(
            cx - r * 1.35f, cy - r * 0.15f,
            cx - r * 0.55f, cy - r * 1.15f,
            cx, cy - r * 0.42f
        )
        camino.cubicTo(
            cx + r * 0.55f, cy - r * 1.15f,
            cx + r * 1.35f, cy - r * 0.15f,
            cx, cy + r * 0.75f
        )
        camino.close()
        p.style = Paint.Style.FILL
        p.color = conAlfa(color, alfa)
        canvas.drawPath(camino, p)
    }

    /**
     * Pinito de Navidad: tres pisos verdes, tronco, esferas rojas (y alguna
     * dorada/azul según variante) y estrellita dorada en la punta que
     * parpadea con `parpadeo` (0..1). Balanceo con `giro` grados.
     */
    private fun pinoNavidad(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        giro: Float,
        parpadeo: Float,
        variante: Int
    ) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            // Tronco.
            p.style = Paint.Style.FILL
            p.color = conAlfa(0xFF6D4C41.toInt(), 0.9f)
            rect.set(cx - r * 0.10f, cy + r * 0.72f, cx + r * 0.10f, cy + r * 1.02f)
            canvas.drawRect(rect, p)
            // Tres pisos de ramas verdes, de abajo hacia arriba.
            val verdes = intArrayOf(
                0xFF1B5E20.toInt(), 0xFF2E7D32.toInt(), 0xFF43A047.toInt()
            )
            for (piso in 0 until 3) {
                val ancho = r * (0.95f - piso * 0.26f)
                val baseY = cy + r * (0.82f - piso * 0.52f)
                val puntaY = baseY - r * 0.78f
                camino.reset()
                camino.moveTo(cx, puntaY)
                camino.quadTo(cx + ancho * 0.55f, baseY - r * 0.28f, cx + ancho, baseY)
                camino.quadTo(cx + ancho * 0.45f, baseY - r * 0.10f, cx, baseY - r * 0.06f)
                camino.quadTo(cx - ancho * 0.45f, baseY - r * 0.10f, cx - ancho, baseY)
                camino.quadTo(cx - ancho * 0.55f, baseY - r * 0.28f, cx, puntaY)
                camino.close()
                p.color = conAlfa(verdes[piso], 0.92f)
                canvas.drawPath(camino, p)
            }
            // Esferas rojas con brillo (alguna dorada/azul según la variante).
            val esferas = arrayOf(
                floatArrayOf(-0.52f, 0.58f), floatArrayOf(0.30f, 0.66f),
                floatArrayOf(0.62f, 0.38f), floatArrayOf(-0.28f, 0.24f),
                floatArrayOf(0.12f, 0.02f), floatArrayOf(-0.42f, -0.28f),
                floatArrayOf(0.34f, -0.42f), floatArrayOf(-0.10f, -0.62f)
            )
            for ((i, pos) in esferas.withIndex()) {
                val ex = cx + pos[0] * r
                val ey = cy + pos[1] * r
                val color = when {
                    i % 4 == 3 && variante == 1 -> 0xFFFFCA28.toInt()
                    i % 4 == 3 && variante == 2 -> 0xFF42A5F5.toInt()
                    else -> 0xFFE53935.toInt()
                }
                p.color = conAlfa(color, 0.95f)
                canvas.drawCircle(ex, ey, r * 0.11f, p)
                p.color = conAlfa(Color.WHITE, 0.75f)
                canvas.drawCircle(ex - r * 0.035f, ey - r * 0.035f, r * 0.032f, p)
            }
            // Estrellita dorada en la punta, parpadeando.
            estrella(
                canvas, cx, cy - r * 1.28f,
                r * (0.20f + 0.13f * parpadeo),
                0xFFFFD54F.toInt(), 0.45f + 0.55f * parpadeo
            )
        }
    }

    /**
     * Corazón de San Valentín: rojo, con alitas blancas de ángel que
     * aletean (`aleteo` -1..1) y flecha de cupido atravesándolo en diagonal.
     */
    private fun corazonCupido(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        color: Int,
        alfa: Float,
        aleteo: Float
    ) {
        if (r <= 0f) return
        // Alitas blancas detrás del corazón, tres plumas por lado.
        val batida = 0.55f + 0.45f * abs(aleteo)
        p.style = Paint.Style.FILL
        for (lado in intArrayOf(-1, 1)) {
            for (pluma in 0 until 3) {
                val largo = r * (1.05f - pluma * 0.22f) * batida
                val altoPluma = r * 0.34f
                val baseX = cx + lado * r * 0.55f
                val baseY = cy - r * (0.30f - pluma * 0.22f)
                camino.reset()
                camino.moveTo(baseX, baseY)
                camino.quadTo(
                    baseX + lado * largo * 0.55f,
                    baseY - altoPluma - r * 0.18f * abs(aleteo),
                    baseX + lado * largo,
                    baseY - altoPluma * 0.35f
                )
                camino.quadTo(
                    baseX + lado * largo * 0.50f,
                    baseY + altoPluma * 0.55f,
                    baseX, baseY + altoPluma * 0.45f
                )
                camino.close()
                p.color = conAlfa(Color.WHITE, alfa * (0.85f - pluma * 0.16f))
                canvas.drawPath(camino, p)
            }
        }
        // Corazón.
        corazon(canvas, cx, cy, r, color, alfa)
        // Brillo en el lóbulo izquierdo.
        p.color = conAlfa(Color.WHITE, alfa * 0.45f)
        canvas.drawCircle(cx - r * 0.42f, cy - r * 0.42f, r * 0.16f, p)
        // Flecha de cupido en diagonal: punta arriba a la derecha,
        // plumas abajo a la izquierda.
        val x1 = cx - r * 1.25f
        val y1 = cy + r * 0.85f
        val x2 = cx + r * 1.25f
        val y2 = cy - r * 0.85f
        trazo.color = conAlfa(0xFFFFD54F.toInt(), alfa)
        trazo.strokeWidth = max(1f, r * 0.09f)
        canvas.drawLine(x1, y1, x2, y2, trazo)
        // Punta triangular.
        camino.reset()
        camino.moveTo(x2 + r * 0.22f, y2 - r * 0.15f)
        camino.lineTo(x2 - r * 0.16f, y2 - r * 0.20f)
        camino.lineTo(x2 + r * 0.02f, y2 + r * 0.18f)
        camino.close()
        p.color = conAlfa(0xFFFFD54F.toInt(), alfa)
        canvas.drawPath(camino, p)
        // Plumas de la cola.
        camino.reset()
        camino.moveTo(x1, y1)
        camino.lineTo(x1 - r * 0.34f, y1 - r * 0.02f)
        camino.lineTo(x1 - r * 0.06f, y1 + r * 0.20f)
        camino.close()
        camino.moveTo(x1, y1)
        camino.lineTo(x1 + r * 0.02f, y1 + r * 0.34f)
        camino.lineTo(x1 - r * 0.20f, y1 + r * 0.06f)
        camino.close()
        p.color = conAlfa(0xFFFF80AB.toInt(), alfa)
        canvas.drawPath(camino, p)
    }

    private fun trebol(canvas: Canvas, cx: Float, cy: Float, r: Float, giro: Float, color: Int) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            p.style = Paint.Style.FILL
            p.color = color
            for (i in 0 until 3) {
                val ang = -Math.PI / 2 + i * Math.PI * 2 / 3
                val px = cx + (cos(ang) * r * 0.42f).toFloat()
                val py = cy + (sin(ang) * r * 0.42f).toFloat()
                canvas.drawCircle(px, py, r * 0.40f, p)
            }
            trazo.color = color
            trazo.strokeWidth = max(0.8f, r * 0.12f)
            canvas.drawLine(cx, cy + r * 0.25f, cx, cy + r * 1.05f, trazo)
        }
    }

    private fun huevo(canvas: Canvas, cx: Float, cy: Float, r: Float, giro: Float, color: Int) {
        if (r <= 0f) return
        canvas.withRotation(giro, cx, cy) {
            val colores = intArrayOf(
                0xFFEF5350.toInt(), 0xFF42A5F5.toInt(), 0xFF66BB6A.toInt(),
                0xFFFFCA28.toInt(), 0xFFAB47BC.toInt()
            )
            val base = colores[color % colores.size]
            p.style = Paint.Style.FILL
            p.color = conAlfa(0xFFFFF8E1.toInt(), 0.85f)
            rect.set(cx - r * 0.48f, cy - r * 0.68f, cx + r * 0.48f, cy + r * 0.68f)
            canvas.drawOval(rect, p)
            camino.reset()
            camino.addOval(rect, Path.Direction.CW)
            canvas.withSave {
                canvas.clipPath(camino)
                p.color = conAlfa(base, 0.75f)
                canvas.drawRect(cx - r * 0.55f, cy - r * 0.18f, cx + r * 0.55f, cy - r * 0.02f, p)
                canvas.drawRect(cx - r * 0.55f, cy + r * 0.20f, cx + r * 0.55f, cy + r * 0.34f, p)
                for (i in -1..1) {
                    canvas.drawCircle(cx + i * r * 0.24f, cy - r * 0.40f, r * 0.07f, p)
                    canvas.drawCircle(cx + i * r * 0.24f, cy + r * 0.48f, r * 0.07f, p)
                }
            }
        }
    }

    private fun conejo(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        if (r <= 0f) return
        p.style = Paint.Style.FILL
        p.color = conAlfa(0xFFF5F5F5.toInt(), 0.88f)
        rect.set(cx - r * 0.34f, cy - r * 1.15f, cx - r * 0.10f, cy - r * 0.10f)
        canvas.drawOval(rect, p)
        rect.set(cx + r * 0.10f, cy - r * 1.15f, cx + r * 0.34f, cy - r * 0.10f)
        canvas.drawOval(rect, p)
        canvas.drawCircle(cx, cy, r * 0.42f, p)
        p.color = conAlfa(color, 0.55f)
        rect.set(cx - r * 0.27f, cy - r * 1.08f, cx - r * 0.17f, cy - r * 0.22f)
        canvas.drawOval(rect, p)
        rect.set(cx + r * 0.17f, cy - r * 1.08f, cx + r * 0.27f, cy - r * 0.22f)
        canvas.drawOval(rect, p)
        p.color = conAlfa(0xFF263238.toInt(), 0.85f)
        canvas.drawCircle(cx - r * 0.15f, cy - r * 0.08f, r * 0.055f, p)
        canvas.drawCircle(cx + r * 0.15f, cy - r * 0.08f, r * 0.055f, p)
        p.color = conAlfa(0xFFFF8A80.toInt(), 0.9f)
        canvas.drawCircle(cx, cy + r * 0.10f, r * 0.07f, p)
    }

    private fun vela(canvas: Canvas, cx: Float, baseY: Float, r: Float, llama: Int) {
        if (r <= 0f) return
        p.style = Paint.Style.FILL
        p.color = conAlfa(0xFFFFF3E0.toInt(), 0.82f)
        rect.set(cx - r * 0.30f, baseY - r * 1.6f, cx + r * 0.30f, baseY)
        canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, p)
        p.color = conAlfa(llama, 0.90f)
        camino.reset()
        camino.moveTo(cx, baseY - r * 2.25f)
        camino.quadTo(cx + r * 0.30f, baseY - r * 1.85f, cx, baseY - r * 1.55f)
        camino.quadTo(cx - r * 0.30f, baseY - r * 1.85f, cx, baseY - r * 2.25f)
        camino.close()
        canvas.drawPath(camino, p)
    }

    private fun adorno(canvas: Canvas, cx: Float, topY: Float, r: Float, largo: Float, color: Int) {
        if (r <= 0f) return
        trazo.color = conAlfa(0xFFB0BEC5.toInt(), 0.35f)
        trazo.strokeWidth = 1.2f * densidadPx
        canvas.drawLine(cx, topY, cx, topY + largo, trazo)
        p.style = Paint.Style.FILL
        p.color = conAlfa(color, 0.70f)
        canvas.drawCircle(cx, topY + largo, r * 0.55f, p)
        p.color = conAlfa(Color.WHITE, 0.45f)
        canvas.drawCircle(cx - r * 0.18f, topY + largo - r * 0.18f, r * 0.12f, p)
    }

    private fun arbol(canvas: Canvas, cx: Float, baseY: Float, r: Float, color: Int) {
        if (r <= 0f) return
        p.style = Paint.Style.FILL
        p.color = color
        camino.reset()
        camino.moveTo(cx, baseY)
        camino.lineTo(cx - r * 0.08f, baseY - r * 0.75f)
        camino.lineTo(cx - r * 0.32f, baseY - r * 0.95f)
        camino.lineTo(cx - r * 0.12f, baseY - r * 0.98f)
        camino.lineTo(cx - r * 0.40f, baseY - r * 1.22f)
        camino.lineTo(cx - r * 0.14f, baseY - r * 1.18f)
        camino.lineTo(cx - r * 0.26f, baseY - r * 1.45f)
        camino.lineTo(cx, baseY - r * 1.20f)
        camino.lineTo(cx + r * 0.26f, baseY - r * 1.45f)
        camino.lineTo(cx + r * 0.14f, baseY - r * 1.18f)
        camino.lineTo(cx + r * 0.40f, baseY - r * 1.22f)
        camino.lineTo(cx + r * 0.12f, baseY - r * 0.98f)
        camino.lineTo(cx + r * 0.32f, baseY - r * 0.95f)
        camino.lineTo(cx + r * 0.08f, baseY - r * 0.75f)
        camino.lineTo(cx, baseY)
        camino.close()
        canvas.drawPath(camino, p)
    }

    private fun papelPicado(
        canvas: Canvas,
        w: Float,
        y: Float,
        cantidad: Int,
        alto: Float,
        t: Float,
        mexicano: Boolean
    ) {
        val ancho = w / cantidad
        trazo.color = conAlfa(0xFF90A4AE.toInt(), 0.30f)
        trazo.strokeWidth = 1f * densidadPx
        canvas.drawLine(0f, y, w, y, trazo)
        for (i in 0 until cantidad) {
            val x = i * ancho
            val color = if (mexicano) {
                when (i % 3) {
                    0 -> 0xFF006847.toInt()
                    1 -> 0xFFFFFFFF.toInt()
                    else -> 0xFFCE1126.toInt()
                }
            } else {
                colorFiesta(i)
            }
            val balanceo = sin(t * 0.9f + i * 0.7f) * alto * 0.12f
            p.style = Paint.Style.FILL
            p.color = conAlfa(color, 0.30f)
            rect.set(x + ancho * 0.08f, y + balanceo, x + ancho * 0.92f,
                y + balanceo + alto)
            canvas.drawRect(rect, p)
            // Triángulos troquelados.
            p.color = conAlfa(paleta.bg, 0.9f)
            camino.reset()
            camino.moveTo(x + ancho * 0.22f, y + balanceo + alto)
            camino.lineTo(x + ancho * 0.50f, y + balanceo + alto * 0.45f)
            camino.lineTo(x + ancho * 0.78f, y + balanceo + alto)
            camino.close()
            canvas.drawPath(camino, p)
            canvas.drawCircle(
                x + ancho * 0.5f, y + balanceo + alto * 0.22f,
                alto * 0.12f, p
            )
        }
    }

    private fun fuegos(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        vida: Float,
        color: Int
    ) {
        if (r <= 0f || vida <= 0f) return
        trazo.color = conAlfa(color, 0.65f * vida)
        trazo.strokeWidth = max(1f, 1.8f * densidadPx * vida)
        val rayos = 12
        for (i in 0 until rayos) {
            val ang = i * Math.PI * 2 / rayos
            val dx = (cos(ang) * r).toFloat()
            val dy = (sin(ang) * r).toFloat()
            canvas.drawLine(cx, cy, cx + dx, cy + dy, trazo)
            p.style = Paint.Style.FILL
            p.color = conAlfa(color, 0.75f * vida)
            canvas.drawCircle(cx + dx, cy + dy, 1.6f * densidadPx, p)
        }
        p.color = conAlfa(Color.WHITE, 0.55f * vida)
        canvas.drawCircle(cx, cy, 2.2f * densidadPx, p)
    }
}
