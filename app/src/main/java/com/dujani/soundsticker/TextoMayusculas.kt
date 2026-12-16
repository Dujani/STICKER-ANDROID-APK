/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp

/**
 * `Text` global de la interfaz Compose: puras MAYÚSCULAS sin excepción
 * en lo que la app muestra —textos, títulos, opciones, descripciones
 * y estados, también en Diagnóstico e Información—, conservando tal
 * cual los datos exactos (URL, nombres de paquete, rutas, comandos y
 * valores técnicos) mediante [MayusculasUi.aplicar].
 *
 * Todo texto largo (párrafos y descripciones) va JUSTIFICADO sin
 * excepción, aunque la pantalla pida centrado; los títulos y
 * etiquetas cortas conservan su alineación.
 *
 * Sustituye al `Text` de Material 3 y de MIUIX en todo el paquete:
 * las pantallas ya no importan aquellos, así ningún texto visible
 * queda en minúsculas por descuido. El dato original no se altera;
 * solo cambia su presentación. La salida de la terminal y el texto
 * que escribe el usuario en los campos no pasan por aquí.
 */
/** Texto largo = párrafo/descripción: siempre justificado. */
internal fun alineacionTexto(texto: String, pedida: TextAlign?): TextAlign? =
    if (texto.trim().length >= 90) TextAlign.Justify else pedida

internal fun esTextoLargo(texto: String): Boolean =
    texto.trim().length >= 90

/**
 * Párrafos sin huecos grandes: las líneas en blanco entre párrafos se
 * compactan a un solo salto y se quitan espacios al final de línea.
 * Solo presentación; el dato guardado no cambia.
 */
internal fun compactarParrafos(texto: String): String =
    if (!esTextoLargo(texto)) texto else texto
        .replace(Regex("[ \\t]+\\n"), "\n")
        .replace(Regex("\\n[ \\t]*\\n+"), "\n")

/**
 * Interlineado normal proporcional al tamaño REAL del texto.
 *
 * Causa de los huecos: el estilo global trae lineHeight de 20 sp
 * (para 14 sp) y los textos pequeños (8,5-9,5 sp) lo heredaban sin
 * declarar el suyo: cada línea ocupaba más del doble de su tamaño.
 * Aquí, si no se pide interlineado, se usa 1,25× el tamaño efectivo;
 * en texto largo justificado cualquier interlineado desproporcionado
 * (>1,4×) se recorta a 1,3×. El interlineado explícito razonable se
 * respeta tal cual.
 */
internal fun interlineadoNormal(
    textoLargo: Boolean,
    fontSize: TextUnit,
    pedido: TextUnit,
    style: TextStyle
): TextUnit {
    val efectivo = when {
        fontSize.type == TextUnitType.Sp && fontSize.value > 0f -> fontSize
        style.fontSize.type == TextUnitType.Sp &&
            style.fontSize.value > 0f -> style.fontSize
        else -> return pedido
    }
    if (pedido.type == TextUnitType.Sp && pedido.value > 0f) {
        return if (textoLargo && pedido.value > efectivo.value * 1.4f) {
            TextUnit(efectivo.value * 1.3f, TextUnitType.Sp)
        } else pedido
    }
    return TextUnit(efectivo.value * 1.25f, TextUnitType.Sp)
}

/**
 * Estilo del párrafo justificado con márgenes izquierdo y derecho
 * iguales: sin escala geométrica horizontal (un ancho condensado
 * 0,88 dibujaba el texto más estrecho que su caja y dejaba un hueco
 * grande a la derecha; uno expandido lo recortaba), sin espaciado
 * entre letras heredado (deja hueco tras el último carácter de cada
 * línea) y sin relleno de fuente ni recorte de interlineado que
 * añada aire arriba/abajo.
 */
internal fun estiloParrafoJustificado(style: TextStyle): TextStyle =
    style.copy(
        letterSpacing = 0.sp,
        textGeometricTransform = TextGeometricTransform(
            scaleX = 1f, skewX = 0f
        ),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.Both
        ),
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) {
    val largo = esTextoLargo(text)
    androidx.compose.material3.Text(
        text = MayusculasUi.aplicar(compactarParrafos(text)).toString(),
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        // En párrafo justificado el espaciado entre letras deja hueco
        // a la derecha: se anula para igualar ambos márgenes.
        letterSpacing = if (largo) 0.sp else letterSpacing,
        textDecoration = textDecoration,
        textAlign = alineacionTexto(text, textAlign),
        lineHeight = interlineadoNormal(largo, fontSize, lineHeight, style),
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = if (largo) estiloParrafoJustificado(style) else style
    )
}

/** Igual que [Text], conservando los estilos por tramos si la longitud no cambia. */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) {
    val largo = esTextoLargo(text.text)
    val transformado = MayusculasUi.aplicar(
        compactarParrafos(text.text)
    ).toString()
    val anotado = if (transformado.length == text.text.length) {
        AnnotatedString(
            transformado, text.spanStyles, text.paragraphStyles
        )
    } else {
        AnnotatedString(transformado)
    }
    androidx.compose.material3.Text(
        text = anotado,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = if (largo) 0.sp else letterSpacing,
        textDecoration = textDecoration,
        textAlign = alineacionTexto(text.text, textAlign),
        lineHeight = interlineadoNormal(largo, fontSize, lineHeight, style),
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = if (largo) estiloParrafoJustificado(style) else style
    )
}
