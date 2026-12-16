/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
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
            TemaTileTitle(
                "MIUIX · COMPONENTES REALES", palette, Color(palette.accent)
            )
            Spacer(Modifier.height(6.dp))
            TemaHelp(
                "MiuixTheme, Card, Button, Switch, Slider y BasicComponent de "
                    + "la biblioteca top.yukonga.miuix.kmp. Los ajustes se "
                    + "aplican al instante y se guardan en DataStore.",
                palette
            )
            Spacer(Modifier.height(10.dp))

            if (ajustes.showPreview) {
                TemaTile(palette) {
                        TemaTileTitle(
                            "VISTA PREVIA EN TIEMPO REAL", palette,
                            Color(palette.accent)
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TemaOption(
                                "Botón", true, palette, accent = Color(palette.accent),
                                modifier = Modifier.weight(1f)
                            ) { }
                            TemaOption(
                                "Secundario", false, palette,
                                accent = Color(palette.accent),
                                modifier = Modifier.weight(1f)
                            ) { }
                            ThinSwitch(
                                checked = true,
                                palette = palette,
                                onChange = { }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        ThinSlider(
                            value = 0.62f,
                            range = 0f..1f,
                            palette = palette,
                            onChange = { }
                        )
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
                TemaTileTitle("VARIANTE CROMÁTICA", palette, Color(palette.accent))
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TONAL", "VIBRANTE", "NEUTRA", "EXPRESIVA").forEachIndexed { index, nombre ->
                        TemaOption(
                            nombre, ajustes.variant == index, palette,
                            accent = Color(palette.accent)
                        ) { onCambio { it.copy(variant = index) } }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            TemaTile(palette) {
                TemaTileTitle("COLOR Y SUPERFICIES", palette, Color(palette.accent))
                Spacer(Modifier.height(6.dp))
                Column {
                    TemaTileTitle("Color semilla", palette, Color(palette.green))
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        intArrayOf(
                            palette.accent, palette.green, palette.amber,
                            palette.section[3], palette.red
                        ).forEach { color ->
                            val forma = RoundedCornerShape(radius)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .heightIn(
                                        min = StyleConfigStore
                                            .controlHeightBaseDp(contexto, 40).dp
                                    )
                                    .clip(forma)
                                    .background(
                                        Color(color).copy(
                                            alpha = if (ajustes.seed == color) {
                                                0.35f
                                            } else {
                                                0.12f
                                            }
                                        )
                                    )
                                    .labBorder(Color(color), forma)
                                    .clickable {
                                        onCambio { it.copy(seed = color) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (ajustes.seed == color) "✓" else " ",
                                    color = Color(color),
                                    fontSize = fsp(13f),
                                    fontFamily = appFontFamily(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            TemaGrid2(3) { indice ->
                TemaTile(palette) {
                    when (indice) {
                        0 -> FilaSlider(
                            palette, "Redondeo",
                            ajustes.cornerPercent.toFloat(), 1f..100f,
                            "${ajustes.cornerPercent}%"
                        ) { valor ->
                            onCambio {
                                it.copy(
                                    cornerPercent = valor.toInt().coerceIn(1, 100)
                                )
                            }
                        }
                        1 -> FilaSlider(
                            palette, "Opacidad de tarjetas",
                            ajustes.cardOpacity.toFloat(), 30f..255f,
                            "${Math.round(ajustes.cardOpacity * 100f / 255f)}%"
                        ) { valor ->
                            onCambio {
                                it.copy(
                                    cardOpacity = valor.toInt().coerceIn(30, 255)
                                )
                            }
                        }
                        else -> FilaSlider(
                            palette, "Desenfoque de fondo",
                            ajustes.blur.toFloat(), 0f..30f,
                            "${ajustes.blur}"
                        ) { valor ->
                            onCambio { it.copy(blur = valor.toInt().coerceIn(0, 30)) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            TemaTile(palette) {
                TemaTileTitle("BARRA INFERIOR", palette, Color(palette.accent))
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("CRISTAL", "SÓLIDA", "MÍNIMA").forEachIndexed { index, nombre ->
                        TemaOption(
                            nombre, ajustes.bottomStyle == index, palette,
                            accent = Color(palette.accent)
                        ) { onCambio { it.copy(bottomStyle = index) } }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            TemaTile(palette) {
                TemaTileTitle("TAMAÑO DE CONTROLES", palette, Color(palette.accent))
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("COMPACTO", "NORMAL", "AMPLIO").forEachIndexed { index, nombre ->
                        TemaOption(
                            nombre,
                            ajustes.controlSizePercent == index * 50,
                            palette,
                            accent = Color(palette.accent)
                        ) {
                            onCambio {
                                it.copy(
                                    controlScale = index,
                                    controlSizePercent = index * 50
                                )
                            }
                        }
                    }
                }
                // Deslizador fino 0..100 debajo de la última opción.
                Spacer(Modifier.height(8.dp))
                FilaSlider(
                    palette, "TAMAÑO PERSONALIZADO",
                    ajustes.controlSizePercent.toFloat(), 0f..100f,
                    "${ajustes.controlSizePercent}%"
                ) { valor ->
                    val percent = valor.toInt().coerceIn(0, 100)
                    onCambio {
                        it.copy(
                            controlSizePercent = percent,
                            controlScale = StyleConfigStore.escalaDesdePercent(percent)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TemaAction(
                    "APLICAR MIUIX",
                    LabActionStyle.FILLED_ACCENT,
                    palette,
                    onAplicar,
                    modifier = Modifier.weight(1f)
                )
                TemaAction(
                    "DESACTIVAR",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    onDesactivar,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            TemaHelp(
                "APLICAR permanece en esta pantalla: no cierra Temas y no "
                    + "pierde la selección de fondo, fuente ni contornos.",
                palette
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
            fontWeight = pesoGlobal(),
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
            ThinSwitch(
                checked = checked,
                palette = palette,
                onChange = null
            )
        }
    }
}

@Composable
private fun FilaSlider(
    palette: ThemeManager.Palette,
    title: String,
    value: Float,
    rango: ClosedFloatingPointRange<Float>,
    texto: String,
    onChange: (Float) -> Unit
) {
    // Título de categoría en color centrado, valor centrado y Slider real
    // de MIUIX dentro de su tarjeta, como el resto de Temas.
    TemaTileTitle(title, palette, Color(palette.accent))
    TemaHelp(texto, palette, Color(palette.green))
    ThinSlider(
        value = value,
        range = rango,
        palette = palette,
        onChange = onChange
    )
}

private fun contraste(color: Int): Int {
    val luminancia = (0.299f * AndroidColor.red(color) +
        0.587f * AndroidColor.green(color) +
        0.114f * AndroidColor.blue(color)) / 255f
    return if (luminancia > 0.55f) 0xFF101418.toInt() else 0xFFFFFFFF.toInt()
}


