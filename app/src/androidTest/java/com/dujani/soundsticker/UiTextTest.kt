package com.dujani.soundsticker

import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tipografía funcional única: controles a 12 sp, títulos con su jerarquía. */
@RunWith(AndroidJUnit4::class)
class UiTextTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun controlesUsanElMismoTamanoFuncional() {
        val root = LinearLayout(context)
        val button = Button(context)
        button.text = "enviar pack"
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
        val option = TextView(context)
        option.text = "opción de menú"
        option.isClickable = true
        option.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 9f)
        val title = TextView(context)
        title.text = "INFORME COMPLETO"
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20f)
        root.addView(button)
        root.addView(option)
        root.addView(title)

        UiText.aplicar(root)

        val expected = UiText.FUNCTION_SP * context.resources.displayMetrics.scaledDensity
        assertEquals(expected, button.textSize, 0.5f)
        assertEquals(expected, option.textSize, 0.5f)
        // El título no es un control y conserva su tamaño.
        assertEquals(20f * context.resources.displayMetrics.scaledDensity,
                title.textSize, 0.5f)
        // La misma familia y peso en todos los controles.
        assertEquals(UiText.FUNCTION_TYPEFACE, button.typeface)
        assertEquals(UiText.FUNCTION_TYPEFACE, option.typeface)
        assertTrue("La familia funcional es la centralizada",
            button.typeface === UiText.FUNCTION_TYPEFACE)
        // La transformación de presentación sigue activa.
        val transformed = button.transformationMethod.getTransformation(button.text, button)
        assertTrue(transformed.toString().contains("ENVIAR PACK"))
    }
}
