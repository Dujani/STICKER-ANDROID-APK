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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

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
    androidx.compose.material3.Text(
        text = MayusculasUi.aplicar(text).toString(),
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = alineacionTexto(text, textAlign),
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style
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
    val transformado = MayusculasUi.aplicar(text.text).toString()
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
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = alineacionTexto(text.text, textAlign),
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style
    )
}
