package com.dujani.soundsticker

import android.app.Application
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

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
    /** 0 compacto, 1 normal, 2 amplio: altura de botones y controles. */
    val controlScale: Int = 1,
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
    private val previousStyle = intPreferencesKey("previous_style")
    private val appliedAt = stringPreferencesKey("applied_at")

    fun load(context: Context): MiuixSettings {
        val base = defecto(context)
        val leido = runCatching {
            runBlocking(Dispatchers.IO) {
                context.miuixDataStore.data.first()
            }
        }.getOrNull() ?: return base
        return MiuixSettings(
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
            previousStyle = (leido[previousStyle] ?: base.previousStyle).coerceIn(0, 2)
        )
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

/**
 * Pantalla MIUIX real: usa MiuixTheme, Card, Button, Switch, Slider, Scaffold y
 * TopAppBar de la biblioteca. Los ajustes se previsualizan en el acto y se
 * persisten en DataStore; APLICAR no cierra la pantalla ni reinicia la
 * navegación. Atrás vuelve al diálogo de Estilo de interfaz que la abrió.
 */
class MiuixStyleActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        val vm = androidx.lifecycle.ViewModelProvider(this)[MiuixSettingsViewModel::class.java]
        setContent {
            AppTypographyScope {
                val ajustes by vm.estado.collectAsStateWithLifecycle()
                val aplicado by vm.aplicado.collectAsStateWithLifecycle()
                var mensaje by rememberSaveable { mutableStateOf<String?>(null) }
                LaunchedEffect(aplicado) {
                    mensaje = if (aplicado) {
                        "MIUIX aplicado · sigues en Temas → Estilo de interfaz → MIUIX"
                    } else {
                        null
                    }
                }
                MiuixSettingsScreen(
                    ajustes = ajustes,
                    mensaje = mensaje,
                    onCambio = vm::actualizar,
                    onAplicar = vm::aplicar,
                    onDesactivar = vm::desactivar,
                    onVolver = { finish() }
                )
            }
        }
    }
}

private fun colorDe(valor: Int): Color = Color(valor)

private fun esquema(ajustes: MiuixSettings, palette: ThemeManager.Palette) =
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

private fun estilo(ajustes: MiuixSettings): ThemePaletteStyle = when (ajustes.variant) {
    1 -> ThemePaletteStyle.Vibrant
    2 -> ThemePaletteStyle.Neutral
    3 -> ThemePaletteStyle.Expressive
    else -> ThemePaletteStyle.TonalSpot
}

@Composable
private fun MiuixSettingsScreen(
    ajustes: MiuixSettings,
    mensaje: String?,
    onCambio: ((MiuixSettings) -> MiuixSettings) -> Unit,
    onAplicar: () -> Unit,
    onDesactivar: () -> Unit,
    onVolver: () -> Unit
) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val palette = remember(ajustes.seed, ajustes.cornerPercent) {
        ThemeManager.load(contexto).also {
            if (ajustes.seed != it.accent) it.accent = ajustes.seed
        }
    }
    val controller = remember(
        ajustes.dynamicColor, ajustes.dark, ajustes.seed, ajustes.variant, palette.bg
    ) {
        if (ajustes.dynamicColor) {
            ThemeController(
                colorSchemeMode = if (ajustes.dark) {
                    ColorSchemeMode.MonetDark
                } else {
                    ColorSchemeMode.MonetLight
                },
                keyColor = Color(ajustes.seed),
                paletteStyle = estilo(ajustes)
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
    }

    MiuixTheme(controller = controller, smoothRounding = ajustes.smoothRounding) {
        val radius = (8 + ajustes.cornerPercent * 0.24f).dp
        val opacidad = ajustes.cardOpacity / 255f
        Scaffold(
            topBar = {
                SmallTopAppBar(
                    title = "MIUIX",
                    navigationIcon = {
                        IconButton(onClick = onVolver) {
                            Text("‹", fontSize = 30.sp, fontWeight = FontWeight.Light)
                        }
                    }
                )
            },
            containerColor = MiuixTheme.colorScheme.background
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    "Sistema de componentes real",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp
                )
                Text(
                    "MiuixTheme, Card, Button, Switch, Slider y TopAppBar de Miuix. "
                        + "Los cambios se ven al instante y se guardan en DataStore.",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(12.dp))

                if (mensaje != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = radius,
                        colors = CardDefaults.defaultColors(
                            color = MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(mensaje, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (ajustes.showPreview) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = radius,
                        colors = CardDefaults.defaultColors(
                            color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = opacidad),
                            contentColor = MiuixTheme.colorScheme.onSurfaceContainer
                        )
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("VISTA PREVIA EN TIEMPO REAL", fontSize = 11.sp,
                                fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = { },
                                    cornerRadius = radius,
                                    minHeight = (34 + ajustes.controlScale * 8).dp,
                                    colors = ButtonDefaults.buttonColorsPrimary()
                                ) { Text("Botón") }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = { },
                                    cornerRadius = radius,
                                    minHeight = (34 + ajustes.controlScale * 8).dp,
                                    colors = ButtonDefaults.buttonColors()
                                ) { Text("Secundario") }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = true, onCheckedChange = { })
                            }
                            Spacer(Modifier.height(10.dp))
                            Slider(value = 0.62f, onValueChange = { }, valueRange = 0f..1f)
                            Text(
                                "Tarjeta, botones, interruptor y deslizador Miuix",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                Text("COMPONENTES Y ESTADO", fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Card(modifier = Modifier.fillMaxWidth(), cornerRadius = radius) {
                    Column {
                        FilaSwitch(
                            title = "Activar MIUIX",
                            summary = "Aplica el estilo MIUIX al resto de la app",
                            checked = ajustes.enabled,
                            onChange = { valor ->
                                if (valor) onAplicar() else onDesactivar()
                            }
                        )
                        FilaSwitch(
                            title = "Modo oscuro",
                            summary = "Compatible con temas claros y oscuros",
                            checked = ajustes.dark,
                            onChange = { valor -> onCambio { it.copy(dark = valor) } }
                        )
                        FilaSwitch(
                            title = "Color dinámico",
                            summary = "Monet del sistema o semilla propia",
                            checked = ajustes.dynamicColor,
                            onChange = { valor -> onCambio { it.copy(dynamicColor = valor) } }
                        )
                        FilaSwitch(
                            title = "Esquinas suaves",
                            summary = "Redondeo continuo de Miuix (squircle)",
                            checked = ajustes.smoothRounding,
                            onChange = { valor -> onCambio { it.copy(smoothRounding = valor) } }
                        )
                        FilaSwitch(
                            title = "Vista previa",
                            summary = "Muestra tarjetas y controles en vivo",
                            checked = ajustes.showPreview,
                            onChange = { valor -> onCambio { it.copy(showPreview = valor) } }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("VARIANTE CROMÁTICA", fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TONAL", "VIBRANTE", "NEUTRA", "EXPRESIVA").forEachIndexed { index, nombre ->
                        Button(
                            onClick = { onCambio { it.copy(variant = index) } },
                            modifier = Modifier.weight(1f),
                            cornerRadius = radius,
                            colors = if (ajustes.variant == index) {
                                ButtonDefaults.buttonColorsPrimary()
                            } else {
                                ButtonDefaults.buttonColors()
                            }
                        ) { Text(nombre, fontSize = 9.sp) }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("COLOR Y SUPERFICIES", fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Card(modifier = Modifier.fillMaxWidth(), cornerRadius = radius) {
                    Column {
                        Text("Color semilla", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            intArrayOf(
                                palette.accent, palette.green, palette.amber,
                                palette.section[3], palette.red
                            ).forEach { color ->
                                Button(
                                    onClick = { onCambio { it.copy(seed = color) } },
                                    cornerRadius = 20.dp,
                                    colors = ButtonDefaults.buttonColors(
                                        color = Color(color),
                                        contentColor = Color(contraste(color))
                                    ),
                                    insideMargin = androidx.compose.foundation.layout.PaddingValues(8.dp)
                                ) {
                                    Text(if (ajustes.seed == color) "✓" else " ", fontSize = 14.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FilaSlider(
                            title = "Redondeo",
                            value = ajustes.cornerPercent.toFloat(),
                            rango = 1f..100f,
                            texto = "${ajustes.cornerPercent}%",
                            onChange = { valor ->
                                onCambio { it.copy(cornerPercent = valor.toInt().coerceIn(1, 100)) }
                            }
                        )
                        FilaSlider(
                            title = "Opacidad de tarjetas",
                            value = ajustes.cardOpacity.toFloat(),
                            rango = 30f..255f,
                            texto = "${Math.round(ajustes.cardOpacity * 100f / 255f)}%",
                            onChange = { valor ->
                                onCambio { it.copy(cardOpacity = valor.toInt().coerceIn(30, 255)) }
                            }
                        )
                        FilaSlider(
                            title = "Desenfoque de fondo",
                            value = ajustes.blur.toFloat(),
                            rango = 0f..30f,
                            texto = "${ajustes.blur}",
                            onChange = { valor -> onCambio { it.copy(blur = valor.toInt()) } }
                        )
                        FilaSwitch(
                            title = "Color del sistema",
                            summary = "Usa el color dinámico de Android cuando esté disponible",
                            checked = ajustes.dynamicColor,
                            onChange = { valor -> onCambio { it.copy(dynamicColor = valor) } }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("BARRA INFERIOR", fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("CRISTAL", "SÓLIDA", "MÍNIMA").forEachIndexed { index, nombre ->
                        Button(
                            onClick = { onCambio { it.copy(bottomStyle = index) } },
                            modifier = Modifier.weight(1f),
                            cornerRadius = radius,
                            colors = if (ajustes.bottomStyle == index) {
                                ButtonDefaults.buttonColorsPrimary()
                            } else {
                                ButtonDefaults.buttonColors()
                            }
                        ) { Text(nombre, fontSize = 9.sp) }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("TAMAÑO DE CONTROLES", fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("COMPACTO", "NORMAL", "AMPLIO").forEachIndexed { index, nombre ->
                        Button(
                            onClick = { onCambio { it.copy(controlScale = index) } },
                            modifier = Modifier.weight(1f),
                            cornerRadius = radius,
                            minHeight = (34 + index * 8).dp,
                            colors = if (ajustes.controlScale == index) {
                                ButtonDefaults.buttonColorsPrimary()
                            } else {
                                ButtonDefaults.buttonColors()
                            }
                        ) { Text(nombre, fontSize = 9.sp) }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onAplicar,
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = radius,
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text("APLICAR MIUIX · SEGUIR AQUÍ", fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "APLICAR guarda los ajustes y permanece en esta pantalla. "
                        + "El botón Atrás de Android vuelve solo al menú anterior.",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun FilaSwitch(
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    BasicComponent(
        title = title,
        summary = summary,
        endActions = {
            Switch(checked = checked, onCheckedChange = null)
        },
        onClick = { onChange(!checked) }
    )
}

@Composable
private fun FilaSlider(
    title: String,
    value: Float,
    rango: ClosedFloatingPointRange<Float>,
    texto: String,
    onChange: (Float) -> Unit
) {
    BasicComponent(
        title = title,
        summary = texto,
        bottomAction = {
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = rango,
                modifier = Modifier.fillMaxWidth()
            )
        }
    )
}

private fun contraste(color: Int): Int {
    val luminancia = (0.299f * AndroidColor.red(color) +
        0.587f * AndroidColor.green(color) +
        0.114f * AndroidColor.blue(color)) / 255f
    return if (luminancia > 0.55f) 0xFF101418.toInt() else 0xFFFFFFFF.toInt()
}
