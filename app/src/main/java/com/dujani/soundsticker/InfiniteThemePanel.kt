package com.dujani.soundsticker

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text

/**
 * Panel completo de TEMAS → ALEATORIO → COMBINACIÓN INFINITA.
 *
 * Genera combinaciones procedurales reproducibles, permite bloquear partes,
 * iniciar/pausar/reanudar/detener la generación automática, aplicar, guardar,
 * recuperar el historial y editar canales de color en once formatos.
 */
@Composable
fun InfiniteThemePanel(
    palette: ThemeManager.Palette,
    estado: ThemeLabState,
    combinacion: ThemeCombination?,
    autoActiva: Boolean,
    autoPausada: Boolean,
    onGenerar: () -> Unit,
    onGenerarMultiples: () -> Unit,
    onAplicar: (ThemeCombination) -> Unit,
    onAutoIniciar: () -> Unit,
    onAutoPausar: () -> Unit,
    onAutoReanudar: () -> Unit,
    onAutoDetener: () -> Unit,
    onRegenerar: (String) -> Unit,
    onBloqueo: (String) -> Unit,
    onAjustes: ((ThemeLabSettings) -> ThemeLabSettings) -> Unit,
    onFavorito: (ThemeCombination) -> Unit,
    onQuitarFavorito: (Long) -> Unit,
    onAnterior: () -> Unit,
    onDuplicar: () -> Unit,
    onEditar: (ThemeCombination) -> Unit,
    onGuardarTema: () -> Unit,
    onExportar: () -> Unit,
    onImportar: () -> Unit
) {
    val settings = estado.settings
    var modoEdicion by remember { mutableStateOf(false) }
    var formatoAccion by remember { mutableStateOf(ColorFormat.HEX) }
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
    }

    LabSectionLabel("COMBINACIÓN INFINITA", palette)
    Spacer(Modifier.height(4.dp))
    Text(
        "Generador procedural con semilla reproducible. Combina armonía " +
            "cromática, fondos, superficies, contornos, gradientes, barras y " +
            "controles; no es una lista de temas predefinidos.",
        color = Color(palette.muted),
        fontSize = fsp(8f),
        lineHeight = fsp(11f)
    )

    combinacion?.let { c ->
        Spacer(Modifier.height(10.dp))
        PrevisualizacionCombinacion(c, palette, settings.speedMs)
    }

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabAction(
            "GENERAR NUEVA",
            LabActionStyle.FILLED_ACCENT,
            palette,
            onGenerar,
            modifier = Modifier.weight(1f)
        )
        LabAction(
            "MÚLTIPLES · ${settings.multiCount}",
            LabActionStyle.OUTLINE_GREEN,
            palette,
            onGenerarMultiples,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabAction(
            if (autoActiva && !autoPausada) "PAUSAR" else "AUTO ∞",
            if (autoActiva && !autoPausada) LabActionStyle.OUTLINE_AMBER
            else LabActionStyle.FILLED_GREEN,
            palette,
            {
                if (!autoActiva) onAutoIniciar()
                else if (autoPausada) onAutoReanudar()
                else onAutoPausar()
            },
            modifier = Modifier.weight(1f)
        )
        LabAction(
            "DETENER",
            LabActionStyle.OUTLINE_RED,
            palette,
            onAutoDetener,
            enabled = autoActiva,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(4.dp))
    Text(
        when {
            !autoActiva -> "Generación automática detenida."
            autoPausada -> "Generación pausada; no consume ciclos."
            else -> "Generando cada ${settings.intervalSec} s."
        },
        color = Color(if (autoActiva && !autoPausada) palette.green else palette.muted),
        fontSize = fsp(7.5f)
    )

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabAction(
            "APLICAR COMBINACIÓN",
            LabActionStyle.FILLED_ACCENT,
            palette,
            { combinacion?.let(onAplicar) },
            enabled = combinacion != null,
            modifier = Modifier.weight(1f)
        )
        LabAction(
            "ANTERIOR",
            LabActionStyle.OUTLINE_MUTED,
            palette,
            onAnterior,
            enabled = estado.history.size > 1,
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(Modifier.height(12.dp))
    LabSectionLabel("REGENERAR SOLO UNA PARTE", palette)
    Spacer(Modifier.height(4.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        listOf(
            "colores" to "COLORES",
            "fondos" to "FONDOS",
            "contornos" to "CONTORNOS",
            "gradientes" to "GRADIENTES",
            "efectos" to "EFECTOS"
        ).forEach { (clave, etiqueta) ->
            LabChip(etiqueta, false, palette, Color(palette.accent)) {
                onRegenerar(clave)
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    LabSectionLabel("BLOQUEAR ELEMENTOS", palette)
    Spacer(Modifier.height(4.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        listOf(
            ThemeLabSettings.LOCK_COLORS to "COLORES",
            ThemeLabSettings.LOCK_BACKGROUND to "FONDO",
            ThemeLabSettings.LOCK_OUTLINE to "CONTORNOS",
            ThemeLabSettings.LOCK_GRADIENT to "GRADIENTES",
            ThemeLabSettings.LOCK_EFFECTS to "EFECTOS"
        ).forEach { (clave, etiqueta) ->
            LabChip(
                (if (clave in settings.locks) "🔒 " else "") + etiqueta,
                clave in settings.locks,
                palette,
                Color(palette.amber)
            ) { onBloqueo(clave) }
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        "Los elementos bloqueados se copian de la combinación actual al " +
            "generar; desbloquéalos para volver a aleatorizarlos.",
        color = Color(palette.muted),
        fontSize = fsp(7.5f),
        lineHeight = fsp(10f)
    )

    Spacer(Modifier.height(12.dp))
    LabSectionLabel("ARMONÍA CROMÁTICA", palette)
    Spacer(Modifier.height(4.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        LabChip("ALEATORIA", settings.harmony < 0, palette, Color(palette.accent)) {
            onAjustes { it.copy(harmony = -1) }
        }
        for (h in 0..10) {
            LabChip(
                InfiniteThemeLab.nombreArmonia(h),
                settings.harmony == h,
                palette,
                Color(palette.accent)
            ) { onAjustes { it.copy(harmony = h) } }
        }
    }

    Spacer(Modifier.height(8.dp))
    LabSlider(
        "INTERVALO AUTOMÁTICO", settings.intervalSec.toFloat(), 1f..60f,
        palette, formato = { "${it.toInt()} s" }
    ) { valor -> onAjustes { ajustes -> ajustes.copy(intervalSec = valor.toInt()) } }
    LabSlider(
        "VELOCIDAD DE GENERACIÓN", settings.speedMs.toFloat(), 120f..4000f,
        palette, formato = { "${it.toInt()} ms" }
    ) { valor -> onAjustes { it.copy(speedMs = valor.toInt()) } }
    LabSlider(
        "INTENSIDAD DE ALEATORIEDAD", settings.intensity, 0.1f..1f,
        palette, formato = { "${Math.round(it * 100)}%" }
    ) { valor -> onAjustes { ajustes -> ajustes.copy(intensity = valor) } }
    LabSlider(
        "INTENSIDAD DE EFECTOS", settings.effectIntensity, 0f..1f,
        palette, formato = { "${Math.round(it * 100)}%" }
    ) { valor -> onAjustes { ajustes -> ajustes.copy(effectIntensity = valor) } }
    LabSlider(
        "CANTIDAD DE COLORES", settings.colorCount.toFloat(), 3f..13f,
        palette, formato = { it.toInt().toString() }
    ) { valor -> onAjustes { ajustes -> ajustes.copy(colorCount = valor.toInt()) } }
    LabSlider(
        "COMBINACIONES POR LOTE", settings.multiCount.toFloat(), 2f..20f,
        palette, formato = { it.toInt().toString() }
    ) { valor -> onAjustes { ajustes -> ajustes.copy(multiCount = valor.toInt()) } }
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabChip(
            if (settings.autoApply) "AUTO-APLICAR: SÍ" else "AUTO-APLICAR: NO",
            settings.autoApply, palette, Color(palette.green)
        ) { onAjustes { it.copy(autoApply = !it.autoApply) } }
        LabChip(
            if (settings.autoBackgrounds) "FONDOS AUTO: SÍ" else "FONDOS AUTO: NO",
            settings.autoBackgrounds, palette, Color(palette.green)
        ) { onAjustes { it.copy(autoBackgrounds = !it.autoBackgrounds) } }
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabAction(
            "GUARDAR COMO TEMA",
            LabActionStyle.FILLED_GREEN,
            palette,
            onGuardarTema,
            modifier = Modifier.weight(1f)
        )
        LabAction(
            "★ FAVORITO",
            LabActionStyle.OUTLINE_AMBER,
            palette,
            { combinacion?.let(onFavorito) },
            enabled = combinacion != null,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabAction(
            "DUPLICAR TEMA",
            LabActionStyle.OUTLINE_ACCENT,
            palette,
            onDuplicar,
            modifier = Modifier.weight(1f)
        )
        LabAction(
            if (modoEdicion) "CERRAR EDITOR" else "EDITAR COMBINACIÓN",
            LabActionStyle.OUTLINE_WHITE,
            palette,
            { modoEdicion = !modoEdicion },
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabAction(
            "EXPORTAR TEMA",
            LabActionStyle.OUTLINE_GREEN,
            palette,
            onExportar,
            modifier = Modifier.weight(1f)
        )
        LabAction(
            "IMPORTAR TEMA",
            LabActionStyle.OUTLINE_GREEN,
            palette,
            onImportar,
            modifier = Modifier.weight(1f)
        )
    }

    if (modoEdicion && combinacion != null) {
        Spacer(Modifier.height(12.dp))
        LabSectionLabel("EDITOR DE COLORES · TODOS LOS FORMATOS", palette)
        Spacer(Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            ColorFormat.values().forEach { f ->
                LabChip(f.label, formatoAccion == f, palette, Color(palette.accent)) {
                    formatoAccion = f
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val p = combinacion.palette()
        ColorChannelEditor(
            "ACENTO", ColorValue.of(p.accent), formatoAccion,
            { formatoAccion = it },
            { nuevo ->
                onEditar(combinacion.copy(accent = nuevo.toArgb()))
            },
            palette
        )
        Spacer(Modifier.height(8.dp))
        ColorChannelEditor(
            "FONDO", ColorValue.of(p.bg), formatoAccion,
            { formatoAccion = it },
            { nuevo -> onEditar(combinacion.copy(bg = nuevo.toArgb())) },
            palette
        )
        Spacer(Modifier.height(8.dp))
        ColorChannelEditor(
            "TEXTO PRINCIPAL", ColorValue.of(p.text), formatoAccion,
            { formatoAccion = it },
            { nuevo -> onEditar(combinacion.copy(text = nuevo.toArgb())) },
            palette
        )
        Spacer(Modifier.height(8.dp))
        ColorChannelEditor(
            "TARJETAS / SUPERFICIES", ColorValue.of(p.card), formatoAccion,
            { formatoAccion = it },
            { nuevo -> onEditar(combinacion.copy(card = nuevo.toArgb())) },
            palette
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LabAction(
                "COPIAR ${formatoAccion.label}",
                LabActionStyle.OUTLINE_ACCENT,
                palette,
                {
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText(
                            "color",
                            formatoAccion.format(ColorValue.of(p.accent))
                        )
                    )
                },
                modifier = Modifier.weight(1f)
            )
            LabAction(
                "PEGAR EN ACENTO",
                LabActionStyle.OUTLINE_AMBER,
                palette,
                {
                    val texto = clipboard.primaryClip
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        .orEmpty()
                    val parseado = formatoAccion.parse(texto)
                        ?: ColorFormat.parseAny(texto)?.second
                    if (parseado != null) {
                        onEditar(combinacion.copy(accent = parseado.toArgb()))
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (estado.history.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        LabSectionLabel("HISTORIAL RECIENTE (${estado.history.size})", palette)
        Spacer(Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            estado.history.take(12).forEach { c ->
                LabChip(
                    c.name.takeLast(4),
                    c.seed == combinacion?.seed,
                    palette,
                    Color(c.accent)
                ) { onAplicar(c) }
            }
        }
    }

    if (estado.favorites.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        LabSectionLabel("FAVORITOS (${estado.favorites.size})", palette)
        Spacer(Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            estado.favorites.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LabChip(
                        c.name.takeLast(4),
                        c.seed == combinacion?.seed,
                        palette,
                        Color(c.accent)
                    ) { onAplicar(c) }
                    Box(
                        Modifier
                            .padding(start = 3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(palette.red).copy(alpha = 0.15f))
                            .clickable { onQuitarFavorito(c.seed) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "×",
                            color = Color(palette.red),
                            fontSize = fsp(9f),
                            modifier = Modifier.padding(2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrevisualizacionCombinacion(
    c: ThemeCombination,
    palette: ThemeManager.Palette,
    speedMs: Int = 700
) {
    val p = c.palette()
    // Gradiente animado real: la velocidad configurada (`speedMs`) controla
    // el ciclo; no es un ajuste decorativo.
    val transicion = rememberInfiniteTransition(label = "lab-gradient")
    val fase by transicion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(speedMs.coerceIn(120, 4000), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fase"
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            .background(Color(p.card))
            .then(labBorder(Color(p.stroke), RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    c.name,
                    color = Color(p.text),
                    fontSize = fsp(10f),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "SEMILLA ${c.seed} · ${InfiniteThemeLab.nombreArmonia(c.harmony)}",
                    color = Color(p.muted),
                    fontSize = fsp(7f)
                )
            }
            Text(
                "APLICAR",
                color = Color(p.accent),
                fontSize = fsp(8f),
                fontWeight = FontWeight.Bold
            )
        }
        if (c.optionMode == ThemeManager.OPTION_GRADIENT) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape((5f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(p.accent), Color(p.green),
                                Color(p.amber), Color(p.accent)
                            ),
                            start = Offset(-240f + fase * 720f, 0f),
                            end = Offset(240f + fase * 720f, 0f)
                        )
                    )
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(p.bg, p.card, p.stroke, p.accent, p.green, p.amber, p.red)
                .forEach { color ->
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .then(labBorder(Color(p.stroke), CircleShape))
                    )
                }
        }
        Spacer(Modifier.height(8.dp))
        // Barras reales: de navegación, herramientas y progreso.
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape((3f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                .background(
                    when (c.navBar) {
                        StyleVisuals.NAV_ACCENT -> Color(p.accent)
                        else -> Color(p.stroke)
                    }
                )
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { index ->
                val activo = when (c.controls) {
                    StyleVisuals.CONTROL_PILL -> index == 0
                    StyleVisuals.CONTROL_SQUARE -> index == 2
                    else -> index == 1
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(18.dp)
                        .clip(
                            RoundedCornerShape(
                                when (c.controls) {
                                    StyleVisuals.CONTROL_PILL -> 9.dp
                                    StyleVisuals.CONTROL_SQUARE -> 2.dp
                                    else -> 5.dp
                                }
                            )
                        )
                        .background(
                            if (activo) Color(p.accent) else Color(p.card)
                        )
                        .then(labBorder(Color(p.stroke), RoundedCornerShape((5f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)))
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        when (c.progress) {
            StyleVisuals.PROGRESS_SEGMENTS -> Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                repeat(7) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(5.dp)
                            .background(Color(if (it < 5) p.accent else p.stroke))
                    )
                }
            }
            StyleVisuals.PROGRESS_NEON -> Box(
                Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape((4f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                    .background(Color(p.accent).copy(alpha = 0.35f))
                    .then(labBorder(Color(p.accent), RoundedCornerShape((4f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)))
            )
            else -> Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape((2f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                    .background(Color(p.accent))
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "FONDO ${BackgroundCatalog.etiqueta(c.bgEffect)} · " +
                "CONTORNOS ${c.cornerPercent}% · OPACIDAD " +
                "${Math.round(c.cardOpacity / 255f * 100f)}% · DESENFOQUE ${c.blur} · " +
                "MODO ${c.optionMode} · NAV ${c.navBar} · TOOLBAR ${c.toolbar} · " +
                "MENÚS ${c.menus} · DIÁLOGOS ${c.dialogs} · SUPERFICIES ${c.surfaces}",
            color = Color(p.muted),
            fontSize = fsp(6.5f),
            lineHeight = fsp(9f)
        )
    }
}
