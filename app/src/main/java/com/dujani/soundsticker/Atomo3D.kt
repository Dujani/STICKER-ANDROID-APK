/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import kotlin.math.cos
import kotlin.math.sin

/**
 * Motor 3D real dentro de la aplicación.
 *
 * SceneView 4.81.0 + Google Filament 1.77.3 (Apache-2.0), integrados
 * físicamente en la APK: bibliotecas nativas arm64, materiales
 * .filamat y entornos KTX viajan en el paquete final.
 *
 * Uso visible: el átomo héroe de la cabecera de la interfaz
 * original (núcleo PBR + tres anillos orbitales + electrones) con
 * los colores del tema activo. Se conserva tras retirar los diseños
 * futuristas en la 2.65.143, por orden expresa de Dujani.
 * Solo apariencia: ninguna función ni acción cambia. Detrás queda el
 * átomo 2D de siempre como respaldo si el 3D no renderiza.
 *
 * Perfil de rendimiento: teselación baja, 30 fps máximo, superficie
 * pequeña (64 dp) y animación detenida si el usuario redujo las
 * animaciones de la interfaz.
 */
@Composable
fun Atomo3D(palette: ThemeManager.Palette, modifier: Modifier = Modifier) {
    val animaciones = AnimacionesUi.activasCompose()
    val angulo = if (animaciones) {
        val transicion = rememberInfiniteTransition(label = "atomo3d")
        val a by transicion.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(9000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "giro"
        )
        a
    } else {
        35f
    }
    val acento = Color(palette.accent)
    val segundo = Color(palette.section[1])
    val tercero = Color(palette.section[2])
    SceneView(
        modifier = modifier,
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false,
        autoFitContent = true,
        frameRatePolicy = FrameRatePolicy.Continuous(maxFps = 30)
    ) {
        val matNucleo = remember(materialLoader, acento) {
            materialLoader.createColorInstance(
                acento, metallic = 0.85f, roughness = 0.18f, reflectance = 0.9f
            )
        }
        val matAnillo1 = remember(materialLoader, acento) {
            materialLoader.createColorInstance(
                acento, metallic = 0.9f, roughness = 0.12f, reflectance = 1f
            )
        }
        val matAnillo2 = remember(materialLoader, segundo) {
            materialLoader.createColorInstance(
                segundo, metallic = 0.9f, roughness = 0.12f, reflectance = 1f
            )
        }
        val matAnillo3 = remember(materialLoader, tercero) {
            materialLoader.createColorInstance(
                tercero, metallic = 0.9f, roughness = 0.12f, reflectance = 1f
            )
        }
        // Núcleo PBR con profundidad real (Filament).
        SphereNode(
            radius = 0.32f,
            stacks = 24,
            slices = 32,
            materialInstance = matNucleo,
            rotation = Rotation(y = angulo)
        )
        // Tres órbitas inclinadas como el icono aprobado.
        TorusNode(
            majorRadius = 0.85f,
            minorRadius = 0.035f,
            majorSegments = 64,
            minorSegments = 10,
            materialInstance = matAnillo1,
            rotation = Rotation(x = 72f, y = angulo)
        )
        TorusNode(
            majorRadius = 0.85f,
            minorRadius = 0.035f,
            majorSegments = 64,
            minorSegments = 10,
            materialInstance = matAnillo2,
            rotation = Rotation(x = 72f, y = angulo + 120f)
        )
        TorusNode(
            majorRadius = 0.85f,
            minorRadius = 0.035f,
            majorSegments = 64,
            minorSegments = 10,
            materialInstance = matAnillo3,
            rotation = Rotation(x = 72f, y = angulo + 240f)
        )
        // Electrones sobre las órbitas.
        for (k in 0..2) {
            val t = Math.toRadians((angulo * 2f + k * 120f).toDouble())
            SphereNode(
                radius = 0.11f,
                stacks = 16,
                slices = 24,
                materialInstance = listOf(matAnillo1, matAnillo2, matAnillo3)[k],
                position = Position(
                    x = (0.85f * cos(t)).toFloat(),
                    y = (0.30f * sin(t)).toFloat(),
                    z = (0.80f * sin(t)).toFloat()
                )
            )
        }
    }
}
