package com.dujani.soundsticker

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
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
                agregar(9, 90f, 210f, variante = 1)
                agregar(90, 0.8f, 2.8f)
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
                agregar(170, 0.8f, 3.2f, profMin = 0.25f, profMax = 1.15f)
                agregar(1, 96f, 132f, variante = 1, yMin = 0.12f, yMax = 0.28f)
                agregar(5, 22f, 46f, variante = 2, yMin = 0.2f, yMax = 0.9f)
                agregar(10, 1.2f, 2.8f, variante = 3, colorMax = 3)
            }
            "cyberpunk" -> {
                agregar(95, 1.4f, 4.2f, profMin = 0.3f, profMax = 1.2f)
                agregar(20, 3f, 8f, variante = 1, colorMax = 4)
                agregar(12, 18f, 44f, variante = 2, colorMax = 4)
                agregar(8, 2f, 5f, variante = 3, colorMax = 3)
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
                agregar(130, 0.8f, 2.6f, profMin = 0.2f, profMax = 1f)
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
                val brillo = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.4f + el.fase))
                estrella(
                    canvas, px, py,
                    el.tamano * densidadPx * escalaTamano * (0.6f + el.profundidad),
                    colorElemento(el.color), 0.55f * brillo
                )
            }
        }
    }

    private fun nebulosa(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        for (el in e.elements) {
            if (el.variante == 1) {
                val px = envolver(el.x + sin(t * 0.025f + el.fase) * 0.03f) * w
                val py = envolver(el.y + cos(t * 0.02f + el.fase) * 0.03f) * h
                val radio = el.tamano * densidadPx * escalaTamano
                p.style = Paint.Style.FILL
                p.shader = RadialGradient(
                    px, py, radio,
                    intArrayOf(
                        conAlfa(colorElemento(el.color), 0.14f),
                        conAlfa(colorElemento(el.color), 0.04f),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(px, py, radio, p)
                p.shader = null
            } else {
                val px = envolver(el.x + t * 0.004f * el.velocidad) * w
                val py = envolver(el.y + sin(t * 0.5f + el.fase) * 0.01f) * h
                p.style = Paint.Style.FILL
                p.color = conAlfa(paleta.text, 0.18f + 0.35f * el.profundidad)
                canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano * 0.5f, p)
            }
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
            val brillo = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.1f * el.velocidad + el.fase))
            val radio = el.tamano * densidadPx * escalaTamano *
                (if (el.variante == 1) 1.35f else 0.55f + el.profundidad * 0.4f)
            estrella(canvas, px, py, radio, colorElemento(el.color), 0.25f + 0.65f * brillo)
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
     * Espacio: campo de estrellas con parpadeo, planeta con anillo y una
     * estrella fugaz periódica. Todo se mueve con el mismo reloj que el resto
     * de fondos; no hay fotogramas congelados.
     */
    private fun espacio(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        p.style = Paint.Style.FILL
        val planeta = e.elements.firstOrNull { it.variante == 1 }
        if (planeta != null) {
            val px = planeta.x * w
            val py = planeta.y * h
            val radio = planeta.tamano * densidadPx * escalaTamano * 0.55f
            p.shader = RadialGradient(
                px - radio * 0.35f, py - radio * 0.40f, radio * 1.65f,
                intArrayOf(
                    conAlfa(primario, 0.52f),
                    conAlfa(secundario, 0.20f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, radio, p)
            p.shader = null
            trazo.color = conAlfa(primario, 0.34f)
            trazo.strokeWidth = 1.8f * densidadPx
            rect.set(
                px - radio * 1.75f, py - radio * 0.42f,
                px + radio * 1.75f, py + radio * 0.42f
            )
            canvas.drawOval(rect, trazo)
            trazo.color = conAlfa(secundario, 0.22f)
            rect.set(
                px - radio * 1.42f, py - radio * 0.30f,
                px + radio * 1.42f, py + radio * 0.30f
            )
            canvas.drawOval(rect, trazo)
        }
        for (el in e.elements) {
            when (el.variante) {
                1 -> Unit
                2 -> {
                    val px = envolver(el.x + t * el.velocidad * 0.003f) * w
                    val py = el.y * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(primario, 0.18f + 0.25f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * 0.35f, p)
                }
                else -> {
                    val px = el.x * w
                    val py = envolver(
                        el.y + t * el.velocidad * 0.004f * signoY()
                    ) * h
                    val brillo = 0.35f + 0.65f * abs(sin(t * 1.4f + el.fase))
                    p.color = conAlfa(Color.WHITE, brillo * (0.35f + 0.55f * el.profundidad))
                    canvas.drawCircle(px, py, el.tamano * densidadPx * 0.55f, p)
                }
            }
        }
        // Estrella fugaz: aparece y cruza en diagonal cada ~14 s.
        val fase = envolver(t * 0.07f + 0.34f)
        if (fase < 0.22f) {
            val avance = fase / 0.22f
            val sx = w * (0.10f + avance * 0.72f)
            val sy = h * (0.10f + avance * 0.26f)
            trazo.strokeWidth = 2f * densidadPx
            for (i in 0 until 8) {
                val f = i / 8f
                trazo.color = conAlfa(Color.WHITE, (1f - f) * 0.65f)
                canvas.drawLine(
                    sx - i * 9f * densidadPx, sy + i * 3.4f * densidadPx,
                    sx - (i + 1) * 9f * densidadPx, sy + (i + 1) * 3.4f * densidadPx,
                    trazo
                )
            }
        }
    }

    /**
     * Cyberpunk: sol retro con franjas, rejilla en perspectiva, skyline neón y
     * partículas que suben. La rejilla avanza con t para que el horizonte no
     * sea una imagen fija.
     */
    private fun cyberpunk(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val horizonte = h * 0.62f
        val solX = w * 0.50f
        val solY = h * 0.38f
        val solR = min(w, h) * 0.19f
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            solX, solY, solR * 1.7f,
            intArrayOf(conAlfa(primario, 0.48f), conAlfa(secundario, 0.12f), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(solX, solY, solR * 1.7f, p)
        p.shader = null
        p.color = conAlfa(primario, 0.42f)
        canvas.drawCircle(solX, solY, solR, p)
        p.color = conAlfa(paleta.bg, 0.92f)
        for (i in 0 until 7) {
            val y = solY - solR * 0.55f + i * solR * 0.17f
            canvas.drawRect(solX - solR, y, solX + solR, y + solR * 0.055f, p)
        }
        // Rejilla del suelo en perspectiva.
        trazo.color = conAlfa(primario, 0.24f)
        trazo.strokeWidth = 1.2f * densidadPx
        for (i in 0..14) {
            val x = w * i / 14f
            canvas.drawLine(solX, horizonte, x, h, trazo)
        }
        val avance = (t * 0.18f) % 1f
        for (i in 0 until 12) {
            val f = (i + avance) / 12f
            val y = horizonte + (h - horizonte) * f * f
            trazo.color = conAlfa(secundario, 0.10f + 0.24f * f)
            canvas.drawLine(0f, y, w, y, trazo)
        }
        // Skyline: bloques con ventanas que parpadean.
        for (el in e.elements) {
            if (el.variante != 2) continue
            val bw = el.tamano * densidadPx * escalaTamano * 0.55f
            val bh = el.tamano * densidadPx * escalaTamano * (0.8f + el.profundidad)
            val bx = el.x * w
            p.style = Paint.Style.FILL
            p.color = conAlfa(mezclar(paleta.card, Color.BLACK, 0.25f), 0.72f)
            canvas.drawRect(bx, horizonte - bh, bx + bw, horizonte, p)
            val encendida = sin(t * 0.9f + el.fase) > -0.35f
            p.color = conAlfa(
                if (encendida) primario else secundario,
                0.30f + 0.35f * el.profundidad
            )
            canvas.drawRect(
                bx + bw * 0.18f, horizonte - bh * 0.82f,
                bx + bw * 0.36f, horizonte - bh * 0.68f, p
            )
            canvas.drawRect(
                bx + bw * 0.62f, horizonte - bh * 0.52f,
                bx + bw * 0.80f, horizonte - bh * 0.38f, p
            )
        }
        // Partículas verticales y línea de escaneo.
        for (el in e.elements) {
            if (el.variante == 2) continue
            val px = el.x * w
            val py = envolver(el.y - t * el.velocidad * 0.035f) * h
            p.color = conAlfa(
                if (el.variante == 1) secundario else primario,
                0.20f + 0.45f * el.profundidad
            )
            canvas.drawCircle(px, py, el.tamano * densidadPx * 0.30f, p)
        }
        val scan = envolver(t * 0.06f) * h
        trazo.color = conAlfa(primario, 0.30f)
        trazo.strokeWidth = 2f * densidadPx
        canvas.drawLine(0f, scan, w, scan, trazo)
    }

    /**
     * Fuego: resplandor inferior palpitante, lenguas de llama y ascuas que
     * suben con oscilación. La intensidad del brillo depende de sin(t).
     */
    private fun fuego(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val pulso = 0.80f + 0.20f * sin(t * 1.7f)
        for (i in 0 until 3) {
            val cx = w * (0.22f + i * 0.28f)
            val radio = min(w, h) * (0.24f + i * 0.04f)
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                cx, h * 1.02f, radio * pulso,
                intArrayOf(conAlfa(primario, 0.34f), conAlfa(secundario, 0.10f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, h * 1.02f, radio, p)
            p.shader = null
        }
        // Lenguas de llama dibujadas como curvas cerradas.
        for (i in 0 until 5) {
            val baseX = w * (0.06f + i * 0.22f)
            val alto = h * (0.10f + 0.05f * sin(t * 1.3f + i))
            val ancho = w * 0.055f
            camino.reset()
            camino.moveTo(baseX - ancho, h)
            camino.cubicTo(
                baseX - ancho * 0.7f, h - alto * 0.45f,
                baseX - ancho * 0.15f, h - alto * 0.72f,
                baseX + sin(t * 2.1f + i) * ancho * 0.35f, h - alto
            )
            camino.cubicTo(
                baseX + ancho * 0.35f, h - alto * 0.62f,
                baseX + ancho * 0.8f, h - alto * 0.35f,
                baseX + ancho, h
            )
            camino.close()
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(
                baseX, h, baseX, h - alto,
                intArrayOf(conAlfa(primario, 0.38f), conAlfa(secundario, 0.05f)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(camino, p)
            p.shader = null
        }
        // Ascuas: suben y se mecen.
        for (el in e.elements) {
            val px = envolver(
                el.x + sin(t * 0.9f + el.fase) * 0.035f
            ) * w
            val py = envolver(el.y - t * el.velocidad * 0.055f * (0.6f + el.profundidad)) * h
            val radio = el.tamano * densidadPx * escalaTamano * 0.38f
            p.style = Paint.Style.FILL
            p.color = conAlfa(
                if (el.variante % 2 == 0) primario else secundario,
                (0.25f + 0.55f * el.profundidad) *
                    (0.65f + 0.35f * abs(sin(t * 2.3f + el.fase)))
            )
            canvas.drawCircle(px, py, radio, p)
        }
    }

    /**
     * Océano: capas de olas sinusoidales, luz de superficie y burbujas que
     * ascienden. Cada capa se desplaza a distinta velocidad para dar
     * profundidad real.
     */
    private fun oceano(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            w * 0.76f, h * 0.12f, min(w, h) * 0.42f,
            intArrayOf(conAlfa(Color.WHITE, 0.16f), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.76f, h * 0.12f, min(w, h) * 0.42f, p)
        p.shader = null
        val capas = 5
        for (capa in 0 until capas) {
            val baseY = h * (0.42f + capa * 0.13f)
            val amplitud = h * (0.028f + capa * 0.006f)
            val frecuencia = 1.4f + capa * 0.55f
            val velocidad = 0.22f + capa * 0.08f
            camino.reset()
            camino.moveTo(0f, h)
            var x = 0f
            while (x <= w) {
                val y = baseY + sin(
                    x / w * 6.2831855f * frecuencia + t * velocidad
                ) * amplitud
                camino.lineTo(x, y)
                x += w / 48f
            }
            camino.lineTo(w, h)
            camino.close()
            val color = if (capa % 2 == 0) primario else secundario
            p.color = conAlfa(color, 0.10f + capa * 0.035f)
            canvas.drawPath(camino, p)
            trazo.color = conAlfa(Color.WHITE, 0.10f + capa * 0.03f)
            trazo.strokeWidth = 1.2f * densidadPx
            var linea = 0f
            while (linea <= w) {
                val y = baseY + sin(
                    linea / w * 6.2831855f * frecuencia + t * velocidad
                ) * amplitud
                canvas.drawPoint(linea, y, trazo)
                linea += w / 24f
            }
        }
        for (el in e.elements) {
            val px = envolver(
                el.x + sin(t * 0.55f + el.fase) * 0.02f
            ) * w
            val py = envolver(el.y - t * el.velocidad * 0.030f) * h
            val radio = el.tamano * densidadPx * escalaTamano * 0.32f
            p.style = Paint.Style.STROKE
            p.color = conAlfa(Color.WHITE, 0.14f + 0.30f * el.profundidad)
            p.strokeWidth = 1.2f * densidadPx
            canvas.drawCircle(px, py, radio, p)
        }
        p.style = Paint.Style.FILL
    }

    /**
     * Naturaleza: hierba que se mece, hojas que vuelan y luciérnagas. No es
     * una imagen estática: las briznas y las hojas cambian con t.
     */
    private fun naturaleza(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        val suelo = h * 0.88f
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            w * 0.22f, h * 0.18f, min(w, h) * 0.55f,
            intArrayOf(conAlfa(secundario, 0.18f), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.22f, h * 0.18f, min(w, h) * 0.55f, p)
        p.shader = null
        // Hierba: 70 briznas con viento sinusoidal.
        trazo.strokeWidth = 1.8f * densidadPx
        for (i in 0 until 70) {
            val x = w * i / 69f
            val alto = h * (0.035f + 0.045f * abs(sin(i * 1.7f + 0.4f)))
            val viento = sin(t * 1.1f + i * 0.23f) * w * 0.012f
            trazo.color = conAlfa(secundario, 0.22f + 0.18f * (i % 3) / 2f)
            canvas.drawLine(x, suelo, x + viento, suelo - alto, trazo)
        }
        // Hojas y luciérnagas.
        for (el in e.elements) {
            val px = envolver(el.x + t * el.velocidad * 0.018f) * w
            val py = envolver(
                el.y + sin(t * 0.8f + el.fase) * 0.04f +
                    t * el.velocidad * 0.012f * signoY()
            ) * h
            when (el.variante) {
                0 -> hoja(
                    canvas, px, py,
                    el.tamano * densidadPx * escalaTamano * 0.55f,
                    el.giro + t * 40f, conAlfa(colorOtono(el.color), 0.55f)
                )
                1 -> {
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(
                        Color.WHITE,
                        (0.28f + 0.55f * el.profundidad) *
                            (0.45f + 0.55f * abs(sin(t * 2.4f + el.fase)))
                    )
                    canvas.drawCircle(px, py, el.tamano * densidadPx * 0.45f, p)
                }
                else -> {
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(colorElemento(el.color), 0.14f + 0.22f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * 0.7f, p)
                }
            }
        }
    }

    /**
     * Aurora: cortinas verticales translúcidas que ondulan a distintas
     * velocidades sobre un cielo estrellado. El degradado no se repinta por
     * fotograma fuera del área de cada cortina.
     */
    private fun aurora(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        p.style = Paint.Style.FILL
        for (el in e.elements) {
            if (el.variante >= 1) continue
            val px = el.x * w
            val py = el.y * h
            val brillo = 0.30f + 0.70f * abs(sin(t * 1.1f + el.fase))
            p.color = conAlfa(Color.WHITE, brillo * 0.65f)
            canvas.drawCircle(px, py, el.tamano * densidadPx * 0.50f, p)
        }
        val cortinas = 4
        for (i in 0 until cortinas) {
            val centro = w * (0.18f + i * 0.22f)
            val ancho = w * (0.11f + 0.025f * sin(t * 0.30f + i))
            val faseCortina = t * 0.35f + i * 1.3f
            camino.reset()
            var paso = 0
            while (paso <= 14) {
                val y = h * paso / 14f
                val dx = sin(faseCortina + y / h * 5.0f) * w * 0.045f +
                    sin(faseCortina * 0.5f + y / h * 2.0f) * w * 0.018f
                if (paso == 0) camino.moveTo(centro + dx, y)
                else camino.lineTo(centro + dx, y)
                paso++
            }
            while (paso >= 0) {
                val y = h * paso / 14f
                val dx = sin(faseCortina + y / h * 5.0f + 0.8f) * w * 0.045f +
                    sin(faseCortina * 0.5f + y / h * 2.0f + 0.8f) * w * 0.018f
                camino.lineTo(centro + ancho + dx, y)
                paso--
            }
            camino.close()
            val color = when (i % 3) {
                0 -> secundario
                1 -> primario
                else -> colorFiesta(i)
            }
            p.shader = LinearGradient(
                centro, 0f, centro + ancho, h,
                intArrayOf(
                    conAlfa(color, 0f),
                    conAlfa(color, 0.22f),
                    conAlfa(color, 0.10f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.30f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(camino, p)
            p.shader = null
        }
        // Resplandor del horizonte.
        p.shader = LinearGradient(
            0f, h * 0.70f, 0f, h,
            intArrayOf(Color.TRANSPARENT, conAlfa(secundario, 0.09f)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.70f, w, h, p)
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
                    canvas.save()
                    canvas.rotate(el.giro + t * 30f * el.velocidad, px, py)
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFA726.toInt(), 0.45f + 0.35f * el.profundidad)
                    rect.set(px - el.tamano, py - el.tamano * 0.45f,
                        px + el.tamano, py + el.tamano * 0.45f)
                    canvas.drawOval(rect, p)
                    canvas.restore()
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
                    canvas.save()
                    canvas.rotate(el.giro + t * 45f, px, py)
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(colorElemento(el.color), 0.35f + 0.35f * el.profundidad)
                    rect.set(px - el.tamano, py - el.tamano * 0.42f,
                        px + el.tamano, py + el.tamano * 0.42f)
                    canvas.drawOval(rect, p)
                    canvas.restore()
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
                canvas.save()
                canvas.rotate(giro * 57.2958f, origenX, -h * 0.1f)
                camino.reset()
                camino.moveTo(origenX - el.tamano * 0.3f, -h * 0.1f)
                camino.lineTo(origenX + el.tamano * 0.3f, -h * 0.1f)
                camino.lineTo(origenX + el.tamano * 1.3f, h * 1.1f)
                camino.lineTo(origenX - el.tamano * 1.3f, h * 1.1f)
                camino.close()
                p.style = Paint.Style.FILL
                p.color = conAlfa(0xFFFFE082.toInt(), 0.035f + 0.02f * el.profundidad)
                canvas.drawPath(camino, p)
                canvas.restore()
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
                    canvas.save()
                    canvas.rotate(el.giro + t * 120f * el.velocidad, px, py)
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(colorFiesta(el.color), 0.55f + 0.35f * el.profundidad)
                    rect.set(px - el.tamano * 0.5f, py - el.tamano * 0.22f,
                        px + el.tamano * 0.5f, py + el.tamano * 0.22f)
                    canvas.drawRect(rect, p)
                    canvas.restore()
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

    private fun independencia(canvas: Canvas, w: Float, h: Float, t: Float, e: BackgroundScene) {
        papelPicado(canvas, w, h * 0.04f, 10, 0.032f, t, true)
        for (el in e.elements) {
            when (el.variante) {
                0 -> {
                    val px = envolver(
                        el.x + sin(t * 0.5f + el.fase) * 0.035f
                    ) * w
                    val py = envolver(el.y + t * el.velocidad * 0.045f * signoY()) * h
                    canvas.save()
                    canvas.rotate(el.giro + t * 110f * el.velocidad, px, py)
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(colorMexico(el.color), 0.55f + 0.35f * el.profundidad)
                    rect.set(px - el.tamano * 0.5f, py - el.tamano * 0.22f,
                        px + el.tamano * 0.5f, py + el.tamano * 0.22f)
                    canvas.drawRect(rect, p)
                    canvas.restore()
                }
                1 -> {
                    val px = envolver(el.x + t * 0.008f) * w
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(colorMexico(el.color), 0.20f + 0.20f * el.profundidad)
                    canvas.drawRect(
                        px - el.tamano * 0.5f, 0f,
                        px + el.tamano * 0.5f, h * 0.10f, p
                    )
                }
                else -> {
                    val px = envolver(el.x + t * 0.01f) * w
                    val py = envolver(el.y + sin(t * 0.6f + el.fase) * 0.02f) * h
                    p.style = Paint.Style.FILL
                    p.color = conAlfa(0xFFFFF59D.toInt(), 0.28f + 0.35f * el.profundidad)
                    canvas.drawCircle(px, py, el.tamano * densidadPx * escalaTamano, p)
                }
            }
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
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.restore()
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
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.restore()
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
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.restore()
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
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.restore()
    }

    private fun hojaTropical(canvas: Canvas, w: Float, h: Float, el: BackgroundScene.Element, t: Float) {
        val px = (if (el.x < 0.5f) 0.06f else 0.94f) * w
        val py = (0.55f + el.y * 0.4f) * h
        val r = el.tamano * densidadPx * escalaTamano
        canvas.save()
        canvas.rotate(
            (if (el.x < 0.5f) -25f else 25f) + sin(t * 0.3f + el.fase) * 6f,
            px, py
        )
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
        canvas.restore()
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
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.restore()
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
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.restore()
    }

    private fun huevo(canvas: Canvas, cx: Float, cy: Float, r: Float, giro: Float, color: Int) {
        if (r <= 0f) return
        canvas.save()
        canvas.rotate(giro, cx, cy)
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
        canvas.save()
        canvas.clipPath(camino)
        p.color = conAlfa(base, 0.75f)
        canvas.drawRect(cx - r * 0.55f, cy - r * 0.18f, cx + r * 0.55f, cy - r * 0.02f, p)
        canvas.drawRect(cx - r * 0.55f, cy + r * 0.20f, cx + r * 0.55f, cy + r * 0.34f, p)
        for (i in -1..1) {
            canvas.drawCircle(cx + i * r * 0.24f, cy - r * 0.40f, r * 0.07f, p)
            canvas.drawCircle(cx + i * r * 0.24f, cy + r * 0.48f, r * 0.07f, p)
        }
        canvas.restore()
        canvas.restore()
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
