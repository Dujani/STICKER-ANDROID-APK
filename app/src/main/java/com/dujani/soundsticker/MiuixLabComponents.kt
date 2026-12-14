package com.dujani.soundsticker

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Variantes reales de Miuix para los componentes Lab compartidos.
 *
 * No son una imitación: usan Card, Button, TextButton, Slider y Text de
 * `top.yukonga.miuix.kmp`. Al activar MIUIX, todas las pantallas Compose que
 * ya usaban LabCard/LabAction/LabChip/LabSlider pasan por aquí sin duplicar
 * su contenido ni su lógica.
 */

@Composable
internal fun MiuixLabHeader(
    palette: ThemeManager.Palette,
    title: String,
    subtitle: String,
    onBack: (() -> Unit)?
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { contexto ->
                    com.dujani.soundsticker.dashboard.EqualizerView(contexto, true).apply {
                        contentDescription = "Icono de ecualizador StickerTech"
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape((14f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                Text(
                    "LABORATORIO",
                    color = Color(palette.text),
                    fontSize = fsp(18f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal()
                )
                Text(
                    "de stickers",
                    color = Color(palette.accent),
                    fontSize = fsp(9f),
                    fontFamily = appFontFamily()
                )
            }
            if (onBack != null) {
                Button(
                    onClick = onBack,
                    cornerRadius = (12f * ThemeManager.cornerScale(
                        androidx.compose.ui.platform.LocalContext.current
                    )).dp,
                    minHeight = StyleConfigStore.controlHeightDp(
                        androidx.compose.ui.platform.LocalContext.current, 40
                    ).dp,
                    colors = ButtonDefaults.buttonColors()
                ) { Text("✕", fontSize = fsp(14f)) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            color = Color(palette.accent),
            fontSize = fsp(13f),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal()
        )
        Text(
            subtitle,
            color = Color(palette.muted),
            fontSize = fsp(8f),
            fontFamily = appFontFamily()
        )
    }
}

@Composable
internal fun MiuixLabCard(
    palette: ThemeManager.Palette,
    number: String,
    title: String,
    sectionColor: Color,
    modifier: Modifier,
    centerTitle: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    // Radio, superficie y opacidad son los elegidos en TEMAS, iguales que en
    // el resto de pantallas; la tarjeta MIUIX no usa valores propios.
    val radius = (20f * ThemeManager.cornerScale(contexto)).dp
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(labBorder(sectionColor.copy(alpha = 0.55f),
                RoundedCornerShape(radius))),
        cornerRadius = radius,
        colors = CardDefaults.defaultColors(
            color = Color(StyleConfigStore.surfaceColor(contexto, palette)),
            contentColor = Color(palette.text)
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (centerTitle) Arrangement.Center
                else Arrangement.Start
            ) {
                if (number.isNotEmpty()) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape((10f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                            .padding(4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            number,
                            color = sectionColor,
                            fontSize = fsp(11f),
                            fontWeight = pesoGlobal()
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    title,
                    color = sectionColor,
                    fontSize = fsp(12f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal()
                )
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
internal fun MiuixLabSurface(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(labBorder(Color(palette.accent).copy(alpha = 0.45f),
                RoundedCornerShape(
                    (20f * ThemeManager.cornerScale(contexto)).dp))),
        cornerRadius = (20f * ThemeManager.cornerScale(contexto)).dp,
        colors = CardDefaults.defaultColors(
            color = Color(StyleConfigStore.surfaceColor(contexto, palette)),
            contentColor = Color(palette.text)
        )
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
internal fun MiuixLabSectionLabel(text: String, palette: ThemeManager.Palette) {
    Text(
        text,
        color = Color(palette.muted),
        fontSize = fsp(UiText.FUNCTION_SP),
        fontFamily = appFontFamily()
    )
}

@Composable
internal fun MiuixLabAction(
    label: String,
    style: LabActionStyle,
    palette: ThemeManager.Palette,
    onClick: () -> Unit,
    enabled: Boolean,
    compact: Boolean,
    modifier: Modifier
) {
    val color = when (style) {
        LabActionStyle.FILLED_ACCENT, LabActionStyle.OUTLINE_ACCENT -> palette.accent
        LabActionStyle.OUTLINE_GREEN, LabActionStyle.FILLED_GREEN -> palette.green
        LabActionStyle.OUTLINE_AMBER -> palette.amber
        LabActionStyle.OUTLINE_WHITE -> palette.text
        LabActionStyle.OUTLINE_MUTED -> palette.muted
        LabActionStyle.FILLED_RED, LabActionStyle.OUTLINE_RED -> palette.red
    }
    val filled = style == LabActionStyle.FILLED_ACCENT ||
        style == LabActionStyle.FILLED_GREEN ||
        style == LabActionStyle.FILLED_RED
    val context = androidx.compose.ui.platform.LocalContext.current
    val shape = (StyleConfigStore.controlRadius(context, 24f) *
        ThemeManager.cornerScale(context)).dp
    // La escala de controles (compacto/normal/amplio) se aplica a todos los
    // botones MIUIX, no solo a la vista previa del panel.
    val alto = StyleConfigStore.controlHeightDp(
        context, if (compact) 40 else 46
    ).dp
    if (filled) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            cornerRadius = shape,
            minHeight = alto,
            colors = ButtonDefaults.buttonColors(
                color = Color(color),
                contentColor = labContrast(Color(color))
            )
        ) {
            Text(
                label,
                fontSize = fspFuncion(),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                textAlign = TextAlign.Center
            )
        }
    } else {
        // Button (no TextButton): el texto de TextButton se alineaba a la
        // izquierda dentro del ancho completo; aquí va centrado horizontal
        // y verticalmente, también en etiquetas de dos líneas.
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            cornerRadius = shape,
            minHeight = alto,
            colors = ButtonDefaults.buttonColors(
                color = Color(StyleConfigStore.surfaceColor(context, palette)),
                contentColor = Color(color)
            )
        ) {
            Text(
                label,
                modifier = Modifier.fillMaxWidth(),
                fontSize = fspFuncion(),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

@Composable
internal fun MiuixLabChip(
    label: String,
    selected: Boolean,
    palette: ThemeManager.Palette,
    color: Color,
    enabled: Boolean,
    hint: String?,
    onClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Button(
        onClick = onClick,
        enabled = enabled,
        cornerRadius = (StyleConfigStore.controlRadius(context, 24f) *
            ThemeManager.cornerScale(context)).dp,
        minHeight = StyleConfigStore.controlHeightDp(context, 36).dp,
        colors = ButtonDefaults.buttonColors(
            color = if (selected) color.copy(alpha = 0.18f)
                else Color(StyleConfigStore.surfaceColor(context, palette)),
            contentColor = if (selected) color else Color(palette.muted)
        )
    ) {
        Text(
            if (!enabled && hint != null) label + " · N/D" else label,
            modifier = Modifier.fillMaxWidth(),
            fontSize = fsp(UiText.FUNCTION_SP),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
internal fun MiuixLabSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: ThemeManager.Palette,
    formato: (Float) -> String,
    steps: Int,
    onChange: (Float) -> Unit
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            label,
            color = Color(palette.accent),
            fontSize = fsp(UiText.FUNCTION_SP),
            fontWeight = pesoGlobal(),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
                fontFamily = appFontFamily()
            )
        Text(
            formato(value),
            color = Color(palette.green),
            fontSize = fsp(UiText.FUNCTION_SP),
            fontFamily = appFontFamily(),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            // Pista oscura, relleno tenue del color y pulgar en el color,
            // como las tarjetas de categoría; nada de bloque sólido.
            colors = top.yukonga.miuix.kmp.basic.SliderDefaults.sliderColors(
                foregroundColor = Color(palette.accent).copy(alpha = 0.55f),
                backgroundColor = Color(palette.stroke).copy(alpha = 0.30f),
                thumbColor = Color(palette.accent)
            )
        )
    }
}

@Composable
internal fun MiuixLabMessage(
    text: String,
    palette: ThemeManager.Palette,
    color: Color,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = (14f * ThemeManager.cornerScale(context)).dp,
        colors = CardDefaults.defaultColors(
            color = Color(StyleConfigStore.surfaceColor(context, palette)),
            contentColor = Color(palette.text)
        )
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                modifier = Modifier.weight(1f),
                color = Color(palette.text),
                fontSize = fsp(UiText.FUNCTION_SP),
                fontFamily = appFontFamily()
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                text = "OK",
                onClick = onDismiss,
                cornerRadius = (10f * ThemeManager.cornerScale(context)).dp,
                minHeight = StyleConfigStore.controlHeightDp(context, 36).dp,
                minWidth = 0.dp,
                colors = ButtonDefaults.textButtonColors(textColor = color)
            )
        }
    }
}

@Composable
internal fun MiuixLabTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    keyboardType: KeyboardType,
    modifier: Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = hint,
        useLabelAsPlaceholder = true,
        cornerRadius = (StyleConfigStore.controlRadius(context, 14f) *
            ThemeManager.cornerScale(context)).dp,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = MiuixTheme.textStyles.main.merge(
            TextStyle(
                fontFamily = appFontFamily(),
                fontSize = fsp(UiText.FUNCTION_SP)
            )
        )
    )
}

@Composable
internal fun MiuixStylePreview(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ajustes = MiuixStore.load(context)
    MiuixTheme(
        controller = controladorMiuix(ajustes, palette),
        textStyles = textStylesGlobales(),
        smoothRounding = ajustes.smoothRounding
    ) {
        Card(
            modifier = modifier,
            cornerRadius = (8 + ajustes.cornerPercent * 0.24f).dp,
            colors = CardDefaults.defaultColors(
                color = MiuixTheme.colorScheme.surfaceContainer,
                contentColor = MiuixTheme.colorScheme.onSurfaceContainer
            )
        ) {
            Row(
                Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Aa", fontFamily = appFontFamily(), fontSize = fsp(14f))
                Button(
                    onClick = { },
                    cornerRadius = (8 + ajustes.cornerPercent * 0.24f).dp,
                    minHeight = 30.dp,
                    colors = ButtonDefaults.buttonColors(
                        color = Color(palette.accent).copy(alpha = 0.18f),
                        contentColor = Color(palette.accent)
                    )
                ) { Text("OK", fontFamily = appFontFamily(), fontSize = fspFuncion()) }
                Switch(
                    checked = true,
                    onCheckedChange = { },
                    colors = top.yukonga.miuix.kmp.basic.SwitchDefaults
                        .switchColors(
                            checkedThumbColor = Color(palette.accent),
                            uncheckedThumbColor = Color(palette.muted),
                            checkedTrackColor = Color(palette.accent)
                                .copy(alpha = 0.35f),
                            uncheckedTrackColor = Color(palette.stroke)
                                .copy(alpha = 0.30f)
                        )
                )
            }
        }
    }
}

@Composable
internal fun MiuixLabDialog(
    title: String,
    palette: ThemeManager.Palette,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val vistaDialogo = androidx.compose.ui.platform.LocalView.current
        val contextoDialogo = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.SideEffect {
            val ventana = (vistaDialogo.parent as?
                androidx.compose.ui.window.DialogWindowProvider)?.window
            StyleConfigStore.aplicarDesenfoqueVentana(ventana, contextoDialogo)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            val context = androidx.compose.ui.platform.LocalContext.current
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = (StyleConfigStore.dialogRadius(context, 30f) *
                    ThemeManager.cornerScale(context)).dp,
                colors = CardDefaults.defaultColors(
                    color = Color(
                        StyleConfigStore.surfaceColor(context, palette)
                    ),
                    contentColor = Color(palette.text)
                )
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title,
                            modifier = Modifier.weight(1f),
                            color = Color(palette.accent),
                            fontSize = fsp(12f),
                            fontFamily = appFontFamily(),
                            fontWeight = pesoGlobal()
                        )
                        TextButton(
                            text = "×",
                            onClick = onDismiss,
                            cornerRadius = (10f *
                                ThemeManager.cornerScale(context)).dp,
                            minHeight = StyleConfigStore.controlHeightDp(
                                context, 36
                            ).dp,
                            minWidth = 0.dp,
                            colors = ButtonDefaults.textButtonColors(
                                textColor = Color(palette.muted)
                            )
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    content()
                }
            }
        }
    }
}
