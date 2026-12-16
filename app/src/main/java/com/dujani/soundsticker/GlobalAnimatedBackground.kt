/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import java.util.Calendar
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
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
 * Interruptor que solo usa el runner de pruebas instrumentadas para que el
 * bucle de fotogramas no impida a Compose alcanzar el estado inactivo.
 * En la app instalada siempre vale `false`.
 */
object AnimacionesUi {
    @Volatile
    var reducirForzado: Boolean = false

    /**
     * Ajuste «animaciones» de Apariencia (residual 134): gobierna el
     * fondo y también las micro-animaciones de la interfaz
     * (interruptores, gradientes, tarjetas, bordes, icono ecualizador).
     */
    fun activas(): Boolean =
        AppearanceStore.actual().animations && !reducirForzado

    @Composable
    fun activasCompose(): Boolean {
        val apariencia by AppearanceStore.estado
            .collectAsStateWithLifecycle()
        return apariencia.animations && !reducirForzado
    }
}

/**
 * Comprueba el ajuste del sistema en cada consulta: la caché interna de
 * `ValueAnimator` puede llegar tarde cuando una prueba desactiva las
 * animaciones justo antes de abrir la pantalla.
 */
internal fun animacionesActivas(context: android.content.Context): Boolean {
    val escala = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    if (AnimacionesUi.reducirForzado) return false
    // El ajuste «animaciones» de la app también pausa el fondo Views.
    if (!AppearanceStore.actual().animations) return false
    // Solo «reducir movimiento» elegido por el usuario (escala 0) pausa el
    // fondo. No se usa ValueAnimator.areAnimatorsEnabled(): el sistema lo
    // pone a false con ahorro de bateria u otros estados transitorios y el
    // fondo quedaba estatico para siempre, porque el observador de abajo
    // solo vigila la escala y nunca llegaba el aviso de reanudacion.
    return escala > 0f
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
    // 134: el ajuste `animations` de Apariencia gobierna el fondo.
    val apariencia by AppearanceStore.estado.collectAsStateWithLifecycle()

    // «Reducir movimiento» puede cambiar mientras la app está abierta; se
    // observa el ajuste para pausar o reanudar el fondo sin reiniciar.
    var reducido by remember { mutableStateOf(!animacionesActivas(context)) }
    val propietario = LocalLifecycleOwner.current
    var visible by remember {
        mutableFloatStateOf(
            if (propietario.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) 1f else 0f
        )
    }
    // 114: la temporada automática se recalcula al volver a primer
    // plano y al cruzar medianoche, no queda congelada en la pantalla.
    var diaActual by remember { mutableIntStateOf(diaDelAno()) }
    LaunchedEffect(diaActual) {
        delay(milisHastaMedianoche())
        diaActual = diaDelAno()
    }
    DisposableEffect(propietario) {
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_RESUME -> {
                    visible = 1f
                    diaActual = diaDelAno()
                    // Al volver a primer plano se rechequea «reducir
                    // movimiento»: si cambio mientras la app estaba fuera
                    // (o tras actualizar), la animacion se reanuda siempre.
                    reducido = !animacionesActivas(context)
                }
                Lifecycle.Event.ON_PAUSE -> visible = 0f
                else -> Unit
            }
        }
        propietario.lifecycle.addObserver(observador)
        onDispose { propietario.lifecycle.removeObserver(observador) }
    }

    DisposableEffect(context) {
        val observador = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reducido = !animacionesActivas(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observador
        )
        onDispose { context.contentResolver.unregisterContentObserver(observador) }
    }

    val efectivo = remember(
        ajustes.autoSeason, ajustes.hemisphere, ajustes.region,
        ajustes.customStart, ajustes.customEnd, ajustes.customEffect,
        ajustes.effect, styleOverride, diaActual
    ) {
        styleOverride ?: SeasonCalendar.efectoEfectivo(ajustes)
    }
    val ajustesEfectivos = remember(ajustes, efectivo) {
        ajustes.copy(effect = efectivo)
    }
    // 115: `tiempo` es fase ya multiplicada por la velocidad vigente en
    // cada fotograma; cambiar VELOCIDAD no hace saltar los elementos.
    var tiempo by remember { mutableFloatStateOf(GlobalBackgroundClock.segundos()) }
    val velocidadActual by rememberUpdatedState(ajustes.speed)
    val renderizador = remember { BackgroundRenderer() }

    LaunchedEffect(visible, reducido, apariencia.animations) {
        if (visible <= 0f || reducido || !apariencia.animations) {
            return@LaunchedEffect
        }
        var anterior = withFrameNanos { it }
        var acumulado = 0f
        while (isActive) {
            withFrameNanos { ahora ->
                val delta = ((ahora - anterior) / 1_000_000_000.0).toFloat()
                anterior = ahora
                acumulado += delta.coerceIn(0f, 0.08f) *
                    velocidadActual.coerceIn(0.1f, 3f)
                // Ritmo visual estable (~30 fps): perseguir cada
                // fotograma de 60/120 Hz con un Canvas a pantalla
                // completa (y desenfoque) producia caidas irregulares
                // que se leian como parpadeo de toda la interfaz.
                if (acumulado >= 1f / 30f) {
                    tiempo += acumulado
                    acumulado = 0f
                }
            }
        }
    }

    Crossfade(
        targetState = efectivo,
        animationSpec = tween(
            durationMillis = if (reducido || !apariencia.animations) 0 else 700
        ),
        label = "fondo-global-transicion"
    ) { efectoVisible ->
        val escena = remember(efectoVisible, ajustesEfectivos.density) {
            BackgroundSceneFactory.crear(ajustesEfectivos.copy(effect = efectoVisible))
        }
        // Desenfoque de fondo elegido en TEMAS: suaviza el fondo animado
        // detrás de las tarjetas translúcidas en cualquier estilo.
        val cambioTema by ThemeManager.cambio.collectAsStateWithLifecycle()
        val desenfoque = remember(cambioTema) { StyleConfigStore.blurDp(context) }
        // Modificador de desenfoque recordado: recrearlo en cada
        // fotograma recreaba la capa de render y temblaba el fondo.
        val modificadorFondo = remember(modifier, desenfoque) {
            modifier.fillMaxSize().then(
                if (desenfoque > 0) {
                    Modifier.blur((desenfoque * 0.8f).dp)
                } else {
                    Modifier
                }
            )
        }
        Canvas(modifier = modificadorFondo) {
            // El tiempo se lee aqui, en fase de dibujo: solo se
            // redibuja el Canvas, sin recomponer la pantalla.
            val tiempoActual = if (reducido || !apariencia.animations) {
                8f
            } else {
                tiempo
            }
            drawIntoCanvas { lienzo ->
                renderizador.dibujar(
                    lienzo.nativeCanvas,
                    size.width,
                    size.height,
                    tiempoActual,
                    // La fase ya lleva la velocidad aplicada (115).
                    ajustesEfectivos.copy(effect = efectoVisible, speed = 1f),
                    palette,
                    escena,
                    densidad
                )
            }
        }
    }
}

private fun diaDelAno(): Int {
    val calendario = Calendar.getInstance()
    return calendario.get(Calendar.YEAR) * 1000 +
        calendario.get(Calendar.DAY_OF_YEAR)
}

private fun milisHastaMedianoche(): Long {
    val ahora = Calendar.getInstance()
    val medianoche = (ahora.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 1)
        set(Calendar.MILLISECOND, 0)
    }
    return (medianoche.timeInMillis - ahora.timeInMillis).coerceAtLeast(1000L)
}
