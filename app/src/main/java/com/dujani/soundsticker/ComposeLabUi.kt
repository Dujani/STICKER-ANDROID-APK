/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Sistema visual compartido por las pantallas Compose nuevas. */
@Composable
fun LabTheme(palette: ThemeManager.Palette, content: @Composable () -> Unit) {
    // Conserva la tipografía del proveedor global: un MaterialTheme anidado
    // sin `typography` volvería a la fuente predeterminada de Material 3.
    androidx.compose.material3.MaterialTheme(
        colorScheme = esquemaTema(LocalContext.current, palette),
        typography = androidx.compose.material3.MaterialTheme.typography,
        content = content
    )
}

/**
 * Fondo futurista compartido: malla, halos y partículas animadas.
 * Se dibuja en un único Canvas para no crear decenas de nodos.
 */
@Composable
fun LabBackground(palette: ThemeManager.Palette, styleOverride: Int? = null) {
    val context = LocalContext.current
    val style = styleOverride ?: ThemeManager.getBackgroundStyle(context)
    val progress = if (AnimacionesUi.activasCompose()) {
        val transition = rememberInfiniteTransition(label = "lab-background")
        val fase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14000, easing = LinearEasing)
            ),
            label = "lab-progress"
        )
        fase
    } else {
        0f
    }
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

        when (style) {
            ThemeManager.BG_PARTICLES -> {
                for (i in 0 until 60) {
                    val x = ((i * 0.618f + progress * (0.12f + (i % 7) * 0.02f)) % 1f) *
                        size.width
                    val y = ((i * 0.37f + progress * (0.08f + (i % 5) * 0.02f)) % 1f) *
                        size.height
                    drawCircle(
                        color = Color(palette.accent).copy(alpha = 0.12f + (i % 4) * 0.05f),
                        radius = 1.2f + (i % 5) * 0.7f,
                        center = Offset(x, y)
                    )
                }
            }
            ThemeManager.BG_MATRIX -> {
                val columns = 18
                val step = size.width / columns
                for (c in 0 until columns) {
                    val base = (c * 37 % 100) / 100f
                    for (segment in 0 until 6) {
                        val y = ((base + progress * (0.4f + (c % 5) * 0.1f) +
                            segment * 0.17f) % 1f) * size.height
                        drawLine(
                            color = Color(palette.green).copy(
                                alpha = 0.08f + (segment % 3) * 0.05f
                            ),
                            start = Offset(c * step + step * 0.4f, y),
                            end = Offset(c * step + step * 0.4f, y + step * 1.2f),
                            strokeWidth = 2f
                        )
                    }
                }
            }
            ThemeManager.BG_GALAXY -> {
                for (i in 0 until 120) {
                    val x = ((i * 0.754877f) % 1f) * size.width
                    val y = ((i * 0.569840f) % 1f) * size.height
                    val twinkle = 0.35f + 0.65f * ((i % 7) / 7f)
                    drawCircle(
                        color = Color(palette.text).copy(alpha = 0.25f * twinkle),
                        radius = 0.8f + (i % 4) * 0.7f,
                        center = Offset(x, y)
                    )
                }
                drawCircle(
                    color = Color(palette.section[2]).copy(alpha = 0.12f),
                    radius = size.minDimension * 0.30f,
                    center = Offset(size.width * 0.55f, size.height * 0.35f)
                )
            }
            ThemeManager.BG_NEBULA -> {
                val colors = intArrayOf(
                    palette.accent, palette.green, palette.amber,
                    palette.section[3], palette.accent
                )
                for (i in 0 until 5) {
                    val x = (0.15f + i * 0.17f) * size.width
                    val y = (0.25f + (i * 0.13f)) * size.height
                    drawCircle(
                        color = Color(colors[i % colors.size]).copy(alpha = 0.08f),
                        radius = size.minDimension * (0.28f + (i % 3) * 0.08f),
                        center = Offset(x, y)
                    )
                }
            }
            ThemeManager.BG_CIRCUITS -> {
                val step = size.width / 10f
                for (i in 0 until 9) {
                    var x = 0f
                    var y = (i * 0.19f) * size.height
                    for (j in 0 until 5) {
                        x += step
                        val ny = (((i * 31 + j * 17 + (progress * 100).toInt()) % 90) /
                            90f) * size.height
                        drawLine(
                            color = Color(palette.accent).copy(alpha = 0.10f),
                            start = Offset(x - step, y),
                            end = Offset(x, ny),
                            strokeWidth = 1.5f
                        )
                        y = ny
                    }
                }
                val scanY = progress * size.height
                drawLine(
                    color = Color(palette.amber).copy(alpha = 0.14f),
                    start = Offset(0f, scanY),
                    end = Offset(size.width, scanY),
                    strokeWidth = 2f
                )
            }
            else -> {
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
    }
}
