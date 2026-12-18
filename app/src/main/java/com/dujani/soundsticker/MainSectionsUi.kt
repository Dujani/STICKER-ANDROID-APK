/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.IntConsumer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import com.dujani.soundsticker.dashboard.EqualizerView

/**
 * Secciones de la pantalla principal pintadas con Compose (fase 4,
 * subfases 2.65.39–2.65.42): cabecera con modo, banner de actualización,
 * encabezados de apartado, tarjeta FUENTE, REENVIAR ÚLTIMO STICKER,
 * ENTREGA, FOTOGRAMAS, PREPARAR PACKS, ARCHIVOS Y HERRAMIENTAS,
 * REGISTRO y nota final. Desde la conversión final (2.65.43) todas
 * las secciones viven en una única composición raíz
 * ([PantallaPrincipal]: fondo animado, scroll y secciones en el mismo
 * orden y con los mismos márgenes que el layout clásico de `buildUi`),
 * alojada con `setContent` por MainActivity (Kotlin/ComponentActivity);
 * ya no hay un ComposeView por sección ni propietario compartido: el
 * ciclo de vida es el de la actividad. Solo cambia quién pinta:
 * textos, orden, colores
 * por rol de paleta, márgenes, contornos y acciones son los mismos de
 * las vistas clásicas; la lógica sigue en MainActivity y llega aquí
 * como acciones ya preparadas y estados observables.
 */
object SeccionesPrincipalesCompose {

    /** Texto y color de la fuente elegida (antes `sourceInfo`). */
    class EstadoFuente {
        var texto by mutableStateOf("SIN ARCHIVO\n—")
        var colorRol by mutableStateOf("muted")
    }

    /** Entrada MODO de la cabecera (antes `modoEntry`). */
    class EstadoModo {
        var texto by mutableStateOf("")
        var colorRol by mutableStateOf("amber")
    }

    /** Registro visible al pie (antes `status`). */
    class EstadoRegistro {
        var texto by mutableStateOf(
            "SISTEMA LISTO\nSelecciona un vídeo para comenzar."
        )
    }

    /** Actualización estable pendiente (antes el contenido del banner). */
    class EstadoBanner {
        var info by mutableStateOf<Actualizaciones.Info?>(null)
    }

    /** Una miniatura de FOTOGRAMAS y si está seleccionada. */
    class MiniaturaFotograma(
        val bitmap: Bitmap?,
        val seleccionada: Boolean
    )

    /**
     * Estado observable de la tarjeta FOTOGRAMAS (antes `framesHint`,
     * `framesRow`, chips de modo, caja de fragmento con su línea de
     * tiempo y deslizadores, barra de selección y botón de crear MP4).
     * La lógica sigue en MainActivity: aquí solo llega lo que se pinta.
     */
    class EstadoFotogramas {
        var pistaTexto by mutableStateOf(
            "Selecciona un vídeo para extraer los fotogramas."
        )
        var pistaColorRol by mutableStateOf("muted")
        var modoVideo by mutableStateOf(false)
        /** Vídeo fuente para mostrarlo a lo largo en modo VÍDEO. */
        var videoUri by mutableStateOf<String?>(null)
        var videoAncho by mutableIntStateOf(0)
        var videoAlto by mutableIntStateOf(0)
        var miniaturas by mutableStateOf<List<MiniaturaFotograma>>(
            emptyList()
        )
        var tiraFragmento by mutableStateOf<List<Bitmap>>(emptyList())
        var fragmentoVisible by mutableStateOf(false)
        /**
         * Barras INICIO/FINAL y marcas rojas de la tira: solo tras
         * dejar presionado el vídeo y seleccionar Cortar vídeo.
         */
        var corteVisible by mutableStateOf(false)
        var fragmentoInfo by mutableStateOf("")
        var inicioEtiqueta by mutableStateOf("INICIO")
        var finalEtiqueta by mutableStateOf("FINAL")
        var inicioProgreso by mutableIntStateOf(0)
        var finProgreso by mutableIntStateOf(10000)
        var inicioFraccion by mutableFloatStateOf(0f)
        var finFraccion by mutableFloatStateOf(1f)
        var seleccionVisible by mutableStateOf(false)
        var seleccionTexto by mutableStateOf(
            "AÑADIR STICKERS SELECCIONADOS"
        )
        var exportarHabilitado by mutableStateOf(true)

        /** Como al reconstruir `buildUi`: vistas nuevas, estado inicial. */
        fun reiniciar() {
            pistaTexto = "Selecciona un vídeo para extraer los fotogramas."
            pistaColorRol = "muted"
            modoVideo = false
            videoUri = null
            videoAncho = 0
            videoAlto = 0
            miniaturas = emptyList()
            tiraFragmento = emptyList()
            fragmentoVisible = false
            corteVisible = false
            fragmentoInfo = ""
            inicioEtiqueta = "INICIO"
            finalEtiqueta = "FINAL"
            inicioProgreso = 0
            finProgreso = 10000
            inicioFraccion = 0f
            finFraccion = 1f
            seleccionVisible = false
            seleccionTexto = "AÑADIR STICKERS SELECCIONADOS"
            exportarHabilitado = true
        }
    }

    /**
     * Estado observable de la tarjeta ENTREGA (antes `entregPlayButton`,
     * `entregPoster`, visibilidad de `entregCropGuide`, `entregFrameLabel`,
     * `loopSwitch` y la caja de progreso `progressBox`/`stage`/
     * `progressPercent`/`progress`). El reproductor y la guía siguen
     * siendo las vistas nativas de siempre, incrustadas con AndroidView;
     * la lógica de reproducción/creación sigue en MainActivity.
     */
    class EstadoEntrega {
        var etiquetaReproducir by mutableStateOf("▶ REPRODUCIR")
        var posterVisible by mutableStateOf(true)
        var posterBitmap by mutableStateOf<Bitmap?>(null)
        var guiaVisible by mutableStateOf(true)
        var videoAncho by mutableIntStateOf(0)
        var videoAlto by mutableIntStateOf(0)
        // Sin texto: las leyendas «FOTOGRAMA ELEGIDO · …» e
        // «IMAGEN/VÍDEO X … % · Y … %» se retiraron de ENTREGA para
        // que el vídeo ocupe ese espacio.
        var etiquetaFotograma by mutableStateOf("")
        var repetir by mutableStateOf(true)
        var progresoVisible by mutableStateOf(false)
        var progresoPorcentaje by mutableIntStateOf(0)
        var progresoEtapa by mutableStateOf("")
        /** Instante mostrado al arrastrar INICIO/FIN del fragmento. */
        var vistaPreviaFragmento by mutableStateOf("")

        /**
         * Como al reconstruir `buildUi`: vistas nuevas, estado inicial.
         * El tamaño del vídeo se conserva, igual que
         * `entregVideoWidth`/`entregVideoHeight` clásicos, para que el
         * área del reproductor no salte al aplicar un tema en vivo.
         */
        fun reiniciar() {
            etiquetaReproducir = "▶ REPRODUCIR"
            posterVisible = true
            posterBitmap = null
            guiaVisible = true
            etiquetaFotograma = ""
            // repetir no se reinicia: es la elección guardada del usuario.
            progresoVisible = false
            progresoPorcentaje = 0
            progresoEtapa = ""
            vistaPreviaFragmento = ""
        }
    }

    /** Una duración de PREPARAR PACKS y cuántos stickers genera. */
    class OpcionDuracion(
        val segundos: Int,
        val cantidad: Int,
        val seleccionada: Boolean
    )

    /**
     * Estado observable de la tarjeta PREPARAR PACKS (antes las tarjetas
     * de duración `motionOptionCards`/`motionOptionTitles`, la vista
     * previa de segmentación `planPreview` y el botón
     * `createMotionAudioShareButton`). La lógica de duraciones, plan y
     * creación sigue en MainActivity: aquí solo llega lo que se pinta.
     * No hay casilla de audio ni botones sin audio/normal/MENÚ en esta
     * sección: STICKER CON AUDIO y OPTIMIZAR STICKERS son sus acciones.
     */
    class EstadoPreparar {
        var opciones by mutableStateOf<List<OpcionDuracion>>(emptyList())
        var planTexto by mutableStateOf("")
        /** Primera columna: ORIGINAL…AUDIO DE ORIGEN. */
        var planResumen by mutableStateOf<List<String>>(emptyList())
        /** Segunda columna en adelante: INTERVALOS y continuación. */
        var planIntervalos by mutableStateOf<List<String>>(emptyList())
        var planColorRol by mutableStateOf("muted")
        var crearHabilitado by mutableStateOf(true)

        /** Como al reconstruir `buildUi`: vistas nuevas, estado inicial. */
        fun reiniciar() {
            opciones = emptyList()
            planTexto = ""
            planResumen = emptyList()
            planIntervalos = emptyList()
            planColorRol = "muted"
            crearHabilitado = true
        }
    }

    private fun colorDeRol(palette: ThemeManager.Palette, rol: String): Int =
        when (rol) {
            "accent" -> palette.accent
            "amber" -> palette.amber
            "green" -> palette.green
            "red" -> palette.red
            "muted" -> palette.muted
            "stroke" -> palette.stroke
            "card" -> palette.card
            "bg" -> palette.bg
            else -> palette.text
        }

    /** Tema, tipografía, contorno y estilo en tiempo real. */
    @Composable
    private fun ObservarApariencia() {
        val apariencia by AppearanceStore.estado.collectAsState()
        val estilo by StyleConfigStore.estado.collectAsState()
        @Suppress("UNUSED_EXPRESSION")
        apariencia; estilo
    }

    @Composable
    private fun TextoPrincipal(
        texto: String,
        color: Int,
        modifier: Modifier = Modifier,
        tamanoBase: Float = 11f,
        descripcion: Boolean = false,
        literal: Boolean = false,
        espaciadoEm: Float = 0f,
        maxLineas: Int = Int.MAX_VALUE,
        seleccionable: Boolean = false,
        centrado: Boolean = false,
        espaciadoLineaDp: Float = 0f
    ) {
        val contenido: @Composable () -> Unit = {
            Text(
                if (literal) texto else UiText.mayusculas(texto).toString(),
                color = Color(color),
                fontSize = if (descripcion) fspDescripcion() else fsp(tamanoBase),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = if (espaciadoEm > 0f) {
                    fsp(tamanoBase * espaciadoEm)
                } else {
                    TextUnit.Unspecified
                },
                textAlign = if (centrado) TextAlign.Center else TextAlign.Start,
                // El espaciado negativo tambien se honra (antes se
                // ignoraba y las lineas quedaban con el alto por
                // defecto): permite acercar «N S» y «N STICKERS».
                lineHeight = if (espaciadoLineaDp != 0f) {
                    (fsp(tamanoBase).value + espaciadoLineaDp)
                        .coerceAtLeast(1f).sp
                } else {
                    TextUnit.Unspecified
                },
                maxLines = maxLineas,
                modifier = modifier
            )
        }
        if (seleccionable) SelectionContainer { contenido() } else contenido()
    }

    /**
     * Tamaño de las entradas pulsables de texto (INFORMACIÓN, TEMAS,
     * MODO): en clásico `UiText.aplicar` les daba el tamaño funcional
     * y `escalar` volvía a multiplicarlo por el factor global, con
     * altura mínima de control 40. Se conserva exactamente.
     */
    @Composable
    private fun tamanoEntrada(): TextUnit {
        val tipografia = AppearanceStore.estado.collectAsState().value.typography
        val factor = AppearanceStore.factorGlobal()
        return (tipografia.functionsSp * factor * factor)
            .coerceAtLeast(1f).sp
    }

    /** Réplica de `MainActivity.surface()` + relleno/elevación de `card()`. */
    @Composable
    private fun TarjetaPrincipal(
        palette: ThemeManager.Palette,
        content: @Composable () -> Unit
    ) {
        val context = LocalContext.current
        ObservarApariencia()
        val forma = RoundedCornerShape(
            (22f * ThemeManager.cornerScale(context)).dp
        )
        val opacidad = ThemeManager.getCardOpacity(context).coerceIn(30, 255)
        val colores = listOf(
            Color(palette.card).copy(alpha = opacidad / 255f),
            labBlend(palette.card, palette.bg, 0.35f)
                .copy(alpha = opacidad / 255f)
        )
        val miuix = ThemeManager.getUiStyle(context) == ThemeManager.STYLE_MIUIX
        val elevacion = StyleConfigStore.cardElevation(
            context, if (miuix) 6 else 2
        )
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(elevacion.dp, forma)
                .labRelieveFuturista(forma)
                .clip(forma)
                .background(Brush.linearGradient(colores))
                .labSuperficieFuturista(palette, forma)
                .labBorder(
                    labBlend(palette.accent, palette.text, 0.30f)
                        .copy(alpha = 0x66 / 255f),
                    forma, 1.dp
                )
                .padding(16.dp)
        ) {
            content()
        }
    }

    /** Réplica de `MainActivity.action(...)` con el estilo por opción. */
    @Composable
    private fun BotonAccion(
        etiqueta: String,
        rellena: Boolean,
        colorRelleno: Int,
        colorTexto: Int,
        palette: ThemeManager.Palette,
        modifier: Modifier = Modifier,
        habilitado: Boolean = true,
        onClick: () -> Unit
    ) {
        val context = LocalContext.current
        val estilo = estiloAccionPrincipal(
            context, etiqueta, rellena, colorRelleno, colorTexto, palette
        )
        val forma = RoundedCornerShape(estilo.radioDp.dp)
        val interaccion = remember { MutableInteractionSource() }
        var fondo: Modifier = Modifier
        val degradado = estilo.degradado
        val relleno = estilo.relleno
        if (degradado != null) {
            fondo = fondo.background(Brush.horizontalGradient(degradado))
        } else if (relleno != null) {
            fondo = fondo.background(relleno)
        }
        Box(
            modifier
                .alpha(if (habilitado) 1f else 0.3f)
                .fillMaxWidth()
                .heightIn(
                    min = StyleConfigStore.controlHeightBaseDp(context, 46).dp
                )
                .labRelieveFuturista(forma)
                .clip(forma)
                .then(fondo)
                .labSuperficieFuturista(palette, forma)
                .labBorder(estilo.borde, forma, estilo.anchoBordeDp.dp)
                .clickable(
                    interactionSource = interaccion,
                    indication = ripple(
                        color = estilo.texto.copy(alpha = 0.2f)
                    ),
                    enabled = habilitado,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                UiText.mayusculas(etiqueta).toString(),
                color = estilo.texto,
                fontSize = fspFuncion(),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = fsp(1.2f),
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }

    /**
     * Cabecera: icono ecualizador animado (el mismo EqualizerView, con
     * AndroidView), LABORATORIO (pulsación larga: Debug), «de stickers»
     * literal e INFORMACIÓN. La barra compacta reduce icono y títulos.
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Cabecera(
        compacta: Boolean,
        alTituloLargo: Runnable,
        alInformacion: Runnable
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        ObservarApariencia()
        val logoAncho = if (compacta) 56 else 64
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
        // Sin la palabra INFORMACIÓN: el icono es el puente; al
        // presionarlo aparece lo mismo que aparecía con esa palabra.
        IconoLaboratorioAnimado(
            palette,
            Modifier
                .width(logoAncho.dp)
                .fillMaxHeight()
                .semantics { contentDescription = "Información" }
                .clickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = { alInformacion.run() }
                )
        )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                val tamanoTitulo = if (compacta) 17f else 20f
                Text(
                    "LABORATORIO",
                    color = Color(palette.text),
                    fontSize = fsp(tamanoTitulo),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    letterSpacing = fsp(tamanoTitulo * 0.1f),
                    lineHeight = fsp(tamanoTitulo),
                    maxLines = 1,
                    modifier = Modifier.combinedClickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null,
                        onClick = {},
                        onLongClick = { alTituloLargo.run() }
                    )
                )
                TextoPrincipal(
                    "de stickers",
                    palette.accent,
                    tamanoBase = if (compacta) 9f else 10f,
                    literal = true,
                    espaciadoEm = 0.22f,
                    espaciadoLineaDp = -2f
                )
            }
        }
    }

    /** Entrada con contorno de botón (TEMAS / MODO) de la cabecera. */
    @Composable
    private fun EntradaCabecera(
        texto: String,
        color: Int,
        espaciadoEm: Float,
        rellenoVertical: Int,
        palette: ThemeManager.Palette,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (12f * ThemeManager.cornerScale(context)).dp
        )
        val opacidad = ThemeManager.getCardOpacity(context).coerceIn(30, 255)
        val tamano = tamanoEntrada()
        Box(
            Modifier
                .then(modifier)
                .heightIn(
                    min = StyleConfigStore.controlHeightBaseDp(context, 40).dp
                )
                .clip(forma)
                .background(
                    Color(palette.card).copy(alpha = opacidad / 255f)
                )
                .labBorder(
                    labBlend(palette.accent, palette.text, 0.35f)
                        .copy(alpha = 0xAA / 255f),
                    forma, 1.5.dp
                )
                .clickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = onClick
                )
                .padding(
                    horizontal = 12.dp, vertical = rellenoVertical.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                UiText.mayusculas(texto).toString(),
                color = Color(color),
                fontSize = tamano,
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = tamano * espaciadoEm,
                textAlign = TextAlign.Center
            )
        }
    }

    /** Fila bajo la cabecera: TEMAS a la izquierda y MODO a la derecha. */
    @Composable
    fun EntradasTemaModo(
        estadoModo: EstadoModo,
        alTemas: Runnable,
        alModo: Runnable
    ) {
        val palette = rememberLabPalette()
        ObservarApariencia()
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EntradaCabecera(
                "TEMAS", palette.accent, 0.10f, 7, palette,
                modifier = Modifier.weight(1f)
            ) { alTemas.run() }
            Spacer(Modifier.width(10.dp))
            EntradaCabecera(
                estadoModo.texto,
                colorDeRol(palette, estadoModo.colorRol),
                0.08f, 7, palette,
                modifier = Modifier.weight(1f)
            ) { alModo.run() }
        }
    }

    /**
     * Banner de actualización disponible. Sin actualización no se
     * pinta nada ni queda el margen (antes la vista quedaba GONE).
     */
    @Composable
    fun BannerActualizacion(
        estado: EstadoBanner,
        alVer: Runnable,
        alDescartar: Runnable
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        ObservarApariencia()
        val info = estado.info
        if (info != null) {
            val forma = RoundedCornerShape(
                (12f * ThemeManager.cornerScale(context)).dp
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .labRelieveFuturista(forma)
                    .clip(forma)
                    .background(Color(palette.card))
                    .labSuperficieFuturista(palette, forma)
                    .labBorder(Color(palette.amber), forma, 2.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                TextoPrincipal(
                    "ACTUALIZACIÓN DISPONIBLE · v" + info.version,
                    palette.amber,
                    tamanoBase = 12f,
                    espaciadoEm = 0.06f
                )
                TextoPrincipal(
                    Actualizaciones.formatoBytes(info.tamano) +
                        " · " + Actualizaciones.fechaLegible(info.publicada) +
                        " · " + Actualizaciones.nombreVisible(info) +
                        "\nSHA-256 verificado contra el release antes de instalar.",
                    palette.muted,
                    descripcion = true,
                    modifier = Modifier.padding(top = 3.dp, bottom = 6.dp)
                )
                val notas = if (info.notas.isEmpty()) {
                    "El release no publicó notas."
                } else {
                    info.notas
                }
                TextoPrincipal(
                    if (notas.length > 300) {
                        notas.substring(0, 300).trim() + "…"
                    } else {
                        notas
                    },
                    palette.text,
                    descripcion = true
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    BotonAccion(
                        "VER Y DESCARGAR", true, palette.accent,
                        palette.accent, palette,
                        modifier = Modifier.weight(1f)
                    ) { alVer.run() }
                    Spacer(Modifier.width(8.dp))
                    BotonAccion(
                        "DESCARTAR", false, 0, palette.muted, palette,
                        modifier = Modifier.weight(0.8f)
                    ) { alDescartar.run() }
                }
            }
        }
    }

    /** Encabezado exterior de un apartado (antes `sectionHeader`). */
    @Composable
    fun EncabezadoSeccion(
        titulo: String,
        pista: String
    ) {
        val palette = rememberLabPalette()
        ObservarApariencia()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            TextoPrincipal(
                titulo, palette.accent,
                tamanoBase = 13f, espaciadoEm = 0.18f
            )
            if (pista.isNotEmpty()) {
                TextoPrincipal(
                    pista, palette.muted,
                    descripcion = true,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }

    /** Tarjeta FUENTE: información del archivo y ELEGIR VÍDEO. */
    @Composable
    fun TarjetaFuente(
        estado: EstadoFuente,
        alElegir: Runnable
    ) {
        val palette = rememberLabPalette()
        TarjetaPrincipal(palette) {
            TextoPrincipal(
                estado.texto,
                colorDeRol(palette, estado.colorRol),
                descripcion = true,
                modifier = Modifier.padding(top = 12.dp)
            )
            Spacer(Modifier.height(12.dp))
            BotonAccion(
                "ELEGIR VÍDEO", false, 0, palette.accent, palette
            ) { alElegir.run() }
        }
    }

    /** Tarjeta ARCHIVOS Y HERRAMIENTAS completa. */
    @Composable
    fun TarjetaHerramientas(
        alArchivos: Runnable,
        alTerminal: Runnable
    ) {
        val palette = rememberLabPalette()
        TarjetaPrincipal(palette) {
            TextoPrincipal(
                "COMPARTIR CON OTRAS APLICACIONES",
                palette.muted,
                tamanoBase = 9f,
                espaciadoEm = 0.12f,
                modifier = Modifier.padding(top = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "ARCHIVOS CREADOS", false, 0, palette.amber, palette
            ) { alArchivos.run() }
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "TERMINAL", false, 0, palette.green, palette
            ) { alTerminal.run() }
        }
    }

    /** Tarjeta REGISTRO con el texto seleccionable de siempre. */
    @Composable
    fun TarjetaRegistro(
        estado: EstadoRegistro
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        ObservarApariencia()
        val forma = RoundedCornerShape(
            (18f * ThemeManager.cornerScale(context)).dp
        )
        val opacidad = ThemeManager.getCardOpacity(context).coerceIn(30, 255)
        val cristal = ThemeManager.getUiStyle(context) ==
            ThemeManager.STYLE_GLASS
        val borde = if (cristal) {
            labBlend(palette.accent, palette.text, 0.35f)
                .copy(alpha = 0x55 / 255f)
        } else {
            Color(palette.stroke)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(forma)
                .background(
                    Color(palette.card).copy(alpha = opacidad / 255f)
                )
                .labBorder(borde, forma, 1.dp)
                .padding(
                    start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp
                )
        ) {
            TextoPrincipal(
                "REGISTRO", palette.accent,
                tamanoBase = 9f, espaciadoEm = 0.22f
            )
            TextoPrincipal(
                estado.texto, palette.text,
                tamanoBase = 11f,
                seleccionable = true,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }

    /** Nota final sobre el audio dentro del MP4. */
    @Composable
    fun NotaFinal() {
        val palette = rememberLabPalette()
        ObservarApariencia()
        TextoPrincipal(
            "El audio va dentro del MP4 y puedes comprobarlo reproduciendo " +
                "el archivo exportado. " +
                "Si WhatsApp crea el sticker sin sonido, usa «AÑADIR AUDIO (BAILEYS)»: " +
                "el modo garantizado envía el sticker animado y una nota de voz aparte " +
                "que sí se reproduce; el modo nativo depende de que Meta haya habilitado " +
                "los sound stickers en el receptor.",
            palette.muted,
            descripcion = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp)
        )
    }

    /** Texto sobre el acento, igual que `contrastText(ACCENT)` clásico. */
    private fun contrasteSobre(color: Int): Color =
        if (Color(color).luminance() > 0.5f) {
            Color(0xFF07131B)
        } else {
            Color.White
        }

    /** Chip FOTOGRAMA / VÍDEO (antes `modeChip`). */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ChipModo(
        etiqueta: String,
        seleccionado: Boolean,
        palette: ThemeManager.Palette,
        modifier: Modifier = Modifier,
        alPulsar: () -> Unit,
        alPulsarLargo: (() -> Unit)? = null
    ) {
        val context = LocalContext.current
        ObservarApariencia()
        val forma = RoundedCornerShape(
            (14f * ThemeManager.cornerScale(context)).dp
        )
        val fondo = if (seleccionado) {
            Color(palette.accent).copy(alpha = 0x2E / 255f)
        } else {
            Color(palette.card)
        }
        val borde = if (seleccionado) {
            Color(palette.accent)
        } else {
            Color(palette.stroke)
        }
        val tamano = fspFuncion()
        Box(
            modifier
                .clip(forma)
                .background(fondo)
                .labBorder(borde, forma, 1.dp)
                .combinedClickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = alPulsar,
                    onLongClick = alPulsarLargo
                )
                .padding(horizontal = 12.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                UiText.mayusculas(etiqueta).toString(),
                color = if (seleccionado) {
                    contrasteSobre(palette.accent)
                } else {
                    Color(palette.accent)
                },
                fontSize = tamano,
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = tamano * 0.08f,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }

    /** Miniatura de fotograma: 78 dp, marco verde o rojo si elegida. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Miniatura(
        miniatura: MiniaturaFotograma,
        palette: ThemeManager.Palette,
        alPulsar: () -> Unit,
        alPulsarLargo: () -> Unit
    ) {
        val context = LocalContext.current
        ObservarApariencia()
        val forma = RoundedCornerShape(
            (12f * ThemeManager.cornerScale(context)).dp
        )
        val color = if (miniatura.seleccionada) {
            palette.red
        } else {
            palette.green
        }
        val alfa = if (miniatura.seleccionada) 0x22 else 0x14
        val grosor = if (miniatura.seleccionada) 2.dp else 1.5.dp
        Box(
            Modifier
                .padding(end = 8.dp)
                .size(78.dp)
                .clip(forma)
                .background(Color(color).copy(alpha = alfa / 255f))
                .labBorder(Color(color), forma, grosor)
                .combinedClickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = alPulsar,
                    onLongClick = alPulsarLargo
                )
                .padding(3.dp)
        ) {
            val bitmap = miniatura.bitmap
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(forma)
                )
            }
        }
    }

    /**
     * Línea de tiempo del fragmento: tira de fotogramas con los dos
     * marcadores rojos de 9 dp. El gesto es el clásico: al tocar se
     * elige el marcador más cercano, arrastrar lo mueve (con el mínimo
     * de 300 ms que aplica MainActivity), soltar tras arrastrar
     * reproduce desde el inicio y tocar sin arrastrar abre el menú de
     * vídeo. El historial se agrupa con [alEmpezar]/[alTerminar].
     */
    @Composable
    private fun LineaFragmento(
        estado: EstadoFotogramas,
        palette: ThemeManager.Palette,
        alEmpezar: Runnable,
        alArrastrar: BiConsumer<Boolean, Float>,
        alSoltarArrastrando: Runnable,
        alTocar: Runnable,
        alTerminar: Runnable,
        alLargo: Runnable
    ) {
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (12f * ThemeManager.cornerScale(context)).dp
        )
        // Mismo tamaño que la tira de imágenes: miniaturas de
        // 78 dp con 8 dp de separación, desplazable en horizontal.
        val anchoTira = (estado.tiraFragmento.size * 86).dp
        Box(
            Modifier
                .fillMaxWidth()
                .height(78.dp)
                .horizontalScroll(rememberScrollState())
        ) {
        Box(
            Modifier
                .width(anchoTira)
                .height(78.dp)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val bajada = awaitPointerEvent()
                            val cambio = bajada.changes
                                .firstOrNull { it.pressed } ?: continue
                            cambio.consume()
                            alEmpezar.run()
                            val ancho = size.width.toFloat()
                            val marcador = 9.dp.toPx()
                            val centro = 4.dp.toPx()
                            val inicioX = (estado.inicioFraccion * ancho)
                                .coerceIn(0f, ancho - marcador) + centro
                            val finX = (estado.finFraccion * ancho -
                                marcador)
                                .coerceIn(0f, ancho - marcador) + centro
                            val esInicio = abs(cambio.position.x - inicioX) <
                                abs(cambio.position.x - finX)
                            val abajoX = cambio.position.x
                            val plazoLargo = cambio.uptimeMillis + 450L
                            var ultimoTiempo = cambio.uptimeMillis
                            var movido = false
                            var largo = false
                            var terminado = false
                            while (!terminado) {
                                val restante = plazoLargo -
                                    ultimoTiempo
                                val evento = if (!movido && !largo &&
                                    restante > 0L
                                ) {
                                    withTimeoutOrNull(restante) {
                                        awaitPointerEvent()
                                    }
                                } else {
                                    awaitPointerEvent()
                                }
                                if (evento == null) {
                                    // Dejado presionado sin mover:
                                    // menú anterior del vídeo.
                                    largo = true
                                    alTerminar.run()
                                    alLargo.run()
                                    continue
                                }
                                val actual = evento.changes
                                    .firstOrNull { it.id == cambio.id }
                                    ?: break
                                ultimoTiempo = actual.uptimeMillis
                                if (actual.changedToUp()) {
                                    actual.consume()
                                    if (!largo) {
                                        if (movido) {
                                            alSoltarArrastrando.run()
                                        } else {
                                            alTocar.run()
                                        }
                                        alTerminar.run()
                                    }
                                    terminado = true
                                } else if (!actual.pressed) {
                                    // Cancelación: solo se cierra el gesto.
                                    if (!largo) alTerminar.run()
                                    terminado = true
                                } else {
                                    if (abs(actual.position.x - abajoX) >
                                        4.dp.toPx()
                                    ) {
                                        movido = true
                                    }
                                    actual.consume()
                                    if (!largo && ancho > 0f &&
                                        estado.corteVisible
                                    ) {
                                        alArrastrar.accept(
                                            esInicio,
                                            (actual.position.x / ancho)
                                                .coerceIn(0f, 1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            Row(Modifier.fillMaxSize()) {
                for (bitmap in estado.tiraFragmento) {
                    Box(
                        Modifier
                            .padding(end = 8.dp)
                            .size(78.dp)
                    ) {
                        if (!bitmap.isRecycled) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(forma)
                            )
                        }
                    }
                }
            }
            val anchoDp = anchoTira
            val inicioX = (anchoDp * estado.inicioFraccion)
                .coerceIn(0.dp, anchoDp - 9.dp)
            val finX = (anchoDp * estado.finFraccion - 9.dp)
                .coerceIn(0.dp, anchoDp - 9.dp)
            if (estado.corteVisible) Box(
                Modifier
                    .offset { IntOffset(inicioX.roundToPx(), 0) }
                    .width(9.dp)
                    .fillMaxHeight()
                    .background(Color(palette.red))
            )
            if (estado.corteVisible) Box(
                Modifier
                    .offset { IntOffset(finX.roundToPx(), 0) }
                    .width(9.dp)
                    .fillMaxHeight()
                    .background(Color(palette.red))
            )
        }
        }
    }

    /**
     * Tarjeta FOTOGRAMAS completa: pista, miniaturas, chips
     * FOTOGRAMA/VÍDEO, fragmento (línea de tiempo, INICIO/FIN con
     * deslizadores finos 0–10000 (60 ms por paso en 10 min) e información), barra de selección,
     * CENTRAR FOTOGRAMA / VÍDEO, CREAR VÍDEO MP4 512x512 y REENVIAR
     * ÚLTIMO STICKER, en el mismo orden y con los mismos márgenes,
     * colores y acciones que la tarjeta clásica.
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun TarjetaFotogramas(
        estado: EstadoFotogramas,
        alMiniatura: IntConsumer,
        alMiniaturaLarga: IntConsumer,
        alModo: Consumer<Boolean>,
        alModoVideoLargo: Runnable,
        alLineaEmpezar: Runnable,
        alLineaArrastrar: BiConsumer<Boolean, Float>,
        alLineaSoltar: Runnable,
        alLineaTocar: Runnable,
        alLineaTerminar: Runnable,
        alDeslizadorInicio: IntConsumer,
        alDeslizadorFin: IntConsumer,
        alDeslizadorEmpieza: Runnable,
        alDeslizadorTermina: Runnable,
        alFragmentoLargo: Runnable,
        alSeleccionAccion: Runnable,
        alSeleccionCancelar: Runnable,
        alCentrar: Runnable,
        alCrearMp4: Runnable,
        alReenviar: Runnable
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        ObservarApariencia()
        TarjetaPrincipal(palette) {
            if (!estado.modoVideo) {
                TextoPrincipal(
                    estado.pistaTexto,
                    colorDeRol(palette, estado.pistaColorRol),
                    descripcion = true,
                    modifier = Modifier.padding(top = 10.dp)
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 10.dp, bottom = 2.dp)
                ) {
                    estado.miniaturas.forEachIndexed { indice, miniatura ->
                        Miniatura(
                            miniatura, palette,
                            alPulsar = { alMiniatura.accept(indice) },
                            alPulsarLargo = {
                                alMiniaturaLarga.accept(indice)
                            }
                        )
                    }
                }
            }
            // Modo VÍDEO: sin cuadro grande; la tira horizontal de
            // fotogramas va encima de los botones IMÁGENES/VÍDEO,
            // igual que la tira de imágenes y con el mismo tamaño.
            // Dejarla presionada abre el menú del vídeo
            // (alFragmentoLargo).
            if (estado.modoVideo && estado.fragmentoVisible) {
                Box(Modifier.padding(top = 10.dp, bottom = 2.dp)) {
                    LineaFragmento(
                        estado, palette,
                        alLineaEmpezar, alLineaArrastrar, alLineaSoltar,
                        alLineaTocar, alLineaTerminar, alFragmentoLargo
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                ChipModo(
                    "IMÁGENES", !estado.modoVideo, palette,
                    modifier = Modifier.weight(1f),
                    alPulsar = { alModo.accept(false) }
                )
                Spacer(Modifier.width(8.dp))
                ChipModo(
                    "VÍDEO", estado.modoVideo, palette,
                    modifier = Modifier.weight(1f),
                    alPulsar = { alModo.accept(true) },
                    alPulsarLargo = { alModoVideoLargo.run() }
                )
            }
            if (estado.fragmentoVisible && estado.corteVisible) {
                Spacer(Modifier.height(4.dp))
                Spacer(Modifier.height(6.dp))
                val largoFragmento = Modifier.combinedClickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = {},
                    onLongClick = { alFragmentoLargo.run() }
                )
                TextoPrincipal(
                    estado.inicioEtiqueta, palette.red,
                    tamanoBase = 8f,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .then(largoFragmento)
                )
                var arrastrandoInicio by remember {
                    mutableStateOf(false)
                }
                ThinSlider(
                    value = estado.inicioProgreso.toFloat(),
                    range = 0f..10000f,
                    palette = palette,
                    steps = 9999,
                    color = Color(palette.red),
                    onFinished = {
                        arrastrandoInicio = false
                        alDeslizadorTermina.run()
                    }
                ) { valor ->
                    if (!arrastrandoInicio) {
                        arrastrandoInicio = true
                        alDeslizadorEmpieza.run()
                    }
                    alDeslizadorInicio.accept(valor.toInt())
                }
                TextoPrincipal(
                    estado.finalEtiqueta, palette.red,
                    tamanoBase = 8f,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .then(largoFragmento)
                )
                var arrastrandoFin by remember { mutableStateOf(false) }
                ThinSlider(
                    value = estado.finProgreso.toFloat(),
                    range = 0f..10000f,
                    palette = palette,
                    steps = 9999,
                    color = Color(palette.red),
                    onFinished = {
                        arrastrandoFin = false
                        alDeslizadorTermina.run()
                    }
                ) { valor ->
                    if (!arrastrandoFin) {
                        arrastrandoFin = true
                        alDeslizadorEmpieza.run()
                    }
                    alDeslizadorFin.accept(valor.toInt())
                }
                TextoPrincipal(
                    estado.fragmentoInfo, palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .then(largoFragmento)
                )
            }
            if (estado.seleccionVisible) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BotonAccion(
                        estado.seleccionTexto, true, palette.accent,
                        palette.accent, palette,
                        modifier = Modifier.weight(1f)
                    ) { alSeleccionAccion.run() }
                    Spacer(Modifier.width(8.dp))
                    val formaCancelar = RoundedCornerShape(
                        (12f * ThemeManager.cornerScale(context)).dp
                    )
                    val opacidad = ThemeManager.getCardOpacity(context)
                        .coerceIn(30, 255)
                    val cristal = ThemeManager.getUiStyle(context) ==
                        ThemeManager.STYLE_GLASS
                    val bordeCancelar = if (cristal) {
                        labBlend(palette.accent, palette.text, 0.35f)
                            .copy(alpha = 0x55 / 255f)
                    } else {
                        Color(palette.stroke)
                    }
                    val tamanoCancelar = fspFuncion()
                    Box(
                        Modifier
                            .clip(formaCancelar)
                            .background(
                                Color(palette.card)
                                    .copy(alpha = opacidad / 255f)
                            )
                            .labBorder(
                                bordeCancelar, formaCancelar, 1.dp
                            )
                            .clickable(
                                interactionSource = remember {
                                    MutableInteractionSource()
                                },
                                indication = null,
                                onClick = { alSeleccionCancelar.run() }
                            )
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "CANCELAR",
                            color = Color(palette.muted),
                            fontSize = tamanoCancelar,
                            fontFamily = appFontFamily(),
                            fontWeight = pesoGlobal(),
                            letterSpacing = tamanoCancelar * 0.08f,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "CENTRAR FOTOGRAMA / VÍDEO", false, 0, palette.text,
                palette
            ) { alCentrar.run() }
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "CREAR VÍDEO MP4 512x512", true, palette.accent,
                palette.accent, palette,
                habilitado = estado.exportarHabilitado
            ) { alCrearMp4.run() }
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "REENVIAR ÚLTIMO STICKER", false, 0, palette.green,
                palette
            ) { alReenviar.run() }
        }
    }

    /**
     * Botón de control del reproductor («« -5 S» / «▶ REPRODUCIR» /
     * «+5 S »»): mismo `action(...)` clásico con su estilo por opción,
     * pero con el alto exacto de 46 dp, relleno horizontal de 2 dp y una
     * sola línea centrada que tenían los tres controles uniformes.
     */
    @Composable
    private fun BotonControlEntrega(
        etiqueta: String,
        colorTexto: Int,
        palette: ThemeManager.Palette,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val context = LocalContext.current
        val estilo = estiloAccionPrincipal(
            context, etiqueta, false, 0, colorTexto, palette
        )
        val forma = RoundedCornerShape(estilo.radioDp.dp)
        val interaccion = remember { MutableInteractionSource() }
        var fondo: Modifier = Modifier
        val degradado = estilo.degradado
        val relleno = estilo.relleno
        if (degradado != null) {
            fondo = fondo.background(Brush.horizontalGradient(degradado))
        } else if (relleno != null) {
            fondo = fondo.background(relleno)
        }
        Box(
            modifier
                .height(46.dp)
                .labRelieveFuturista(forma)
                .clip(forma)
                .then(fondo)
                .labBorder(estilo.borde, forma, estilo.anchoBordeDp.dp)
                .clickable(
                    interactionSource = interaccion,
                    indication = ripple(
                        color = estilo.texto.copy(alpha = 0.2f)
                    ),
                    onClick = onClick
                )
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                UiText.mayusculas(etiqueta).toString(),
                color = estilo.texto,
                fontSize = fspFuncion(),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = fsp(1.2f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false
            )
        }
    }

    /**
     * Barra de progreso de creación: réplica del `StyleProgressDrawable`
     * clásico (línea fina, segmentos o neón según el estilo activo) con
     * los colores que dejaba `aplicarProgresoFino` (relleno de acento al
     * 85 %, pista de contorno al 35 %, contorno global) y su alto ya
     * reducido a la mitad. El valor llega coalescido cada 90 ms desde
     * MainActivity, como antes: avance continuo sin parpadeo.
     */
    @Composable
    private fun BarraProgresoEntrega(
        porcentaje: Int,
        palette: ThemeManager.Palette
    ) {
        val context = LocalContext.current
        ObservarApariencia()
        val modo = StyleConfigStore.progressStyle(context)
        val alto = if (modo == StyleVisuals.PROGRESS_LINE) 3.dp else 5.5.dp
        val forma = RoundedCornerShape(50)
        val fraccion = (porcentaje.coerceIn(0, 100)) / 100f
        val relleno = Color(palette.accent).copy(alpha = 0xD9 / 255f)
        val pista = Color(palette.stroke).copy(alpha = 0x59 / 255f)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(alto)
                // Semántica real de progreso: sin ella la barra era un
                // Canvas mudo para accesibilidad (y para las pruebas);
                // el rango 0..1 refleja el porcentaje real mostrado.
                .semantics {
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(fraccion, 0f..1f)
                }
                .labBorder(Color(palette.accent), forma, 1.dp)
        ) {
            val radio = size.height / 2f
            val esquina = CornerRadius(radio, radio)
            when (modo) {
                StyleVisuals.PROGRESS_SEGMENTS -> {
                    val bloques = 12
                    val hueco = 2.dp.toPx()
                    val ancho = (size.width - hueco * (bloques - 1)) / bloques
                    val rellenos = fraccion * bloques
                    for (i in 0 until bloques) {
                        drawRoundRect(
                            color = if (i < rellenos) relleno else pista,
                            topLeft = Offset(i * (ancho + hueco), 0f),
                            size = Size(ancho, size.height),
                            cornerRadius = esquina
                        )
                    }
                }
                StyleVisuals.PROGRESS_NEON -> {
                    drawRoundRect(
                        color = pista,
                        size = size,
                        cornerRadius = esquina
                    )
                    val derecha = size.width * fraccion
                    if (derecha > 0f) {
                        // Halo exterior y núcleo brillante, como el clásico.
                        drawRoundRect(
                            color = Color(palette.accent)
                                .copy(alpha = 0x55 / 255f),
                            size = Size(derecha, size.height),
                            cornerRadius = esquina
                        )
                        drawRoundRect(
                            color = relleno,
                            size = Size(derecha, size.height),
                            cornerRadius = esquina,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        val inset = 1.5.dp.toPx()
                        if (size.height > inset * 2) {
                            drawRoundRect(
                                color = relleno,
                                topLeft = Offset(0f, inset),
                                size = Size(
                                    derecha, size.height - inset * 2
                                ),
                                cornerRadius = CornerRadius(
                                    radio / 2f, radio / 2f
                                )
                            )
                        }
                    }
                }
                else -> {
                    drawRoundRect(
                        color = pista,
                        size = size,
                        cornerRadius = esquina
                    )
                    val derecha = (size.width * fraccion)
                        .coerceAtLeast(if (fraccion > 0f) radio else 0f)
                    if (derecha > 0f) {
                        drawRoundRect(
                            color = relleno,
                            size = Size(derecha, size.height),
                            cornerRadius = esquina
                        )
                    }
                }
            }
        }
    }

    /**
     * Tarjeta ENTREGA completa: reproductor nativo y guía de centrado
     * persistente incrustados con AndroidView (las mismas vistas de
     * siempre, creadas por MainActivity), póster sobre el reproductor,
     * controles «« -5 S» / REPRODUCIR (pausa y reanuda en el mismo
     * botón) / «+5 S »» uniformes y centrados, interruptor REPETIR
     * VÍDEO y barra/porcentaje/etapa del progreso de creación,
     * en el mismo orden y con los mismos márgenes, colores y
     * acciones que la tarjeta clásica. El cuadro del vídeo es un
     * 60 % menos alto que el de la 2.65.55 (altura resultante: el
     * 40 % de la anterior), escalando también el ancho de forma
     * uniforme y centrada para no deformarlo, sea horizontal o
     * vertical. Sin leyendas de fotograma/encuadre bajo el
     * vídeo: ese espacio lo ocupa la propia vista previa, con la
     * guía de centrado visible y persistente sobre ella.
     */
    @Composable
    fun TarjetaEntrega(
        estado: EstadoEntrega,
        reproductor: View,
        guia: View,
        alAtras: Runnable,
        alReproducir: Runnable,
        alAdelante: Runnable,
        alRepetir: Consumer<Boolean>
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        ObservarApariencia()
        TarjetaPrincipal(palette) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val anchoMaximo = maxWidth
                // Cuadro un 60 % menos alto que en la 2.65.55: se
                // calcula el tamaño anterior (alto máximo de 1,5× el
                // ancho) y luego se escala al 40 % en alto y ancho,
                // uniforme y centrado, sin deformar el vídeo.
                val altoMaximo = anchoMaximo * 1.5f
                var anchoVideo = anchoMaximo
                var altoVideo = altoMaximo
                if (estado.videoAncho > 0 && estado.videoAlto > 0) {
                    val aspecto = estado.videoAncho /
                        estado.videoAlto.toFloat()
                    if (aspecto >= 1f) {
                        anchoVideo = anchoMaximo
                        altoVideo = (anchoMaximo / aspecto)
                            .coerceAtLeast(1.dp)
                        if (altoVideo > altoMaximo) {
                            altoVideo = altoMaximo
                            anchoVideo = altoMaximo * aspecto
                        }
                    } else {
                        altoVideo = altoMaximo
                        anchoVideo = altoMaximo * aspecto
                        if (anchoVideo > anchoMaximo) {
                            anchoVideo = anchoMaximo
                            altoVideo = (anchoMaximo / aspecto)
                                .coerceAtLeast(1.dp)
                        }
                    }
                }
                anchoVideo *= 0.4f
                altoVideo *= 0.4f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(altoVideo),
                    contentAlignment = Alignment.Center
                ) {
                    val formaVideo = RoundedCornerShape(
                        (14f * ThemeManager.cornerScale(context)).dp
                    )
                    val opacidad = ThemeManager.getCardOpacity(context)
                        .coerceIn(30, 255)
                    val cristal = ThemeManager.getUiStyle(context) ==
                        ThemeManager.STYLE_GLASS
                    val bordeVideo = if (cristal) {
                        labBlend(palette.accent, palette.text, 0.35f)
                            .copy(alpha = 0x55 / 255f)
                    } else {
                        Color(palette.stroke)
                    }
                    Box(Modifier.size(anchoVideo, altoVideo)) {
                        AndroidView(
                            factory = { reproductor },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (estado.posterVisible) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(formaVideo)
                                    .background(
                                        Color(palette.card).copy(
                                            alpha = opacidad / 255f
                                        )
                                    )
                                    .labBorder(
                                        bordeVideo, formaVideo, 1.dp
                                    )
                            ) {
                                val bitmap = estado.posterBitmap
                                if (bitmap != null && !bitmap.isRecycled) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(formaVideo)
                                    )
                                }
                            }
                        }
                        if (estado.guiaVisible) {
                            AndroidView(
                                factory = { guia },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Row(Modifier.fillMaxWidth()) {
                BotonControlEntrega(
                    "« -5 S", palette.text, palette,
                    modifier = Modifier.weight(1f)
                ) { alAtras.run() }
                Spacer(Modifier.width(6.dp))
                BotonControlEntrega(
                    estado.etiquetaReproducir, palette.green, palette,
                    modifier = Modifier.weight(1f)
                ) { alReproducir.run() }
                Spacer(Modifier.width(6.dp))
                BotonControlEntrega(
                    "+5 S »", palette.text, palette,
                    modifier = Modifier.weight(1f)
                ) { alAdelante.run() }
            }
            if (estado.vistaPreviaFragmento.isNotEmpty()) {
                TextoPrincipal(
                    estado.vistaPreviaFragmento, palette.accent,
                    tamanoBase = 9.5f,
                    centrado = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(
                        min = StyleConfigStore
                            .controlHeightBaseDp(context, 30).dp
                    )
                    .clickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null,
                        onClick = { alRepetir.accept(!estado.repetir) }
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextoPrincipal(
                    "REPETIR VÍDEO", palette.muted,
                    descripcion = true,
                    modifier = Modifier.weight(1f)
                )
                ThinSwitch(
                    checked = estado.repetir,
                    palette = palette
                )
            }
            if (estado.progresoVisible) {
                Spacer(Modifier.height(3.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextoPrincipal(
                        estado.progresoEtapa, palette.accent,
                        tamanoBase = 11f,
                        modifier = Modifier.weight(1f)
                    )
                    TextoPrincipal(
                        estado.progresoPorcentaje.toString() + "%",
                        palette.accent,
                        tamanoBase = 11f
                    )
                }
                Spacer(Modifier.height(3.dp))
                BarraProgresoEntrega(estado.progresoPorcentaje, palette)
            }
        }
    }

    /** Tarjeta de una duración (5/10/20/30 s) de PREPARAR PACKS. */
    @Composable
    private fun TarjetaDuracion(
        opcion: OpcionDuracion,
        palette: ThemeManager.Palette,
        modifier: Modifier = Modifier,
        alPulsar: () -> Unit
    ) {
        val context = LocalContext.current
        ObservarApariencia()
        val forma = RoundedCornerShape(
            (12f * ThemeManager.cornerScale(context)).dp
        )
        val opacidad = ThemeManager.getCardOpacity(context).coerceIn(30, 255)
        val cristal = ThemeManager.getUiStyle(context) ==
            ThemeManager.STYLE_GLASS
        // Seleccionada: fondo tenue de acento y contorno de acento;
        // sin seleccionar: `panelStroke(12)` clásico.
        val fondo = if (opcion.seleccionada) {
            Color(palette.accent).copy(alpha = 0x22 / 255f)
        } else {
            Color(palette.card).copy(alpha = opacidad / 255f)
        }
        val borde = when {
            opcion.seleccionada -> Color(palette.accent)
            cristal -> labBlend(palette.accent, palette.text, 0.35f)
                .copy(alpha = 0x55 / 255f)
            else -> Color(palette.stroke)
        }
        val factorControles = StyleConfigStore.factorControles(context)
        Column(
            modifier
                // Misma altura exacta que el botón STICKER CON AUDIO
                // (base 46 dp de BotonAccion; la densidad global del
                // tamaño de controles 0-100 la escala igual en ambos)
                // y uniforme entre las cuatro opciones.
                .height(
                    StyleConfigStore.controlHeightBaseDp(context, 46).dp
                )
                .clip(forma)
                .background(fondo)
                .labBorder(borde, forma, 1.dp)
                .clickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = alPulsar
                )
                .padding(horizontal = 4.dp, vertical = 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Tiempo y cantidad pegados (espacio reducido) y con el
            // texto acotado para que con TAMAÑO CONTROLES al 100 %
            // nunca se corte ni toque los bordes del rectángulo.
            val factorTexto = factorControles.coerceIn(0.82f, 1.12f)
            TextoPrincipal(
                opcion.segundos.toString() + " s",
                if (opcion.seleccionada) palette.accent else palette.text,
                tamanoBase = 17f * factorTexto,
                centrado = true,
                maxLineas = 1,
                espaciadoLineaDp = -17f * factorTexto * 0.22f
            )
            TextoPrincipal(
                opcion.cantidad.toString() + " stickers",
                if (opcion.seleccionada) palette.accent else palette.muted,
                tamanoBase = 9.5f * factorTexto,
                centrado = true,
                maxLineas = 1,
                espaciadoLineaDp = -9.5f * factorTexto * 0.28f
            )
        }
    }

    /**
     * Tarjeta PREPARAR PACKS completa: DURACIÓN DE CADA STICKER con las
     * tarjetas 5/10/20/30 s (cantidad de stickers de cada una, selección
     * múltiple con al menos una), VISTA PREVIA · SEGMENTACIÓN con el
     * plan y los avisos de audio de origen, STICKER CON AUDIO (se
     * habilita con vídeo cargado y sin creación en curso, con alfa 0,3
     * si no) y OPTIMIZAR STICKERS, en el mismo orden y con los mismos
     * márgenes, colores y acciones que la tarjeta clásica. La creación
     * y su apertura automática del submenú de resultado siguen en
     * MainActivity, sin cambios.
     */
    @Composable
    fun TarjetaPreparar(
        estado: EstadoPreparar,
        alDuracion: IntConsumer,
        alCrear: Runnable,
        alOptimizar: Runnable
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        ObservarApariencia()
        TarjetaPrincipal(palette) {
            TextoPrincipal(
                "DURACIÓN DE CADA STICKER", palette.muted,
                tamanoBase = 9f,
                espaciadoEm = 0.14f,
                modifier = Modifier.padding(top = 12.dp)
            )
            // Límite real del protocolo (residual 95): el AudioMessage
            // declara `seconds` como entero; no hay campo fraccionario.
            // Se declara el entero más cercano y la duración exacta
            // viaja en el Ogg. Con 5/10/20/30 s coinciden exactamente.
            TextoPrincipal(
                "WhatsApp declara la duración en segundos enteros; " +
                    "el audio exacto viaja en el Ogg.",
                palette.muted,
                tamanoBase = 7.5f,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                estado.opciones.forEachIndexed { indice, opcion ->
                    TarjetaDuracion(
                        opcion, palette,
                        modifier = Modifier.weight(1f)
                    ) { alDuracion.accept(opcion.segundos) }
                    if (indice < estado.opciones.size - 1) {
                        Spacer(Modifier.width(6.dp))
                    }
                }
            }
            TextoPrincipal(
                "VISTA PREVIA · SEGMENTACIÓN", palette.accent,
                tamanoBase = 8.5f,
                espaciadoEm = 0.14f,
                modifier = Modifier.padding(top = 12.dp)
            )
            Spacer(Modifier.height(6.dp))
            val formaPlan = RoundedCornerShape(
                (12f * ThemeManager.cornerScale(context)).dp
            )
            val opacidad = ThemeManager.getCardOpacity(context)
                .coerceIn(30, 255)
            val cristal = ThemeManager.getUiStyle(context) ==
                ThemeManager.STYLE_GLASS
            val bordePlan = if (cristal) {
                labBlend(palette.accent, palette.text, 0.35f)
                    .copy(alpha = 0x55 / 255f)
            } else {
                Color(palette.stroke)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(formaPlan)
                    .background(
                        Color(palette.card).copy(alpha = opacidad / 255f)
                    )
                    .labBorder(bordePlan, formaPlan, 1.dp)
                    .padding(10.dp)
            ) {
                if (estado.planResumen.isEmpty()) {
                    TextoPrincipal(
                        estado.planTexto,
                        colorDeRol(palette, estado.planColorRol),
                        tamanoBase = 8.5f,
                        espaciadoLineaDp = 2f
                    )
                } else {
                    // Columnas con espacio considerable entre ellas:
                    // 1ª ORIGINAL…AUDIO DE ORIGEN, 2ª INTERVALOS y
                    // las siguientes continúan los intervalos cuando
                    // no caben (1 a 100+). Desplazamiento horizontal
                    // si hay muchas columnas.
                    val porColumna = 12
                    val columnasIntervalos = estado.planIntervalos
                        .chunked(porColumna)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Column(Modifier.width(190.dp)) {
                            estado.planResumen.forEach { linea ->
                                TextoPrincipal(
                                    linea,
                                    colorDeRol(
                                        palette, estado.planColorRol
                                    ),
                                    tamanoBase = 8.5f,
                                    espaciadoLineaDp = 2f
                                )
                            }
                        }
                        columnasIntervalos.forEachIndexed {
                                indice, columna ->
                            Spacer(Modifier.width(36.dp))
                            Column(Modifier.width(170.dp)) {
                                TextoPrincipal(
                                    if (indice == 0) {
                                        "INTERVALOS"
                                    } else {
                                        "INTERVALOS · CONTINÚA"
                                    },
                                    palette.accent,
                                    tamanoBase = 8.5f,
                                    espaciadoLineaDp = 2f
                                )
                                columna.forEach { linea ->
                                    TextoPrincipal(
                                        linea,
                                        colorDeRol(
                                            palette,
                                            estado.planColorRol
                                        ),
                                        tamanoBase = 8.5f,
                                        espaciadoLineaDp = 2f
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "STICKER CON AUDIO", false, 0, palette.amber, palette,
                habilitado = estado.crearHabilitado
            ) { alCrear.run() }
            Spacer(Modifier.height(8.dp))
            BotonAccion(
                "OPTIMIZAR STICKERS", false, 0, palette.amber, palette
            ) { alOptimizar.run() }
        }
    }

    /**
     * Datos y acciones de la pantalla principal completa, preparados
     * por el controlador en cada `buildUi`. Los estados observables y
     * el desplazamiento sobreviven a la reconstrucción (tema en vivo);
     * el reproductor y la guía son las vistas nativas de siempre.
     */
    class DatosPantallaPrincipal {
        var compacta: Boolean = false
        var desenfoqueCristal: Int = 0
        lateinit var desplazamiento: ScrollState
        lateinit var estadoModo: EstadoModo
        lateinit var estadoBanner: EstadoBanner
        lateinit var estadoFuente: EstadoFuente
        lateinit var estadoFotogramas: EstadoFotogramas
        lateinit var estadoEntrega: EstadoEntrega
        lateinit var estadoPreparar: EstadoPreparar
        lateinit var estadoRegistro: EstadoRegistro
        lateinit var reproductor: View
        lateinit var guia: View
        lateinit var alTituloLargo: Runnable
        lateinit var alInformacion: Runnable
        lateinit var alVerActualizacion: Runnable
        lateinit var alDescartarActualizacion: Runnable
        lateinit var alTemas: Runnable
        lateinit var alModo: Runnable
        lateinit var alElegirVideo: Runnable
        lateinit var alAtras: Runnable
        lateinit var alReproducir: Runnable
        lateinit var alAdelante: Runnable
        lateinit var alRepetir: Consumer<Boolean>
        lateinit var alMiniatura: IntConsumer
        lateinit var alMiniaturaLarga: IntConsumer
        lateinit var alModoFotogramas: Consumer<Boolean>
        lateinit var alModoVideoLargo: Runnable
        lateinit var alLineaEmpezar: Runnable
        lateinit var alLineaArrastrar: BiConsumer<Boolean, Float>
        lateinit var alLineaSoltar: Runnable
        lateinit var alLineaTocar: Runnable
        lateinit var alLineaTerminar: Runnable
        lateinit var alDeslizadorInicio: IntConsumer
        lateinit var alDeslizadorFin: IntConsumer
        lateinit var alDeslizadorEmpieza: Runnable
        lateinit var alDeslizadorTermina: Runnable
        lateinit var alFragmentoLargo: Runnable
        lateinit var alSeleccionAccion: Runnable
        lateinit var alSeleccionCancelar: Runnable
        lateinit var alCentrar: Runnable
        lateinit var alCrearMp4: Runnable
        lateinit var alReenviar: Runnable
        lateinit var alDuracion: IntConsumer
        lateinit var alCrear: Runnable
        lateinit var alOptimizar: Runnable
        lateinit var alBuscar: Runnable
        lateinit var alArchivos: Runnable
        lateinit var alTerminal: Runnable
    }

    /** Desplazamiento persistente entre reconstrucciones de la pantalla. */
    @JvmStatic
    fun nuevoDesplazamiento(): ScrollState = ScrollState(0)

    /**
     * Raíz única de la pantalla principal. La organización de los
     * diseños 17-24 SUSTITUYE la disposición original (2.65.142): la
     * navegación radial/orbital/bento/HUD va EN FLUJO con su espacio
     * reservado, el dock ocupa su propia fila inferior, la columna
     * lateral y las consolas de cabina ocupan columnas reales, y el
     * carrusel dispone las secciones en horizontal. Nada se dibuja
     * encima del contenido ni duplica accesos sobre TEMAS/MODO o las
     * tarjetas (causa de la captura del diseño 23 en 2.65.141).
     * Diseños 1-16 y sin diseño: disposición original intacta.
     */
    @Composable
    fun PantallaPrincipal(datos: DatosPantallaPrincipal) {
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { contexto ->
                    GlobalBackgroundView(
                        contexto, ThemeManager.load(contexto)
                    ).apply {
                        if (datos.desenfoqueCristal > 0) {
                            try {
                                val radio = (datos.desenfoqueCristal *
                                    0.8f * contexto.resources
                                    .displayMetrics.density)
                                    .roundToInt().toFloat()
                                setRenderEffect(
                                    RenderEffect.createBlurEffect(
                                        radio, radio, Shader.TileMode.CLAMP
                                    )
                                )
                            } catch (ignored: RuntimeException) {
                            }
                        }
                    }
                },
                update = { vista ->
                    vista.actualizarPaleta(ThemeManager.load(vista.context))
                },
                modifier = Modifier.fillMaxSize()
            )
            val barras = WindowInsets.systemBars
                .only(WindowInsetsSides.Vertical).asPaddingValues()
            val organizacion = disenoFuturistaActivo()?.organizacion ?: 0
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(barras)
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (organizacion == 3) {
                        RailOrganizacion(datos, listOf(0, 1, 2, 3, 4))
                    }
                    if (organizacion == 8) {
                        RailOrganizacion(datos, listOf(0, 1, 2))
                    }
                    ContenidoPrincipal(
                        datos, organizacion, Modifier.weight(1f)
                    )
                    if (organizacion == 8) {
                        RailOrganizacion(datos, listOf(3, 4, -1))
                    }
                }
                if (organizacion == 2) {
                    DockOrganizacion(datos)
                }
            }
        }
    }

    /** Etiqueta corta, nombre completo y fracción de desplazamiento. */
    private val accesosOrganizacion = listOf(
        Triple("CREAR", "CREAR STICKERS", 0f),
        Triple("ENTREGA", "ENTREGA", 0.22f),
        Triple("FOTOS", "FOTOGRAMAS", 0.45f),
        Triple("PACKS", "PREPARAR PACKS", 0.68f),
        Triple("ARCHIVOS", "ARCHIVOS Y HERRAMIENTAS", 0.88f)
    )

    @Composable
    private fun BotonOrganizacion(
        datos: DatosPantallaPrincipal,
        indice: Int,
        circular: Boolean,
        modifier: Modifier = Modifier
    ) {
        val palette = rememberLabPalette()
        val alcance = rememberCoroutineScope()
        val (etiqueta, descripcion, fraccion) =
            if (indice >= 0) accesosOrganizacion[indice]
            else Triple("INICIO", "INICIO", 0f)
        val forma = if (circular) CircleShape
            else RoundedCornerShape(14.dp)
        Box(
            modifier
                .labRelieveFuturista(forma)
                .clip(forma)
                .background(Color(palette.card).copy(alpha = 0.94f))
                .labBorder(Color(palette.accent), forma)
                .semantics { contentDescription = descripcion }
                .clickable {
                    alcance.launch {
                        val maximo = datos.desplazamiento.maxValue
                        if (maximo > 0) {
                            datos.desplazamiento.animateScrollTo(
                                (maximo * fraccion).toInt()
                            )
                        }
                    }
                }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                etiqueta, color = Color(palette.accent),
                fontSize = fsp(8f), fontWeight = pesoGlobal(),
                maxLines = 1, textAlign = TextAlign.Center
            )
        }
    }

    /** Columna lateral / consola de cabina: columna real reservada. */
    @Composable
    private fun RailOrganizacion(
        datos: DatosPantallaPrincipal,
        indices: List<Int>
    ) {
        val palette = rememberLabPalette()
        val forma = RoundedCornerShape(18.dp)
        Column(
            Modifier
                .width(70.dp)
                .fillMaxHeight()
                .padding(horizontal = 5.dp, vertical = 10.dp)
                .clip(forma)
                .background(Color(palette.card).copy(alpha = 0.94f))
                .labBorder(Color(palette.accent), forma)
                .padding(horizontal = 5.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            indices.forEach { indice ->
                BotonOrganizacion(
                    datos, indice, circular = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }

    /** Dock inferior: fila propia bajo el contenido, nunca encima. */
    @Composable
    private fun DockOrganizacion(datos: DatosPantallaPrincipal) {
        val palette = rememberLabPalette()
        val forma = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(forma)
                .background(Color(palette.card).copy(alpha = 0.96f))
                .labBorder(Color(palette.accent), forma)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            accesosOrganizacion.indices.forEach { indice ->
                BotonOrganizacion(
                    datos, indice, circular = false,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
            }
        }
    }

    /** Radial (17) y Núcleo Orbital (23): menú en flujo, espacio propio. */
    @Composable
    private fun NavegacionRadialOrbital(
        datos: DatosPantallaPrincipal,
        orbital: Boolean
    ) {
        val palette = rememberLabPalette()
        val lado = if (orbital) 272.dp else 252.dp
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (orbital) 292.dp else 272.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(lado), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Color(palette.accent)
                    val radios = if (orbital) {
                        listOf(0.46f, 0.36f, 0.26f)
                    } else {
                        listOf(0.40f)
                    }
                    radios.forEach { f ->
                        drawCircle(
                            c.copy(alpha = 0.55f),
                            radius = size.minDimension * f,
                            style = Stroke(width = 3f)
                        )
                    }
                    if (orbital) {
                        drawCircle(
                            Color(palette.amber),
                            radius = size.minDimension * 0.09f
                        )
                    }
                }
                accesosOrganizacion.indices.forEach { indice ->
                    val angulo = Math.toRadians(-90.0 + indice * 72.0)
                    val radio = if (orbital && indice % 2 == 1) {
                        78.0
                    } else if (orbital) {
                        108.0
                    } else {
                        92.0
                    }
                    Box(
                        Modifier.offset(
                            x = (radio * kotlin.math.cos(angulo)).dp,
                            y = (radio * kotlin.math.sin(angulo)).dp
                        )
                    ) {
                        BotonOrganizacion(datos, indice, circular = true)
                    }
                }
                Text(
                    if (orbital) "◎" else "◉",
                    color = Color(
                        if (orbital) palette.amber else palette.accent
                    ),
                    fontSize = fsp(30f), fontWeight = pesoGlobal()
                )
            }
        }
    }

    /** Bento (20): mosaico de accesos en flujo. */
    @Composable
    private fun NavegacionBento(datos: DatosPantallaPrincipal) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonOrganizacion(
                    datos, 0, false,
                    Modifier.weight(1.5f).height(64.dp)
                )
                BotonOrganizacion(
                    datos, 1, false,
                    Modifier.weight(1f).height(64.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonOrganizacion(
                    datos, 2, false,
                    Modifier.weight(1f).height(54.dp)
                )
                BotonOrganizacion(
                    datos, 3, false,
                    Modifier.weight(1.4f).height(54.dp)
                )
                BotonOrganizacion(
                    datos, 4, false,
                    Modifier.weight(1f).height(54.dp)
                )
            }
        }
    }

    /** HUD (21): consola superior en flujo con esquinas angulares. */
    @Composable
    private fun NavegacionHud(datos: DatosPantallaPrincipal) {
        val palette = rememberLabPalette()
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.matchParentSize()) {
                val c = Color(palette.accent)
                val l = 40f
                val g = 5f
                listOf(
                    Offset(0f, 0f) to Offset(l, 0f),
                    Offset(0f, 0f) to Offset(0f, l),
                    Offset(size.width, 0f) to Offset(size.width - l, 0f),
                    Offset(size.width, 0f) to Offset(size.width, l),
                    Offset(0f, size.height) to Offset(l, size.height),
                    Offset(0f, size.height) to
                        Offset(0f, size.height - l),
                    Offset(size.width, size.height) to
                        Offset(size.width - l, size.height),
                    Offset(size.width, size.height) to
                        Offset(size.width, size.height - l)
                ).forEach { (a, b) -> drawLine(c, a, b, strokeWidth = g) }
            }
            Column(
                Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BotonOrganizacion(
                        datos, 0, false,
                        Modifier.weight(1f).height(48.dp)
                    )
                    BotonOrganizacion(
                        datos, 1, false,
                        Modifier.weight(1f).height(48.dp)
                    )
                    BotonOrganizacion(
                        datos, 2, false,
                        Modifier.weight(1f).height(48.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BotonOrganizacion(
                        datos, 3, false,
                        Modifier.weight(1f).height(48.dp)
                    )
                    BotonOrganizacion(
                        datos, 4, false,
                        Modifier.weight(1f).height(48.dp)
                    )
                }
            }
        }
    }

    /** Una sección principal completa, mismas funciones de siempre. */
    @Composable
    private fun SeccionPrincipal(
        datos: DatosPantallaPrincipal,
        indice: Int
    ) {
        when (indice) {
            0 -> {
                EncabezadoSeccion(
                    "CREAR STICKERS",
                    "Elige el vídeo, ajusta el recorte y crea el MP4 " +
                        "con audio."
                )
                Spacer(Modifier.height(10.dp))
                TarjetaFuente(datos.estadoFuente, datos.alElegirVideo)
            }
            1 -> {
                EncabezadoSeccion(
                    "ENTREGA",
                    "Revisa el fragmento elegido, su encuadre y si se repite."
                )
                Spacer(Modifier.height(10.dp))
                TarjetaEntrega(
                    datos.estadoEntrega, datos.reproductor, datos.guia,
                    datos.alAtras, datos.alReproducir, datos.alAdelante,
                    datos.alRepetir
                )
            }
            2 -> {
                EncabezadoSeccion(
                    "FOTOGRAMAS",
                    "Extrae entre 8 y 120 imágenes del vídeo y elige " +
                        "la que quieres como sticker."
                )
                Spacer(Modifier.height(10.dp))
                TarjetaFotogramas(
                    datos.estadoFotogramas, datos.alMiniatura,
                    datos.alMiniaturaLarga, datos.alModoFotogramas,
                    datos.alModoVideoLargo, datos.alLineaEmpezar,
                    datos.alLineaArrastrar, datos.alLineaSoltar,
                    datos.alLineaTocar, datos.alLineaTerminar,
                    datos.alDeslizadorInicio, datos.alDeslizadorFin,
                    datos.alDeslizadorEmpieza, datos.alDeslizadorTermina,
                    datos.alFragmentoLargo, datos.alSeleccionAccion,
                    datos.alSeleccionCancelar, datos.alCentrar,
                    datos.alCrearMp4, datos.alReenviar
                )
            }
            3 -> {
                EncabezadoSeccion(
                    "PREPARAR PACKS",
                    "Crea stickers de 5, 10, 20 o 30 s con su audio y " +
                        "optimiza su tamaño."
                )
                Spacer(Modifier.height(10.dp))
                TarjetaPreparar(
                    datos.estadoPreparar, datos.alDuracion, datos.alCrear,
                    datos.alOptimizar
                )
            }
            else -> {
                EncabezadoSeccion(
                    "ARCHIVOS Y HERRAMIENTAS",
                    "Archivos creados y terminal."
                )
                Spacer(Modifier.height(10.dp))
                TarjetaHerramientas(datos.alArchivos, datos.alTerminal)
            }
        }
    }

    /** Carrusel (22): las secciones son paneles horizontales reales. */
    @Composable
    private fun CarruselSecciones(datos: DatosPantallaPrincipal) {
        val palette = rememberLabPalette()
        val desplazamientoCarrusel = rememberScrollState()
        val alcance = rememberCoroutineScope()
        val densidad = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val anchoPanel = maxWidth * 0.88f
            Column {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accesosOrganizacion.forEachIndexed { indice, acceso ->
                        val forma = RoundedCornerShape(14.dp)
                        Box(
                            Modifier
                                .labRelieveFuturista(forma)
                                .clip(forma)
                                .background(
                                    Color(palette.card)
                                        .copy(alpha = 0.94f)
                                )
                                .labBorder(Color(palette.accent), forma)
                                .semantics {
                                    contentDescription = acceso.second
                                }
                                .clickable {
                                    alcance.launch {
                                        val paso = with(densidad) {
                                            (anchoPanel + 16.dp).toPx()
                                        }
                                        desplazamientoCarrusel
                                            .animateScrollTo(
                                                (paso * indice).toInt()
                                            )
                                    }
                                }
                                .padding(
                                    horizontal = 14.dp, vertical = 10.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                acceso.first,
                                color = Color(palette.accent),
                                fontSize = fsp(9f),
                                fontWeight = pesoGlobal(), maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.horizontalScroll(desplazamientoCarrusel),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    for (indice in 0..4) {
                        Column(Modifier.width(anchoPanel)) {
                            SeccionPrincipal(datos, indice)
                        }
                    }
                    Column(Modifier.width(anchoPanel)) {
                        TarjetaRegistro(datos.estadoRegistro)
                        NotaFinal()
                    }
                }
            }
        }
    }

    /**
     * Contenido principal según organización. Cabecera, banner y
     * TEMAS/MODO se integran en cada disposición una sola vez.
     */
    @Composable
    private fun ContenidoPrincipal(
        datos: DatosPantallaPrincipal,
        organizacion: Int,
        modifier: Modifier = Modifier
    ) {
        val palette = rememberLabPalette()
        val contexto = LocalContext.current
        val formaMarco = RoundedCornerShape(
            if (organizacion == 5) 8.dp else 24.dp
        )
        var mod = modifier.fillMaxHeight()
        if (organizacion == 5 || organizacion == 8) {
            mod = mod
                .padding(6.dp)
                .clip(formaMarco)
                .border(2.dp, Color(palette.accent), formaMarco)
        }
        Column(
            mod
                .verticalScroll(datos.desplazamiento)
                .padding(
                    start = if (organizacion == 3 ||
                        organizacion == 8) 14.dp else 20.dp,
                    top = if (datos.compacta ||
                        StyleConfigStore.toolbarCompact(contexto)
                    ) 6.dp else 20.dp,
                    end = if (organizacion == 3 ||
                        organizacion == 8) 14.dp else 20.dp,
                    bottom = 52.dp
                )
        ) {
            Cabecera(
                datos.compacta, datos.alTituloLargo,
                datos.alInformacion
            )
            if (datos.estadoBanner.info != null) {
                Spacer(Modifier.height(10.dp))
                BannerActualizacion(
                    datos.estadoBanner, datos.alVerActualizacion,
                    datos.alDescartarActualizacion
                )
            }
            when (organizacion) {
                1, 7 -> {
                    Spacer(Modifier.height(10.dp))
                    NavegacionRadialOrbital(
                        datos, orbital = organizacion == 7
                    )
                    Spacer(Modifier.height(10.dp))
                    EntradasTemaModo(
                        datos.estadoModo, datos.alTemas, datos.alModo
                    )
                }
                4 -> {
                    Spacer(Modifier.height(14.dp))
                    NavegacionBento(datos)
                    Spacer(Modifier.height(12.dp))
                    EntradasTemaModo(
                        datos.estadoModo, datos.alTemas, datos.alModo
                    )
                }
                5 -> {
                    Spacer(Modifier.height(14.dp))
                    NavegacionHud(datos)
                    Spacer(Modifier.height(12.dp))
                    EntradasTemaModo(
                        datos.estadoModo, datos.alTemas, datos.alModo
                    )
                }
                else -> {
                    Box(Modifier.padding(top = 6.dp)) {
                        EntradasTemaModo(
                            datos.estadoModo, datos.alTemas, datos.alModo
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            if (organizacion == 6) {
                CarruselSecciones(datos)
            } else {
                for (indice in 0..4) {
                    val (inicio, fin) = when (organizacion) {
                        4 -> listOf(
                            0.dp to 30.dp, 34.dp to 0.dp,
                            0.dp to 18.dp, 22.dp to 0.dp,
                            0.dp to 30.dp
                        )[indice]
                        5 -> if (indice % 2 == 0) {
                            0.dp to 18.dp
                        } else {
                            18.dp to 0.dp
                        }
                        1, 7 -> 8.dp to 8.dp
                        else -> 0.dp to 0.dp
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = inicio, end = fin)
                    ) {
                        Column {
                            SeccionPrincipal(datos, indice)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
                TarjetaRegistro(datos.estadoRegistro)
                NotaFinal()
            }
        }
    }
}
