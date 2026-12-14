package com.dujani.soundsticker

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Panel real de ajustes MIUIX, embebido en Temas → Estilo de interfaz.
 *
 * Antes vivía en una Activity (`MiuixStyleActivity`) que se abría desde un
 * diálogo Java. Ahora se dibuja con los componentes auténticos de Miuix dentro
 * de la propia pantalla de Temas: no hay pantalla duplicada ni ruta paralela.
 */
@Composable
fun MiuixSettingsPanel(
    ajustes: MiuixSettings,
    palette: ThemeManager.Palette,
    onCambio: ((MiuixSettings) -> MiuixSettings) -> Unit,
    onAplicar: () -> Unit,
    onDesactivar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val controller = remember(
        ajustes.dynamicColor, ajustes.dark, ajustes.seed,
        ajustes.variant, palette.bg, palette.card
    ) {
        controladorMiuix(ajustes, palette)
    }
    MiuixTheme(
        controller = controller,
        textStyles = textStylesGlobales(),
        smoothRounding = ajustes.smoothRounding
    ) {
        val contexto = androidx.compose.ui.platform.LocalContext.current
        val radius = (20f * ThemeManager.cornerScale(contexto)).dp
        val opacidad = ajustes.cardOpacity / 255f
        Column(modifier.fillMaxWidth()) {
            Text(
                "MIUIX · COMPONENTES REALES",
                fontSize = fsp(12f),
                fontFamily = appFontFamily(),
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "MiuixTheme, Card, Button, Switch, Slider y BasicComponent de "
                    + "la biblioteca top.yukonga.miuix.kmp. Los ajustes se "
                    + "aplican al instante y se guardan en DataStore.",
                fontSize = fsp(10f),
                fontFamily = appFontFamily(),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(Modifier.height(10.dp))

            if (ajustes.showPreview) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = radius,
                    colors = CardDefaults.defaultColors(
                        color = MiuixTheme.colorScheme.surfaceContainer.copy(
                            alpha = opacidad
                        ),
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "VISTA PREVIA EN TIEMPO REAL",
                            fontSize = fsp(10f),
                fontFamily = appFontFamily(),
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { },
                                cornerRadius = radius,
                                minHeight = StyleConfigStore.controlHeightDp(contexto, 40).dp,
                                colors = ButtonDefaults.buttonColorsPrimary()
                            ) { Text("Botón") }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { },
                                cornerRadius = radius,
                                minHeight = StyleConfigStore.controlHeightDp(contexto, 40).dp,
                                colors = ButtonDefaults.buttonColors()
                            ) { Text("Secundario") }
                            Spacer(Modifier.width(8.dp))
                            Switch(checked = true, onCheckedChange = { })
                        }
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = 0.62f,
                            onValueChange = { },
                            valueRange = 0f..1f
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // Opciones consecutivas en rejilla de tarjetas con contorno,
            // como el diálogo TEMA y la rejilla de la terminal: ya no es
            // una lista uniforme de filas grandes.
            TemaGrid2(5) { indice ->
                when (indice) {
                    0 -> TarjetaSwitch(
                        palette, "Activar MIUIX",
                        "Aplica el estilo MIUIX al resto de la app",
                        ajustes.enabled
                    ) { valor -> if (valor) onAplicar() else onDesactivar() }
                    1 -> TarjetaSwitch(
                        palette, "Modo oscuro",
                        "Compatible con temas claros y oscuros",
                        ajustes.dark
                    ) { valor -> onCambio { it.copy(dark = valor) } }
                    2 -> TarjetaSwitch(
                        palette, "Color dinámico",
                        "Monet del sistema o semilla propia",
                        ajustes.dynamicColor
                    ) { valor -> onCambio { it.copy(dynamicColor = valor) } }
                    3 -> TarjetaSwitch(
                        palette, "Esquinas suaves",
                        "Redondeo continuo de Miuix (squircle)",
                        ajustes.smoothRounding
                    ) { valor -> onCambio { it.copy(smoothRounding = valor) } }
                    else -> TarjetaSwitch(
                        palette, "Vista previa",
                        "Muestra tarjetas y controles en vivo",
                        ajustes.showPreview
                    ) { valor -> onCambio { it.copy(showPreview = valor) } }
                }
            }

            Spacer(Modifier.height(12.dp))
            TemaTile(palette) {
                Text(
                    "VARIANTE CROMÁTICA",
                    fontSize = fsp(10f),
                    fontFamily = appFontFamily(),
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TONAL", "VIBRANTE", "NEUTRA", "EXPRESIVA")
                        .forEachIndexed { index, nombre ->
                            Button(
                                onClick = { onCambio { it.copy(variant = index) } },
                                modifier = Modifier.weight(1f),
                                cornerRadius = radius,
                                minHeight = StyleConfigStore.controlHeightDp(
                                    contexto, 40
                                ).dp,
                                colors = if (ajustes.variant == index) {
                                    ButtonDefaults.buttonColorsPrimary()
                                } else {
                                    ButtonDefaults.buttonColors()
                                }
                            ) { Text(nombre, modifier = Modifier.fillMaxWidth(),
                                    fontSize = fspFuncion(), fontFamily = appFontFamily(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 2) }
                        }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "COLOR Y SUPERFICIES",
                fontSize = fsp(10f),
                fontFamily = appFontFamily(),
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            TemaTile(palette) {
                Column {
                    Text(
                        "Color semilla",
                        fontSize = fsp(13f),
                fontFamily = appFontFamily(),
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        intArrayOf(
                            palette.accent, palette.green, palette.amber,
                            palette.section[3], palette.red
                        ).forEach { color ->
                            Button(
                                onClick = { onCambio { it.copy(seed = color) } },
                                modifier = Modifier.weight(1f),
                                cornerRadius = radius,
                                colors = ButtonDefaults.buttonColors(
                                    color = Color(color),
                                    contentColor = Color(contraste(color))
                                )
                            ) {
                                Text(
                                    if (ajustes.seed == color) "✓" else " ",
                                    fontSize = fsp(13f),
                fontFamily = appFontFamily()
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    TemaTile(palette) {
                        FilaSlider(
                        title = "Redondeo",
                        value = ajustes.cornerPercent.toFloat(),
                        rango = 1f..100f,
                        texto = "${ajustes.cornerPercent}%",
                        onChange = { valor ->
                            onCambio {
                                it.copy(
                                    cornerPercent = valor.toInt().coerceIn(1, 100)
                                )
                            }
                        }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    TemaTile(palette) {
                        FilaSlider(
                        title = "Opacidad de tarjetas",
                        value = ajustes.cardOpacity.toFloat(),
                        rango = 30f..255f,
                        texto = "${Math.round(ajustes.cardOpacity * 100f / 255f)}%",
                        onChange = { valor ->
                            onCambio {
                                it.copy(
                                    cardOpacity = valor.toInt().coerceIn(30, 255)
                                )
                            }
                        }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    TemaTile(palette) {
                        FilaSlider(
                        title = "Desenfoque de fondo",
                        value = ajustes.blur.toFloat(),
                        rango = 0f..30f,
                        texto = "${ajustes.blur}",
                        onChange = { valor ->
                            onCambio { it.copy(blur = valor.toInt().coerceIn(0, 30)) }
                        }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            TemaTile(palette) {
                Text(
                    "BARRA INFERIOR",
                    fontSize = fsp(10f),
                    fontFamily = appFontFamily(),
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary
                )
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
                        ) { Text(nombre, modifier = Modifier.fillMaxWidth(),
                                    fontSize = fspFuncion(), fontFamily = appFontFamily(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 2) }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            TemaTile(palette) {
                Text(
                    "TAMAÑO DE CONTROLES",
                    fontSize = fsp(10f),
                    fontFamily = appFontFamily(),
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("COMPACTO", "NORMAL", "AMPLIO").forEachIndexed { index, nombre ->
                        Button(
                            onClick = { onCambio { it.copy(controlScale = index) } },
                            modifier = Modifier.weight(1f),
                            cornerRadius = radius,
                            minHeight = (StyleConfigStore.controlHeightDp(contexto, 40) + (index - 1) * 6).dp,
                            colors = if (ajustes.controlScale == index) {
                                ButtonDefaults.buttonColorsPrimary()
                            } else {
                                ButtonDefaults.buttonColors()
                            }
                        ) { Text(nombre, modifier = Modifier.fillMaxWidth(),
                                    fontSize = fspFuncion(), fontFamily = appFontFamily(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 2) }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAplicar,
                    modifier = Modifier.weight(1f),
                    cornerRadius = radius,
                    minHeight = StyleConfigStore.controlHeightDp(contexto, 46).dp,
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text("APLICAR MIUIX", modifier = Modifier.fillMaxWidth(),
                        fontFamily = appFontFamily(), fontWeight = FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                Button(
                    onClick = onDesactivar,
                    modifier = Modifier.weight(1f),
                    cornerRadius = radius,
                    minHeight = StyleConfigStore.controlHeightDp(contexto, 46).dp,
                    colors = ButtonDefaults.buttonColors()
                ) {
                    Text("DESACTIVAR", modifier = Modifier.fillMaxWidth(),
                        fontFamily = appFontFamily(), fontWeight = FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "APLICAR permanece en esta pantalla: no cierra Temas y no "
                    + "pierde la selección de fondo, fuente ni contornos.",
                fontSize = fsp(9f),
                fontFamily = appFontFamily(),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}

@Composable
private fun TarjetaSwitch(
    palette: ThemeManager.Palette,
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    TemaTile(
        palette = palette,
        selected = checked,
        onClick = { onChange(!checked) }
    ) {
        Text(
            title,
            fontSize = fsp(11f),
            fontFamily = appFontFamily(),
            fontWeight = FontWeight.SemiBold,
            color = Color(palette.text),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(2.dp))
        Text(
            summary,
            fontSize = fspDescripcion(),
            fontFamily = appFontFamily(),
            color = Color(palette.muted),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Switch(checked = checked, onCheckedChange = null)
        }
    }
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
