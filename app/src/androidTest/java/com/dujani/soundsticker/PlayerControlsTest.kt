package com.dujani.soundsticker

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** La fila «-5 s · Reproducir · Pausar · +5 s» debe ser única y equidistante. */
@RunWith(AndroidJUnit4::class)
class PlayerControlsTest {

    @Test
    fun losCuatroControlesCompartenFilaAnchoYSeparacion() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { actividad ->
                val botones = ArrayList<Button>()
                recolectar(actividad.findViewById(android.R.id.content), botones)
                val atras = botones.first { it.text.contains("-5", true) }
                val reproducir = botones.first { it.text.contains("REPRODUCIR", true) }
                val pausar = botones.first { it.text.contains("PAUSAR", true) }
                val adelante = botones.first { it.text.contains("+5", true) }
                val fila = atras.parent as? LinearLayout
                assertNotNull(fila)
                assertEquals(LinearLayout.HORIZONTAL, fila!!.orientation)
                assertSame(fila, reproducir.parent)
                assertSame(fila, pausar.parent)
                assertSame(fila, adelante.parent)
                assertEquals(4, fila.childCount)

                val ancho = actividad.resources.displayMetrics.widthPixels
                fila.measure(
                    View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                val medidos = (0 until fila.childCount).map { fila.getChildAt(it).measuredWidth }
                assertTrue("anchos=$medidos", medidos.max() - medidos.min() <= 1)
                for (i in 1 until fila.childCount) {
                    val lp = fila.getChildAt(i).layoutParams as LinearLayout.LayoutParams
                    assertEquals(1f, lp.weight, 0.001f)
                    assertTrue("separación $i=${lp.leftMargin}", lp.leftMargin > 0)
                }
            }
        }
    }

    private fun recolectar(vista: View?, salida: MutableList<Button>) {
        if (vista is Button) salida.add(vista)
        if (vista is ViewGroup) {
            for (i in 0 until vista.childCount) recolectar(vista.getChildAt(i), salida)
        }
    }
}
