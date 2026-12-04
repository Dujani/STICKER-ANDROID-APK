package com.dujani.soundsticker

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.isActive

/**
 * Reloj visual compartido. Al cambiar de pantalla la animación continúa en la
 * misma fase en lugar de reiniciarse desde cero.
 */
object GlobalBackgroundClock {
    fun segundos(): Float =
        (SystemClock.elapsedRealtime() % 3_600_000L) / 1000f
}

/**
 * Componente global único para todas las pantallas Compose.
 *
 * · Un solo Canvas y un único renderizador por pantalla.
 * · Se pausa cuando la actividad no está en primer plano.
 * · Respeta «reducir movimiento» del sistema.
 * · El fondo queda detrás del contenido y no consume toques.
 */
@Composable
fun GlobalAnimatedBackground(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    styleOverride: String? = null
) {
    val context = LocalContext.current
    val densidad = LocalDensity.current.density
    LaunchedEffect(Unit) {
        BackgroundStore.iniciar(context)
        BackgroundStore.preparar(context)
    }
    val ajustes by BackgroundStore.estado.collectAsStateWithLifecycle()

    val propietario = LocalLifecycleOwner.current
    var visible by remember {
        mutableFloatStateOf(
            if (propietario.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) 1f else 0f
        )
    }
    DisposableEffect(propietario) {
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_RESUME -> visible = 1f
                Lifecycle.Event.ON_PAUSE -> visible = 0f
                else -> Unit
            }
        }
        propietario.lifecycle.addObserver(observador)
        onDispose { propietario.lifecycle.removeObserver(observador) }
    }

    val reducido = remember { !ValueAnimator.areAnimatorsEnabled() }
    val efectivo = remember(
        ajustes.autoSeason, ajustes.hemisphere, ajustes.region,
        ajustes.customStart, ajustes.customEnd, ajustes.customEffect,
        ajustes.effect, styleOverride
    ) {
        styleOverride ?: SeasonCalendar.efectoEfectivo(ajustes)
    }
    val ajustesEfectivos = remember(ajustes, efectivo) {
        ajustes.copy(effect = efectivo)
    }
    var tiempo by remember { mutableFloatStateOf(GlobalBackgroundClock.segundos()) }
    val renderizador = remember { BackgroundRenderer() }

    LaunchedEffect(visible, reducido, ajustes.speed) {
        if (visible <= 0f || reducido) return@LaunchedEffect
        var anterior = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { ahora ->
                val delta = ((ahora - anterior) / 1_000_000_000.0).toFloat()
                anterior = ahora
                tiempo += delta.coerceIn(0f, 0.08f)
            }
        }
    }

    Crossfade(
        targetState = efectivo,
        animationSpec = tween(durationMillis = 700),
        label = "fondo-global-transicion"
    ) { efectoVisible ->
        val escena = remember(efectoVisible, ajustesEfectivos.density) {
            BackgroundSceneFactory.crear(ajustesEfectivos.copy(effect = efectoVisible))
        }
        Canvas(modifier = modifier.fillMaxSize()) {
            drawIntoCanvas { lienzo ->
                renderizador.dibujar(
                    lienzo.nativeCanvas,
                    size.width,
                    size.height,
                    if (reducido) 8f else tiempo,
                    ajustesEfectivos.copy(effect = efectoVisible),
                    palette,
                    escena,
                    densidad
                )
            }
        }
    }
}
