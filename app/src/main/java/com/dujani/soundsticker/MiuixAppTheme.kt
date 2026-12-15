package com.dujani.soundsticker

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
import kotlinx.coroutines.Dispatchers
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
import top.yukonga.miuix.kmp.basic.Text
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

    fun load(context: Context): MiuixSettings {
        _estado.value?.let { return it }
        val base = defecto(context)
        val leido = runCatching {
            runBlocking(Dispatchers.IO) {
                context.miuixDataStore.data.first()
            }
        }.getOrNull() ?: return base.also { _estado.value = it }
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
        _estado.value = ajustes
        return ajustes
    }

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
        runCatching {
            runBlocking(Dispatchers.IO) {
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
                    if (applied) {
                        prefs[appliedAt] = System.currentTimeMillis().toString()
                    }
                }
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
            onPrimary = Color.White,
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
            onPrimary = Color.White,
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
            fontSize = fspFuncion(),
            lineHeight = fsp(tipografia.functionsSp * 1.35f),
            textGeometricTransform = androidx.compose.ui.text.style
                .TextGeometricTransform(scaleX = ancho)
        ),
        footnote1 = androidx.compose.ui.text.TextStyle(
            fontFamily = familia,
            fontWeight = peso,
            fontStyle = estilo,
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
