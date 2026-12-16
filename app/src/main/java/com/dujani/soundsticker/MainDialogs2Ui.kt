/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.util.function.Supplier

/**
 * Diálogos internos restantes de la pantalla principal pintados con
 * Compose (fase 4, subfase 2.65.37): ZIP universal, multimedia, menú
 * de vídeo/fotograma, fragmento, centro de archivos/compartir,
 * limpieza, papelera y objetivo personalizado del optimizador WebP.
 * Solo cambia quién pinta: textos, orden, márgenes, colores por rol
 * de paleta (en vivo con el tema), ventana y retroceso ventana a
 * ventana son los de `dialogPanel`/`action`/`panelStroke`/
 * `addFrameMenuRow`/`showDialogWindow`. La lógica (packs, papelera,
 * exportación, reproductor, fragmento) sigue en MainActivity y llega
 * aquí como datos y acciones ya preparadas. El editor de recorte se
 * migró en 2.65.38 (`CropEditorUi.kt`); queda la pantalla principal.
 */
object DialogosInternosCompose {

    /** Opción `action(...)` con su color por rol de paleta. */
    class OpcionInterna(
        @JvmField val etiqueta: String,
        @JvmField val rellena: Boolean,
        @JvmField val colorRol: String,
        @JvmField val margenSuperiorDp: Int,
        @JvmField val accion: Runnable
    ) {
        @JvmField var habilitada: Boolean = true
        @JvmField var alfa: Float = 1f

        /** Cerrar el diálogo antes de la acción, como hacía cada botón. */
        @JvmField var cerrarAntes: Boolean = true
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

    private fun conAlfa(color: Int, alfa: Int): Int =
        (alfa shl 24) or (color and 0x00FFFFFF)

    private fun mezclar(desde: Int, hasta: Int, cantidad: Float): Int {
        val a = Color(desde)
        val b = Color(hasta)
        val m = Color(
            red = a.red + (b.red - a.red) * cantidad,
            green = a.green + (b.green - a.green) * cantidad,
            blue = a.blue + (b.blue - a.blue) * cantidad,
            alpha = 1f
        )
        return android.graphics.Color.argb(
            255,
            (m.red * 255).toInt(),
            (m.green * 255).toInt(),
            (m.blue * 255).toInt()
        )
    }

    /** Réplica de `panelStroke(radio)`: tarjeta con opacidad y contorno. */
    @Composable
    private fun Modifier.fondoPanel(
        palette: ThemeManager.Palette,
        radioDp: Float
    ): Modifier {
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (radioDp * ThemeManager.cornerScale(context)).dp
        )
        val cristal =
            ThemeManager.getUiStyle(context) == ThemeManager.STYLE_GLASS
        val contorno = if (cristal) {
            conAlfa(mezclar(palette.accent, palette.text, 0.35f), 0x55)
        } else {
            palette.stroke
        }
        return this
            .clip(forma)
            .background(
                Color(
                    StyleConfigStore.conOpacidadTarjeta(context, palette.card)
                )
            )
            .labBorder(Color(contorno), forma, 1.dp)
    }

    /** Réplica de `roundStroke(color, radio, contorno, ancho)`. */
    @Composable
    private fun Modifier.fondoRedondeado(
        relleno: Int,
        radioDp: Float,
        contorno: Int,
        anchoDp: Float
    ): Modifier {
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (radioDp * ThemeManager.cornerScale(context)).dp
        )
        return this
            .clip(forma)
            .background(Color(relleno))
            .labBorder(Color(contorno), forma, anchoDp.dp)
    }

    /** Panel de diálogo principal con scroll propio (tope 88 %). */
    @Composable
    private fun PanelInterno(
        palette: ThemeManager.Palette,
        content: @Composable ColumnScope.() -> Unit
    ) {
        // Altura de la PANTALLA real, no del contenedor del propio
        // diálogo: LocalWindowInfo dentro de un Dialog devuelve el
        // tamaño de esa ventana (aún sin medir al componer), y la
        // columna del menú colapsaba a altura cero —la ventana se
        // «mostraba» pero no se veía nada—. Era la regresión de la
        // pasada de lint que cambió screenHeightDp por containerSize.
        val recursosAltura = LocalResources.current
        val altoPantalla = with(LocalDensity.current) {
            recursosAltura.displayMetrics.heightPixels.toDp()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = altoPantalla * 0.88f)
                .verticalScroll(rememberScrollState())
        ) {
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18,
                content = content
            )
        }
    }

    /** Botón `action(...)` a todo el ancho, como en los diálogos. */
    @Composable
    private fun BotonInterno(
        palette: ThemeManager.Palette,
        opcion: OpcionInterna,
        cerrar: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val context = LocalContext.current
        val color = colorDeRol(palette, opcion.colorRol)
        Box(modifier) {
            BotonEnvio(
                opcion.etiqueta,
                estiloAccionPrincipal(
                    context, opcion.etiqueta, opcion.rellena,
                    color, color, palette
                ),
                margenSuperiorDp = opcion.margenSuperiorDp,
                habilitado = opcion.habilitada,
                alfa = opcion.alfa,
                rellenoHorizontal = 14,
                rellenoVertical = 10,
                espaciadoLetras = true,
                onClick = {
                    if (opcion.cerrarAntes) cerrar()
                    opcion.accion.run()
                }
            )
        }
    }

    /** Botón de cierre/cancelación: retrocede una ventana (DialogNav). */
    @Composable
    private fun BotonAtras(
        palette: ThemeManager.Palette,
        etiqueta: String,
        colorRol: String,
        margenSuperiorDp: Int,
        atras: () -> Unit
    ) {
        val context = LocalContext.current
        val color = colorDeRol(palette, colorRol)
        BotonEnvio(
            etiqueta,
            estiloAccionPrincipal(
                context, etiqueta, false, color, color, palette
            ),
            margenSuperiorDp = margenSuperiorDp,
            rellenoHorizontal = 14,
            rellenoVertical = 10,
            espaciadoLetras = true,
            onClick = atras
        )
    }

    // ---------------------------------------------------------------
    // ZIP universal / multimedia
    // ---------------------------------------------------------------

    /** Fila de selección de sticker del ZIP universal. */
    class FilaStickerZip(
        @JvmField val nombre: String,
        @JvmField val archivo: File,
        @JvmField val alVer: Runnable
    )

    fun interface AlAnadirSeleccionados {
        fun anadir(indices: List<Int>)
    }

    /**
     * «ZIP DE STICKERS RECIBIDO»: resumen del pack, validación, lista
     * de selección con miniatura y VER, acciones del pack, vídeos con
     * audio incluidos, nota y buscar otro ZIP/.STK.
     */
    @JvmStatic
    fun mostrarZipUniversal(
        activity: Activity,
        pack: StickerPackBuilder.Pack?,
        validacionMensaje: String?,
        validacionOk: Boolean,
        filas: List<FilaStickerZip>,
        alSinSeleccion: Runnable,
        alAnadirSeleccionados: AlAnadirSeleccionados,
        alAnadirPack: Runnable,
        alMenu: Runnable,
        etiquetaMultimedia: String?,
        opcionesMultimedia: List<OpcionInterna>,
        nota: String,
        alBuscarOtro: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val seleccion = remember { mutableStateListOf<Int>() }
        PanelInterno(palette) {
            TituloEnvio("ZIP DE STICKERS RECIBIDO", palette.accent, 14f)
            if (pack != null) {
                Spacer(Modifier.height(6.dp))
                PackSummaryCompose(pack, palette)
                TextoEnvio(
                    validacionMensaje ?: "",
                    if (validacionOk) palette.muted else palette.red,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .height(250.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    filas.forEachIndexed { indice, fila ->
                        val marcado = seleccion.contains(indice)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .fondoPanel(palette, 12f)
                                .clickable {
                                    if (marcado) seleccion.remove(indice)
                                    else seleccion.add(indice)
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = marcado,
                                onCheckedChange = null,
                                modifier = Modifier.size(32.dp),
                                colors = CheckboxDefaults.colors(
                                    checkedColor = Color(palette.accent),
                                    uncheckedColor =
                                        colorContornoGlobal(
                                            Color(palette.accent)
                                        )
                                )
                            )
                            StickerImageCompose(
                                file = fila.archivo,
                                animate = false,
                                sizeDp = 46,
                                async = false,
                                modifier = Modifier.size(46.dp)
                            )
                            TextoEnvio(
                                fila.nombre,
                                palette.text,
                                tamanoBase = 9f,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp)
                            )
                            Box(
                                Modifier
                                    .fondoPanel(palette, 8f)
                                    .clickable { fila.alVer.run() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                TextoEnvio(
                                    "VER", palette.accent, tamanoBase = 8f
                                )
                            }
                        }
                    }
                }
                val anadirSeleccionados = OpcionInterna(
                    "AÑADIR SELECCIONADOS (" + seleccion.size + ")",
                    true,
                    if (validacionOk) "accent" else "stroke",
                    6
                ) {
                    if (seleccion.isEmpty()) {
                        alSinSeleccion.run()
                    } else {
                        cerrar()
                        alAnadirSeleccionados.anadir(seleccion.toList())
                    }
                }
                anadirSeleccionados.habilitada = validacionOk
                anadirSeleccionados.cerrarAntes = false
                BotonInterno(palette, anadirSeleccionados, cerrar)
                val anadir = OpcionInterna(
                    "AÑADIR PACK A WHATSAPP", true, "green", 6, alAnadirPack
                )
                anadir.habilitada = validacionOk
                anadir.alfa = if (validacionOk) 1f else 0.4f
                BotonInterno(palette, anadir, cerrar)
                BotonInterno(
                    palette,
                    OpcionInterna("MENÚ", true, "accent", 6, alMenu),
                    cerrar
                )
            }
            if (etiquetaMultimedia != null) {
                Text(
                    UiText.mayusculas(etiquetaMultimedia).toString(),
                    color = Color(palette.amber),
                    fontSize = fsp(9f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    letterSpacing = fsp(0.9f),
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                )
                for (opcion in opcionesMultimedia) {
                    BotonInterno(palette, opcion, cerrar)
                }
            }
            TextoEnvio(
                nota,
                palette.muted,
                tamanoBase = 8f,
                modifier = Modifier.padding(top = 8.dp)
            )
            BotonInterno(
                palette,
                OpcionInterna(
                    "BUSCAR OTRO ZIP/.STK EN EL TELÉFONO",
                    false, "text", 6, alBuscarOtro
                ),
                cerrar
            )
            BotonAtras(palette, "CERRAR", "text", 10, atras)
        }
    }

    /**
     * Diálogo de un medio importado (sound sticker WebP+Ogg o vídeo):
     * vista previa 230 dp, metadatos, reproducir/detener con etiqueta
     * viva y las acciones de envío/guardado/compartir.
     */
    @JvmStatic
    fun mostrarMultimedia(
        activity: Activity,
        titulo: String,
        tituloRol: String,
        vistaPreviaArchivo: File?,
        vistaPreviaBitmap: Bitmap?,
        meta: String,
        etiquetaReproducir: Supplier<String>,
        alReproducir: Runnable,
        opciones: List<OpcionInterna>,
        alCerrar: Runnable
    ): Dialog? = mostrarDialogoCompose(
        activity,
        alCerrar = { alCerrar.run() }
    ) { atras, cerrar ->
        val palette = rememberLabPalette()
        var etiqueta by remember { mutableStateOf(etiquetaReproducir.get()) }
        LaunchedEffect(etiquetaReproducir) {
            while (true) {
                kotlinx.coroutines.delay(300)
                etiqueta = etiquetaReproducir.get()
            }
        }
        PanelInterno(palette) {
            TituloEnvio(titulo, colorDeRol(palette, tituloRol), 14f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(230.dp)
                        .fondoPanel(palette, 14f)
                ) {
                    if (vistaPreviaArchivo != null) {
                        StickerImageCompose(
                            file = vistaPreviaArchivo,
                            animate = true,
                            sizeDp = 230,
                            async = false,
                            modifier = Modifier.size(230.dp)
                        )
                    } else if (vistaPreviaBitmap != null) {
                        Image(
                            bitmap = vistaPreviaBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(230.dp)
                        )
                    }
                }
            }
            TextoEnvio(
                meta,
                palette.muted,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            )
            val reproducir = OpcionInterna(
                etiqueta, false, "amber", 6, alReproducir
            )
            reproducir.cerrarAntes = false
            BotonInterno(palette, reproducir, cerrar)
            for (opcion in opciones) {
                BotonInterno(palette, opcion, cerrar)
            }
            BotonAtras(palette, "CERRAR", "text", 10, atras)
        }
    }

    // ---------------------------------------------------------------
    // Menú de vídeo / fotograma y fragmento
    // ---------------------------------------------------------------

    /** Fila de `addFrameMenuRow`: glifo, etiqueta y descripción. */
    class FilaMenuEdicion(
        @JvmField val glifo: String,
        @JvmField val etiqueta: String,
        @JvmField val descripcion: String,
        @JvmField val colorRol: String,
        @JvmField val accion: Runnable
    ) {
        @JvmField var habilitada: Boolean = true
    }

    /**
     * Menú de edición de vídeo o fotograma: cabecera con miniatura
     * 62 dp, título, «Elige una acción», ×, divisor y filas de acción.
     * El CANCELAR del menú de vídeo usa el botón de tema
     * (`temaActionButton`); el de fotograma, `action` en contorno.
     */
    @JvmStatic
    fun mostrarMenuEdicion(
        activity: Activity,
        miniatura: Bitmap?,
        titulo: String,
        filas: List<FilaMenuEdicion>,
        cancelarDeTema: Boolean,
        alCerrar: Runnable?
    ): Dialog? = mostrarDialogoCompose(
        activity,
        alCerrar = { alCerrar?.run() }
    ) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        PanelInterno(palette) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(62.dp)
                        .fondoRedondeado(
                            palette.card, 14f,
                            conAlfa(
                                mezclar(palette.card, palette.text, 0.35f),
                                0xAA
                            ),
                            1f
                        )
                ) {
                    if (miniatura != null) {
                        Image(
                            bitmap = miniatura.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(62.dp)
                        )
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Text(
                        UiText.mayusculas(titulo).toString(),
                        color = Color(palette.accent),
                        fontSize = fsp(13f),
                        fontFamily = appFontFamily(),
                        fontWeight = pesoGlobal(),
                        letterSpacing = fsp(1.3f)
                    )
                    TextoEnvio(
                        "Elige una acción", palette.muted, tamanoBase = 10f
                    )
                }
                Box(
                    Modifier
                        .size(32.dp)
                        .fondoPanel(palette, 10f)
                        .clickable { atras() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "×",
                        color = Color(palette.muted),
                        fontSize = fsp(22f),
                        fontFamily = appFontFamily(),
                        fontWeight = pesoGlobal(),
                        textAlign = TextAlign.Center
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(1.dp)
                    .background(Color(conAlfa(palette.accent, 0x44)))
            )
            for (fila in filas) {
                val color = colorDeRol(palette, fila.colorRol)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .alpha(if (fila.habilitada) 1f else 0.35f)
                        .fondoRedondeado(
                            palette.card, 12f, palette.stroke, 1f
                        )
                        .clickable(enabled = fila.habilitada) {
                            cerrar()
                            fila.accion.run()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(
                                RoundedCornerShape(
                                    (10f * ThemeManager
                                        .cornerScale(context)).dp
                                )
                            )
                            .background(Color(conAlfa(color, 0x22))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            fila.glifo,
                            color = Color(color),
                            fontSize = fsp(13f),
                            fontFamily = appFontFamily(),
                            fontWeight = pesoGlobal(),
                            textAlign = TextAlign.Center
                        )
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 10.dp)
                    ) {
                        TextoEnvio(
                            fila.etiqueta, palette.text, tamanoBase = 12f
                        )
                        TextoEnvio(
                            fila.descripcion, palette.muted,
                            tamanoBase = 10f
                        )
                    }
                    Box(
                        Modifier.size(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "›",
                            color = Color(conAlfa(color, 0xCC)),
                            fontSize = fsp(20f),
                            fontFamily = appFontFamily(),
                            fontWeight = pesoGlobal(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            if (cancelarDeTema) {
                // temaActionButton("CANCELAR", MUTED, false)
                val forma = RoundedCornerShape(
                    (StyleConfigStore.controlRadius(
                        context,
                        if (ThemeManager.getUiStyle(context) ==
                            ThemeManager.STYLE_MIUIX
                        ) {
                            24f
                        } else {
                            14f
                        }
                    ) * ThemeManager.cornerScale(context)).dp
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(
                            min = StyleConfigStore
                                .controlHeightBaseDp(context, 46).dp
                        )
                        .clip(forma)
                        .background(Color(conAlfa(palette.bg, 0x59)))
                        .labBorder(
                            Color(conAlfa(palette.stroke, 0x8C)),
                            forma,
                            1.5.dp
                        )
                        .clickable { atras() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        UiText.mayusculas("CANCELAR").toString(),
                        color = Color(palette.muted),
                        fontSize = fspFuncion(),
                        fontFamily = appFontFamily(),
                        fontWeight = pesoGlobal(),
                        letterSpacing = fsp(1.2f),
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            } else {
                BotonAtras(palette, "CANCELAR", "muted", 12, atras)
            }
        }
    }

    fun interface AlAplicarFragmento {
        fun aplicar(inicioMs: Long, finMs: Long)
    }

    fun interface FormatearTiempo {
        fun formatear(ms: Long): String
    }

    /**
     * «CORTAR VÍDEO»: tira de fotogramas, resumen inicio/final/
     * fragmento y barritas INICIO y FINAL. Al mover cada barrita el
     * recorte se aplica solo (sin confirmar ni comprobar): manda ya
     * en la segmentación y la creación. Este menú no vive en la
     * interfaz principal; solo aparece al elegir CORTAR VÍDEO.
     */
    @JvmStatic
    fun mostrarFragmento(
        activity: Activity,
        inicioMs: Long,
        finMs: Long,
        duracionMs: Long,
        videoUri: Uri?,
        tira: List<Bitmap>,
        formatear: FormatearTiempo,
        alAplicar: AlAplicarFragmento,
        alCerrar: Runnable
    ): Dialog? = mostrarDialogoCompose(
        activity,
        alCerrar = { alCerrar.run() }
    ) { atras, cerrar ->
        val palette = rememberLabPalette()
        // INICIO/FINAL en décimas exactas, las que muestra la
        // etiqueta: fotograma, segundos y barrita coinciden sin
        // desfase de redondeo. FINAL al fin del vídeo queda en la
        // última décima con imagen.
        fun decimaExacta(ms: Long): Long =
            maxOf(0L, ((ms + 50) / 100) * 100)
        var fin by remember {
            mutableLongStateOf(
                run {
                    val limitado = (if (finMs <= 0L) {
                        duracionMs
                    } else {
                        finMs
                    }).coerceIn(300L, maxOf(300L, duracionMs))
                    if (limitado >= duracionMs) {
                        val ultima = (duracionMs / 100) * 100
                        if (ultima >= 300L) ultima else duracionMs
                    } else {
                        maxOf(300L, decimaExacta(limitado))
                    }
                }
            )
        }
        var inicio by remember {
            mutableLongStateOf(
                decimaExacta(
                    (if (inicioMs < 0) 0L else inicioMs)
                        .coerceIn(0L, maxOf(0L, fin - 300))
                ).coerceIn(0L, maxOf(0L, fin - 300))
            )
        }
        // El estado guardado ya va limitado (inicio ≤ final − 300 y
        // final ≥ inicio + 300): ninguna barrita se queda en una zona
        // muerta al arrastrarla de vuelta en sentido contrario.
        val inicioEfectivo = inicio
        // Vista previa real del vídeo dentro del diálogo: reproductor
        // pausado que salta al instante del extremo que se arrastra,
        // con la búsqueda limitada a una cada 80 ms y la posición
        // final siempre aplicada al soltar.
        val contexto = LocalContext.current
        var vistaPreviaMs by remember { mutableLongStateOf(inicioEfectivo) }
        var vistaPreviaEsInicio by remember { mutableStateOf(true) }
        var videoAncho by remember { mutableIntStateOf(0) }
        var videoAlto by remember { mutableIntStateOf(0) }
        val reproductor = remember(videoUri) {
            if (videoUri == null) {
                null
            } else {
                NativeVideoPlayer(contexto).apply {
                    setListener(object : NativeVideoPlayer.Listener {
                        override fun onPrepared(width: Int, height: Int) {
                            if (width > 0 && height > 0) {
                                videoAncho = width
                                videoAlto = height
                            }
                        }

                        override fun onCompletion() = Unit

                        override fun onError(message: String?) = Unit
                    })
                    setVideoURI(videoUri)
                    seekTo(inicioEfectivo.toInt())
                }
            }
        }
        val manejador = remember { Handler(Looper.getMainLooper()) }
        var busquedaPendiente by remember {
            mutableStateOf<Runnable?>(null)
        }
        var ultimaBusqueda by remember { mutableLongStateOf(0L) }
        var generacionBusqueda by remember { mutableIntStateOf(0) }
        fun buscarVistaPrevia(destinoMs: Long, esInicio: Boolean,
                             forzar: Boolean,
                             generacionPendiente: Int = -1) {
            if (generacionPendiente >= 0 &&
                generacionPendiente != generacionBusqueda
            ) {
                // Seek tardío de una posición superada: no pisa la
                // imagen de la barrita actual.
                return
            }
            val generacion = if (generacionPendiente >= 0) {
                generacionPendiente
            } else {
                ++generacionBusqueda
            }
            vistaPreviaMs = destinoMs
            vistaPreviaEsInicio = esInicio
            val reproductorActual = reproductor ?: return
            val ahora = SystemClock.elapsedRealtime()
            val espera = 80L - (ahora - ultimaBusqueda)
            if (!forzar && espera > 0L) {
                busquedaPendiente?.let { manejador.removeCallbacks(it) }
                val pendiente = Runnable {
                    buscarVistaPrevia(destinoMs, esInicio, true, generacion)
                }
                busquedaPendiente = pendiente
                manejador.postDelayed(pendiente, espera)
                return
            }
            busquedaPendiente?.let { manejador.removeCallbacks(it) }
            busquedaPendiente = null
            ultimaBusqueda = ahora
            reproductorActual.pause()
            // FINAL pegado al fin: último fotograma real, no el
            // instante de fin sin imagen; la etiqueta no cambia.
            val destinoReal = if (destinoMs >= duracionMs) {
                maxOf(0L, duracionMs - 1)
            } else {
                destinoMs
            }
            reproductorActual.seekTo(destinoReal.toInt())
        }
        DisposableEffect(reproductor) {
            onDispose {
                generacionBusqueda++
                busquedaPendiente?.let { manejador.removeCallbacks(it) }
                reproductor?.pause()
                reproductor?.release()
            }
        }
        PanelInterno(palette) {
            TituloEnvio("CORTAR VÍDEO", palette.accent)
            if (tira.isNotEmpty()) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(top = 8.dp)
                ) {
                    Row(Modifier.fillMaxWidth().height(52.dp)) {
                        for (bitmap in tira) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .padding(horizontal = 1.dp)
                            ) {
                                if (!bitmap.isRecycled) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                    )
                                }
                            }
                        }
                    }
                    val anchoDp = maxWidth
                    val inicioX = (anchoDp *
                        (inicioEfectivo.toFloat() /
                            maxOf(1L, duracionMs).toFloat()))
                        .coerceIn(0.dp, anchoDp - 9.dp)
                    val finX = (anchoDp *
                        (fin.toFloat() /
                            maxOf(1L, duracionMs).toFloat()) - 9.dp)
                        .coerceIn(0.dp, anchoDp - 9.dp)
                    Box(
                        Modifier
                            .padding(start = inicioX)
                            .width(9.dp)
                            .height(52.dp)
                            .background(Color(palette.red))
                    )
                    Box(
                        Modifier
                            .padding(start = finX)
                            .width(9.dp)
                            .height(52.dp)
                            .background(Color(palette.red))
                    )
                }
            }
            if (reproductor != null) {
                // Proporción real sin deformar: horizontal abarca todo
                // el ancho; vertical crece en alto hasta 320 dp.
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val relacion = if (videoAncho > 0 && videoAlto > 0) {
                        videoAncho.toFloat() / videoAlto.toFloat()
                    } else {
                        0.75f
                    }
                    var anchoPrevia = maxWidth
                    var altoPrevia = anchoPrevia / relacion
                    if (altoPrevia > 320.dp) {
                        altoPrevia = 320.dp
                        anchoPrevia = altoPrevia * relacion
                    }
                    AndroidView(
                        factory = { reproductor },
                        modifier = Modifier
                            .size(anchoPrevia, altoPrevia)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(palette.card))
                    )
                }
                TextoEnvio(
                    "VISTA PREVIA · " +
                        (if (vistaPreviaEsInicio) "INICIO " else "FINAL ") +
                        formatear.formatear(vistaPreviaMs),
                    palette.accent,
                    tamanoBase = 9.5f,
                    centrado = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                )
            }
            TextoEnvio(
                "INICIO " + formatear.formatear(inicioEfectivo) +
                    " · FINAL " + formatear.formatear(fin) +
                    " · FRAGMENTO " + formatear.formatear(fin - inicioEfectivo),
                palette.muted,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 6.dp)
            )
            TextoEnvio(
                "INICIO " + formatear.formatear(inicioEfectivo),
                palette.red,
                tamanoBase = 8f,
                modifier = Modifier.padding(top = 4.dp)
            )
            ThinSlider(
                value = inicioEfectivo * 1000f / duracionMs,
                range = 0f..1000f,
                palette = palette,
                steps = 999,
                modifier = Modifier.padding(top = 4.dp),
                onFinished = {
                    buscarVistaPrevia(inicioEfectivo, true, true)
                }
            ) { valor ->
                // Limitado al guardarlo: al arrastrar de vuelta el
                // pulgar responde al instante en todo su recorrido.
                inicio = decimaExacta(
                    duracionMs * valor.toInt() / 1000L
                ).coerceIn(0L, maxOf(0L, fin - 300))
                alAplicar.aplicar(inicio, fin)
                buscarVistaPrevia(inicio, true, false)
            }
            TextoEnvio(
                "FINAL " + formatear.formatear(fin),
                palette.red,
                tamanoBase = 8f,
                modifier = Modifier.padding(top = 2.dp)
            )
            ThinSlider(
                value = fin * 1000f / duracionMs,
                range = 0f..1000f,
                palette = palette,
                steps = 999,
                modifier = Modifier.padding(top = 2.dp),
                onFinished = {
                    buscarVistaPrevia(fin, false, true)
                }
            ) { valor ->
                val bruto = duracionMs * valor.toInt() / 1000L
                fin = (if (bruto >= duracionMs) {
                    val ultima = (duracionMs / 100) * 100
                    if (ultima >= 300L) ultima else duracionMs
                } else {
                    decimaExacta(bruto)
                }).coerceIn(
                    minOf(duracionMs, inicio + 300),
                    maxOf(300L, duracionMs)
                )
                buscarVistaPrevia(fin, false, false)
            }
            TextoEnvio(
                "EL RECORTE SE APLICA SOLO AL MOVER INICIO O FINAL",
                palette.green,
                tamanoBase = 8.5f,
                centrado = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
            BotonAtras(palette, "CERRAR", "accent", 8, atras)
        }
    }

    // ---------------------------------------------------------------
    // Centro de archivos / compartir, limpieza y papelera
    // ---------------------------------------------------------------

    /** Fila de archivo del centro de archivos con sus tres acciones. */
    class FilaArchivoCentro(
        @JvmField val nombre: String,
        @JvmField val meta: String,
        @JvmField val alCompartir: Runnable,
        @JvmField val alGuardar: Runnable,
        @JvmField val alAbrir: Runnable
    )

    fun interface AlAnadirUltimoPack {
        /** True si se abrió el menú (cerrar el centro); false si no. */
        fun anadir(): Boolean
    }

    /**
     * «CENTRO DE ARCHIVOS»: resumen, exportar con formato, añadir
     * último pack, lista de archivos (400 dp) con
     * COMPARTIR/GUARDAR/ABRIR, limpiar, papelera y cerrar.
     */
    @JvmStatic
    fun mostrarCentroArchivos(
        activity: Activity,
        resumen: String,
        filas: List<FilaArchivoCentro>,
        etiquetaPapelera: String,
        alExportar: Runnable,
        alAnadirUltimo: AlAnadirUltimoPack,
        alLimpiar: Runnable,
        alPapelera: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        PanelInterno(palette) {
            TituloEnvio("CENTRO DE ARCHIVOS", palette.amber)
            TextoEnvio(
                resumen,
                palette.muted,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
            )
            BotonInterno(
                palette,
                OpcionInterna(
                    "EXPORTAR CON FORMATO… (ZIP / STK / WEBP)",
                    true, "green", 8, alExportar
                ),
                cerrar
            )
            BotonInterno(
                palette,
                OpcionInterna(
                    "AÑADIR ÚLTIMO PACK A WHATSAPP (API OFICIAL)",
                    false, "green", 6
                ) {
                    if (alAnadirUltimo.anadir()) cerrar()
                }.apply { cerrarAntes = false },
                cerrar
            )
            if (filas.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    for (fila in filas) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .fondoPanel(palette, 10f)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                UiText.mayusculas(fila.nombre).toString(),
                                color = Color(palette.text),
                                fontSize = fsp(10f),
                                fontFamily = appFontFamily(),
                                fontWeight = pesoGlobal(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextoEnvio(
                                fila.meta,
                                palette.muted,
                                tamanoBase = 8f,
                                modifier = Modifier.padding(
                                    top = 2.dp, bottom = 6.dp
                                )
                            )
                            Row(Modifier.fillMaxWidth()) {
                                BotonInterno(
                                    palette,
                                    OpcionInterna(
                                        "COMPARTIR", true, "accent", 0,
                                        fila.alCompartir
                                    ),
                                    cerrar,
                                    Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(4.dp))
                                BotonInterno(
                                    palette,
                                    OpcionInterna(
                                        "GUARDAR", false, "text", 0,
                                        fila.alGuardar
                                    ),
                                    cerrar,
                                    Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(4.dp))
                                BotonInterno(
                                    palette,
                                    OpcionInterna(
                                        "ABRIR", false, "text", 0,
                                        fila.alAbrir
                                    ),
                                    cerrar,
                                    Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
            BotonInterno(
                palette,
                OpcionInterna(
                    "LIMPIAR CENTRO DE ARCHIVOS", true, "red", 10, alLimpiar
                ),
                cerrar
            )
            BotonInterno(
                palette,
                OpcionInterna(
                    etiquetaPapelera, false, "amber", 6, alPapelera
                ),
                cerrar
            )
            BotonAtras(palette, "CERRAR", "text", 10, atras)
        }
    }

    /** Fila seleccionable de limpieza/papelera (nombre + metadatos). */
    class FilaSeleccionArchivo(
        @JvmField val nombre: String,
        @JvmField val meta: String
    )

    fun interface AlConfirmarSeleccion {
        fun confirmar(indices: List<Int>)
    }

    /**
     * Fila con casilla de limpieza/papelera: fondo `panelStroke(10)`
     * y, seleccionada, el fondo de marco del color indicado
     * (limpieza: rojo radio 12; papelera: ámbar radio 10).
     */
    @Composable
    private fun FilaSeleccionable(
        palette: ThemeManager.Palette,
        fila: FilaSeleccionArchivo,
        marcado: Boolean,
        colorRol: String,
        radioSeleccionado: Float,
        alPulsar: () -> Unit
    ) {
        val color = colorDeRol(palette, colorRol)
        var modificador = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
        modificador = if (marcado) {
            modificador.fondoRedondeado(
                conAlfa(color, 0x22), radioSeleccionado, color, 2f
            )
        } else {
            modificador.fondoPanel(palette, 10f)
        }
        Row(
            modificador
                .clickable { alPulsar() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = marcado,
                onCheckedChange = null,
                modifier = Modifier.size(34.dp),
                colors = CheckboxDefaults.colors(
                    checkedColor = Color(color),
                    uncheckedColor = colorContornoGlobal(Color(color))
                )
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
            ) {
                Text(
                    UiText.mayusculas(fila.nombre).toString(),
                    color = Color(palette.text),
                    fontSize = fsp(10f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TextoEnvio(fila.meta, palette.muted, tamanoBase = 8f)
            }
        }
    }

    /**
     * «LIMPIAR CENTRO DE ARCHIVOS»: contador, lista (390 dp),
     * seleccionar/deseleccionar todos y enviar a papelera con el
     * contador vivo en el botón (antes un Handler cada 250 ms).
     */
    @JvmStatic
    fun mostrarLimpieza(
        activity: Activity,
        filas: List<FilaSeleccionArchivo>,
        alSinSeleccion: Runnable,
        alConfirmar: AlConfirmarSeleccion
    ): Dialog? = mostrarDialogoCompose(activity) { atras, _ ->
        val palette = rememberLabPalette()
        val seleccion = remember { mutableStateListOf<Int>() }
        PanelInterno(palette) {
            TituloEnvio("LIMPIAR CENTRO DE ARCHIVOS", palette.red)
            TextoEnvio(
                seleccion.size.toString() + " seleccionados de " +
                    filas.size,
                if (seleccion.isEmpty()) palette.muted else palette.red,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(390.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                filas.forEachIndexed { indice, fila ->
                    FilaSeleccionable(
                        palette, fila, seleccion.contains(indice),
                        "red", 12f
                    ) {
                        if (seleccion.contains(indice)) {
                            seleccion.remove(indice)
                        } else {
                            seleccion.add(indice)
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
            ) {
                BotonInterno(
                    palette,
                    OpcionInterna("SELECCIONAR TODOS", false, "text", 0) {
                        seleccion.clear()
                        seleccion.addAll(filas.indices)
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                BotonInterno(
                    palette,
                    OpcionInterna("DESELECCIONAR TODOS", false, "text", 0) {
                        seleccion.clear()
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    BotonAtras(palette, "CANCELAR", "text", 0, atras)
                }
                Spacer(Modifier.width(4.dp))
                BotonInterno(
                    palette,
                    OpcionInterna(
                        "ENVIAR A PAPELERA (" + seleccion.size + ")",
                        true, "red", 0
                    ) {
                        if (seleccion.isEmpty()) {
                            alSinSeleccion.run()
                        } else {
                            alConfirmar.confirmar(seleccion.toList())
                        }
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
            }
        }
    }

    /**
     * «PAPELERA DE RECICLAJE» con archivos: contador, lista (370 dp),
     * restaurar seleccionados/todos, eliminar permanente, vaciar y
     * cancelar, con contadores vivos en los botones.
     */
    @JvmStatic
    fun mostrarPapelera(
        activity: Activity,
        filas: List<FilaSeleccionArchivo>,
        alSinSeleccion: Runnable,
        alRestaurarSeleccionados: AlConfirmarSeleccion,
        alRestaurarTodos: Runnable,
        alEliminarSeleccionados: AlConfirmarSeleccion,
        alVaciar: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, _ ->
        val palette = rememberLabPalette()
        val seleccion = remember { mutableStateListOf<Int>() }
        PanelInterno(palette) {
            TituloEnvio("PAPELERA DE RECICLAJE", palette.amber)
            TextoEnvio(
                seleccion.size.toString() + " seleccionados de " +
                    filas.size,
                if (seleccion.isEmpty()) palette.muted else palette.amber,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(370.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                filas.forEachIndexed { indice, fila ->
                    FilaSeleccionable(
                        palette, fila, seleccion.contains(indice),
                        "amber", 10f
                    ) {
                        if (seleccion.contains(indice)) {
                            seleccion.remove(indice)
                        } else {
                            seleccion.add(indice)
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
            ) {
                BotonInterno(
                    palette,
                    OpcionInterna(
                        "RESTAURAR SELECCIONADOS (" + seleccion.size + ")",
                        true, "green", 0
                    ) {
                        if (seleccion.isEmpty()) {
                            alSinSeleccion.run()
                        } else {
                            alRestaurarSeleccionados
                                .confirmar(seleccion.toList())
                        }
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                BotonInterno(
                    palette,
                    OpcionInterna("RESTAURAR TODOS", false, "green", 0) {
                        seleccion.clear()
                        seleccion.addAll(filas.indices)
                        alRestaurarTodos.run()
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                BotonInterno(
                    palette,
                    OpcionInterna(
                        "ELIMINAR PERMANENTE (" + seleccion.size + ")",
                        true, "red", 0
                    ) {
                        if (seleccion.isEmpty()) {
                            alSinSeleccion.run()
                        } else {
                            alEliminarSeleccionados
                                .confirmar(seleccion.toList())
                        }
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                BotonInterno(
                    palette,
                    OpcionInterna("VACIAR PAPELERA", false, "red", 0) {
                        alVaciar.run()
                    }.apply { cerrarAntes = false },
                    {},
                    Modifier.weight(1f)
                )
            }
            BotonAtras(palette, "CANCELAR", "text", 6, atras)
        }
    }

    // ---------------------------------------------------------------
    // Optimizador WebP: objetivo personalizado
    // ---------------------------------------------------------------

    fun interface AlGuardarOptimizador {
        /** True si validó y guardó (cerrar); false si avisó del error. */
        fun guardar(kb: String, calidad: String): Boolean
    }

    /**
     * «OBJETIVO PERSONALIZADO»: ayuda, campos KB y calidad SSIM,
     * guardar modo personalizado y volver al optimizador.
     */
    @JvmStatic
    fun mostrarOptimizadorPersonalizado(
        activity: Activity,
        kbInicial: String,
        calidadInicial: String,
        alGuardar: AlGuardarOptimizador,
        alVolver: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        var kb by remember { mutableStateOf(kbInicial) }
        var calidad by remember { mutableStateOf(calidadInicial) }
        PanelInterno(palette) {
            TituloEnvio("OBJETIVO PERSONALIZADO", palette.amber)
            TextoEnvio(
                "Tamaño máximo en KB (entre 100 y 499) y calidad mínima " +
                    "SSIM (entre 0.50 y 0.99). Un objetivo más bajo activa " +
                    "más niveles del optimizador; el informe dirá cuál " +
                    "se usó.",
                palette.muted,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
            )
            Spacer(Modifier.height(4.dp))
            LabTextField(
                value = kb,
                onValueChange = { kb = it },
                hint = "KB (por ejemplo 280)",
                palette = palette,
                keyboardType = KeyboardType.Number
            )
            Spacer(Modifier.height(4.dp))
            LabTextField(
                value = calidad,
                onValueChange = { calidad = it },
                hint = "Calidad mínima SSIM (por ejemplo 0.90)",
                palette = palette,
                keyboardType = KeyboardType.Decimal
            )
            BotonInterno(
                palette,
                OpcionInterna(
                    "GUARDAR MODO PERSONALIZADO", true, "amber", 8
                ) {
                    // Guardar vuelve al optimizador (ventana padre en
                    // la pila, ya con los valores nuevos), no a la
                    // interfaz principal perdiendo el camino.
                    if (alGuardar.guardar(kb, calidad)) atras()
                }.apply { cerrarAntes = false },
                cerrar
            )
            BotonInterno(
                palette,
                // Retroceder una ventana al optimizador padre; antes
                // cerraba y abría otro optimizador nuevo, apilando
                // copias que resucitaban al cerrar.
                OpcionInterna("VOLVER", false, "text", 6) { atras() }
                    .apply { cerrarAntes = false },
                cerrar
            )
        }
    }
}
