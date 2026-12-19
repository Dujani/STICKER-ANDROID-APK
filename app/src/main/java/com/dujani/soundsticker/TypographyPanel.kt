/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Tarjeta TEMAS → TIPOGRAFÍA.
 *
 * Reúne el tamaño global, la familia real (1961 familias de Google Fonts más
 * las del sistema), el peso, el estilo, la condensación, las favoritas y la
 * descarga de la variante TTF. Todo se guarda en DataStore. La vista previa
 * usa la fuente elegida en tiempo real y la aplicación global la aplica sin
 * excepciones, también al «Laboratorio de Sticker».
 */
@Composable
fun TypographyCard(palette: ThemeManager.Palette) {
    val context = LocalContext.current
    val estado by AppearanceStore.estado.collectAsStateWithLifecycle()
    val tipografia = estado.typography
    var busqueda by remember { mutableStateOf("") }
    var categoria by remember { mutableStateOf<String?>(null) }
    var soloFavoritos by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    val textoDescargaOk = stringResource(R.string.typography_download_ok)
    val plantillaDescargaError =
        stringResource(R.string.typography_download_error)
    var recarga by remember { mutableIntStateOf(0) }
    val fuentes by AppearanceStore.fuentes.collectAsStateWithLifecycle()

    val catalogo = remember(recarga) { AppearanceStore.Catalogo.cargar(context) }
    val totalTipografias = remember(recarga) {
        AppearanceStore.Catalogo.total(context)
    }
    val categorias = remember(recarga) { AppearanceStore.Catalogo.categorias(context) }
    val resultados = remember(recarga, busqueda, categoria, soloFavoritos) {
        val consulta = busqueda.trim().lowercase()
        val favoritos = AppearanceStore.actual().favorites
        AppearanceStore.Catalogo.cargar(context)
            .asSequence()
            .filter { info ->
                (consulta.isEmpty() || info.family.lowercase().contains(consulta)) &&
                    (categoria == null || info.category == categoria ||
                        info.tags.contains(categoria!!)) &&
                    (!soloFavoritos || favoritos.contains(info.family))
            }
            .toList()
    }
    val familiaActual = remember(recarga, tipografia.family) {
        AppearanceStore.Catalogo.sistema().firstOrNull { it.family == tipografia.family }
            ?: AppearanceStore.Catalogo.cargar(context)
                .firstOrNull { it.family == tipografia.family }
    }
    // Al abrir y al cambiar familia/peso/estilo se garantiza la variante
    // base real descargada (la exacta si existe; si no, la más cercana
    // sobre la que sintetizar). La elección guardada se reaplica sola.
    LaunchedEffect(tipografia.family, tipografia.weight, tipografia.italic) {
        AppearanceStore.asegurarFuenteBase(
            context, familiaActual, tipografia.weight, tipografia.italic
        ) { motivo ->
            mensaje = plantillaDescargaError.format(motivo)
        }
    }

    LabCard(
        palette = palette,
        number = "",
        title = androidx.compose.ui.res.stringResource(R.string.typography_card),
        sectionColor = Color(palette.accent),
        centerTitle = true
    ) {
        TemaHelp(
            androidx.compose.ui.res.stringResource(R.string.typography_help),
            palette
        )
        Spacer(Modifier.height(10.dp))
        TemaHelp(
            pluralStringResource(
                R.plurals.typography_total,
                totalTipografias,
                totalTipografias
            ),
            palette,
            color = Color(palette.green)
        )

        Spacer(Modifier.height(10.dp))
        TemaTile(palette) {
            TemaTileTitle(
                androidx.compose.ui.res.stringResource(R.string.typography_size),
                palette, Color(palette.accent)
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                SizeButton("−", palette) {
                    AppearanceStore.setTamano(context, tipografia.sizeSp - 1f)
                }
                // Valor centrado uniformemente entre los botones − y +.
                Text(
                    "%.0f sp".format(java.util.Locale.ROOT, tipografia.sizeSp),
                    color = Color(palette.accent),
                    fontSize = fsp(12f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(64.dp)
                )
                SizeButton("+", palette) {
                    AppearanceStore.setTamano(context, tipografia.sizeSp + 1f)
                }
                TemaAction(
                    androidx.compose.ui.res.stringResource(R.string.typography_reset),
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    {
                        AppearanceStore.setTipografia(context, AppTypography())
                        recarga += 1
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
            LabSlider(
                androidx.compose.ui.res.stringResource(R.string.typography_size),
                tipografia.sizeSp,
                AppearanceStore.TAMANO_MIN..AppearanceStore.TAMANO_MAX,
                palette,
                formato = { "%.0f sp".format(java.util.Locale.ROOT, it) }
            ) { AppearanceStore.setTamano(context, it) }
            TemaHelp(
                androidx.compose.ui.res.stringResource(R.string.typography_size_help),
                palette
            )

        }
        Spacer(Modifier.height(12.dp))
        TemaTile(palette) {
            TemaTileTitle("TAMAÑO DE FUNCIONES PRINCIPALES", palette, Color(palette.accent))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    SizeButton("−", palette) {
                        AppearanceStore.setFunciones(context, tipografia.functionsSp - 1f)
                    }
                    Text(
                        "%.0f sp".format(java.util.Locale.ROOT, tipografia.functionsSp),
                        color = Color(palette.accent),
                        fontSize = fsp(12f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.width(64.dp)
                    )
                    SizeButton("+", palette) {
                        AppearanceStore.setFunciones(context, tipografia.functionsSp + 1f)
                    }
                    TemaAction(
                        "RESTABLECER",
                        LabActionStyle.OUTLINE_MUTED,
                        palette,
                        {
                            AppearanceStore.setFunciones(
                                context, AppearanceStore.FUNCIONES_DEFECTO
                            )
                        },
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                LabSlider(
                    "TODAS LAS FUNCIONES PRINCIPALES",
                    tipografia.functionsSp,
                    AppearanceStore.FUNCIONES_MIN..AppearanceStore.FUNCIONES_MAX,
                    palette,
                    formato = { "%.0f sp".format(java.util.Locale.ROOT, it) }
                ) { AppearanceStore.setFunciones(context, it) }
                TemaHelp(
                    "Un único tamaño para todos los botones y accesos principales. " +
                        "No altera las descripciones y se multiplica por el tamaño global.",
                    palette
                )

            }
        Spacer(Modifier.height(12.dp))
        TemaTile(palette) {
            TemaTileTitle("TAMAÑO DE DESCRIPCIONES", palette, Color(palette.green))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                SizeButton("−", palette, Color(palette.green)) {
                    AppearanceStore.setDescripciones(context, tipografia.descriptionsSp - 1f)
                }
                Text(
                    "%.0f sp".format(java.util.Locale.ROOT, tipografia.descriptionsSp),
                    color = Color(palette.green),
                    fontSize = fsp(12f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(64.dp)
                )
                SizeButton("+", palette, Color(palette.green)) {
                    AppearanceStore.setDescripciones(context, tipografia.descriptionsSp + 1f)
                }
                TemaAction(
                    "RESTABLECER",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    {
                        AppearanceStore.setDescripciones(
                            context, AppearanceStore.DESCRIPCIONES_DEFECTO
                        )
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
            LabSlider(
                "TODAS LAS DESCRIPCIONES",
                tipografia.descriptionsSp,
                AppearanceStore.DESCRIPCIONES_MIN..AppearanceStore.DESCRIPCIONES_MAX,
                palette,
                formato = { "%.0f sp".format(java.util.Locale.ROOT, it) }
            ) { AppearanceStore.setDescripciones(context, it) }
            TemaHelp(
                "Un único tamaño para las descripciones situadas bajo las funciones. " +
                    "No altera los títulos y también respeta la escala global.",
                palette
            )

        }
        Spacer(Modifier.height(12.dp))
        Spacer(Modifier.height(12.dp))
        TemaGrid2(2) { indice ->
            if (indice == 0) {
            TemaTile(palette) {
                    TemaTileTitle(
                        androidx.compose.ui.res.stringResource(R.string.typography_weight),
                        palette, Color(palette.accent)
                    )
                    Spacer(Modifier.height(6.dp))
                    val pesos = listOf(
                        200 to "EXTRA LIGHT",
                        300 to "LIGHT",
                        400 to "REGULAR",
                        500 to "MEDIUM",
                        600 to "SEMI BOLD",
                        700 to "BOLD",
                        800 to "EXTRA BOLD",
                        900 to "BLACK"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pesos.forEach { (peso, etiqueta) ->
                            // Todos los pesos se pueden aplicar siempre: si
                            // la familia no trae ese peso real, se aplica
                            // por eje variable o negrita sintética sobre la
                            // base más cercana. Nunca «N/D» ni deshabilitado.
                            TemaOption(
                                etiqueta,
                                tipografia.weight == peso,
                                palette,
                                accent = Color(palette.accent)
                            ) {
                                AppearanceStore.setTipografia(
                                    context,
                                    tipografia.copy(weight = peso)
                                )
                                recarga += 1
                            }
                        }
                    }
            }
            } else {
            TemaTile(palette) {
                    TemaTileTitle(
                        androidx.compose.ui.res.stringResource(R.string.typography_style),
                        palette, Color(palette.green)
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TemaOption(
                            androidx.compose.ui.res.stringResource(R.string.typography_normal),
                            !tipografia.italic,
                            palette,
                            accent = Color(palette.green)
                        ) {
                            AppearanceStore.setTipografia(context, tipografia.copy(italic = false))
                            recarga += 1
                        }
                        // Cursiva siempre aplicable: real si la familia la
                        // trae y por inclinación sintética si no. Se conserva
                        // el peso ligero/medio elegido; NEGRITA CURSIVA
                        // conserva un peso ya pesado (800/900).
                        TemaOption(
                            androidx.compose.ui.res.stringResource(R.string.typography_italic),
                            tipografia.italic && tipografia.weight < 700,
                            palette,
                            accent = Color(palette.green)
                        ) {
                            AppearanceStore.setTipografia(
                                context,
                                tipografia.copy(
                                    italic = true,
                                    weight = if (tipografia.weight >= 700) 400
                                    else tipografia.weight
                                )
                            )
                            recarga += 1
                        }
                        TemaOption(
                            androidx.compose.ui.res.stringResource(R.string.typography_bold_italic),
                            tipografia.italic && tipografia.weight >= 700,
                            palette,
                            accent = Color(palette.green)
                        ) {
                            AppearanceStore.setTipografia(
                                context,
                                tipografia.copy(
                                    italic = true,
                                    weight = if (tipografia.weight >= 700)
                                        tipografia.weight else 700
                                )
                            )
                            recarga += 1
                        }
                        TemaOption(
                            "CONDENSADA",
                            tipografia.widthStyle == 1,
                            palette,
                            accent = Color(palette.amber),
                        ) {
                            AppearanceStore.setTipografia(
                                context,
                                tipografia.copy(widthStyle = if (tipografia.widthStyle == 1) 0 else 1)
                            )
                            recarga += 1
                        }
                        TemaOption(
                            "EXPANDIDA",
                            tipografia.widthStyle == 2,
                            palette,
                            accent = Color(palette.amber),
                        ) {
                            AppearanceStore.setTipografia(
                                context,
                                tipografia.copy(widthStyle = if (tipografia.widthStyle == 2) 0 else 2)
                            )
                            recarga += 1
                        }
                    }
            }
            }
        }
        Spacer(Modifier.height(12.dp))
        TemaTile(palette) {
        TemaTileTitle(
            androidx.compose.ui.res.stringResource(R.string.typography_family),
            palette, Color(palette.accent)
        )
        ValidadorTipografia(tipografia, recarga)

        Spacer(Modifier.height(8.dp))
        val previewShape = RoundedCornerShape((14f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color(palette.bg), previewShape)
                .labBorder(Color(palette.accent).copy(alpha = 0.55f), previewShape)
                .padding(14.dp)
        ) {
            Text(
                androidx.compose.ui.res.stringResource(R.string.typography_preview_text),
                color = Color(palette.text),
                fontSize = fsp(18f),
                fontFamily = familiaPreview(context, tipografia, recarga),
                fontWeight = FontWeight(tipografia.weight),
                fontStyle = if (tipografia.italic) FontStyle.Italic else FontStyle.Normal,
                style = androidx.compose.ui.text.TextStyle(
                    fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
                    lineHeight = fsp(25f)
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(10.dp))
        LabTextField(
            busqueda,
            { busqueda = it.take(40) },
            androidx.compose.ui.res.stringResource(R.string.typography_search_hint),
            palette
        )

        Spacer(Modifier.height(8.dp))
        val filtros = listOf<String?>(null, "★") + categorias
        TemaGrid2(filtros.size) { indice ->
            val filtro = filtros[indice]
            if (filtro == null) {
            TemaOption(
                "TODAS",
                categoria == null && !soloFavoritos,
                palette,
                accent = Color(palette.accent)
            ) {
                categoria = null
                soloFavoritos = false
            }
            } else if (filtro == "★") {
            TemaOption(
                "★ " + androidx.compose.ui.res.stringResource(R.string.typography_favorites),
                soloFavoritos,
                palette,
                accent = Color(palette.amber)
            ) {
                soloFavoritos = !soloFavoritos
                categoria = null
            }
            } else {
                val nombre = filtro
                TemaOption(
                    nombre,
                    categoria == nombre,
                    palette,
                    accent = Color(palette.green)
                ) {
                    categoria = if (categoria == nombre) null else nombre
                    soloFavoritos = false
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (resultados.isEmpty()) {
            TemaHelp(
                androidx.compose.ui.res.stringResource(R.string.typography_no_results),
                palette
            )
        } else {
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .height(300.dp)
            ) {
                items(resultados.chunked(2), key = { it.first().family }) { fila ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                    fila.forEach { info ->
                    Box(Modifier.weight(1f)) {
                    FontRow(
                        info = info,
                        tipografia = tipografia,
                        palette = palette,
                        recarga = recarga,
                        estado = fuentes[AppearanceStore.claveVariante(
                            info.family,
                            SintesisTipografica.varianteBase(
                                info.weights, info.italics,
                                tipografia.weight, tipografia.italic
                            ).peso,
                            SintesisTipografica.varianteBase(
                                info.weights, info.italics,
                                tipografia.weight, tipografia.italic
                            ).cursiva
                        )],
                        onApply = { peso, cursiva ->
                            aplicarFamilia(
                                context, info, tipografia, peso, cursiva,
                                onMessage = { mensaje = it }
                            )
                            recarga += 1
                        },
                        onDownload = {
                            val base = SintesisTipografica.varianteBase(
                                info.weights, info.italics,
                                tipografia.weight, tipografia.italic
                            )
                            AppearanceStore.descargarFuente(
                                context,
                                info.family,
                                base.peso,
                                base.cursiva
                            ) { ok, motivo ->
                                recarga += 1
                                mensaje = if (ok) {
                                    textoDescargaOk
                                } else {
                                    plantillaDescargaError.format(motivo)
                                }
                            }
                        },
                        onFavorite = {
                            AppearanceStore.alternarFavorito(context, info.family)
                            recarga += 1
                        }
                    )
                    }
                    }
                    if (fila.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        val aviso = mensaje
        if (aviso != null) {
            Spacer(Modifier.height(8.dp))
            LabMessage(
                text = aviso,
                palette = palette,
                color = Color(palette.green),
                onDismiss = { mensaje = null }
            )
        }
        }
    }
}

@Composable
private fun SizeButton(
    label: String,
    palette: ThemeManager.Palette,
    color: Color = Color(palette.accent),
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape((8f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
    Box(
        Modifier
            // Contorno proporcional al número que acompaña (antes 38 dp
            // desproporcionados junto a un valor de ~12 sp); el área de
            // toque se conserva con el relleno de la fila.
            .size(28.dp)
            .background(color.copy(alpha = 0.10f), shape)
            .labBorder(color.copy(alpha = 0.65f), shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = fsp(14f),
            fontWeight = pesoGlobal(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun FontRow(
    info: AppearanceStore.FontFamilyInfo,
    tipografia: AppTypography,
    palette: ThemeManager.Palette,
    recarga: Int,
    estado: FuenteDescarga?,
    onApply: (Int, Boolean) -> Unit,
    onDownload: () -> Unit,
    onFavorite: () -> Unit
) {
    val context = LocalContext.current
    val seleccionada = tipografia.family == info.family
    val favorita = AppearanceStore.actual().favorites.contains(info.family)
    val sistema = AppearanceStore.esFamiliaSistema(info.family)
    val estadoReal = estado ?: if (sistema) {
        FuenteDescarga(EstadoFuente.DISPONIBLE)
    } else {
        val base = SintesisTipografica.varianteBase(
            info.weights, info.italics, tipografia.weight, tipografia.italic
        )
        AppearanceStore.estadoFuente(context, info.family, base.peso, base.cursiva)
    }
    val shape = RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(
                if (seleccionada) Color(palette.accent).copy(alpha = 0.18f)
                else Color(palette.bg).copy(alpha = 0.35f),
                shape
            )
            .labBorder(
                    if (seleccionada) Color(palette.accent)
                    else Color(palette.stroke).copy(alpha = 0.55f),
                    shape,
                    if (seleccionada) 1.5.dp else 1.dp
                )
            .clickable { onApply(tipografia.weight, tipografia.italic) }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            info.family,
            color = if (seleccionada) Color(palette.accent) else Color(palette.muted),
            fontSize = fsp(10f),
            fontFamily = familiaDeInfo(context, info, recarga),
            fontWeight = pesoGlobal(),
            lineHeight = fsp(14f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            info.category + if (sistema) " · SISTEMA" else " · GOOGLE FONTS",
            color = Color(palette.muted),
            fontSize = fsp(7f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (favorita) "★" else "☆",
                color = Color(palette.amber),
                fontSize = fsp(14f),
                modifier = Modifier
                    .clickable { onFavorite() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            EstadoFuenteEtiqueta(
                estado = estadoReal,
                sistema = sistema,
                palette = palette,
                onRetry = onDownload
            )
        }
    }
}

/**
 * Etiqueta de estado real por variante. No hay un «…» genérico: se muestra el
 * porcentaje de bytes, la verificación, el archivo listo o el fallo con una
 * acción de reintento explícita.
 */
@Composable
private fun EstadoFuenteEtiqueta(
    estado: FuenteDescarga,
    sistema: Boolean,
    palette: ThemeManager.Palette,
    onRetry: () -> Unit
) {
    val color = when {
        sistema || estado.estado == EstadoFuente.DESCARGADA -> Color(palette.green)
        estado.estado == EstadoFuente.ERROR ||
            estado.estado == EstadoFuente.INCOMPATIBLE -> Color(palette.red)
        estado.estado == EstadoFuente.DESCARGANDO ||
            estado.estado == EstadoFuente.VERIFICANDO -> Color(palette.amber)
        else -> Color(palette.accent)
    }
    val reintentable = estado.estado == EstadoFuente.ERROR ||
        estado.estado == EstadoFuente.INCOMPATIBLE
    // DESCARGAR también es acción: antes la etiqueta solo era pulsable en
    // ERROR/INCOMPATIBLE y tocar «DESCARGAR ↓» no hacía nada.
    val accionable = reintentable ||
        estado.estado == EstadoFuente.DISPONIBLE
    val textoDescargar = stringResource(R.string.typography_download)
    Column(
        modifier = Modifier
            .widthIn(min = 66.dp)
            .clickable(enabled = accionable) { onRetry() }
            .padding(start = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val etiqueta = when {
            sistema -> "SISTEMA"
            estado.estado == EstadoFuente.DESCARGADA -> "● DESCARGADA"
            estado.estado == EstadoFuente.DESCARGANDO ->
                "DESCARGANDO ${(estado.progreso * 100).toInt()}%"
            estado.estado == EstadoFuente.VERIFICANDO -> "VERIFICANDO…"
            estado.estado == EstadoFuente.INCOMPATIBLE -> "INCOMPATIBLE"
            estado.estado == EstadoFuente.ERROR -> "ERROR"
            else -> "$textoDescargar ↓"
        }
        Text(
            etiqueta,
            color = color,
            fontSize = fsp(7f),
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (estado.estado == EstadoFuente.DESCARGANDO) {
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(palette.stroke), RoundedCornerShape((2f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(estado.progreso.coerceIn(0f, 1f))
                        .background(Color(palette.green), RoundedCornerShape((2f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                )
            }
        } else if (reintentable) {
            Text(
                "REINTENTAR",
                color = Color(palette.accent),
                fontSize = fsp(6.5f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ValidadorTipografia(tipografia: AppTypography, recarga: Int) {
    // Mantiene vivo el preview cuando cambia la fuente descargada.
    val contexto = LocalContext.current
    val baseDescargada = AppearanceStore.fuenteBase(contexto, tipografia)
    val estado = AppearanceStore.estadoFuente(
        contexto, tipografia.family,
        baseDescargada?.peso ?: tipografia.weight,
        baseDescargada?.cursiva ?: tipografia.italic
    )
    val palette = ThemeManager.load(contexto)
    val (texto, color) = when (estado.estado) {
        EstadoFuente.DESCARGADA -> {
            val exacta = baseDescargada == null || baseDescargada.variable ||
                SintesisTipografica.esExacta(
                    SintesisTipografica.Variante(
                        baseDescargada.peso, baseDescargada.cursiva
                    ),
                    tipografia.weight, tipografia.italic
                )
            if (exacta) {
                "DESCARGADA Y VERIFICADA · ${tipografia.family}" to
                    Color(palette.green)
            } else {
                "APLICADA CON SÍNTESIS · ${tipografia.family}" to
                    Color(palette.green)
            }
        }
        EstadoFuente.DESCARGANDO ->
            "DESCARGANDO · ${(estado.progreso * 100).toInt()}%" to Color(palette.amber)
        EstadoFuente.VERIFICANDO ->
            "VERIFICANDO ARCHIVO TTF…" to Color(palette.amber)
        EstadoFuente.INCOMPATIBLE ->
            "INCOMPATIBLE · ${estado.detalle}" to Color(palette.red)
        EstadoFuente.ERROR ->
            "ERROR · ${estado.detalle}" to Color(palette.red)
        EstadoFuente.DISPONIBLE -> tipografia.catalogName to Color(palette.muted)
    }
    Text(
        texto,
        color = color,
        fontSize = fsp(7.5f),
        maxLines = 2,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun familiaPreview(
    context: android.content.Context,
    tipografia: AppTypography,
    recarga: Int
): FontFamily = familiaTipografica(context, tipografia)

@Composable
private fun familiaDeInfo(
    context: android.content.Context,
    info: AppearanceStore.FontFamilyInfo,
    recarga: Int
): FontFamily = familiaTipografica(
    context,
    AppTypography(family = info.family, weight = 400, italic = false)
)

private fun aplicarFamilia(
    context: android.content.Context,
    info: AppearanceStore.FontFamilyInfo,
    actual: AppTypography,
    peso: Int,
    cursiva: Boolean,
    onMessage: (String) -> Unit
) {
    // La elección se guarda tal cual, aunque la familia no traiga ese peso
    // o cursiva reales: se aplica por eje variable o síntesis sobre la
    // variante base más cercana, que es la que se descarga.
    AppearanceStore.setTipografia(
        context,
        actual.copy(
            family = info.family,
            catalogName = info.family.uppercase(),
            weight = peso,
            italic = cursiva
        )
    )
    AppearanceStore.asegurarFuenteBase(context, info, peso, cursiva) { motivo ->
        onMessage(context.getString(R.string.typography_download_error, motivo))
    }
}

/**
 * Tarjeta de contornos globales: una única intensidad 0–100 para todos los
 * menús, opciones, botones, diálogos y ajustes.
 */
@Composable
fun ContourCard(palette: ThemeManager.Palette) {
    val context = LocalContext.current
    val estado by AppearanceStore.estado.collectAsStateWithLifecycle()
    LabCard(
        palette = palette,
        number = "",
        title = androidx.compose.ui.res.stringResource(R.string.typography_contour_card),
        sectionColor = Color(palette.green),
        centerTitle = true
    ) {
        TemaHelp(
            androidx.compose.ui.res.stringResource(R.string.typography_contour_help),
            palette
        )
        Spacer(Modifier.height(10.dp))
        TemaGrid2(2) { indice ->
            if (indice == 0) {
            TemaTile(palette) {
                    LabSlider(
                        androidx.compose.ui.res.stringResource(R.string.typography_contour),
                        estado.outlineIntensity.toFloat(),
                        0f..100f,
                        palette,
                        formato = { "%.0f %%".format(java.util.Locale.ROOT, it) }
                    ) { AppearanceStore.setContorno(context, it.toInt()) }
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 25, 50, 75, 100).forEach { valor ->
                            TemaOption(
                                "$valor%",
                                estado.outlineIntensity == valor,
                                palette,
                                accent = Color(palette.green)
                            ) { AppearanceStore.setContorno(context, valor) }
                        }
                    }
            }
            } else {
            TemaTile(palette) {
                    Spacer(Modifier.height(12.dp))
                    // Grosor global 0–10 dentro del mismo apartado «Contornos globales».
                    // 0 desactiva el trazo; 1 es el mínimo y 10 el máximo. Se aplica al
                    // instante en toda la interfaz y se guarda de forma persistente.
                    LabSlider(
                        androidx.compose.ui.res.stringResource(R.string.typography_contour_thickness),
                        estado.outlineThickness.toFloat(),
                        0f..10f,
                        palette,
                        formato = { "%.0f".format(java.util.Locale.ROOT, it) },
                        steps = 9
                    ) { AppearanceStore.setGrosor(context, it.toInt()) }
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 1, 2, 5, 10).forEach { valor ->
                            TemaOption(
                                "$valor",
                                estado.outlineThickness == valor,
                                palette,
                                accent = Color(palette.green)
                            ) { AppearanceStore.setGrosor(context, valor) }
                        }
                    }
            }
            }
        }
        Spacer(Modifier.height(14.dp))
        // El redondeo de esquinas ya no se edita aquí: vive una sola vez en
        // TEMAS → ESTILO DE INTERFAZ, con una copia por estilo. Duplicarlo en
        // esta tarjeta creaba dos controles para el mismo valor.
        TemaHelp(
            "El redondeo de esquinas se configura por estilo en " +
                "ESTILO DE INTERFAZ.",
            palette
        )
        Spacer(Modifier.height(8.dp))
        TemaHelp(
            androidx.compose.ui.res.stringResource(
                R.string.typography_corner_help
            ),
            palette
        )
    }
}
