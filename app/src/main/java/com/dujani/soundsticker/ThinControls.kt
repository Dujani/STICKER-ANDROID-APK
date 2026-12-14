package com.dujani.soundsticker

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: ThemeManager.Palette,
    steps: Int = 0,
    color: Color = Color(palette.accent),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit
) {
    val fraccion = if (range.endInclusive > range.start) {
        ((value - range.start) / (range.endInclusive - range.start))
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    val formaPista = RoundedCornerShape(50)
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = onChange,
        onValueChangeFinished = onFinished,
        enabled = enabled,
        valueRange = range,
        steps = steps,
        modifier = modifier.fillMaxWidth().height(40.dp),
        colors = SliderDefaults.colors(
            thumbColor = color,
            activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent
        ),
        thumb = {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(labBorder(color.copy(alpha = 0.75f), CircleShape))
            )
        },
        track = {
            // Mismo alto que el circulo (10 dp) con la pista de 7 dp
            // centrada dentro: el centro del circulo queda exactamente
            // sobre el eje de la barra en todo el recorrido.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(formaPista)
                        .background(Color(palette.stroke).copy(alpha = 0.30f))
                        .then(labBorder(color.copy(alpha = 0.55f), formaPista))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraccion)
                            .fillMaxHeight()
                            .clip(formaPista)
                            .background(color.copy(alpha = 0.55f))
                    )
                }
            }
        }
    )
}

/** Interruptor fino: mitad de grosor y círculo mitad, contorno global. */
@Composable
fun ThinSwitch(
    checked: Boolean,
    palette: ThemeManager.Palette,
    color: Color = Color(palette.accent),
    modifier: Modifier = Modifier,
    onChange: ((Boolean) -> Unit)? = null
) {
    val forma = RoundedCornerShape(50)
    val desplazamiento by animateDpAsState(
        targetValue = if (checked) 30.dp else 2.dp,
        label = "interruptorFino"
    )
    Box(
        modifier
            .width(52.dp)
            .height(40.dp)
            .then(
                if (onChange != null) {
                    Modifier.clickable(role = Role.Switch) { onChange(!checked) }
                } else {
                    Modifier
                }
            ),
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
                .then(
                    labBorder(
                        if (checked) color.copy(alpha = 0.65f)
                        else Color(palette.stroke).copy(alpha = 0.65f),
                        forma
                    )
                )
        ) {
            Box(
                Modifier
                    .offset(x = desplazamiento, y = 2.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (checked) color else Color(palette.muted))
                    .then(
                        labBorder(
                            if (checked) color.copy(alpha = 0.75f)
                            else Color(palette.muted).copy(alpha = 0.75f),
                            CircleShape
                        )
                    )
            )
        }
    }
}
