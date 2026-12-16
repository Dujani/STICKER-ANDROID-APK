/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Configuración del estilo de interfaz agrupada por función.
 *
 * Se dibuja dentro de la única tarjeta «ESTILO DE INTERFAZ» de Temas. La
 * selección global (Material 3 / Liquid Glass / MIUIX) está justo encima; aquí
 * se editan las barras, controles, menús, diálogos y superficies de cada
 * estilo. Cada estilo conserva su propia copia y MIUIX añade su panel real.
 */
@Composable
fun UnifiedStylePanel(
    palette: ThemeManager.Palette,
    uiStyle: Int,
    miuix: MiuixSettings,
    visuals: Map<Int, StyleVisuals>,
    editingStyle: Int,
    onEditingStyle: (Int) -> Unit,
    onUiStyle: (Int) -> Unit,
    onVisuals: (Int, StyleVisuals) -> Unit,
    onMiuixCambio: ((MiuixSettings) -> MiuixSettings) -> Unit,
    onMiuixAplicar: () -> Unit,
    onMiuixDesactivar: () -> Unit
) {
    val nombres = arrayOf("MATERIAL 3", "LIQUID GLASS", "MIUIX")
    val actual = visuals[editingStyle] ?: StyleVisuals()
    val esActivo = editingStyle == uiStyle

    // ---------------------------------------------------------------- 01
    // Selección global. Es la única entrada: no hay otra pantalla ni otro
    // estado para elegir el estilo de interfaz.
    // Sin encabezado interno: la tarjeta numerada «07 ESTILO DE INTERFAZ»
    // ya nombra la sección; repetirlo aquí duplicaba el nombre.
    val estilos = listOf(
        Triple(
            ThemeManager.STYLE_M3,
            "Superficies Material 3, menús de panel y barras sólidas. " +
                "Mantiene los colores, la tipografía y los contornos del tema.",
            "MATERIAL 3"
        ),
        Triple(
            ThemeManager.STYLE_GLASS,
            "Cristal translúcido, desenfoque y bordes luminosos. Sus " +
                "controles y diálogos son propios de Liquid Glass.",
            "LIQUID GLASS"
        ),
        Triple(
            ThemeManager.STYLE_MIUIX,
            "MiuixTheme, Card, Button, Switch, Slider, BasicComponent, " +
                "TextField y diálogos reales de MIUIX.",
            "MIUIX"
        )
    )
    // Estilos como tarjetas consecutivas en rejilla con contorno, no como
    // lista de filas grandes.
    TemaGrid2(estilos.size) { indice ->
        val (valor, descripcion, nombre) = estilos[indice]
        val activo = uiStyle == valor
        TemaTile(palette, selected = activo) {
            TemaTileTitle(nombre, palette, Color(palette.accent))
            if (activo) {
                Text(
                    "● ACTIVO",
                    color = Color(palette.green),
                    fontSize = fsp(8f),
                    fontWeight = pesoGlobal(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            TemaHelp(descripcion, palette)
            Spacer(Modifier.height(8.dp))
            if (valor == ThemeManager.STYLE_MIUIX) {
                MiuixStylePreview(
                    palette = palette,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                val previewShape = RoundedCornerShape(
                    if (valor == ThemeManager.STYLE_M3) 8.dp else 14.dp
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(64.dp, 34.dp)
                            .clip(previewShape)
                            .background(
Color(palette.card).copy(
                                    alpha = StyleConfigStore.cardAlpha(
                                        androidx.compose.ui.platform.LocalContext.current
                                    )
                                )
                            )
                            .labBorder(
                                if (valor == ThemeManager.STYLE_GLASS) {
                                    Color(palette.accent).copy(alpha = 0.7f)
                                } else {
                                    Color(palette.stroke)
                                },
                                previewShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Aa",
                            color = Color(palette.accent),
                            fontSize = fsp(10f),
                            fontWeight = pesoGlobal()
                        )
                    }
                    Text(
                        if (valor == ThemeManager.STYLE_M3) {
                            "OPACO · ESQUINAS 8 DP"
                        } else {
                            "CRISTAL · DESENFOQUE + BORDE"
                        },
                        color = Color(palette.muted),
                        fontSize = fsp(7.5f)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            TemaAction(
                if (activo) "ESTILO ACTIVO" else "APLICAR $nombre",
                if (activo) LabActionStyle.OUTLINE_GREEN
                else LabActionStyle.FILLED_ACCENT,
                palette,
                { if (!activo) onUiStyle(valor) },
                enabled = !activo,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ui_style_apply_$valor")
            )
        }
    }
    Spacer(Modifier.height(8.dp))

    Text(
        if (miuix.enabled) {
            "MIUIX activo · redondeo ${miuix.cornerPercent}% · " +
                "opacidad ${Math.round(miuix.cardOpacity / 255f * 100f)}% · " +
                "desenfoque ${miuix.blur}"
        } else {
            "Cada estilo conserva su propia configuración de barras, " +
                "controles, menús y superficies."
        },
        color = Color(if (miuix.enabled) palette.green else palette.muted),
        fontSize = fsp(8f),
        lineHeight = fsp(11f),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(Modifier.height(14.dp))
    TemaTile(palette) {
        TemaTileTitle("CONFIGURACIÓN POR ESTILO", palette, Color(palette.accent))
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (estilo in ThemeManager.STYLE_M3..ThemeManager.STYLE_MIUIX) {
                TemaOption(
                    nombres[estilo],
                    editingStyle == estilo,
                    palette,
                    accent = Color(palette.accent)
                ) { onEditingStyle(estilo) }
            }
        }
        Spacer(Modifier.height(4.dp))
        TemaHelp(
            "Editando: ${nombres[editingStyle]}" +
                if (esActivo) " · se aplica al instante" else
                    " · se guardará para cuando lo actives",
            palette,
            Color(if (esActivo) palette.green else palette.amber)
        )
    }

    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CategoriaChips(
            "BARRAS DE NAVEGACIÓN",
            listOf(
                "AUTOMÁTICA" to StyleVisuals.NAV_AUTO,
                "SÓLIDA" to StyleVisuals.NAV_SOLID,
                "ACENTO" to StyleVisuals.NAV_ACCENT
            ),
            actual.navBar, palette, Color(palette.accent)
        , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(navBar = valor)) }

        CategoriaChips(
            "BARRAS DE HERRAMIENTAS",
            listOf(
                "ESTÁNDAR" to StyleVisuals.TOOLBAR_STANDARD,
                "COMPACTA" to StyleVisuals.TOOLBAR_COMPACT
            ),
            actual.toolbar, palette, Color(palette.green)
        , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(toolbar = valor)) }
    }

    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CategoriaChips(
            "BARRAS DE PROGRESO",
            listOf(
                "LÍNEA" to StyleVisuals.PROGRESS_LINE,
                "SEGMENTOS" to StyleVisuals.PROGRESS_SEGMENTS,
                "NEÓN" to StyleVisuals.PROGRESS_NEON
            ),
            actual.progress, palette, Color(palette.amber)
        , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(progress = valor)) }

        CategoriaChips(
            "BOTONES Y CONTROLES",
            listOf(
                "SUAVES" to StyleVisuals.CONTROL_SOFT,
                "PÍLDORA" to StyleVisuals.CONTROL_PILL,
                "RECTOS" to StyleVisuals.CONTROL_SQUARE
            ),
            actual.controls, palette, Color(palette.accent)
        , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(controls = valor)) }
    }

    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CategoriaChips(
            "MENÚS Y SUBMENÚS",
            listOf(
                "PANEL" to StyleVisuals.MENU_PANEL,
                "HOJA" to StyleVisuals.MENU_SHEET,
                "NEÓN" to StyleVisuals.MENU_NEON
            ),
            actual.menus, palette, Color(palette.green)
        , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(menus = valor)) }

        CategoriaChips(
            "DIÁLOGOS Y VENTANAS",
            listOf(
                "PANEL" to StyleVisuals.DIALOG_PANEL,
                "HOJA" to StyleVisuals.DIALOG_SHEET,
                "NEÓN" to StyleVisuals.DIALOG_NEON
            ),
            actual.dialogs, palette, Color(palette.amber)
        , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(dialogs = valor)) }
    }

    Spacer(Modifier.height(8.dp))
    CategoriaChips(
        "FONDOS, SUPERFICIES Y CONTORNOS",
        listOf(
            "DEL TEMA" to StyleVisuals.SURFACE_THEME,
            "ELEVADAS" to StyleVisuals.SURFACE_ELEVATED,
            "PLANAS" to StyleVisuals.SURFACE_FLAT
        ),
        actual.surfaces, palette, Color(palette.red)
    ) { valor -> onVisuals(editingStyle, actual.copy(surfaces = valor)) }

    if (editingStyle != ThemeManager.STYLE_MIUIX) {
        Spacer(Modifier.height(8.dp))
        TemaGrid2(3) { indice ->
            TemaTile(palette) {
                if (indice == 0) {
                LabSlider(
                    "REDONDEO DE CONTORNOS", actual.cornerPercent.toFloat(),
                    1f..100f, palette,
                    formato = { "${it.toInt()}%" }
                ) { valor ->
                    onVisuals(editingStyle, actual.copy(cornerPercent = valor.toInt()))
                }
                }
                if (indice == 1) {
                LabSlider(
                    "OPACIDAD DE TARJETAS", actual.cardOpacity.toFloat(),
                    30f..255f, palette,
                    formato = { "${Math.round(it / 255f * 100f)}%" }
                ) { valor ->
                    onVisuals(editingStyle, actual.copy(cardOpacity = valor.toInt()))
                }
                }
                if (indice == 2) {
                LabSlider(
                    "DESENFOQUE DE FONDO", actual.blur.toFloat(),
                    0f..30f, palette,
                    formato = { it.toInt().toString() }
                ) { valor ->
                    onVisuals(editingStyle, actual.copy(blur = valor.toInt()))
                }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoriaChips(
                "BARRA INFERIOR",
                listOf(
                    "CRISTAL" to ThemeManager.BOTTOM_GLASS,
                    "SÓLIDA" to ThemeManager.BOTTOM_SOLID,
                    "MÍNIMA" to ThemeManager.BOTTOM_MINIMAL
                ),
                actual.bottomStyle, palette, Color(palette.accent)
            , modifier = Modifier.weight(1f)) { valor -> onVisuals(editingStyle, actual.copy(bottomStyle = valor)) }
            CategoriaChips(
                "TAMAÑO DE CONTROLES",
                listOf(
                    "COMPACTO" to 0,
                    "NORMAL" to 1,
                    "AMPLIO" to 2
                ),
                if (actual.controlSizePercent % 50 == 0) actual.controlScale else -1,
                palette, Color(palette.accent)
            , modifier = Modifier.weight(1f)) { valor ->
                onVisuals(
                    editingStyle,
                    actual.copy(controlScale = valor, controlSizePercent = valor * 50)
                )
            }
        }
        // Deslizador fino 0..100 debajo de la última opción: manda el
        // valor personalizado y se aplica a toda la interfaz en tiempo real.
        Spacer(Modifier.height(8.dp))
        TemaTile(palette) {
            LabSlider(
                "TAMAÑO PERSONALIZADO", actual.controlSizePercent.toFloat(),
                0f..100f, palette,
                formato = { "${it.toInt()}%" }
            ) { valor ->
                val percent = valor.toInt().coerceIn(0, 100)
                onVisuals(
                    editingStyle,
                    actual.copy(
                        controlSizePercent = percent,
                        controlScale = StyleConfigStore.escalaDesdePercent(percent)
                    )
                )
            }
        }
    }

    if (editingStyle == ThemeManager.STYLE_MIUIX) {
        Spacer(Modifier.height(12.dp))
        MiuixSettingsPanel(
            ajustes = miuix,
            palette = palette,
            onCambio = onMiuixCambio,
            onAplicar = onMiuixAplicar,
            onDesactivar = onMiuixDesactivar
        )
    }
}

@Composable
private fun CategoriaChips(
    titulo: String,
    opciones: List<Pair<String, Int>>,
    seleccionado: Int,
    palette: ThemeManager.Palette,
    color: Color,
    modifier: Modifier = Modifier,
    onElegir: (Int) -> Unit
) {
    TemaTile(palette, accent = color, modifier = modifier) {
        TemaTileTitle(titulo, palette, color)
        Spacer(Modifier.height(6.dp))
        // Opciones apiladas centradas; la seleccionada resaltada con el
        // color de la categoría, como en la captura de referencia.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            opciones.forEach { (etiqueta, valor) ->
                TemaOption(etiqueta, seleccionado == valor, palette, accent = color) {
                    onElegir(valor)
                }
            }
        }
    }
}

/** Editor de un color con formato y canales propios (Combinación infinita). */
@Composable
fun ColorChannelEditor(
    titulo: String,
    color: ColorValue,
    formato: ColorFormat,
    onFormato: (ColorFormat) -> Unit,
    onColor: (ColorValue) -> Unit,
    palette: ThemeManager.Palette
) {
    val canales = formato.channelsOf(color)
    var texto by remember(color, formato) {
        mutableStateOf(formato.format(color))
    }
    var error by remember(formato) { mutableStateOf<String?>(null) }
    TemaTile(palette) {
        TemaTileTitle(titulo, palette, Color(palette.accent))
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier
                    .size(28.dp, 20.dp)
                    .clip(RoundedCornerShape((6f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                    .background(Color(color.toArgb()))
                    .labBorder(Color(palette.stroke), RoundedCornerShape((6f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            )
        }
        Spacer(Modifier.height(6.dp))
        TemaGrid2(ColorFormat.values().size) { indice ->
            val opcion = ColorFormat.values()[indice]
            TemaOption(opcion.label, opcion == formato, palette, accent = Color(palette.accent)) {
                onFormato(opcion)
            }
        }
        Spacer(Modifier.height(6.dp))
        val shape = RoundedCornerShape((8f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color(palette.bg), shape)
                .labBorder(Color(palette.stroke), shape)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            BasicTextField(
                value = texto,
                onValueChange = { nuevo ->
                    texto = nuevo
                    val parseado = formato.parse(nuevo)
                    if (parseado != null) {
                        error = null
                        onColor(parseado)
                    } else {
                        error = "Valor no válido para ${formato.label}"
                    }
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = Color(palette.text),
                    fontSize = fsp(9f)
                ),
                cursorBrush = SolidColor(Color(palette.accent)),
                modifier = Modifier.fillMaxWidth()
            )
        }
        error?.let {
            TemaHelp(it, palette, Color(palette.red))
        }
        if (formato.channels.isNotEmpty()) {
            formato.channels.forEachIndexed { index, canal ->
                val valor = canales.getOrElse(index) { canal.min }
                LabSlider(
                    canal.label,
                    valor,
                    canal.min..canal.max,
                    palette,
                    formato = {
                        val textoValor = if (canal.decimals == 0) {
                            it.toInt().toString()
                        } else {
                            String.format(java.util.Locale.US, "%.${canal.decimals}f", it)
                        }
                        textoValor + canal.suffix
                    }
                ) { nuevo ->
                    val lista = canales.toMutableList()
                    while (lista.size <= index) lista.add(0f)
                    lista[index] = nuevo
                    onColor(formato.fromChannels(lista))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "TODOS LOS FORMATOS: " + ColorFormat.allFormats(color)
                .entries.joinToString("  ") { "${it.key.label}=${it.value}" },
            color = Color(palette.muted),
            fontSize = fsp(6.5f),
            lineHeight = fsp(9f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
