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
import android.graphics.Color as AndroidColor
import androidx.core.graphics.drawable.toDrawable
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.io.File
import java.util.Locale
import java.util.function.Supplier

/**
 * Alojamiento de diálogos Compose desde la pantalla principal Java
 * (fase 3 de la migración): MainActivity sigue siendo una Activity
 * clásica, así que cada diálogo Compose vive en un [Dialog] normal con
 * su propio propietario de ciclo de vida, ViewModelStore y registro de
 * estado guardado. La ventana conserva exactamente la presentación de
 * `showDialogWindow`/`PackSendController.show`: fondo transparente,
 * atenuación 0.7, ancho 92 %, desenfoque elegido y retroceso ventana a
 * ventana de [DialogNav] (Atrás/tocar fuera/CANCELAR/CERRAR/× vuelven
 * una ventana; reabrir el padre repinta su contenido Compose).
 */
private class PropietarioDialogoCompose :
    LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val registro = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registro
    override val viewModelStore: ViewModelStore = ViewModelStore()
    private val controladorEstado = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = controladorEstado.savedStateRegistry

    init {
        controladorEstado.performRestore(null)
        registro.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun resumir() {
        if (registro.currentState == Lifecycle.State.CREATED) {
            registro.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        if (registro.currentState == Lifecycle.State.STARTED) {
            registro.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    /** Al cerrarse vuelve a CREATED (no DESTROYED): DialogNav puede reabrirlo. */
    fun pausar() {
        if (registro.currentState == Lifecycle.State.RESUMED) {
            registro.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (registro.currentState == Lifecycle.State.STARTED) {
            registro.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }
}

/**
 * Muestra un diálogo Compose con la ventana y la navegación de siempre.
 * El contenido recibe `atras` (retroceder una ventana, para
 * CANCELAR/CERRAR/×) y `cerrar` (dismiss directo, para las acciones).
 * Devuelve null si la ventana no pudo mostrarse (segundo plano/token),
 * igual que `showDialogWindow` devolvía false.
 */
fun mostrarDialogoCompose(
    activity: Activity,
    cancelable: Boolean = true,
    canceledOnTouchOutside: Boolean = true,
    alturaFraccion: Float? = null,
    // Ventana transitoria (preparación/error que se sustituye por la
    // ventana real): al cerrarse sale de la pila de DialogNav para
    // que retroceder desde la ventana real no la reabra terminada.
    noVolver: Boolean = false,
    alCerrar: (() -> Unit)? = null,
    contenido: @Composable (atras: () -> Unit, cerrar: () -> Unit) -> Unit
): Dialog? {
    if (activity.isFinishing || activity.isDestroyed) return null
    val dialog = Dialog(activity)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setCancelable(cancelable)
    dialog.setCanceledOnTouchOutside(canceledOnTouchOutside)
    val propietario = PropietarioDialogoCompose()
    val vista = ComposeView(activity)
    vista.setViewCompositionStrategy(
        ViewCompositionStrategy.DisposeOnDetachedFromWindow
    )
    vista.setViewTreeLifecycleOwner(propietario)
    vista.setViewTreeViewModelStoreOwner(propietario)
    vista.setViewTreeSavedStateRegistryOwner(propietario)
    vista.setContent {
        AppTypographyScope {
            MiuixAppTheme {
                contenido(
                    { DialogNav.atras(activity, dialog) },
                    { dialog.dismiss() }
                )
            }
        }
    }
    dialog.setOnDismissListener {
        if (noVolver) DialogNav.olvidar(activity, dialog)
        propietario.pausar()
        alCerrar?.invoke()
    }
    // DialogNav reabre el diálogo padre con show() sin pasar por este
    // alojamiento: al volver a adjuntarse, el ciclo de vida Compose
    // regresa a RESUMED para que temas/tipografía sigan en tiempo real.
    vista.addOnAttachStateChangeListener(
        object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {
                propietario.resumir()
            }

            override fun onViewDetachedFromWindow(v: android.view.View) {
                propietario.pausar()
            }
        }
    )
    return try {
        dialog.setContentView(vista)
        dialog.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(propietario)
            decor.setViewTreeViewModelStoreOwner(propietario)
            decor.setViewTreeSavedStateRegistryOwner(propietario)
        }
        DialogNav.prepararCompose(activity, dialog)
        dialog.show()
        DialogNav.mostrado(activity, dialog)
        propietario.resumir()
        val window = dialog.window
        if (window != null) {
            window.setBackgroundDrawable(AndroidColor.TRANSPARENT.toDrawable())
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            val params = window.attributes
            params.dimAmount = 0.7f
            params.width =
                (activity.resources.displayMetrics.widthPixels * 0.92f).toInt()
            params.height = if (alturaFraccion != null) {
                (activity.resources.displayMetrics.heightPixels *
                    alturaFraccion).toInt()
            } else {
                WindowManager.LayoutParams.WRAP_CONTENT
            }
            params.gravity = Gravity.CENTER
            window.attributes = params
            StyleConfigStore.aplicarDesenfoqueVentana(window, activity)
        }
        if (dialog.isShowing) dialog else null
    } catch (e: WindowManager.BadTokenException) {
        runCatchingSeguro { dialog.dismiss() }
        null
    } catch (e: IllegalStateException) {
        runCatchingSeguro { dialog.dismiss() }
        null
    }
}

private fun conAlfa(color: Int, alfa: Int): Int =
    (alfa shl 24) or (color and 0x00FFFFFF)

private fun mezclar(desde: Int, hasta: Int, cantidad: Float): Int {
    val a = Color(desde)
    val b = Color(hasta)
    val mezclado = Color(
        red = a.red + (b.red - a.red) * cantidad,
        green = a.green + (b.green - a.green) * cantidad,
        blue = a.blue + (b.blue - a.blue) * cantidad,
        alpha = 1f
    )
    return AndroidColor.argb(
        255,
        (mezclado.red * 255).toInt(),
        (mezclado.green * 255).toInt(),
        (mezclado.blue * 255).toInt()
    )
}

private fun contrasteTexto(fondo: Int): Int =
    if (Color(fondo).luminance() > 0.5f) 0xFF07131B.toInt()
    else AndroidColor.WHITE

/** Un contorno siempre visible, incluso si el color de la opción es oscuro. */
private fun contornoVisible(color: Int): Int =
    (maxOf(AndroidColor.alpha(color), 0xAA) shl 24) or (color and 0x00FFFFFF)

/**
 * Estilo resuelto de una opción de menú: relleno (sólido, degradado o
 * transparente), contorno, radio y texto, con los mismos tokens que
 * pintaban las vistas clásicas.
 */
class EstiloOpcionEnvio(
    val relleno: Color?,
    val degradado: List<Color>?,
    val borde: Color,
    val anchoBordeDp: Float,
    val radioDp: Float,
    val texto: Color,
    val tamanoSp: Float
)

/**
 * Réplica exacta de `PackSendController.option`: estilo por opción
 * «send», modos sólido/degradado/transparente/contorno, radio de
 * control (24 MIUIX / 14 resto) por escala de esquinas y tamaño
 * funcional único.
 */
fun estiloOpcionEnvio(context: Context, color: Int): EstiloOpcionEnvio {
    val style = ThemeManager.optionStyle(context, "send")
    val c1 = if (style.custom) style.color1 else color
    val c2 = if (style.custom) style.color2
    else (color and 0x00FFFFFF) or 0x33000000
    val stroke = if (style.custom) style.stroke else color
    val miuix = ThemeManager.getUiStyle(context) == ThemeManager.STYLE_MIUIX
    val radius = StyleConfigStore.controlRadius(context, if (miuix) 24f else 14f) *
        ThemeManager.cornerScale(context)
    var relleno: Color? = null
    var degradado: List<Color>? = null
    var borde: Int
    var ancho = 1.5f
    val texto: Int
    when (style.mode) {
        ThemeManager.OPTION_SOLID -> {
            relleno = Color(c1)
            borde = stroke
            texto = contrasteTexto(c1)
        }
        ThemeManager.OPTION_GRADIENT -> {
            degradado = listOf(Color(c1), Color(c2))
            borde = stroke
            texto = contrasteTexto(c1)
        }
        ThemeManager.OPTION_TRANSPARENT -> {
            // Fondo transparente pero contorno visible y redondeado: cada
            // opción se distingue como elemento propio en todos los temas.
            borde = contornoVisible(c1)
            texto = c1
        }
        else -> {
            if (miuix) relleno = Color(conAlfa(c1, 0x18))
            borde = contornoVisible(c1)
            ancho = if (miuix) 1f else 1.5f
            texto = c1
        }
    }
    return EstiloOpcionEnvio(
        relleno, degradado, Color(borde), ancho, radius, Color(texto),
        UiText.FUNCTION_SP
    )
}

/** Misma clave de estilo por etiqueta que `MainActivity.optionKeyFor`. */
fun claveOpcionPrincipal(etiqueta: String?): String {
    val text = (etiqueta ?: "").uppercase(Locale.US)
    return when {
        text.contains("ELEGIR VÍDEO") -> "pick"
        text.contains("REPETIR") -> "loop"
        text.contains("GENERAR MP4") -> "export"
        text.contains("GENERAR STICKER") -> "export"
        text.contains("ESCUCHAR AUDIO") -> "play"
        text.contains("VIDEO CON AUDIO") -> "videoaudio"
        text.contains("AÑADIR STICKER") -> "addsticker"
        text.contains("PACK DE IMÁGENES") -> "addimage"
        text.contains("PACK DE VÍDEO") -> "addmotion"
        text.contains("PACK DE MOVIMIENTO") -> "addmotion"
        text.contains("IMAGEN PARA COMPARTIR") -> "shareimage"
        text.contains("MOVIMIENTO PARA COMPARTIR") -> "sharemotion"
        text.contains("ENVIAR PACK") -> "send"
        text.contains("DURACIÓN") -> "duration"
        text.contains("IMÁGENES") -> "modeframe"
        text.contains("FOTOGRAMA") -> "modeframe"
        text.contains("VÍDEO") -> "modevideo"
        text.contains("TEMA") -> "theme"
        else -> "action"
    }
}

/**
 * Réplica exacta de `MainActivity.action`: estilo por clave de opción,
 * color del llamador según rellena/contorno, contorno derivado y modos
 * sólido/degradado/transparente/contorno con los mismos tokens.
 */
fun estiloAccionPrincipal(
    context: Context,
    etiqueta: String,
    rellena: Boolean,
    colorRelleno: Int,
    colorTexto: Int,
    palette: ThemeManager.Palette
): EstiloOpcionEnvio {
    val callerColor = if (rellena) colorRelleno else colorTexto
    val style = ThemeManager.optionStyle(context, claveOpcionPrincipal(etiqueta))
    val c1 = if (style.custom) style.color1 else callerColor
    val c2 = if (style.custom) style.color2
    else mezclar(callerColor, palette.bg, 0.35f)
    val stroke = if (style.custom) style.stroke else callerColor
    val miuix = ThemeManager.getUiStyle(context) == ThemeManager.STYLE_MIUIX
    val radius = StyleConfigStore.controlRadius(context, if (miuix) 24f else 14f) *
        ThemeManager.cornerScale(context)
    val contour = if (style.outline) stroke
    else conAlfa(mezclar(c1, palette.text, 0.35f), 0x66)
    var relleno: Color? = null
    var degradado: List<Color>? = null
    var borde = contour
    var ancho = 1.5f
    val texto: Int
    when (style.mode) {
        ThemeManager.OPTION_SOLID -> {
            relleno = Color(c1)
            texto = contrasteTexto(c1)
        }
        ThemeManager.OPTION_GRADIENT -> {
            degradado = listOf(Color(c1), Color(c2))
            texto = contrasteTexto(c1)
        }
        ThemeManager.OPTION_TRANSPARENT -> {
            texto = c1
        }
        else -> {
            if (miuix) relleno = Color(conAlfa(c1, 0x18))
            borde = stroke
            ancho = if (miuix) 1f else 1.5f
            texto = c1
        }
    }
    return EstiloOpcionEnvio(
        relleno, degradado, Color(borde), ancho, radius, Color(texto),
        UiText.FUNCTION_SP
    )
}

/**
 * Panel de los diálogos de envío: degradado tarjeta→fondo con la
 * opacidad elegida, radio de diálogo y contorno de acento, igual que
 * `PackSendController.panel` (varianteEnvio) y `MainActivity.dialogPanel`
 * (variante principal, con neón y opacidad reforzada).
 */
@Composable
fun PanelEnvio(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    variantePrincipal: Boolean = false,
    rellenoHorizontal: Int = 18,
    rellenoVertical: Int = 16,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    // Tema, tipografía, contorno y estilo en tiempo real.
    val apariencia by AppearanceStore.estado.collectAsState()
    val estilo by StyleConfigStore.estado.collectAsState()
    @Suppress("UNUSED_EXPRESSION")
    apariencia; estilo
    val miuix = ThemeManager.getUiStyle(context) == ThemeManager.STYLE_MIUIX
    val forma = RoundedCornerShape(
        (StyleConfigStore.dialogRadius(context, if (miuix) 30f else 22f) *
            ThemeManager.cornerScale(context)).dp
    )
    val visuales = StyleConfigStore.actual(context)
    val neon = variantePrincipal &&
        (visuales.menus == StyleVisuals.MENU_NEON ||
            visuales.dialogs == StyleVisuals.DIALOG_NEON)
    val colores = if (variantePrincipal) {
        val opacidad = visuales.cardOpacity.coerceIn(30, 255)
        listOf(
            Color(conAlfa(palette.card, minOf(245, opacidad + 20))),
            Color(conAlfa(palette.bg, minOf(245, opacidad + 10)))
        )
    } else {
        listOf(
            Color(StyleConfigStore.conOpacidadTarjeta(context, palette.card)),
            Color(StyleConfigStore.conOpacidadTarjeta(context, palette.bg))
        )
    }
    val borde = if (variantePrincipal) {
        if (neon) Color(palette.accent)
        else Color(conAlfa(mezclar(palette.accent, palette.text, 0.35f), 0x77))
    } else {
        Color(palette.accent)
    }
    Column(
        modifier
            .fillMaxWidth()
            .labRelieveFuturista(forma)
            .clip(forma)
            .background(Brush.linearGradient(colores))
            .labSuperficieFuturista(palette, forma)
            .labBorder(borde, forma, if (neon) 2.dp else 1.dp)
            .padding(
                horizontal = rellenoHorizontal.dp,
                vertical = rellenoVertical.dp
            ),
        content = content
    )
}

/**
 * Título de diálogo de envío (13 sp de base, jerarquía propia), con el
 * mismo icono animado con contorno de la cabecera principal a su
 * izquierda: mismo tamaño, movimiento, colores del tema y contorno en
 * todos los encabezados de menús y submenús.
 */
@Composable
fun TituloEnvio(texto: String, color: Int, tamanoBase: Float = 13f) {
    val palette = rememberLabPalette()
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconoLaboratorioAnimado(palette)
        Text(
            UiText.mayusculas(texto).toString(),
            color = Color(color),
            fontSize = fsp(tamanoBase),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        )
    }
}

/** Texto informativo de diálogo de envío, en mayúsculas de presentación. */
@Composable
fun TextoEnvio(
    texto: String,
    color: Int,
    modifier: Modifier = Modifier,
    tamanoBase: Float = 9f,
    centrado: Boolean = false,
    seleccionable: Boolean = false,
    descripcion: Boolean = false
) {
    val contenido: @Composable () -> Unit = {
        Text(
            UiText.mayusculas(texto).toString(),
            color = Color(color),
            fontSize = if (descripcion) fspDescripcion() else fsp(tamanoBase),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            textAlign = if (centrado) TextAlign.Center else TextAlign.Start,
            modifier = if (centrado) Modifier.fillMaxWidth() else Modifier
        )
    }
    Box(modifier) {
        if (seleccionable) SelectionContainer { contenido() } else contenido()
    }
}

/**
 * Etiqueta de opción con «(PRÓXIMAMENTE, ESPERANDO API)» en rojo y el
 * resto en el color de la opción. Si la API de WhatsApp aparece y la
 * leyenda desaparece de la etiqueta, no queda texto rojo residual.
 */
fun etiquetaConProximamenteRojo(
    etiqueta: String,
    colorBase: Color
): AnnotatedString {
    val texto = UiText.mayusculas(etiqueta).toString()
    val leyenda = "(PRÓXIMAMENTE, ESPERANDO API)"
    val inicio = texto.indexOf(leyenda)
    if (inicio < 0) return AnnotatedString(texto)
    return buildAnnotatedString {
        withStyle(SpanStyle(color = colorBase)) {
            append(texto.substring(0, inicio))
        }
        withStyle(SpanStyle(color = Color(0xFFFF4040))) {
            append(leyenda)
        }
        val resto = texto.substring(inicio + leyenda.length)
        if (resto.isNotEmpty()) {
            withStyle(SpanStyle(color = colorBase)) { append(resto) }
        }
    }
}

/**
 * Botón de opción de los menús de envío con el estilo ya resuelto:
 * altura de control elegida, hasta dos líneas sin cortarse, ripple y
 * contorno global, igual que las opciones clásicas.
 */
@Composable
fun BotonEnvio(
    etiqueta: String,
    estilo: EstiloOpcionEnvio,
    margenSuperiorDp: Int = 6,
    habilitado: Boolean = true,
    alfa: Float = 1f,
    rellenoHorizontal: Int = 12,
    rellenoVertical: Int = 8,
    espaciadoLetras: Boolean = false,
    onClick: () -> Unit
) {
    val context = LocalContext.current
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
    Column {
        if (margenSuperiorDp > 0) Spacer(Modifier.height(margenSuperiorDp.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .alpha(alfa)
                .heightIn(
                    min = StyleConfigStore.controlHeightBaseDp(context, 46).dp
                )
                .labRelieveFuturista(forma)
                .clip(forma)
                .then(fondo)
                .labSuperficieFuturista(rememberLabPalette(), forma)
                .labBorder(estilo.borde, forma, estilo.anchoBordeDp.dp)
                .clickable(
                    interactionSource = interaccion,
                    indication = ripple(
                        color = estilo.texto.copy(alpha = 0.2f)
                    ),
                    enabled = habilitado,
                    onClick = onClick
                )
                .padding(
                    horizontal = rellenoHorizontal.dp,
                    vertical = rellenoVertical.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                etiquetaConProximamenteRojo(etiqueta, estilo.texto),
                color = estilo.texto,
                fontSize = fspFuncion(),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = if (espaciadoLetras) fsp(1.2f) else fsp(0f),
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

/**
 * Menús de envío que pinta Compose para la pantalla principal Java:
 * el «Preparando» cancelable y el menú resultado «Sticker con audio».
 * La lógica (caché, pares, ZIP, acciones) sigue en MainActivity; aquí
 * solo se pinta con los mismos textos, orden, colores y márgenes.
 */
object MenuEnvioCompose {

    /** Una opción del menú resultado, tal como la construía MainActivity. */
    class OpcionMenu(
        @JvmField val etiqueta: String,
        @JvmField val rellena: Boolean,
        @JvmField val colorRelleno: Int,
        @JvmField val colorTexto: Int,
        @JvmField val margenSuperiorDp: Int,
        @JvmField val accion: Runnable
    ) {
        @JvmField var habilitada: Boolean = true
        @JvmField var alfa: Float = 1f
        /** Etiqueta viva (p. ej. REPRODUCIR/DETENER AUDIO). */
        @JvmField var etiquetaDinamica: Supplier<String>? = null
        /** Cerrar el menú antes de la acción, como hacía cada botón. */
        @JvmField var cerrarAntes: Boolean = true
    }

    /** Diálogo «preparando» inmediato y cancelable del menú con audio. */
    @JvmStatic
    fun mostrarPreparando(
        activity: Activity,
        texto: Supplier<String>,
        alCerrar: Runnable?
    ): Dialog? = mostrarDialogoCompose(
        activity,
        // Transitorio: al abrir el menú resultado sale de la pila de
        // DialogNav; sin esto, CERRAR en el menú resucitaba este
        // «preparando» ya terminado como ventana padre.
        noVolver = true,
        alCerrar = { alCerrar?.run() }
    ) { atras, _ ->
        val palette = rememberLabPalette()
        // El mensaje puede cambiar en vivo (reenviar último sticker pasa
        // de «Preparando el último sticker…» a preparar el menú).
        var mensaje by remember { mutableStateOf(texto.get()) }
        LaunchedEffect(texto) {
            while (true) {
                kotlinx.coroutines.delay(300)
                mensaje = texto.get()
            }
        }
        PanelEnvio(
            palette,
            variantePrincipal = true,
            rellenoHorizontal = 20,
            rellenoVertical = 18
        ) {
            TituloEnvio("MENÚ DE ENVÍO", palette.accent)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                LabSpinner(
                    palette,
                    color = Color(palette.accent),
                    modifier = Modifier.size(44.dp)
                )
            }
            TextoEnvio(
                mensaje,
                palette.text,
                tamanoBase = 10f,
                centrado = true,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
            )
            BotonEnvio(
                "CANCELAR",
                estiloAccionPrincipal(
                    LocalContext.current, "CANCELAR", false,
                    palette.stroke, palette.text, palette
                ),
                margenSuperiorDp = 10,
                rellenoHorizontal = 14,
                rellenoVertical = 10,
                espaciadoLetras = true,
                onClick = atras
            )
        }
    }

    /**
     * Menú resultado «Sticker con audio» con scroll propio de altura
     * fija (88 % de la pantalla): el gesto desplaza el contenido del
     * menú, nunca la interfaz principal de fondo.
     */
    @JvmStatic
    fun mostrarMenuResultado(
        activity: Activity,
        pack: StickerPackBuilder.Pack,
        titulo: String,
        previewFile: File?,
        info: String,
        opciones: List<OpcionMenu>,
        alCerrar: Runnable?
    ): Dialog? {
        val dialog = mostrarDialogoCompose(
            activity,
            alturaFraccion = 0.88f,
            alCerrar = { alCerrar?.run() }
        ) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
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
                    .height(altoPantalla * 0.88f)
                    .verticalScroll(rememberScrollState())
            ) {
                PanelEnvio(
                    palette,
                    variantePrincipal = true,
                    rellenoHorizontal = 20,
                    rellenoVertical = 18
                ) {
                    TituloEnvio(titulo, palette.amber)
                    // Vista previa animada del primer sticker, 170 dp.
                    val formaPreview = RoundedCornerShape(
                        (14f * ThemeManager.cornerScale(context)).dp
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .size(170.dp)
                                .clip(formaPreview)
                                .background(
                                    Color(
                                        conAlfa(
                                            palette.card,
                                            StyleConfigStore.actual(context)
                                                .cardOpacity.coerceIn(30, 255)
                                        )
                                    )
                                )
                                .labBorder(
                                    Color(palette.stroke),
                                    formaPreview,
                                    1.dp
                                )
                        ) {
                            StickerImageCompose(
                                file = previewFile,
                                animate = true,
                                sizeDp = 170,
                                async = true,
                                modifier = Modifier.size(170.dp)
                            )
                        }
                    }
                    TextoEnvio(
                        info,
                        palette.muted,
                        tamanoBase = 9f,
                        modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                    )
                    for (opcion in opciones) {
                        // La etiqueta viva se refresca tras cada pulsación
                        // (REPRODUCIR STICKER + AUDIO ⇄ DETENER AUDIO).
                        var etiqueta by remember(opcion) {
                            mutableStateOf(
                                opcion.etiquetaDinamica?.get() ?: opcion.etiqueta
                            )
                        }
                        // La etiqueta viva también cambia sola (fin del
                        // audio): se refresca mientras el menú está abierto.
                        if (opcion.etiquetaDinamica != null) {
                            LaunchedEffect(opcion) {
                                while (true) {
                                    kotlinx.coroutines.delay(500)
                                    etiqueta = opcion.etiquetaDinamica
                                        ?.get() ?: opcion.etiqueta
                                }
                            }
                        }
                        if (opcion.etiqueta == "__RESUMEN_PACK__") {
                            Spacer(Modifier.height(opcion.margenSuperiorDp.dp))
                            PackSummaryCompose(pack, palette)
                        } else {
                            BotonEnvio(
                                etiqueta,
                                estiloAccionPrincipal(
                                    context, opcion.etiqueta, opcion.rellena,
                                    opcion.colorRelleno, opcion.colorTexto,
                                    palette
                                ),
                                margenSuperiorDp = opcion.margenSuperiorDp,
                                habilitado = opcion.habilitada,
                                alfa = opcion.alfa,
                                rellenoHorizontal = 14,
                                rellenoVertical = 10,
                                espaciadoLetras = true,
                                onClick = {
                                    if (opcion.etiqueta == "CERRAR") {
                                        atras()
                                    } else {
                                        if (opcion.cerrarAntes) cerrar()
                                        opcion.accion.run()
                                        etiqueta = opcion.etiquetaDinamica
                                            ?.get() ?: opcion.etiqueta
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        return dialog
    }
}
