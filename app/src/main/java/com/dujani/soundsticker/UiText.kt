package com.dujani.soundsticker

import android.graphics.Typeface
import android.text.method.TransformationMethod
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.util.Locale

/**
 * Presentación en MAYÚSCULAS de toda la interfaz.
 *
 * La transformación se aplica en la capa de presentación (`TransformationMethod`),
 * no al dato: los archivos, rutas, comandos, mensajes enviados y valores
 * técnicos conservan su contenido exacto. El nombre oficial de la aplicación
 * se restaura como «SoundStickerStudio» después de pasar a mayúsculas, porque
 * es la única grafía válida del nombre visible.
 */
object UiText {

    const val MARCA = "SoundStickerStudio"

    /**
     * Marca de vista literal: los textos con esta etiqueta no se convierten a
     * mayúsculas. Se usa en el subtítulo «de stickers», que debe conservar su
     * grafía en minúsculas por decisión de diseño.
     */
    const val LITERAL = "ui-literal"

    /**
     * Marca histórica del antiguo subárbol excluido. La directiva actual exige
     * tipografía universal, así que ninguna vista queda fuera del escalado;
     * se conserva la constante para no romper llamadas existentes.
     */
    @Deprecated("La tipografía es universal: el Laboratorio ya no está excluido")
    const val LAB = "ui-lab"

    /** Etiqueta de las funciones principales: tamaño uniforme configurable. */
    const val FUNCION = "ui-funcion"

    /** Etiqueta de las descripciones de las funciones principales. */
    const val DESCRIPCION = "ui-descripcion"

    /**
     * Único tamaño para etiquetas funcionales: botones, opciones, menús,
     * herramientas, acciones y controles. Los títulos e informes conservan su
     * jerarquía propia.
     */
    const val FUNCTION_SP = 12f

    /**
     * Única familia y peso para etiquetas funcionales. Se aplica junto al
     * tamaño en [funcional] para que botones, opciones, menús y controles no
     * divergan según la pantalla que los crea.
     */
    val FUNCTION_TYPEFACE: Typeface =
        Typeface.create("sans-serif-medium", Typeface.BOLD)

    private val variantesMarca = Regex("(?i)sound\\s*sticker\\s*studio")
    private val transformacion = Mayusculas()

    fun mayusculas(texto: CharSequence?): CharSequence {
        if (texto == null) return ""
        val superior = texto.toString().uppercase(Locale.getDefault())
        return variantesMarca.replace(superior, MARCA)
    }

    /** Aplica mayúsculas y el tamaño funcional único a una jerarquía. */
    fun aplicar(raiz: View?) {
        aplicarInterno(raiz, false)
    }

    private fun aplicarInterno(raiz: View?, dentroDeControl: Boolean) {
        if (raiz == null) return
        if (raiz is EditText) {
            // Los campos de entrada conservan su texto y cursor; el contenido
            // técnico (KB, búsqueda, fechas) no se altera.
            return
        }
        val control = dentroDeControl || raiz.isClickable || raiz is Button
        if (raiz is TextView) {
            if (raiz.tag != LITERAL) raiz.transformationMethod = transformacion
            // Toda etiqueta dentro de un control (menú, opción, fila pulsable)
            // usa el tamaño funcional único; los títulos sueltos conservan su
            // jerarquía.
            if (control && raiz.text.length > 1) funcional(raiz)
        }
        if (raiz is ViewGroup) {
            for (i in 0 until raiz.childCount) {
                aplicarInterno(raiz.getChildAt(i), control)
            }
        }
    }

    /**
     * Recorre la jerarquía y unifica el tamaño de las etiquetas funcionales sin
     * tocar títulos, textos informativos ni campos de entrada.
     */
    fun aplicarTamanos(raiz: View?) {
        aplicarInterno(raiz, false)
    }

    fun funcional(vista: TextView?) {
        if (vista == null) return
        // Sin excepciones: tamaño de funciones principales, familia, peso,
        // cursiva y ancho son los personalizados en TEMAS → TIPOGRAFÍA,
        // no un 12 sp sans-serif-medium fijo.
        vista.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            AppearanceStore.funcionesSp() * AppearanceStore.factorGlobal()
        )
        vista.typeface = AppearanceStore.fuenteActual(vista.context)
        AppearanceStore.aplicarSintesis(vista)
        vista.setTextScaleX(AppearanceStore.anchoTexto())
    }

    private class Mayusculas : TransformationMethod {
        override fun getTransformation(
            source: CharSequence?,
            view: View?
        ): CharSequence = mayusculas(source)

        override fun onFocusChanged(
            view: View?,
            sourceText: CharSequence?,
            focused: Boolean,
            direction: Int,
            previouslyFocusedRect: android.graphics.Rect?
        ) {
            // Sin estado adicional.
        }
    }
}
