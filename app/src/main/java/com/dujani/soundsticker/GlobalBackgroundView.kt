/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Equivalente Views del motor global. Comparte exactamente el mismo
 * `BackgroundRenderer` y la misma configuración DataStore que Compose, de
 * modo que la pantalla principal y el dashboard no tienen un fondo distinto.
 */
class GlobalBackgroundView(
    context: Context,
    private var palette: ThemeManager.Palette,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** Constructores para herramientas/inflado; la paleta sale del tema. */
    constructor(context: Context) : this(context, ThemeManager.load(context))

    constructor(context: Context, attrs: AttributeSet?) :
        this(context, ThemeManager.load(context), attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
        this(context, ThemeManager.load(context), attrs, defStyleAttr)

    private val renderizador = BackgroundRenderer()

    /** Aplica la paleta nueva sin recrear la vista (sin fotograma en blanco). */
    fun actualizarPaleta(nueva: ThemeManager.Palette) {
        if (nueva.bg == palette.bg && nueva.accent == palette.accent &&
            nueva.card == palette.card && nueva.text == palette.text
        ) return
        palette = nueva
        invalidate()
    }
    @Volatile
    private var reducido = !animacionesActivas(context)
    private var alcance: CoroutineScope? = null
    private var observadorMovimiento: ContentObserver? = null

    private var ajustes = BackgroundSettings()
    private var efectivo = BackgroundCatalog.PREDETERMINADO
    private var escena = BackgroundSceneFactory.crear(ajustes)
    private var tiempo = GlobalBackgroundClock.segundos()
    private var ultimo = 0L
    private var ultimoDibujo = 0L
    private var corriendo = false
    private var visible = false

    // 116: una sola cadena de repintado; 114: día para la temporada.
    private var repintadoProgramado = false
    private var diaEscena = diaDelAno()

    private fun diaDelAno(): Int {
        val calendario = Calendar.getInstance()
        return calendario.get(Calendar.YEAR) * 1000 +
            calendario.get(Calendar.DAY_OF_YEAR)
    }

    /** Programa el siguiente fotograma solo si no hay uno en camino. */
    private fun programarRepintado(retardoMs: Long = 0L) {
        if (repintadoProgramado || !corriendo || reducido) return
        repintadoProgramado = true
        if (retardoMs > 0L) {
            postInvalidateDelayed(retardoMs)
        } else {
            postInvalidateOnAnimation()
        }
    }

    /** 114: recalcula el efecto de temporada si cambió el día. */
    private fun revisarTemporada() {
        val hoy = diaDelAno()
        if (hoy == diaEscena) return
        diaEscena = hoy
        val nuevoEfectivo = SeasonCalendar.efectoEfectivo(ajustes)
        if (nuevoEfectivo != efectivo) {
            efectivo = nuevoEfectivo
            escena = BackgroundSceneFactory.crear(
                ajustes.copy(effect = efectivo)
            )
        }
        invalidate()
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        BackgroundStore.iniciar(context)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Una vista puede desprenderse y volver a la ventana (rotación,
        // cambio de tarea). La escucha se crea en cada adhesión para no
        // quedarse con ajustes congelados tras el primer desprendimiento.
        alcance?.cancel()
        alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { nuevo ->
            nuevo.launch {
                // El ajuste «animaciones» también gobierna esta vista:
                // al apagarlo se deja de repintar; al encenderlo, sigue.
                launch {
                    AppearanceStore.estado.collect {
                        reducido = !animacionesActivas(context)
                        invalidate()
                        if (!reducido && visible) programarRepintado()
                    }
                }
                BackgroundStore.estado.collect { ajustesNuevos ->
                    val efectoAnterior = efectivo
                    val densidadAnterior = ajustes.density
                    ajustes = ajustesNuevos
                    efectivo = SeasonCalendar.efectoEfectivo(ajustesNuevos)
                    diaEscena = diaDelAno()
                    // 116: la escena solo se regenera si cambian el
                    // efecto o la densidad, no en cada emisión (sliders
                    // de velocidad/opacidad/etc. ya no la recrean).
                    if (efectivo != efectoAnterior ||
                        ajustesNuevos.density != densidadAnterior
                    ) {
                        escena = BackgroundSceneFactory.crear(
                            ajustesNuevos.copy(effect = efectivo)
                        )
                    }
                    invalidate()
                }
            }
        }
        // «Reducir movimiento» puede cambiar mientras la vista está viva:
        // se observa el ajuste del sistema, no solo se lee al construir.
        observadorMovimiento?.let {
            runCatchingSeguro { context.contentResolver.unregisterContentObserver(it) }
        }
        observadorMovimiento = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reducido = !animacionesActivas(context)
                if (!reducido && visible) programarRepintado()
            }
        }.also { observador ->
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observador
            )
        }
        reducido = !animacionesActivas(context)
        corriendo = true
        visible = isShown
        ultimo = SystemClock.elapsedRealtime()
        if (!reducido) programarRepintado()
        // Al adherirse, isShown puede aun ser false; se reintenta cuando la
        // vista ya esta colocada para que la animacion nunca quede detenida.
        post {
            visible = isShown
            ultimo = SystemClock.elapsedRealtime()
            if (corriendo && visible && !reducido) programarRepintado()
        }
    }

    override fun onDetachedFromWindow() {
        corriendo = false
        repintadoProgramado = false
        visible = false
        observadorMovimiento?.let {
            runCatchingSeguro { context.contentResolver.unregisterContentObserver(it) }
        }
        observadorMovimiento = null
        alcance?.cancel()
        alcance = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        visible = visibility == VISIBLE && isShown
        if (visible) {
            reducido = !animacionesActivas(context)
            revisarTemporada()
            ultimo = SystemClock.elapsedRealtime()
            if (!reducido) programarRepintado()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        visible = visibility == VISIBLE && isShown
        if (visible) {
            reducido = !animacionesActivas(context)
            ultimo = SystemClock.elapsedRealtime()
            if (!reducido) programarRepintado()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // Al volver a primer plano la animacion se reanuda siempre, aunque
        // ningun aviso de visibilidad haya llegado tras la actualizacion.
        if (hasWindowFocus && corriendo) {
            reducido = !animacionesActivas(context)
            revisarTemporada()
            visible = isShown
            ultimo = SystemClock.elapsedRealtime()
            if (visible && !reducido) programarRepintado()
        }
    }

    override fun onDraw(canvas: Canvas) {
        repintadoProgramado = false
        super.onDraw(canvas)
        revisarTemporada()
        if (width <= 0 || height <= 0) return
        val ahora = SystemClock.elapsedRealtime()
        // Ritmo visual estable (~30 fps), igual que en Compose, pero
        // NUNCA se devuelve un fotograma vacio: la version anterior
        // retornaba sin dibujar cuando aun no tocaba repintar, y a
        // 60/120 Hz esos fotogramas en blanco alternando con los
        // dibujados eran el parpadeo de toda la pantalla en la
        // principal. Ahora siempre se dibuja el fondo completo y el
        // siguiente repintado se programa con retardo.
        ultimoDibujo = ahora
        // Si se esta dibujando, la vista es visible: no depender de una
        // bandera que pudo quedar en false al adherirse o al actualizar.
        if (corriendo) visible = true
        if (corriendo && !reducido) {
            if (ultimo > 0L) {
                // 115: fase acumulada con la velocidad vigente.
                tiempo += ((ahora - ultimo) / 1000f).coerceIn(0f, 0.08f) *
                    ajustes.speed.coerceIn(0.1f, 3f)
            }
            ultimo = ahora
        }
        renderizador.dibujar(
            canvas,
            width.toFloat(),
            height.toFloat(),
            if (reducido) 8f else tiempo,
            // La fase ya lleva la velocidad aplicada (115).
            ajustes.copy(effect = efectivo, speed = 1f),
            palette,
            escena,
            resources.displayMetrics.density
        )
        if (corriendo && !reducido) {
            // Siguiente fotograma a ~30 fps sin pasar por los
            // fotogramas intermedios de 60/120 Hz.
            programarRepintado(33L)
        }
    }
}
