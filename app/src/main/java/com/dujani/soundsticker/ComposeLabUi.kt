package com.dujani.soundsticker

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Sistema visual compartido por las pantallas Compose nuevas. */
@Composable
fun LabTheme(palette: ThemeManager.Palette, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Color(palette.accent),
        onPrimary = Color(palette.bg),
        secondary = Color(palette.amber),
        onSecondary = Color(palette.bg),
        background = Color(palette.bg),
        onBackground = Color(palette.text),
        surface = Color(palette.card),
        onSurface = Color(palette.text),
        surfaceVariant = Color(palette.card),
        onSurfaceVariant = Color(palette.muted),
        error = Color(palette.red)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

/**
 * Fondo futurista compartido: malla, halos y partículas animadas.
 * Se dibuja en un único Canvas para no crear decenas de nodos.
 */
@Composable
fun LabBackground(palette: ThemeManager.Palette) {
    val transition = rememberInfiniteTransition(label = "lab-background")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing)
        ),
        label = "lab-progress"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(
                    Color(palette.bg),
                    Color(palette.card).copy(alpha = 0.55f),
                    Color(palette.bg)
                )
            )
        )
        val grid = size.width / 12f
        for (i in 0..12) {
            drawLine(
                color = Color(palette.accent).copy(alpha = 0.05f),
                start = Offset(i * grid, 0f),
                end = Offset(i * grid, size.height),
                strokeWidth = 1f
            )
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = Color(palette.accent).copy(alpha = 0.035f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += grid
        }
        drawCircle(
            color = Color(palette.accent).copy(alpha = 0.10f),
            radius = size.minDimension * 0.42f,
            center = Offset(size.width * 0.86f, size.height * 0.10f)
        )
        drawCircle(
            color = Color(palette.amber).copy(alpha = 0.06f),
            radius = size.minDimension * 0.35f,
            center = Offset(size.width * 0.08f, size.height * 0.78f)
        )
        for (i in 0 until 26) {
            val seed = i * 0.618f
            val speed = 0.18f + (i % 5) * 0.045f
            val x = ((seed + progress * speed) % 1f) * size.width
            val baseY = ((i * 37) % 100) / 100f * size.height
            val py = (baseY + progress * 46f) % size.height
            drawCircle(
                color = Color(palette.accent).copy(
                    alpha = 0.16f + (i % 3) * 0.05f
                ),
                radius = 1.1f + (i % 4) * 0.55f,
                center = Offset(x, py)
            )
        }
        val scanY = progress * size.height
        drawLine(
            color = Color(palette.accent).copy(alpha = 0.20f),
            start = Offset(0f, scanY),
            end = Offset(size.width, scanY),
            strokeWidth = 2f
        )
    }
}
