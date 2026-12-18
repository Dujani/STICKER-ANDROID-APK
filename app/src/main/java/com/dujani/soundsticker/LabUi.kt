/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Componentes compartidos que reproducen el lenguaje visual de la pantalla
 * principal (Views): fondo oscuro con degradado tenue, tarjetas con borde de
 * 1 dp y esquinas de 20 dp, etiquetas monoespaciadas y botones de contorno o
 * relleno con el mismo radio y tipografía.
 *
 * Se usan en las pantallas Compose secundarias para que no parezcan otra app.
 */
enum class LabActionStyle {
    FILLED_ACCENT,
    OUTLINE_ACCENT,
    OUTLINE_GREEN,
    FILLED_GREEN,
    OUTLINE_AMBER,
    OUTLINE_WHITE,
    OUTLINE_MUTED,
    FILLED_RED,
    OUTLINE_RED
}

fun labBlend(from: Int, to: Int, amount: Float): Color {
    val a = Color(from)
    val b = Color(to)
    return Color(
        red = a.red + (b.red - a.red) * amount,
        green = a.green + (b.green - a.green) * amount,
        blue = a.blue + (b.blue - a.blue) * amount,
        alpha = 1f
    )
}

fun labContrast(color: Color): Color =
    if (color.luminance() > 0.5f) Color(0xFF07131B) else Color.White

/**
 * Paleta del tema aplicado, recargada al volver a primer plano. Así los
 * contornos y colores de las pantallas Compose se adaptan al tema nuevo sin
 * tener que cerrar la pantalla, y nunca se quedan con un borde fijo.
 */
@Composable
fun rememberLabPalette(): ThemeManager.Palette {
    val context = LocalContext.current
    // Paleta derivada en la misma recomposición que anuncia el cambio de
    // tema: antes se recargaba en un LaunchedEffect, un fotograma después y
    // de forma escalonada entre componentes, y eso producía el parpadeo de
    // colores a pantalla completa al aplicar un tema.
    val version by ThemeManager.cambio.collectAsStateWithLifecycle()
    var relectura by remember { mutableLongStateOf(0L) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                relectura = System.currentTimeMillis()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return remember(version, relectura) { ThemeManager.load(context) }
}

/** Fondo idéntico al de MainActivity: degradado sutil, sin animaciones. */
@Composable
fun LabLegacyBackground(palette: ThemeManager.Palette) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        labBlend(palette.bg, palette.accent, 0.07f),
                        Color(palette.bg),
                        labBlend(palette.bg, 0xFF000000.toInt(), 0.30f)
                    )
                )
            )
    )
}

/** Firma de colores del tema para recrear el icono al cambiar la paleta. */
fun firmaPaletaIcono(palette: ThemeManager.Palette): String =
    palette.bg.toString() + ":" + palette.card + ":" + palette.accent +
        ":" + palette.text + ":" + palette.green + ":" + palette.amber +
        ":" + palette.red

/**
 * Icono animado con contorno de la cabecera principal, tal cual: mismo
 * tamaño por defecto (64 dp), átomo animado tal cual la 2.65.121 (electrones orbitando), mismos colores derivados del tema y mismo contorno global. Al presionarlo abre Información.
 * Se usa en la cabecera principal y en los encabezados de los demás
 * menús y submenús; al cambiar el tema/personalización se recrea con
 * los colores nuevos, igual que en la cabecera principal.
 */
@Composable
fun IconoLaboratorioAnimado(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val forma = RoundedCornerShape(
        (14f * ThemeManager.cornerScale(context)).dp
    )
    Box(
        modifier
            .semantics { contentDescription = "Información" }
            .clickable {
                // Enlace al área de información, como estaba: al
                // presionarlo abre Información (Dashboard).
                context.startActivity(
                    Intent().setClassName(
                        context.packageName,
                        "com.dujani.soundsticker.dashboard." +
                            "DashboardActivity"
                    ).addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                )
            }
            .size(64.dp)
            .clip(forma)
            .background(Color(palette.card))
            .labBorder(
                labBlend(palette.card, palette.text, 0.35f)
                    .copy(alpha = 0xAA / 255f),
                forma, 1.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        // Átomo (opción 4, sin nota ni barras): electrones
        // orbitando alrededor del núcleo. Con animaciones
        // reducidas queda fijo.
        val animacionesIcono = AnimacionesUi.activasCompose()
        val fase = if (animacionesIcono) {
            val transicion = rememberInfiniteTransition(label = "orbita")
            val f by transicion.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(3600, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "fase-orbita"
            )
            f
        } else {
            0f
        }
        Box(
            Modifier
                .fillMaxSize()
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.icono_atomo),
                contentDescription = "Átomo de Laboratorio de Stickers",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(forma)
            )
            if (animacionesIcono) {
                Canvas(Modifier.fillMaxSize()) {
                    val centro = androidx.compose.ui.geometry.Offset(
                        size.width / 2f, size.height / 2f
                    )
                    val colores = listOf(
                        Color(0xFF4DD0E1), Color(0xFF69F0AE),
                        Color(0xFFFFD54F)
                    )
                    // Tres órbitas inclinadas; un electrón brillante
                    // recorre cada una alrededor del núcleo.
                    for (i in 0..2) {
                        val inclinacion = Math.toRadians(
                            (i * 60 - 20).toDouble()
                        )
                        val angulo = fase * 2.0 * Math.PI +
                            i * 2.1
                        val rx = size.width * 0.42f
                        val ry = size.height * 0.16f
                        val ex = (rx * kotlin.math.cos(angulo)).toFloat()
                        val ey = (ry * kotlin.math.sin(angulo)).toFloat()
                        val cosI = kotlin.math.cos(inclinacion).toFloat()
                        val sinI = kotlin.math.sin(inclinacion).toFloat()
                        val pos = androidx.compose.ui.geometry.Offset(
                            centro.x + ex * cosI - ey * sinI,
                            centro.y + ex * sinI + ey * cosI
                        )
                        drawCircle(
                            color = colores[i].copy(alpha = 0.35f),
                            radius = 6.5f, center = pos
                        )
                        drawCircle(
                            color = colores[i],
                            radius = 3.4f, center = pos
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 1.4f,
                            center = pos + androidx.compose.ui.geometry
                                .Offset(-1f, -1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LabHeader(
    palette: ThemeManager.Palette,
    title: String,
    subtitle: String,
    onBack: (() -> Unit)? = null
) {
    if (LocalMiuixActive.current) {
        MiuixLabHeader(palette, title, subtitle, onBack)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // El mismo icono animado con contorno de la cabecera principal.
            IconoLaboratorioAnimado(palette)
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
                    fontWeight = pesoGlobal(),
                    letterSpacing = fsp(0.5f)
                )
                Text(
                    "de stickers",
                    color = Color(palette.accent),
                    fontSize = fsp(9f),
                    letterSpacing = fsp(2f)
                )
            }
            if (onBack != null) {
                val shape = RoundedCornerShape((12f * ThemeManager.cornerScale(LocalContext.current)).dp)
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(shape)
                        .background(Color(palette.accent).copy(alpha = 0.10f))
                        .labBorder(
                            Color(palette.accent).copy(alpha = 0.55f),
                            shape
                        )
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "✕",
                        color = Color(palette.accent),
                        fontSize = fsp(15f),
                        fontWeight = pesoGlobal()
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            color = Color(palette.accent),
            fontSize = fsp(13f),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            letterSpacing = fsp(1.4f)
        )
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                color = Color(palette.muted),
                fontSize = fsp(8f),
                letterSpacing = fsp(1f)
            )
        }
    }
}

@Composable
fun LabCard(
    palette: ThemeManager.Palette,
    number: String,
    title: String,
    sectionColor: Color,
    modifier: Modifier = Modifier,
    centerTitle: Boolean = false,
    // Color SOLO del contorno cuando difiere del título (p. ej. el
    // color fijo de estado en Diagnóstico); null = sectionColor.
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalMiuixActive.current) {
        MiuixLabCard(
            palette, number, title, sectionColor, modifier,
            centerTitle, borderColor, content
        )
        return
    }
    val context = LocalContext.current
    // El radio y la superficie siguen al estilo activo; no son valores fijos
    // de Material que ignoren la configuración de TEMAS.
    val shape = RoundedCornerShape(
        (20f * ThemeManager.cornerScale(context)).dp
    )
    // Mismo lenguaje visual que el diálogo TEMA / PERSONALIZAR COLORES:
    // panel con borde en el color de la sección, superficie y opacidad de
    // la personalización activa, título en el color de la sección.
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(StyleConfigStore.surfaceColor(context, palette)))
            .labBorder(
                borderColor ?: sectionColor.copy(alpha = 0.55f), shape
            )
            .padding(16.dp)
    ) {
        if (number.isNotEmpty() || title.isNotEmpty()) Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (centerTitle) Arrangement.Center
            else Arrangement.Start
        ) {
            if (number.isNotEmpty()) Box(
                Modifier
                    .size(32.dp, 24.dp)
                    .clip(RoundedCornerShape((10f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                    .background(sectionColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    number,
                    color = sectionColor,
                    fontSize = fsp(11f),
                )
            }
            if (number.isNotEmpty()) Spacer(Modifier.width(12.dp))
            Text(
                title,
                color = sectionColor,
                fontSize = fsp(12f),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = fsp(2f)
            )
        }
        if (number.isNotEmpty() || title.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
        }
        content()
    }
}

/**
 * Rejilla de opciones que envuelve dentro de los bordes: sustituye a las
 * filas con scroll horizontal de Temas, donde las opciones se cortaban
 * por la derecha. Todo se ve sin salirse, uniformemente.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabFlowRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        content()
    }
}

/**
 * Rejilla de opciones consecutivas de Temas: dos tarjetas compactas por
 * fila, uniformes y con contorno, como la rejilla de botones de la terminal
 * y el diálogo TEMA. Sustituye a la lista de filas grandes: las opciones
 * se ven como tarjetas seguidas, nada se sale de los bordes y la última
 * fila impar conserva el ancho de columna.
 */
@Composable
fun TemaGrid2(
    cantidad: Int,
    contenido: @Composable (Int) -> Unit
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        var indice = 0
        while (indice < cantidad) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.weight(1f)) { contenido(indice) }
                if (indice + 1 < cantidad) {
                    Box(Modifier.weight(1f)) { contenido(indice + 1) }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            indice += 2
        }
    }
}

/**
 * Tarjeta-opción de Temas con el lenguaje del diálogo TEMA: superficie y
 * opacidad de la personalización, contorno global en el color de acento
 * de la sección, redondeo elegido y degradado tenue futurista. Todo lo que
 * se edita en Temas (colores, tipografía vía fsp/appFontFamily en el
 * contenido, opacidad, redondeo, contornos, estilo) la repinta al instante.
 */
@Composable
fun TemaTile(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    accent: Color = Color(palette.accent),
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        (16f * ThemeManager.cornerScale(context)).dp
    )
    val superficie = Color(StyleConfigStore.surfaceColor(context, palette))
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = StyleConfigStore.controlHeightBaseDp(context, 64).dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        // Degradado tenue en el color de la categoría, como
                        // las tarjetas de BARRAS/BOTONES/MENÚS de Temas.
                        androidx.compose.ui.graphics.lerp(
                            superficie, accent,
                            if (selected) 0.16f else 0.05f
                        ).copy(alpha = superficie.alpha),
                        superficie
                    )
                )
            )
            .labBorder(
                if (selected) accent else accent.copy(alpha = 0.45f),
                shape,
                if (selected) 1.5.dp else 1.dp
            )
            .then(
                if (onClick != null) Modifier.clickable { onClick() }
                else Modifier
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

/**
 * Opción apilada de Temas, igual que en las tarjetas de categorías
 * (BARRAS DE NAVEGACIÓN, BOTONES Y CONTROLES…): botón a ancho completo
 * con texto centrado; la seleccionada se resalta con fondo tenue del
 * color de la categoría y texto en ese color, y las demás van en texto
 * secundario sobre superficie oscura con contorno. Es el único lenguaje
 * de opciones dentro de «TEMAS, FONDOS Y ESTILO», en cualquier estilo.
 */
@Composable
fun TemaOption(
    label: String,
    selected: Boolean,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    accent: Color = Color(palette.accent),
    enabled: Boolean = true,
    hint: String? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        StyleConfigStore.controlRadius(context, 12f)
            .times(ThemeManager.cornerScale(context)).dp
    )
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = StyleConfigStore.controlHeightBaseDp(context, 40).dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .background(
                if (selected) accent.copy(alpha = 0.18f)
                else Color(palette.bg).copy(alpha = 0.35f)
            )
            .labBorder(
                if (selected) accent else Color(palette.stroke)
                    .copy(alpha = 0.55f),
                shape,
                if (selected) 1.5.dp else 1.dp
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (!enabled && hint != null) label + " · N/D" else label,
            color = if (selected) accent else Color(palette.muted),
            fontSize = fsp(UiText.FUNCTION_SP),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            letterSpacing = fsp(0.6f),
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

/**
 * Acción de Temas con el diseño de las tarjetas de categoría: superficie
 * oscura translúcida, contorno en el color de la sección y texto centrado.
 * La acción principal (estilos FILLED_*) se resalta con fondo tenue del
 * color y texto en ese color, como la opción seleccionada; la secundaria
 * va sobre superficie oscura con contorno. Sustituye a los botones grandes
 * de relleno sólido dentro de «TEMAS, FONDOS Y ESTILO» en cualquier estilo
 * de interfaz, y responde a colores, opacidad, redondeo, contornos y
 * tipografía personalizados en tiempo real.
 */
@Composable
fun TemaAction(
    label: String,
    style: LabActionStyle,
    palette: ThemeManager.Palette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val color = when (style) {
        LabActionStyle.FILLED_ACCENT, LabActionStyle.OUTLINE_ACCENT -> palette.accent
        LabActionStyle.OUTLINE_GREEN, LabActionStyle.FILLED_GREEN -> palette.green
        LabActionStyle.OUTLINE_AMBER -> palette.amber
        LabActionStyle.OUTLINE_WHITE -> palette.text
        LabActionStyle.OUTLINE_MUTED -> palette.muted
        LabActionStyle.FILLED_RED, LabActionStyle.OUTLINE_RED -> palette.red
    }
    val principal = style == LabActionStyle.FILLED_ACCENT ||
        style == LabActionStyle.FILLED_GREEN ||
        style == LabActionStyle.FILLED_RED
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        StyleConfigStore.controlRadius(context, 12f)
            .times(ThemeManager.cornerScale(context)).dp
    )
    Box(
        modifier
            .heightIn(
                min = StyleConfigStore.controlHeightBaseDp(
                    context, if (compact) 40 else 46
                ).dp
            )
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .background(
                if (principal) Color(color).copy(alpha = 0.18f)
                else Color(palette.bg).copy(alpha = 0.35f)
            )
            .labBorder(
                if (principal) Color(color)
                else Color(palette.stroke).copy(alpha = 0.55f),
                shape,
                if (principal) 1.5.dp else 1.dp
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (compact) 8.dp else 14.dp,
                vertical = if (compact) 8.dp else 10.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (style == LabActionStyle.OUTLINE_MUTED && !principal) {
                Color(palette.muted)
            } else {
                Color(color)
            },
            fontSize = fspFuncion(),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            letterSpacing = if (compact) fsp(0.5f) else fsp(1f),
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

/** Texto de ayuda centrado dentro de Temas, sin listas a la izquierda. */
@Composable
fun TemaHelp(
    text: String,
    palette: ThemeManager.Palette,
    color: Color = Color(palette.muted)
) {
    Text(
        text,
        color = color,
        fontSize = fspDescripcion(),
        lineHeight = fsp(12f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Título compacto y centrado de una tarjeta-opción de Temas. */
@Composable
fun TemaTileTitle(
    text: String,
    palette: ThemeManager.Palette,
    accent: Color = Color(palette.accent)
) {
    Text(
        text,
        color = accent,
        fontSize = fsp(UiText.FUNCTION_SP),
        fontFamily = appFontFamily(),
        fontWeight = pesoGlobal(),
        letterSpacing = fsp(0.8f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * Tarjeta genérica sin cabecera: misma superficie, opacidad, redondeo y
 * contorno que LabCard, y componente Card real de MIUIX cuando está activo.
 * Sustituye a los Card de Material que quedaban en pantallas sueltas.
 */
@Composable
fun LabSurface(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalMiuixActive.current) {
        MiuixLabSurface(palette, modifier, content)
        return
    }
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        (20f * ThemeManager.cornerScale(context)).dp
    )
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(StyleConfigStore.surfaceColor(context, palette)))
            .labBorder(Color(palette.accent).copy(alpha = 0.45f), shape)
            .padding(14.dp),
        content = content
    )
}

/**
 * Barra de progreso del estilo activo: LinearProgressIndicator real de
 * MIUIX cuando MIUIX está activo; Material con el acento del tema si no.
 * El grosor sigue el tamaño de controles elegido.
 */
@Composable
fun LabProgress(
    progress: Float?,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    val paletaViva = rememberLabPalette()
    val color = if (color == Color.Unspecified) {
        Color(paletaViva.accent)
    } else {
        color
    }
    val palette = paletaViva
    val context = LocalContext.current
    // Mitad de grosor que antes, con el contorno global alrededor.
    // La densidad global (tamaño de controles) ya escala el grosor.
    val alto = 2f
    val formaBarra = RoundedCornerShape(50)
    val bordeBarra = Modifier.labBorder(color.copy(alpha = 0.55f), formaBarra)
    if (LocalMiuixActive.current) {
        top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
            progress = progress,
            modifier = modifier.fillMaxWidth().then(bordeBarra),
            colors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
                .progressIndicatorColors(
                    foregroundColor = color.copy(alpha = 0.85f),
                    backgroundColor = Color(palette.stroke).copy(alpha = 0.35f)
                ),
            height = alto.dp
        )
    } else if (progress == null) {
        androidx.compose.material3.LinearProgressIndicator(
            modifier = modifier.fillMaxWidth().height(alto.dp).then(bordeBarra),
            color = color.copy(alpha = 0.85f),
            trackColor = Color(palette.stroke).copy(alpha = 0.35f)
        )
    } else {
        androidx.compose.material3.LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = modifier.fillMaxWidth().height(alto.dp).then(bordeBarra),
            color = color.copy(alpha = 0.85f),
            trackColor = Color(palette.stroke).copy(alpha = 0.35f)
        )
    }
}

/** Indicador circular del estilo activo (MIUIX real cuando está activo). */
@Composable
fun LabSpinner(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    val paletaViva = rememberLabPalette()
    val color = if (color == Color.Unspecified) {
        Color(paletaViva.accent)
    } else {
        color
    }
    val palette = paletaViva
    if (LocalMiuixActive.current) {
        top.yukonga.miuix.kmp.basic.CircularProgressIndicator(
            modifier = modifier,
            colors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
                .progressIndicatorColors(
                    foregroundColor = color.copy(alpha = 0.85f),
                    backgroundColor = Color(palette.stroke).copy(alpha = 0.35f)
                )
        )
    } else {
        androidx.compose.material3.CircularProgressIndicator(
            modifier = modifier,
            color = color,
            // Grosor global de contorno, en vivo.
            strokeWidth = grosorContornoDp().coerceAtLeast(1.dp)
        )
    }
}

@Composable
fun LabSectionLabel(text: String, palette: ThemeManager.Palette) {
    if (LocalMiuixActive.current) {
        MiuixLabSectionLabel(text, palette)
        return
    }
    Text(
        text,
        color = Color(palette.muted),
        fontSize = fsp(UiText.FUNCTION_SP),
        letterSpacing = fsp(1.2f)
    )
}

@Composable
fun LabAction(
    label: String,
    style: LabActionStyle,
    palette: ThemeManager.Palette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    mini: Boolean = false
) {
    if (LocalMiuixActive.current) {
        MiuixLabAction(label, style, palette, onClick, enabled, compact, modifier, mini)
        return
    }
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
    val content = if (filled) labContrast(Color(color)) else Color(color)
    val alpha = if (enabled) 1f else 0.35f
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        StyleConfigStore.controlRadius(context, 14f)
            .times(ThemeManager.cornerScale(context)).dp
    )
    Box(
        modifier
            .heightIn(
                min = StyleConfigStore.controlHeightBaseDp(
                    LocalContext.current, if (mini) 28 else if (compact) 40 else 46
                ).dp
            )
            .clip(shape)
            .background(
                if (filled) Color(color).copy(alpha = alpha) else Color.Transparent
            )
            .labBorder(Color(color).copy(alpha = alpha), shape, 1.5.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (mini) 6.dp else if (compact) 8.dp else 14.dp,
                vertical = if (mini) 4.dp else if (compact) 8.dp else 10.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = content.copy(alpha = alpha),
            fontSize = fspFuncion(),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            letterSpacing = if (compact) fsp(0.5f) else fsp(1f),
            textAlign = TextAlign.Center,
            // Hasta dos líneas: con los tamaños grandes la etiqueta se reparte
            // en lugar de recortarse.
            maxLines = 2
        )
    }
}

@Composable
fun LabChip(
    label: String,
    selected: Boolean,
    palette: ThemeManager.Palette,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String? = null,
    tamanoEtiqueta: Float? = null,
    onClick: () -> Unit
) {
    if (LocalMiuixActive.current) {
        MiuixLabChip(
            label, selected, palette, color, enabled, hint, modifier,
            tamanoEtiqueta, onClick
        )
        return
    }
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        StyleConfigStore.controlRadius(context, 10f)
            .times(ThemeManager.cornerScale(context)).dp
    )
    Box(
        modifier
            .heightIn(min = StyleConfigStore.controlHeightBaseDp(context, 36).dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .background(if (selected) color.copy(alpha = 0.18f) else Color.Transparent)
            .labBorder(
                if (selected) color else Color(palette.stroke),
                shape
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (!enabled && hint != null) label + " · N/D" else label,
            color = if (selected) color else Color(palette.muted),
            // Mismo tamaño para todas las opciones, sin autoescalado
            // por longitud: centradas y en hasta dos líneas.
            fontSize = fsp(
tamanoEtiqueta ?: UiText.FUNCTION_SP
            ),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            letterSpacing = fsp(0.4f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun LabSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: ThemeManager.Palette,
    formato: (Float) -> String = { String.format(java.util.Locale.ROOT, "%.2f", it) },
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    // Mismo control fino en todos los estilos (mitad de grosor y círculo).
    // Color vivo del tema: barra, círculo y etiqueta cambian con el tema.
    val palette = rememberLabPalette()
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
                letterSpacing = fsp(0.8f)
            )
        Text(
            formato(value),
            color = Color(palette.green),
            fontSize = fsp(UiText.FUNCTION_SP),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        ThinSlider(
            value = value,
            range = range,
            palette = palette,
            steps = steps,
            onChange = onChange
        )
    }
}

@Composable
fun LabTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    if (LocalMiuixActive.current) {
        MiuixLabTextField(value, onValueChange, hint, keyboardType, modifier)
        return
    }
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        StyleConfigStore.controlRadius(context, 10f)
            .times(ThemeManager.cornerScale(context)).dp
    )
    Box(
        modifier
            .fillMaxWidth()
            .background(Color(palette.bg), shape)
            .labBorder(Color(palette.stroke), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(hint, color = Color(palette.muted), fontSize = fsp(UiText.FUNCTION_SP))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            // Hereda familia, peso, estilo y ancho del proveedor global; el
            // campo de texto no es una excepción tipográfica.
            textStyle = androidx.compose.material3.LocalTextStyle.current.merge(
                TextStyle(
                    color = Color(palette.text),
                    fontSize = fsp(UiText.FUNCTION_SP)
                )
            ),
            cursorBrush = SolidColor(Color(palette.accent)),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun LabMessage(
    text: String,
    palette: ThemeManager.Palette,
    color: Color,
    onDismiss: () -> Unit
) {
    if (LocalMiuixActive.current) {
        MiuixLabMessage(text, palette, color, onDismiss)
        return
    }
    val shape = RoundedCornerShape(
        (14f * ThemeManager.cornerScale(LocalContext.current)).dp
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .labBorder(color.copy(alpha = 0.55f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            modifier = Modifier.weight(1f),
            color = Color(palette.text),
            fontSize = fsp(UiText.FUNCTION_SP),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "OK",
            color = color,
            fontSize = fsp(UiText.FUNCTION_SP),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            modifier = Modifier
                .clickable { onDismiss() }
                .padding(4.dp)
        )
    }
}

@Composable
fun LabDialog(
    title: String,
    palette: ThemeManager.Palette,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalMiuixActive.current) {
        MiuixLabDialog(title, palette, onDismiss, content)
        return
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // El teclado lo gestiona el propio diálogo con safeDrawingPadding;
            // si la ventana también se redimensiona, el contenido salta y
            // parpadea mientras se escribe.
            decorFitsSystemWindows = false
        )
    ) {
        // Desenfoque de fondo elegido, también en diálogos Compose.
        val vistaDialogo = androidx.compose.ui.platform.LocalView.current
        val contextoDialogo = LocalContext.current
        androidx.compose.runtime.SideEffect {
            val ventana = (vistaDialogo.parent as?
                androidx.compose.ui.window.DialogWindowProvider)?.window
            StyleConfigStore.aplicarDesenfoqueVentana(ventana, contextoDialogo)
        }
        Box(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            // El diálogo es una ventana propia con fondo transparente: la
            // animación global de la pantalla continúa detrás, atenuada.
            // 130: tocar fuera cierra.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.30f))
                    .clickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null
                    ) { onDismiss() }
            )
            val context = LocalContext.current
            val cabina by CabinaStore.estado
                .collectAsState()
            val shape: androidx.compose.ui.graphics.Shape =
                if (cabina) {
                    CutCornerShape(
                        topStart = 20.dp, bottomEnd = 20.dp
                    )
                } else {
                    RoundedCornerShape(
                        StyleConfigStore.dialogRadius(context, 22f)
                            .times(ThemeManager.cornerScale(context)).dp
                    )
                }
            Column(
                Modifier
                    .fillMaxWidth()
                    // 130: altura máxima con scroll interno; el
                    // contenido largo ya no se recorta.
                    .heightIn(max = 640.dp)
                    .clickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null
                    ) { }
                    .clip(shape)
                    .background(
                        if (cabina) {
                            Color(0xFF04222B)
                        } else {
                            Color(
                                StyleConfigStore.surfaceColor(
                                    context, palette
                                )
                            )
                        }
                    )
                    .labBorder(
                        Color(palette.accent).copy(alpha = 0.45f),
                        shape
                    )
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (cabina) "◢ CABINA · $title" else title,
                        modifier = Modifier.weight(1f),
                        color = Color(palette.accent),
                        fontSize = fsp(12f),
                        fontFamily = appFontFamily(),
                        fontWeight = pesoGlobal(),
                        letterSpacing = fsp(1.2f)
                    )
                    Text(
                        "×",
                        color = Color(palette.muted),
                        fontSize = fsp(20f),
                        modifier = Modifier
                            .clickable { onDismiss() }
                            .padding(4.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    content()
                }
            }
        }
    }
}

/** Padding estándar de las pantallas secundarias, igual que la principal. */
val LabScreenPadding = PaddingValues(
    start = 20.dp,
    top = 20.dp,
    end = 20.dp,
    bottom = 28.dp
)

/** Separación estándar entre tarjetas. */
val LabCardSpacing = 14.dp

/** Fila de acciones con separación uniforme. */
@Composable
fun LabActionsRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}
