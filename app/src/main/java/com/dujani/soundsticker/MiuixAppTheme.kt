/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.ui.graphics.luminance
import android.app.Application
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * Indica si el contenido actual se está dibujando con componentes MIUIX.
 * Los componentes Lab lo consultan para elegir entre su versión Material y la
 * versión real de Miuix, sin duplicar las pantallas.
 */
val LocalMiuixActive = staticCompositionLocalOf { false }

/**
 * Preferencias propias de MIUIX.
 *
 * Se guardan en DataStore, no en variables temporales. ThemeManager recibe una
 * copia materializada para que MainActivity y el resto de pantallas Java sigan
 * leyendo el mismo estado de siempre, sin duplicar el motor de temas.
 */
data class MiuixSettings(
    val enabled: Boolean = false,
    val dark: Boolean = true,
    val dynamicColor: Boolean = false,
    val variant: Int = 0,
    val seed: Int = ThemeManager.COLOR_ACCENT,
    val cornerPercent: Int = 50,
    val cardOpacity: Int = 210,
    val blur: Int = 18,
    val bottomStyle: Int = ThemeManager.BOTTOM_GLASS,
    val smoothRounding: Boolean = true,
    val showPreview: Boolean = true,
    /** 0 compacto, 1 normal, 2 amplio: opción rápida de tamaño. */
    val controlScale: Int = 1,
    /** Tamaño fino de controles 0..100; es el valor que manda. */
    val controlSizePercent: Int = 50,
    /** Estilo que había antes de activar MIUIX; se restaura al desactivar. */
    val previousStyle: Int = ThemeManager.STYLE_M3
)

object MiuixStore {
    private const val NOMBRE = "miuix_settings"
    private val enabled = booleanPreferencesKey("enabled")
    private val dark = booleanPreferencesKey("dark")
    private val dynamic = booleanPreferencesKey("dynamic")
    private val variant = intPreferencesKey("variant")
    private val seed = intPreferencesKey("seed")
    private val corner = intPreferencesKey("corner")
    private val opacity = intPreferencesKey("opacity")
    private val blur = intPreferencesKey("blur")
    private val bottom = intPreferencesKey("bottom")
    private val smooth = booleanPreferencesKey("smooth")
    private val preview = booleanPreferencesKey("preview")
    private val control = intPreferencesKey("control")
    private val controlPct = intPreferencesKey("control_pct")
    private val previousStyle = intPreferencesKey("previous_style")
    private val appliedAt = stringPreferencesKey("applied_at")

    private val _estado = MutableStateFlow<MiuixSettings?>(null)

    /** Flujo observable de los ajustes MIUIX ya leídos. */
    val estado: StateFlow<MiuixSettings?> = _estado.asStateFlow()

    // 111/112/113: guardado asíncrono coalescido, «no cargado» distinto
    // de «cargado con defectos» y error visible.
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErroresAlcance("tema-miuix"))
    private var pendiente: Pair<MiuixSettings, Boolean>? = null
    private var trabajoPersistencia: Job? = null

    @Volatile
    private var cargado = false

    @Volatile
    private var ultimoIntentoCarga = 0L

    private var baseSinCargar: MiuixSettings? = null

    private val _errorPersistencia = MutableStateFlow<String?>(null)
    val errorPersistencia: StateFlow<String?> = _errorPersistencia.asStateFlow()

    @Volatile
    private var ultimoAvisoError = 0L

    private fun avisarError(context: Context, mensaje: String) {
        _errorPersistencia.value = mensaje
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoAvisoError < 5000L) return
        ultimoAvisoError = ahora
        Handler(Looper.getMainLooper()).post {
            runCatchingSeguro {
                Toast.makeText(
                    context.applicationContext, mensaje, Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun esperarPersistencia() {
        val trabajo = synchronized(this) { trabajoPersistencia }
        if (trabajo != null) runCatchingSeguro { runBlocking { trabajo.join() } }
    }

    fun load(context: Context): MiuixSettings {
        if (cargado) _estado.value?.let { return it }
        // 112: si la lectura falla se devuelve la base provisional pero
        // NO se marca cargado: se reintenta y no se sobrescribe nada.
        val ahora = System.currentTimeMillis()
        if (_estado.value != null && ahora - ultimoIntentoCarga < 5000L) {
            return _estado.value!!
        }
        ultimoIntentoCarga = ahora
        val base = defecto(context)
        val leido = runCatchingSeguro {
            runBlocking(Dispatchers.IO) {
                context.miuixDataStore.data.first()
            }
        }.getOrNull() ?: return (_estado.value ?: base).also {
            if (_estado.value == null) {
                _estado.value = it
                baseSinCargar = base
            }
        }
        val ajustes = MiuixSettings(
            enabled = leido[enabled] ?: base.enabled,
            dark = leido[dark] ?: base.dark,
            dynamicColor = leido[dynamic] ?: base.dynamicColor,
            variant = (leido[variant] ?: base.variant).coerceIn(0, 3),
            seed = leido[seed] ?: base.seed,
            cornerPercent = (leido[corner] ?: base.cornerPercent).coerceIn(1, 100),
            cardOpacity = (leido[opacity] ?: base.cardOpacity).coerceIn(30, 255),
            blur = (leido[blur] ?: base.blur).coerceIn(0, 30),
            bottomStyle = (leido[bottom] ?: base.bottomStyle).coerceIn(0, 2),
            smoothRounding = leido[smooth] ?: base.smoothRounding,
            showPreview = leido[preview] ?: base.showPreview,
            controlScale = (leido[control] ?: base.controlScale).coerceIn(0, 2),
            controlSizePercent = (leido[controlPct]
                ?: ((leido[control] ?: base.controlScale).coerceIn(0, 2) * 50))
                .coerceIn(0, 100),
            previousStyle = (leido[previousStyle] ?: base.previousStyle).coerceIn(0, 2)
        )
        cargado = true
        // Cambios hechos mientras no se podía cargar: solo esos campos
        // pisan lo guardado; el resto conserva el valor del disco.
        val enMemoria = _estado.value
        val fusionado = if (enMemoria != null && baseSinCargar != null &&
            enMemoria != baseSinCargar
        ) {
            fusionar(ajustes, baseSinCargar!!, enMemoria)
        } else {
            ajustes
        }
        _estado.value = fusionado
        return fusionado
    }

    private fun fusionar(
        guardado: MiuixSettings,
        base: MiuixSettings,
        pendiente: MiuixSettings
    ): MiuixSettings = MiuixSettings(
        enabled = if (pendiente.enabled != base.enabled)
            pendiente.enabled else guardado.enabled,
        dark = if (pendiente.dark != base.dark) pendiente.dark else guardado.dark,
        dynamicColor = if (pendiente.dynamicColor != base.dynamicColor)
            pendiente.dynamicColor else guardado.dynamicColor,
        variant = if (pendiente.variant != base.variant)
            pendiente.variant else guardado.variant,
        seed = if (pendiente.seed != base.seed) pendiente.seed else guardado.seed,
        cornerPercent = if (pendiente.cornerPercent != base.cornerPercent)
            pendiente.cornerPercent else guardado.cornerPercent,
        cardOpacity = if (pendiente.cardOpacity != base.cardOpacity)
            pendiente.cardOpacity else guardado.cardOpacity,
        blur = if (pendiente.blur != base.blur) pendiente.blur else guardado.blur,
        bottomStyle = if (pendiente.bottomStyle != base.bottomStyle)
            pendiente.bottomStyle else guardado.bottomStyle,
        smoothRounding = if (pendiente.smoothRounding != base.smoothRounding)
            pendiente.smoothRounding else guardado.smoothRounding,
        showPreview = if (pendiente.showPreview != base.showPreview)
            pendiente.showPreview else guardado.showPreview,
        controlScale = if (pendiente.controlScale != base.controlScale)
            pendiente.controlScale else guardado.controlScale,
        controlSizePercent = if (
            pendiente.controlSizePercent != base.controlSizePercent
        ) pendiente.controlSizePercent else guardado.controlSizePercent,
        previousStyle = if (pendiente.previousStyle != base.previousStyle)
            pendiente.previousStyle else guardado.previousStyle
    )

    private fun defecto(context: Context): MiuixSettings {
        val palette = ThemeManager.load(context)
        val modo = ThemeManager.getMode(context)
        val estiloActual = ThemeManager.getUiStyle(context)
        return MiuixSettings(
            enabled = estiloActual == ThemeManager.STYLE_MIUIX,
            dark = modo != ThemeManager.MODE_LIGHT,
            seed = palette.accent,
            cornerPercent = ThemeManager.getCornerPercent(context),
            cardOpacity = ThemeManager.getCardOpacity(context),
            blur = ThemeManager.getGlassBlur(context),
            bottomStyle = ThemeManager.getBottomStyle(context),
            previousStyle = if (estiloActual == ThemeManager.STYLE_MIUIX) {
                ThemeManager.STYLE_M3
            } else {
                estiloActual
            }
        )
    }

    fun save(context: Context, ajustes: MiuixSettings, applied: Boolean = false) {
        _estado.value = ajustes
        // 111: en segundo plano y coalescido; arrastrar sliders no
        // bloquea la UI con runBlocking.
        val app = context.applicationContext
        synchronized(this) {
            val anterior = pendiente
            pendiente = ajustes to (applied || (anterior?.second == true))
            if (trabajoPersistencia?.isActive == true) return
            trabajoPersistencia = alcance.launch { drenarPendiente(app) }
        }
    }

    private suspend fun drenarPendiente(context: Context) {
        var intentosSinCargar = 0
        while (true) {
            delay(200L)
            val lote = synchronized(this) {
                val actual = pendiente
                pendiente = null
                actual
            } ?: return
            if (!cargado) {
                ultimoIntentoCarga = 0L
                load(context)
                if (!cargado) {
                    synchronized(this) {
                        if (pendiente == null) pendiente = lote
                    }
                    if (++intentosSinCargar >= 5) {
                        avisarError(
                            context,
                            "No se pudieron leer los ajustes MIUIX " +
                                "guardados; el cambio se mantiene en " +
                                "pantalla y se reintentará al volver."
                        )
                        return
                    }
                    delay(1000L * intentosSinCargar)
                    continue
                }
            }
            intentosSinCargar = 0
            val ajustes = _estado.value ?: lote.first
            try {
                context.miuixDataStore.edit { prefs ->
                    prefs[enabled] = ajustes.enabled
                    prefs[dark] = ajustes.dark
                    prefs[dynamic] = ajustes.dynamicColor
                    prefs[variant] = ajustes.variant
                    prefs[seed] = ajustes.seed
                    prefs[corner] = ajustes.cornerPercent
                    prefs[opacity] = ajustes.cardOpacity
                    prefs[blur] = ajustes.blur
                    prefs[bottom] = ajustes.bottomStyle
                    prefs[smooth] = ajustes.smoothRounding
                    prefs[preview] = ajustes.showPreview
                    prefs[control] = ajustes.controlScale
                    prefs[controlPct] = ajustes.controlSizePercent.coerceIn(0, 100)
                    prefs[previousStyle] = ajustes.previousStyle
                    if (lote.second) {
                        prefs[appliedAt] = System.currentTimeMillis().toString()
                    }
                }
                _errorPersistencia.value = null
            } catch (e: Exception) {
                synchronized(this) {
                    if (pendiente == null) pendiente = lote
                }
                avisarError(
                    context,
                    "No se pudieron guardar los ajustes MIUIX; se " +
                        "reintentará. (" +
                        (e.message ?: e.javaClass.simpleName) + ")"
                )
                delay(1000L)
            }
        }
    }

    /** Materializa el estado MIUIX en el ThemeManager que usa toda la app. */
    fun aplicarEnThemeManager(context: Context, ajustes: MiuixSettings) {
        ThemeManager.setUiStyle(
            context,
            if (ajustes.enabled) ThemeManager.STYLE_MIUIX else ajustes.previousStyle
        )
        ThemeManager.setCornerPercent(context, ajustes.cornerPercent)
        ThemeManager.setCardOpacity(context, ajustes.cardOpacity)
        ThemeManager.setGlassBlur(context, ajustes.blur)
        ThemeManager.setBottomStyle(context, ajustes.bottomStyle)
    }

    private val Context.miuixDataStore by preferencesDataStore(name = NOMBRE)
}

class MiuixSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val _estado = MutableStateFlow(MiuixStore.load(application))
    val estado: StateFlow<MiuixSettings> = _estado.asStateFlow()

    private val _aplicado = MutableStateFlow(false)
    val aplicado: StateFlow<Boolean> = _aplicado.asStateFlow()

    fun actualizar(transformar: (MiuixSettings) -> MiuixSettings) {
        val nuevo = transformar(_estado.value)
        _estado.value = nuevo
        _aplicado.value = false
        MiuixStore.save(getApplication(), nuevo)
        // Si MIUIX ya está activo, el resto de la app ve los cambios al volver.
        if (nuevo.enabled) {
            MiuixStore.aplicarEnThemeManager(getApplication(), nuevo)
        }
    }

    fun aplicar() {
        val actual = ThemeManager.getUiStyle(getApplication())
        val nuevo = _estado.value.copy(
            enabled = true,
            previousStyle = if (actual == ThemeManager.STYLE_MIUIX) {
                _estado.value.previousStyle
            } else {
                actual
            }
        )
        _estado.value = nuevo
        MiuixStore.save(getApplication(), nuevo, applied = true)
        MiuixStore.aplicarEnThemeManager(getApplication(), nuevo)
        _aplicado.value = true
    }

    fun desactivar() {
        val nuevo = _estado.value.copy(enabled = false)
        _estado.value = nuevo
        MiuixStore.save(getApplication(), nuevo)
        MiuixStore.aplicarEnThemeManager(getApplication(), nuevo)
    }
}

internal fun colorDe(valor: Int): Color = Color(valor)

internal fun esquema(ajustes: MiuixSettings, palette: ThemeManager.Palette) =
    if (ajustes.dark) {
        darkColorScheme(
            primary = colorDe(ajustes.seed),
            onPrimary = if (colorDe(ajustes.seed).luminance() > 0.5f) Color.Black else Color.White,
            background = colorDe(palette.bg),
            onBackground = colorDe(palette.text),
            surface = colorDe(palette.card),
            onSurface = colorDe(palette.text),
            surfaceContainer = colorDe(palette.card),
            onSurfaceContainer = colorDe(palette.text),
            surfaceContainerHigh = colorDe(palette.stroke),
            onSurfaceContainerHigh = colorDe(palette.muted),
            outline = colorDe(palette.stroke),
            dividerLine = colorDe(palette.stroke),
            onSurfaceVariantSummary = colorDe(palette.muted),
            onSurfaceVariantActions = colorDe(palette.muted)
        )
    } else {
        lightColorScheme(
            primary = colorDe(ajustes.seed),
            onPrimary = if (colorDe(ajustes.seed).luminance() > 0.5f) Color.Black else Color.White,
            background = colorDe(palette.bg),
            onBackground = colorDe(palette.text),
            surface = colorDe(palette.card),
            onSurface = colorDe(palette.text),
            surfaceContainer = colorDe(palette.card),
            onSurfaceContainer = colorDe(palette.text),
            surfaceContainerHigh = colorDe(palette.stroke),
            onSurfaceContainerHigh = colorDe(palette.muted),
            outline = colorDe(palette.stroke),
            dividerLine = colorDe(palette.stroke),
            onSurfaceVariantSummary = colorDe(palette.muted),
            onSurfaceVariantActions = colorDe(palette.muted)
        )
    }

internal fun estiloMiuix(ajustes: MiuixSettings): ThemePaletteStyle =
    when (ajustes.variant) {
        1 -> ThemePaletteStyle.Vibrant
        2 -> ThemePaletteStyle.Neutral
        3 -> ThemePaletteStyle.Expressive
        else -> ThemePaletteStyle.TonalSpot
    }

internal fun controladorMiuix(
    ajustes: MiuixSettings,
    palette: ThemeManager.Palette
): ThemeController = if (ajustes.dynamicColor) {
    ThemeController(
        colorSchemeMode = if (ajustes.dark) {
            ColorSchemeMode.MonetDark
        } else {
            ColorSchemeMode.MonetLight
        },
        keyColor = Color(ajustes.seed),
        paletteStyle = estiloMiuix(ajustes)
    )
} else {
    ThemeController(
        colorSchemeMode = if (ajustes.dark) {
            ColorSchemeMode.Dark
        } else {
            ColorSchemeMode.Light
        },
        lightColors = esquema(ajustes.copy(dark = false), palette),
        darkColors = esquema(ajustes.copy(dark = true), palette)
    )
}

/**
 * Tipografía de MIUIX construida desde la configuración global de
 * TEMAS → TIPOGRAFÍA: misma familia, peso, cursiva, ancho y escala que el
 * resto de la app. Sin esto, `MiuixTheme` imponía sus TextStyles por defecto
 * y los componentes MIUIX (TextButton, BasicComponent, Slider, Switch…)
 * ignoraban la fuente elegida aunque el resto de la pantalla la respetara.
 */
@Composable
fun textStylesGlobales(): TextStyles {
    val context = androidx.compose.ui.platform.LocalContext.current
    val estado = AppearanceStore.estado.collectAsState().value
    val tipografia = estado.typography
    val familia = familiaTipografica(context, tipografia)
    val peso = androidx.compose.ui.text.font.FontWeight(tipografia.weight)
    val estilo = if (tipografia.italic) {
        androidx.compose.ui.text.font.FontStyle.Italic
    } else {
        androidx.compose.ui.text.font.FontStyle.Normal
    }
    val ancho = factorAncho(tipografia.widthStyle)
    fun texto(base: Float) = androidx.compose.ui.text.TextStyle(
        fontFamily = familia,
        fontWeight = peso,
        fontStyle = estilo,
        fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
        fontSize = fsp(base),
        lineHeight = fsp(base * 1.35f),
        textGeometricTransform = androidx.compose.ui.text.style
            .TextGeometricTransform(scaleX = ancho)
    )
    return TextStyles(
        main = texto(16f),
        paragraph = texto(16f),
        body1 = texto(16f),
        body2 = texto(14f),
        button = androidx.compose.ui.text.TextStyle(
            fontFamily = familia,
            fontWeight = peso,
            fontStyle = estilo,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            fontSize = fspFuncion(),
            lineHeight = fsp(tipografia.functionsSp * 1.35f),
            textGeometricTransform = androidx.compose.ui.text.style
                .TextGeometricTransform(scaleX = ancho)
        ),
        footnote1 = androidx.compose.ui.text.TextStyle(
            fontFamily = familia,
            fontWeight = peso,
            fontStyle = estilo,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            fontSize = fspDescripcion(),
            lineHeight = fsp(tipografia.descriptionsSp * 1.35f),
            textGeometricTransform = androidx.compose.ui.text.style
                .TextGeometricTransform(scaleX = ancho)
        ),
        footnote2 = texto((tipografia.descriptionsSp - 1f).coerceAtLeast(7f)),
        headline1 = texto(28f),
        headline2 = texto(24f),
        subtitle = texto(14f),
        title1 = texto(32f),
        title2 = texto(24f),
        title3 = texto(20f),
        title4 = texto(18f)
    )
}

/**
 * Envuelve el contenido de una pantalla Compose con el sistema visual activo.
 *
 * - MATERIAL 3 / LIQUID GLASS: conserva el tema Lab de siempre.
 * - MIUIX: aplica `MiuixTheme` REAL y marca `LocalMiuixActive`, de modo que
 *   todos los componentes Lab de la pantalla se sustituyen por Card, Button,
 *   Switch, Slider y BasicComponent auténticos de Miuix.
 *
 * Observa `InterfaceStyleStore` y `ThemeManager.cambio`: cambiar el estilo o
 * cualquier ajuste MIUIX recompone el contenido en el acto, sin reiniciar.
 */
@Composable
fun MiuixAppTheme(
    palette: ThemeManager.Palette = rememberLabPalette(),
    content: @Composable () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Primera lectura síncrona: evita que la pantalla arranque un instante en
    // MATERIAL 3 antes de que alguien consulte `getUiStyle`.
    remember { InterfaceStyleStore.current(context) }
    val estilo by InterfaceStyleStore.estado.collectAsStateWithLifecycle()
    val version by ThemeManager.cambio.collectAsStateWithLifecycle()
    val activo = estilo == ThemeManager.STYLE_MIUIX
    if (activo) {
        // `version` fuerza a releer los ajustes MIUIX después de cada cambio.
        val ajustes = remember(version, estilo) { MiuixStore.load(context) }
        val controller = remember(
            ajustes.dynamicColor, ajustes.dark, ajustes.seed,
            ajustes.variant, palette.bg, palette.card
        ) {
            controladorMiuix(ajustes, palette)
        }
        CompositionLocalProvider(LocalMiuixActive provides true) {
            MiuixTheme(
                controller = controller,
                textStyles = textStylesGlobales(),
                smoothRounding = ajustes.smoothRounding
            ) {
                content()
            }
        }
    } else {
        CompositionLocalProvider(LocalMiuixActive provides false) {
            LabTheme(palette) {
                content()
            }
        }
    }
}
