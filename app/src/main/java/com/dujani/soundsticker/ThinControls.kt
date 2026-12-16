/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Controles finos de toda la aplicación (pedido 2026-12-14): la pista y el
 * interruptor tienen la mitad de grosor que los controles anteriores de
 * Temas (pista ~14 dp → 7 dp; interruptor ~32 dp → 16 dp) y el círculo
 * también la mitad (pulgar ~20/24 dp → 10/12 dp). El área táctil se
 * mantiene cómoda (40 dp de alto) aunque el dibujo sea fino. El contorno
 * de pista, pulgar e interruptor es el global (`labBorder`): intensidad,
 * grosor y color de la personalización, en tiempo real.
 */
/**
 * Deslizador fino propio (sin el Slider de Material, cuyo pulgar y pista
 * no compartían eje y el círculo quedaba por encima de la barrita):
 * pista de 7 dp y círculo de 10 dp dibujados en la misma caja de 40 dp
 * con el mismo centro vertical, así el círculo queda exactamente
 * centrado sobre la barra en todo el recorrido. El color, si no se pasa
 * uno de categoría, es el acento vivo del tema: cambia al cambiar el
 * tema o la personalización, nunca un azul estático.
 */
@Composable
fun ThinSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    color: Color = Color.Unspecified,
    enabled: Boolean = true,
    descripcion: String? = null,
    onFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit
) {
    val paletaViva = rememberLabPalette()
    val colorEfectivo = if (color == Color.Unspecified) {
        Color(paletaViva.accent)
    } else {
        color
    }
    val pistaColor = Color(paletaViva.stroke)
    val fraccion = if (range.endInclusive > range.start) {
        ((value - range.start) / (range.endInclusive - range.start))
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    val formaPista = RoundedCornerShape(50)
    val alfa = if (enabled) 1f else 0.4f
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            // 135: semántica de deslizador ajustable para accesibilidad
            // (valor, rango, pasos y acción de fijar progreso).
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.coerceIn(range.start, range.endInclusive),
                    range = range,
                    steps = steps
                )
                stateDescription = descripcion
                    ?: "${value.toInt()} de ${range.endInclusive.toInt()}"
                if (enabled) {
                    setProgress { destino ->
                        val paso = if (steps > 0) {
                            (range.endInclusive - range.start) / (steps + 1)
                        } else {
                            0f
                        }
                        var nuevo = destino.coerceIn(
                            range.start, range.endInclusive
                        )
                        if (paso > 0f) {
                            nuevo = range.start + kotlin.math.round(
                                (nuevo - range.start) / paso
                            ) * paso
                        }
                        onChange(
                            nuevo.coerceIn(range.start, range.endInclusive)
                        )
                        onFinished?.invoke()
                        true
                    }
                }
            }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(range, steps) {
                            detectTapGestures { toque ->
                                onChange(
                                    valorDesdeX(
                                        toque.x, size.width.toFloat(),
                                        range, steps
                                    )
                                )
                                onFinished?.invoke()
                            }
                        }
                        .pointerInput(range, steps) {
                            detectHorizontalDragGestures(
                                onDragEnd = { onFinished?.invoke() },
                                onDragCancel = { onFinished?.invoke() }
                            ) { cambio, _ ->
                                cambio.consume()
                                onChange(
                                    valorDesdeX(
                                        cambio.position.x,
                                        size.width.toFloat(), range, steps
                                    )
                                )
                            }
                        }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        val anchoUtil = (maxWidth - 10.dp).coerceAtLeast(0.dp)
        // Pista centrada verticalmente en la caja.
        Box(
            Modifier
                .fillMaxWidth()
                .height(7.dp)
                .align(Alignment.Center)
                .clip(formaPista)
                .background(pistaColor.copy(alpha = 0.30f * alfa))
                .labBorder(
                    colorEfectivo.copy(alpha = 0.55f * alfa), formaPista
                )
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraccion)
                    .fillMaxHeight()
                    .clip(formaPista)
                    .background(colorEfectivo.copy(alpha = 0.55f * alfa))
            )
        }
        // Círculo con el mismo centro vertical que la pista.
        Box(
            Modifier
                .offset { IntOffset((anchoUtil * fraccion).roundToPx(), 0) }
                .align(Alignment.CenterStart)
                .size(10.dp)
                .clip(CircleShape)
                .background(colorEfectivo.copy(alpha = alfa))
                .labBorder(
                    colorEfectivo.copy(alpha = 0.75f * alfa), CircleShape
                )
        )
    }
}

private fun valorDesdeX(
    x: Float,
    anchoPx: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int
): Float {
    if (anchoPx <= 0f) return range.start
    val f = (x / anchoPx).coerceIn(0f, 1f)
    var valor = range.start + f * (range.endInclusive - range.start)
    if (steps > 0) {
        val paso = (range.endInclusive - range.start) / (steps + 1)
        if (paso > 0f) {
            valor = range.start +
                kotlin.math.round((valor - range.start) / paso) * paso
        }
    }
    return valor.coerceIn(range.start, range.endInclusive)
}

/** Interruptor fino: mitad de grosor y círculo mitad, contorno global. */
@Composable
fun ThinSwitch(
    checked: Boolean,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    descripcion: String? = null,
    onChange: ((Boolean) -> Unit)? = null
) {
    val paletaViva = rememberLabPalette()
    val color = if (color == Color.Unspecified) {
        Color(paletaViva.accent)
    } else {
        color
    }
    val forma = RoundedCornerShape(50)
    val animaciones = AnimacionesUi.activasCompose()
    val desplazamiento by animateDpAsState(
        targetValue = if (checked) 30.dp else 2.dp,
        animationSpec = if (animaciones) {
            androidx.compose.animation.core.tween(180)
        } else {
            snap()
        },
        label = "interruptorFino"
    )
    Box(
        modifier
            .width(52.dp)
            .height(40.dp)
            .then(
                if (onChange != null) {
                    // 135: toggleable publica estado conmutable y rol.
                    Modifier.toggleable(
                        value = checked,
                        role = Role.Switch,
                        onValueChange = { onChange(it) }
                    )
                } else {
                    Modifier.semantics {
                        stateDescription =
                            if (checked) "Activado" else "Desactivado"
                    }
                }
            )
            .semantics {
                if (descripcion != null) stateDescription = descripcion
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .width(44.dp)
                .height(16.dp)
                .clip(forma)
                .background(
                    if (checked) {
                        color.copy(alpha = 0.35f)
                    } else {
                        Color(palette.stroke).copy(alpha = 0.30f)
                    }
                )
                .labBorder(
                    if (checked) color.copy(alpha = 0.65f)
                    else Color(palette.stroke).copy(alpha = 0.65f),
                    forma
                )
        ) {
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            desplazamiento.roundToPx(),
                            2.dp.roundToPx()
                        )
                    }
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (checked) color else Color(palette.muted))
                    .labBorder(
                        if (checked) color.copy(alpha = 0.75f)
                        else Color(palette.muted).copy(alpha = 0.75f),
                        CircleShape
                    )
            )
        }
    }
}
