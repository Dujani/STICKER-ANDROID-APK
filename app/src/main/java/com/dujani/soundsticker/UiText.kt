/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.method.TransformationMethod
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.util.Locale

/**
 * Presentación en MAYÚSCULAS de toda la interfaz, sin excepción en lo
 * que la app muestra: textos, títulos, opciones, descripciones y
 * estados van en mayúsculas, también en Diagnóstico e Información.
 *
 * La transformación se aplica en la capa de presentación
 * (`TransformationMethod` en vistas Java y el `Text` global de Compose
 * en TextoMayusculas.kt), no al dato: lo que no debe alterarse —URL,
 * nombres de paquete, rutas, comandos, archivos, identificadores y
 * valores técnicos exactos— se conserva tal cual para no romper
 * funciones. Los mensajes enviados y el contenido guardado tampoco
 * cambian.
 */
object UiText {

    const val MARCA = "SoundStickerStudio"

    /**
     * Marca histórica de vista literal. La directiva actual es puras
     * mayúsculas sin excepción en la interfaz, así que ya ninguna vista
     * queda fuera; se conserva la constante por compatibilidad.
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

    private val transformacion = Mayusculas()

    /** Puras mayúsculas para mostrar; ver [MayusculasUi]. */
    fun mayusculas(texto: CharSequence?): CharSequence =
        MayusculasUi.aplicar(texto)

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
            raiz.transformationMethod = transformacion
            // Texto largo justificado sin excepción también en vistas
            // clásicas (párrafos y descripciones), con interlineado
            // normal (sin huecos entre líneas/párrafos) y margen
            // derecho igual al izquierdo: sin escala horizontal del
            // texto (dejaba hueco a la derecha), sin espaciado entre
            // letras, sin relleno de fuente y con el padding final
            // igualado al inicial.
            if (raiz.text.length >= 90) {
                raiz.justificationMode =
                    LineBreaker.JUSTIFICATION_MODE_INTER_WORD
                raiz.setLineSpacing(0f, 1f)
                raiz.includeFontPadding = false
                raiz.textScaleX = 1f
                raiz.letterSpacing = 0f
                if (raiz.paddingEnd != raiz.paddingStart) {
                    raiz.setPaddingRelative(
                        raiz.paddingStart, raiz.paddingTop,
                        raiz.paddingStart, raiz.paddingBottom
                    )
                }
            }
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
        ): CharSequence {
            val texto = mayusculas(source).toString()
            // Párrafos largos sin líneas en blanco entre ellos.
            return if (texto.trim().length >= 90) {
                texto.replace(Regex("\\n[ \\t]*\\n+"), "\n")
            } else texto
        }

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

/**
 * Lógica pura de mayúsculas de la interfaz, sin dependencias de
 * Android para poder probarla en JVM.
 */
object MayusculasUi {

    /**
     * Datos exactos que se conservan tal cual dentro de un texto en
     * mayúsculas: comandos entre comillas invertidas o «sticker …»,
     * URL, correos e identificadores con @, rutas, nombres de paquete,
     * archivos con extensión, comandos /… y hashes largos.
     */
    private val TOKEN_TECNICO = Regex(
        "`[^`]+`" +
            "|«(?:sticker|/)[^»]*»" +
            "|https?://\\S+|www\\.\\S+" +
            "|[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+" +
            "|@[A-Za-z0-9_]{3,}" +
            "|(?:~|\\.|/)[\\w.\\-/]+" +
            "|[A-Za-z]:\\\\[\\w.\\-\\\\]+" +
            "|\\b[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*){2,}\\b" +
            "|\\b[\\w\\-]+\\.(?:webp|ogg|opus|mp4|mp3|wav|m4a|zip|stk|" +
            "apk|json|txt|png|jpe?g|gif|kt|java|js|sh|xml|db)\\b" +
            "|(?<![\\w/])/[a-z][a-z0-9_]*\\b" +
            "|\\b[0-9a-f]{16,}\\b"
    )
    /**
     * Puras mayúsculas para mostrar, conservando exactos los datos
     * técnicos (URL, paquete, rutas, comandos y valores exactos).
     */
    fun aplicar(texto: CharSequence?): CharSequence {
        if (texto == null) return ""
        val original = texto.toString()
        val resultado = StringBuilder(original.length)
        var ultimo = 0
        for (token in TOKEN_TECNICO.findAll(original)) {
            resultado.append(
                original.substring(ultimo, token.range.first)
                    .uppercase(Locale.getDefault())
            )
            resultado.append(token.value)
            ultimo = token.range.last + 1
        }
        resultado.append(
            original.substring(ultimo).uppercase(Locale.getDefault())
        )
        return resultado.toString()
    }
}
