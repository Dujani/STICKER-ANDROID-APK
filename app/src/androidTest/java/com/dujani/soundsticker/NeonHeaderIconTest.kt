package com.dujani.soundsticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import com.dujani.soundsticker.dashboard.EqualizerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Icono neón de la cabecera: cada barra usa un color independiente de la
 * paleta neón, con halo, sin patrones sincronizados, conservando la geometría
 * original (5 barras, misma caja y mismo movimiento vertical).
 */
@RunWith(AndroidJUnit4::class)
class NeonHeaderIconTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private class Dibujo(val vista: EqualizerView, val bitmap: Bitmap)

    private fun dibujar(neon: Boolean): Dibujo {
        var vista: EqualizerView? = null
        var bitmap: Bitmap? = null
        instrumentation.runOnMainSync {
            val w = 400
            val h = 100
            val view = EqualizerView(context, neon)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, w, h)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            vista = view
            bitmap = bmp
        }
        return Dibujo(vista!!, bitmap!!)
    }

    @Suppress("UNCHECKED_CAST")
    private fun coloresInternos(vista: EqualizerView): IntArray {
        val campo = EqualizerView::class.java.getDeclaredField("colorActual")
        campo.isAccessible = true
        return campo.get(vista) as IntArray
    }

    @Test
    fun cadaBarraTieneUnColorNeonDistintoYConHalo() {
        val dibujo = dibujar(neon = true)
        val colores = coloresInternos(dibujo.vista)
        assertEquals("El icono conserva sus cinco barras", 5, colores.size)

        // Independencia real: ningún par de barras comparte color.
        for (i in colores.indices) {
            for (j in i + 1 until colores.size) {
                assertNotEquals(
                    "Las barras $i y $j no deben sincronizarse",
                    colores[i],
                    colores[j]
                )
            }
        }

        // Paleta neón: opacos y con al menos un canal muy brillante.
        for ((indice, color) in colores.withIndex()) {
            assertEquals(0xFF, Color.alpha(color))
            val brillo = maxOf(Color.red(color), Color.green(color), Color.blue(color))
            assertTrue("La barra $indice no es neón (brillo $brillo)", brillo >= 150)
        }

        // Las barras se pintan en su posición original y el halo las rodea.
        val w = dibujo.bitmap.width
        val h = dibujo.bitmap.height
        val gap = w * 0.055f
        val barWidth = (w - gap * 6) / 5f
        for (i in 0 until 5) {
            val centerX = (gap + i * (barWidth + gap) + barWidth / 2f).toInt()
            val barra = dibujo.bitmap.getPixel(centerX, h - 4)
            assertEquals("Barra $i opaca en su centro", 0xFF, Color.alpha(barra))
            val haloX = (gap + i * (barWidth + gap) - barWidth * 0.12f).toInt()
                .coerceIn(0, w - 1)
            // Cerca de la base de la barra el resplandor la rodea sin quedar
            // recortado por las esquinas redondeadas del halo.
            val halo = dibujo.bitmap.getPixel(haloX, h - 15)
            assertTrue("Barra $i sin halo neón", Color.alpha(halo) > 0)
        }
    }

    @Test
    fun elModoNormalSigueSiendoUnDegradadoUnico() {
        val dibujo = dibujar(neon = false)
        val colores = coloresInternos(dibujo.vista)
        // En modo normal no se usa la paleta neón multicolor: el shader del
        // tema pinta todas las barras y los colores internos no se actualizan.
        assertTrue(colores.all { it == colores[0] })
    }
}
