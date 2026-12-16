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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

    // Sin título interno: la tarjeta numerada de la sección ya la nombra.
    TemaHelp(
        "Generador procedural con semilla reproducible. Combina armonía " +
            "cromática, fondos, superficies, contornos, gradientes, barras y " +
            "controles; no es una lista de temas predefinidos.",
        palette
    )

    combinacion?.let { c ->
        Spacer(Modifier.height(10.dp))
        PrevisualizacionCombinacion(c, palette, settings.speedMs)
    }

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TemaAction(
            "GENERAR NUEVA",
            LabActionStyle.FILLED_ACCENT,
            palette,
            onGenerar,
            modifier = Modifier.weight(1f)
        )
        TemaAction(
            "MÚLTIPLES · ${settings.multiCount}",
            LabActionStyle.OUTLINE_GREEN,
            palette,
            onGenerarMultiples,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TemaAction(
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
        TemaAction(
            "DETENER",
            LabActionStyle.OUTLINE_RED,
            palette,
            onAutoDetener,
            enabled = autoActiva,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(4.dp))
    TemaHelp(
        when {
            !autoActiva -> "Generación automática detenida."
            autoPausada -> "Generación pausada; no consume ciclos."
            else -> "Generando cada ${settings.intervalSec} s."
        },
        palette,
        Color(if (autoActiva && !autoPausada) palette.green else palette.muted)
    )

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TemaAction(
            "APLICAR COMBINACIÓN",
            LabActionStyle.FILLED_ACCENT,
            palette,
            { combinacion?.let(onAplicar) },
            enabled = combinacion != null,
            modifier = Modifier.weight(1f)
        )
        TemaAction(
            "ANTERIOR",
            LabActionStyle.OUTLINE_MUTED,
            palette,
            onAnterior,
            enabled = estado.history.size > 1,
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(Modifier.height(12.dp))
    TemaGrid2(2) { indice ->
        if (indice == 0) {
            TemaTile(palette, accent = Color(palette.accent)) {
                TemaTileTitle(
                    "REGENERAR SOLO UNA PARTE", palette, Color(palette.accent)
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "colores" to "COLORES",
                        "fondos" to "FONDOS",
                        "contornos" to "CONTORNOS",
                        "gradientes" to "GRADIENTES",
                        "efectos" to "EFECTOS"
                    ).forEach { (clave, etiqueta) ->
                        TemaOption(etiqueta, false, palette, accent = Color(palette.accent)) {
                            onRegenerar(clave)
                        }
                    }
                }
            }
        } else {
            TemaTile(palette, accent = Color(palette.amber)) {
                TemaTileTitle("BLOQUEAR ELEMENTOS", palette, Color(palette.amber))
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        ThemeLabSettings.LOCK_COLORS to "COLORES",
                        ThemeLabSettings.LOCK_BACKGROUND to "FONDO",
                        ThemeLabSettings.LOCK_OUTLINE to "CONTORNOS",
                        ThemeLabSettings.LOCK_GRADIENT to "GRADIENTES",
                        ThemeLabSettings.LOCK_EFFECTS to "EFECTOS"
                    ).forEach { (clave, etiqueta) ->
                        TemaOption(
                            (if (clave in settings.locks) "🔒 " else "") + etiqueta,
                            clave in settings.locks,
                            palette,
                            accent = Color(palette.amber)
                        ) { onBloqueo(clave) }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    TemaHelp(
        "Los elementos bloqueados se copian de la combinación actual al " +
            "generar; desbloquéalos para volver a aleatorizarlos.",
        palette
    )

    Spacer(Modifier.height(12.dp))
    TemaTile(palette) {
        TemaTileTitle("ARMONÍA CROMÁTICA", palette, Color(palette.accent))
        Spacer(Modifier.height(6.dp))
        TemaGrid2(12) { indice ->
            if (indice == 0) {
                TemaOption("ALEATORIA", settings.harmony < 0, palette, accent = Color(palette.accent)) {
                    onAjustes { it.copy(harmony = -1) }
                }
            } else {
                val h = indice - 1
                TemaOption(
                    InfiniteThemeLab.nombreArmonia(h),
                    settings.harmony == h,
                    palette,
                    accent = Color(palette.accent)
                ) { onAjustes { it.copy(harmony = h) } }
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    TemaGrid2(6) { indice ->
        TemaTile(palette) {
            when (indice) {
                0 -> LabSlider(
                    "INTERVALO AUTOMÁTICO", settings.intervalSec.toFloat(), 1f..60f,
                    palette, formato = { "${it.toInt()} s" }
                ) { valor -> onAjustes { ajustes -> ajustes.copy(intervalSec = valor.toInt()) } }
                1 -> LabSlider(
                    "VELOCIDAD DE GENERACIÓN", settings.speedMs.toFloat(), 120f..4000f,
                    palette, formato = { "${it.toInt()} ms" }
                ) { valor -> onAjustes { it.copy(speedMs = valor.toInt()) } }
                2 -> LabSlider(
                    "INTENSIDAD DE ALEATORIEDAD", settings.intensity, 0.1f..1f,
                    palette, formato = { "${Math.round(it * 100)}%" }
                ) { valor -> onAjustes { ajustes -> ajustes.copy(intensity = valor) } }
                3 -> LabSlider(
                    "INTENSIDAD DE EFECTOS", settings.effectIntensity, 0f..1f,
                    palette, formato = { "${Math.round(it * 100)}%" }
                ) { valor -> onAjustes { ajustes -> ajustes.copy(effectIntensity = valor) } }
                4 -> LabSlider(
                    "CANTIDAD DE COLORES", settings.colorCount.toFloat(), 3f..13f,
                    palette, formato = { it.toInt().toString() }
                ) { valor -> onAjustes { ajustes -> ajustes.copy(colorCount = valor.toInt()) } }
                else -> LabSlider(
                    "COMBINACIONES POR LOTE", settings.multiCount.toFloat(), 2f..20f,
                    palette, formato = { it.toInt().toString() }
                ) { valor -> onAjustes { ajustes -> ajustes.copy(multiCount = valor.toInt()) } }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    TemaGrid2(2) { indice ->
        if (indice == 0) {
            TemaOption(
                if (settings.autoApply) "AUTO-APLICAR: SÍ" else "AUTO-APLICAR: NO",
                settings.autoApply, palette, accent = Color(palette.green)
            ) { onAjustes { it.copy(autoApply = !it.autoApply) } }
        } else {
            TemaOption(
                if (settings.autoBackgrounds) "FONDOS AUTO: SÍ" else "FONDOS AUTO: NO",
                settings.autoBackgrounds, palette, accent = Color(palette.green)
            ) { onAjustes { it.copy(autoBackgrounds = !it.autoBackgrounds) } }
        }
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TemaAction(
            "GUARDAR COMO TEMA",
            LabActionStyle.FILLED_GREEN,
            palette,
            onGuardarTema,
            modifier = Modifier.weight(1f)
        )
        TemaAction(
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
        TemaAction(
            "DUPLICAR TEMA",
            LabActionStyle.OUTLINE_ACCENT,
            palette,
            onDuplicar,
            modifier = Modifier.weight(1f)
        )
        TemaAction(
            if (modoEdicion) "CERRAR EDITOR" else "EDITAR COMBINACIÓN",
            LabActionStyle.OUTLINE_WHITE,
            palette,
            { modoEdicion = !modoEdicion },
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TemaAction(
            "EXPORTAR TEMA",
            LabActionStyle.OUTLINE_GREEN,
            palette,
            onExportar,
            modifier = Modifier.weight(1f)
        )
        TemaAction(
            "IMPORTAR TEMA",
            LabActionStyle.OUTLINE_GREEN,
            palette,
            onImportar,
            modifier = Modifier.weight(1f)
        )
    }

    if (modoEdicion && combinacion != null) {
        Spacer(Modifier.height(12.dp))
        TemaTile(palette) {
            TemaTileTitle(
                "EDITOR DE COLORES · TODOS LOS FORMATOS", palette,
                Color(palette.accent)
            )
            Spacer(Modifier.height(6.dp))
            TemaGrid2(ColorFormat.values().size) { indice ->
                val f = ColorFormat.values()[indice]
                TemaOption(f.label, formatoAccion == f, palette, accent = Color(palette.accent)) {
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
            TemaAction(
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
            TemaAction(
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
        TemaTile(palette) {
            TemaTileTitle(
                "HISTORIAL RECIENTE (${estado.history.size})", palette,
                Color(palette.accent)
            )
            Spacer(Modifier.height(6.dp))
            val recientes = estado.history.take(12)
            TemaGrid2(recientes.size) { indice ->
                val c = recientes[indice]
                TemaOption(
                    c.name.takeLast(4),
                    c.seed == combinacion?.seed,
                    palette,
                    accent = Color(c.accent)
                ) { onAplicar(c) }
            }
        }
    }

    if (estado.favorites.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        TemaTile(palette, accent = Color(palette.amber)) {
            TemaTileTitle(
                "FAVORITOS (${estado.favorites.size})", palette,
                Color(palette.amber)
            )
            Spacer(Modifier.height(6.dp))
            TemaGrid2(estado.favorites.size) { indice ->
                val c = estado.favorites[indice]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TemaOption(
                            c.name.takeLast(4),
                            c.seed == combinacion?.seed,
                            palette,
                            accent = Color(c.accent)
                        ) { onAplicar(c) }
                    }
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
    val fase = if (AnimacionesUi.activasCompose()) {
        val transicion = rememberInfiniteTransition(label = "lab-gradient")
        val animada by transicion.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    speedMs.coerceIn(120, 4000), easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "fase"
        )
        animada
    } else {
        0f
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            .background(Color(p.card))
            .labBorder(Color(p.stroke), RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            .padding(12.dp)
    ) {
        Text(
            c.name,
            color = Color(p.text),
            fontSize = fsp(10f),
            fontWeight = pesoGlobal(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "SEMILLA ${c.seed} · ${InfiniteThemeLab.nombreArmonia(c.harmony)}",
            color = Color(p.muted),
            fontSize = fsp(7f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        if (c.optionMode == ThemeManager.OPTION_GRADIENT) {
            Spacer(Modifier.height(8.dp))
            // La fase se lee en la fase de dibujo: antes se leia en
            // composicion y toda la vista previa se recomponia en
            // cada fotograma, lo que parpadeaba en Temas.
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape((5f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            ) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(p.accent), Color(p.green),
                            Color(p.amber), Color(p.accent)
                        ),
                        start = Offset(-240f + fase * 720f, 0f),
                        end = Offset(240f + fase * 720f, 0f)
                    )
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            listOf(p.bg, p.card, p.stroke, p.accent, p.green, p.amber, p.red)
                .forEach { color ->
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .labBorder(Color(p.stroke), CircleShape)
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
                        .labBorder(Color(p.stroke), RoundedCornerShape((5f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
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
                    .labBorder(Color(p.accent), RoundedCornerShape((4f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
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
            lineHeight = fsp(9f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
