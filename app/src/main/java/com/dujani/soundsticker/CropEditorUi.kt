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
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale
import java.util.function.Supplier
import kotlin.math.roundToInt

/**
 * Editor de recorte/centrado y su diálogo de preparación pintados con
 * Compose (fase 4, subfase 2.65.38): eran los únicos `new Dialog`
 * clásicos que quedaban en MainActivity. Solo cambia quién pinta el
 * contenedor y los controles: el lienzo sigue siendo [CropEditorView]
 * incrustado con [AndroidView] (mismos gestos de arrastre, mismo
 * cuadrado 512×512 y misma guía de centrado), y la lógica
 * (fotogramas, claves, aplicar a fotograma/vídeo/ambos, historial y
 * transformación) sigue en MainActivity y llega aquí como datos y
 * acciones ya preparadas. Textos, orden, márgenes, colores por rol de
 * paleta en vivo, cuantización de zoom (0–200) y de línea de tiempo
 * (0–1000), ventana y retroceso ventana a ventana son los de
 * `dialogPanel`/`action`/`showDialogWindow`/`DialogNav`.
 *
 * El panel no lleva scroll propio, como el clásico: así el arrastre
 * vertical sobre el editor centra la imagen y nunca desplaza el
 * diálogo. La guía persistente de centrado de la vista previa
 * principal (`CropGuideView`) y el reproductor no se tocan.
 */
object EditorRecorteCompose {

    /** Fotograma cargado al mover la línea de tiempo (o su error). */
    class ResultadoFotograma(
        @JvmField val bitmap: Bitmap?,
        @JvmField val recorte: CropSettings?,
        @JvmField val error: String?
    )

    fun interface AlTerminarCarga {
        fun terminar(resultado: ResultadoFotograma)
    }

    /** Carga el fotograma de un instante; la lógica sigue en MainActivity. */
    fun interface AlCargarFotograma {
        fun cargar(tiempoMs: Long, alTerminar: AlTerminarCarga)
    }

    /** Añadir/quitar clave; devuelve si la acción se aplicó. */
    fun interface AlClave {
        fun aplicar(tiempoMs: Long, recorte: CropSettings): Boolean
    }

    /** Aplicar el encuadre (a esta imagen o al vídeo con sus claves). */
    fun interface AlAplicar {
        fun aplicar(recorte: CropSettings, tiempoMs: Long)
    }

    /** Aplicar el encuadre a todo (fotogramas + vídeo). */
    fun interface AlAplicarTodo {
        fun aplicar(recorte: CropSettings)
    }

    /** Bitmap vigente del editor, para liberarlo al cerrar como antes. */
    private class EstadoEditor(var actual: Bitmap?)

    /**
     * «PREPARANDO ENCUADRE»: indicador visible y cancelable mientras se
     * lee el fotograma. Antes era solo el título, sin spinner ni forma
     * de salir: si la lectura nativa se bloqueaba, quedaba pegado para
     * siempre. Ahora el llamador pone además un límite de espera y,
     * si se supera o hay error, muestra [mostrarErrorPreparando] con
     * reintento. Cancelar (botón, atrás o tocar fuera) avisa por
     * [alCerrar] y el resultado tardío se descarta.
     */
    @JvmStatic
    fun mostrarPreparando(
        activity: Activity,
        alCerrar: Runnable
    ): Dialog =
        mostrarDialogoCompose(
            activity,
            cancelable = true,
            canceledOnTouchOutside = true,
            // Transitorio: al terminar se descarta y abre el editor;
            // retroceder desde el editor sin aplicar vuelve a la
            // ventana anterior a la preparación, nunca a este cuadro.
            // Si el usuario retrocede durante la preparación, atras()
            // lo cierra, avisa por alCerrar y el resultado tardío se
            // descarta en el llamador.
            noVolver = true,
            alCerrar = { alCerrar.run() }
        ) { atras, _ ->
            val palette = rememberLabPalette()
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                TituloEnvio("PREPARANDO ENCUADRE", palette.green, 12f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LabSpinner(
                        palette,
                        color = Color(palette.green),
                        modifier = Modifier.size(34.dp)
                    )
                }
                TextoEnvio(
                    "Leyendo el fotograma del vídeo…",
                    palette.muted,
                    tamanoBase = 9f,
                    centrado = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                )
                BotonEditor(
                    palette, "CANCELAR", false, palette.stroke,
                    palette.text, margenSuperiorDp = 12
                ) { atras() }
            }
        } ?: Dialog(activity)

    /**
     * Error al preparar el encuadre (incluido el límite de espera):
     * explica qué pasó en español y permite reintentar o cancelar,
     * en lugar de dejar «PREPARANDO ENCUADRE» pegado.
     */
    @JvmStatic
    fun mostrarErrorPreparando(
        activity: Activity,
        mensaje: String,
        alReintentar: Runnable
    ): Dialog? =
        // Transitorio igual que la preparación: ni CANCELAR ni
        // REINTENTAR deben dejarlo como padre que resucite al
        // retroceder desde el editor.
        mostrarDialogoCompose(activity, noVolver = true) { atras, cerrar ->
            val palette = rememberLabPalette()
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                TituloEnvio(
                    "NO SE PUDO PREPARAR EL ENCUADRE",
                    palette.amber, 12f
                )
                TextoEnvio(
                    mensaje,
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp)
                )
                BotonEditor(
                    palette, "REINTENTAR", true, palette.green,
                    AyudaModoActualizacionCompose
                        .contrastePublico(palette.green),
                    margenSuperiorDp = 12
                ) {
                    cerrar()
                    alReintentar.run()
                }
                BotonEditor(
                    palette, "CANCELAR", false, palette.stroke,
                    palette.text, margenSuperiorDp = 6
                ) { atras() }
            }
        }

    /** Botón `action(...)` con sus dos colores, como en el clásico. */
    @Composable
    private fun BotonEditor(
        palette: ThemeManager.Palette,
        etiqueta: String,
        rellena: Boolean,
        colorRelleno: Int,
        colorTexto: Int,
        margenSuperiorDp: Int,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val context = LocalContext.current
        Box(modifier) {
            BotonEnvio(
                etiqueta,
                estiloAccionPrincipal(
                    context, etiqueta, rellena,
                    colorRelleno, colorTexto, palette
                ),
                margenSuperiorDp = margenSuperiorDp,
                rellenoHorizontal = 14,
                rellenoVertical = 10,
                espaciadoLetras = true,
                onClick = onClick
            )
        }
    }

    /**
     * Botón de encuadre de media fila (− izquierda / + derecha),
     * siempre visible: caja explícita de ancho completo dentro de
     * su mitad, contorno y texto del color indicado.
     */
    @Composable
    private fun BotonEncuadre(
        palette: ThemeManager.Palette,
        etiqueta: String,
        colorContorno: Int,
        colorTexto: Int,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val forma = RoundedCornerShape(14.dp)
        Box(
            modifier
                .height(46.dp)
                .clip(forma)
                .background(Color(palette.card))
                .labBorder(Color(colorContorno), forma, 1.5.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                etiqueta,
                color = Color(colorTexto),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }

    private fun textoZoom(zoom: Float): String = String.format(
        Locale.US, "ZOOM %.1f× · arrastra para centrar", zoom
    )

    /**
     * «CENTRAR VÍDEO/IMAGEN · 512×512»: ayuda, editor incrustado de
     * 280 dp, zoom, línea de tiempo con claves (solo vídeo), centrar
     * automático, aplicar, aplicar a todo y cancelar (retrocede una
     * ventana, como cableaba `DialogNav` el CANCELAR clásico).
     */
    @JvmStatic
    fun mostrarEditor(
        activity: Activity,
        paraVideo: Boolean,
        bitmapInicial: Bitmap,
        recorteInicial: CropSettings,
        tiempoInicialMs: Long,
        duracionMs: Long,
        formatear: DialogosInternosCompose.FormatearTiempo,
        resumenClaves: Supplier<String>,
        alCargarFotograma: AlCargarFotograma,
        alAnadirClave: AlClave,
        alQuitarClave: AlClave,
        alAplicar: AlAplicar,
        alAplicarTodo: AlAplicarTodo
    ): Dialog? {
        val estado = EstadoEditor(bitmapInicial)
        return mostrarDialogoCompose(
            activity,
            alCerrar = {
                // Como el OnDismissListener clásico: se liberan el
                // fotograma vigente y el inicial si son distintos.
                val actual = estado.actual
                if (actual != null && !actual.isRecycled) actual.recycle()
                if (!bitmapInicial.isRecycled && bitmapInicial !== actual) {
                    bitmapInicial.recycle()
                }
            }
        ) { atras, cerrar ->
            val palette = rememberLabPalette()
            var editor by remember { mutableStateOf<CropEditorView?>(null) }
            var zoomValor by remember {
                mutableIntStateOf(
                    Math.round((recorteInicial.zoom - 1f) * 100f)
                )
            }
            var etiquetaZoom by remember {
                mutableStateOf(textoZoom(recorteInicial.zoom))
            }
            var tiempoActual by remember {
                mutableLongStateOf(maxOf(0L, tiempoInicialMs))
            }
            var posicionValor by remember {
                mutableFloatStateOf(
                    (maxOf(0L, tiempoInicialMs) * 1000L /
                        maxOf(1L, duracionMs)).toFloat()
                        .coerceIn(0f, 1000f)
                )
            }
            var cargando by remember { mutableStateOf(false) }
            var pistaEnError by remember { mutableStateOf(false) }
            var etiquetaPista by remember {
                mutableStateOf(
                    "POSICIÓN " + formatear.formatear(tiempoActual) +
                        " · " + resumenClaves.get()
                )
            }

            fun refrescarPista() {
                pistaEnError = false
                etiquetaPista = "POSICIÓN " +
                    formatear.formatear(tiempoActual) +
                    " · " + resumenClaves.get()
            }

            fun cargarFotograma() {
                val destino = tiempoActual
                cargando = true
                etiquetaPista =
                    "CARGANDO " + formatear.formatear(destino) + "…"
                alCargarFotograma.cargar(destino) { resultado ->
                    cargando = false
                    val cargado = resultado.bitmap
                    if (cargado == null) {
                        pistaEnError = true
                        etiquetaPista = "No se pudo leer el fotograma: " +
                            resultado.error
                    } else {
                    // Mismo orden que el clásico: encuadre del instante,
                    // zoom cuantizado del deslizador, fotograma nuevo,
                    // liberar el anterior y etiqueta de posición.
                    val encuadre = resultado.recorte
                    if (encuadre != null) {
                        editor?.setCrop(encuadre)
                        val valor = Math.round((encuadre.zoom - 1f) * 100f)
                        zoomValor = valor
                        val zoom = 1f + valor / 100f
                        editor?.setZoom(zoom)
                        etiquetaZoom = textoZoom(zoom)
                    }
                    val anterior = estado.actual
                    estado.actual = cargado
                    editor?.setBitmap(cargado)
                    if (anterior != null && anterior !== bitmapInicial &&
                        !anterior.isRecycled
                    ) {
                        anterior.recycle()
                    }
                    refrescarPista()
                    }
                }
            }

            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                TituloEnvio(
                    if (paraVideo) {
                        "CENTRAR VÍDEO · 512×512"
                    } else {
                        "CENTRAR IMAGEN · 512×512"
                    },
                    palette.green
                )
                TextoEnvio(
                    "El cuadrado brillante marca el sticker 512×512 " +
                        "sobre el vídeo completo. Arrastra para centrar, " +
                        "pellizca o ajusta el zoom." +
                        if (paraVideo) {
                            "\nMueve la línea de tiempo y añade claves " +
                                "para seguir el movimiento durante " +
                                "todo el vídeo."
                        } else {
                            ""
                        },
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                )
                AndroidView(
                    factory = { contexto ->
                        CropEditorView(contexto).apply {
                            setFullFramePreview(true)
                            setBitmap(bitmapInicial)
                            setCrop(recorteInicial.copy())
                            // Pinza/arrastre en el lienzo actualizan el
                            // deslizador y la etiqueta de zoom al momento.
                            setOnCropChangeListener(
                                object : CropEditorView.OnCropChangeListener {
                                    override fun onCropChanged(
                                        crop: CropSettings
                                    ) {
                                        val valor = Math.round(
                                            (crop.zoom - 1f) * 100f
                                        ).coerceIn(0, 200)
                                        zoomValor = valor
                                        etiquetaZoom = textoZoom(
                                            1f + valor / 100f
                                        )
                                    }

                                    override fun onEditFinished(
                                        crop: CropSettings
                                    ) = Unit
                                }
                            )
                        }.also { editor = it }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                )
                TextoEnvio(
                    etiquetaZoom,
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 10.dp),
                    centrado = true
                )
                ThinSlider(
                    value = zoomValor.toFloat(),
                    range = 0f..200f,
                    palette = palette,
                    steps = 199,
                    color = Color(palette.green),
                    modifier = Modifier.padding(top = 10.dp)
                ) { valor ->
                    val entero = valor.roundToInt()
                    zoomValor = entero
                    val zoom = 1f + entero / 100f
                    editor?.setZoom(zoom)
                    etiquetaZoom = textoZoom(zoom)
                }
                if (paraVideo) {
                    TextoEnvio(
                        etiquetaPista,
                        if (pistaEnError) palette.amber else palette.accent,
                        tamanoBase = 9f,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                    ThinSlider(
                        value = posicionValor,
                        range = 0f..1000f,
                        palette = palette,
                        steps = 999,
                        color = Color(palette.amber),
                        enabled = !cargando,
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .alpha(if (cargando) 0.5f else 1f),
                        onFinished = { cargarFotograma() }
                    ) { valor ->
                        val entero = valor.roundToInt()
                        posicionValor = entero.toFloat()
                        tiempoActual = maxOf(
                            0L, duracionMs * entero / 1000L
                        )
                        etiquetaPista = "POSICIÓN " +
                            formatear.formatear(tiempoActual)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        // Izquierda quita el encuadre del segundo
                        // actual; derecha guarda el encuadre actual
                        // en ese segundo. Entre encuadres guardados
                        // el recorte se interpola siguiendo al sujeto.
                        BotonEncuadre(
                            palette, "− ENCUADRE", palette.stroke,
                            palette.text,
                            modifier = Modifier.weight(1f)
                        ) {
                            val vista = editor ?: return@BotonEncuadre
                            if (alQuitarClave.aplicar(
                                    tiempoActual, vista.crop
                                )
                            ) {
                                refrescarPista()
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        BotonEncuadre(
                            palette, "+ ENCUADRE", palette.amber,
                            palette.amber,
                            modifier = Modifier.weight(1f)
                        ) {
                            val vista = editor ?: return@BotonEncuadre
                            alAnadirClave.aplicar(
                                tiempoActual, vista.crop
                            )
                            refrescarPista()
                        }
                    }
                }
                BotonEditor(
                    palette, "CENTRAR AUTOMÁTICAMENTE", false, palette.green,
                    palette.green, margenSuperiorDp = 6
                ) {
                    editor?.setCrop(CropSettings.center())
                    zoomValor = 0
                    etiquetaZoom = "ZOOM 1.0× · arrastra para centrar"
                }
                BotonEditor(
                    palette,
                    if (paraVideo) {
                        "APLICAR AL VÍDEO"
                    } else {
                        "APLICAR A ESTA IMAGEN"
                    },
                    true, palette.green,
                    AyudaModoActualizacionCompose
                        .contrastePublico(palette.green),
                    margenSuperiorDp = 6
                ) {
                    val vista = editor ?: return@BotonEditor
                    val valor = vista.crop
                    cerrar()
                    alAplicar.aplicar(valor, tiempoActual)
                }
                BotonEditor(
                    palette, "APLICAR A TODO (FOTOGRAMAS + VÍDEO)",
                    true, palette.amber,
                    AyudaModoActualizacionCompose
                        .contrastePublico(palette.amber),
                    margenSuperiorDp = 6
                ) {
                    val vista = editor ?: return@BotonEditor
                    val valor = vista.crop
                    cerrar()
                    alAplicarTodo.aplicar(valor)
                }
                BotonEditor(
                    palette, "CANCELAR", false, palette.stroke,
                    palette.text, margenSuperiorDp = 8,
                    onClick = atras
                )
            }
        }
    }
}
