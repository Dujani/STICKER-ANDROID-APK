/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Centro único INFORMACIÓN → DIAGNÓSTICO DEL SISTEMA.
 *
 * Diseño de rectángulos con contorno en todo el apartado, como
 * COLORES/FONDOS/CONTORNOS/GRADIENTES/EFECTOS de Temas: cada menú,
 * submenú, opción y descripción —un párrafo o varios del mismo tema—
 * lleva su propio contorno, respetando tema y contornos
 * personalizados. Sin números en las opciones principales y con el
 * título principal de cada apartado centrado.
 *
 * Historial: filtros persistentes (por defecto TODAS y TODOS) y
 * borrado automático solo cuando el informe ya se envió; lo no
 * enviado permanece. Prueba de conexión automática, sin botón.
 * Sin botones de diagnóstico: el diagnóstico es automático
 * COMPLETO cada hora (y al abrir esta pantalla), se ve completo
 * en la interfaz y solo se avisa de que ya se realizó, con hora
 * y resultado.
 * Envío de informe manual como hasta ahora.
 */
class DiagnosticoActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        VigilanteActualizacionGlobal.alReanudar(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme() {
                    CabinaShell("DIAGNÓSTICO") {
                        CentroDiagnostico(onBack = { finish() })
                    }
                }
            }
        }
    }
}

private val SUBSECCIONES = listOf(
    "ESTADO GENERAL",
    "DIAGNÓSTICO AUTOMÁTICO",
    "VULNERABILIDADES",
    "INTEGRIDAD",
    "EVENTOS DE SEGURIDAD",
    "HISTORIAL DE INFORMES",
    "CONFIGURACIÓN",
    // BÓVEDA CRIPTOGRÁFICA oculta en la interfaz pública (no
    // eliminada): su comprobación sigue ejecutándose y cualquier
    // error se informa automáticamente.
    "PRUEBA DE CONEXIÓN",
    "ENVÍO DE INFORME MANUAL"
)

/**
 * Estado visual de un rectángulo del diagnóstico. El color fijo va
 * SOLO en el contorno (no en el texto), con los mismos tonos del
 * resumen CORRECTO/AVISO/ERROR/PENDIENTE, sea cual sea el tema:
 * el tema y los contornos personalizados siguen mandando en
 * superficie, redondeo, grosor e intensidad, pero no cambian el
 * color de estado del contorno.
 */
internal enum class EstadoContorno { CORRECTO, AVISO, ERROR, PENDIENTE }

internal object ColoresEstadoDiagnostico {
    val CORRECTO = Color(0xFF34D399)
    val AVISO = Color(0xFFFBBF24)
    val ERROR = Color(0xFFF87171)
    val PENDIENTE = Color(0xFF94A3B8)

    fun de(estado: EstadoContorno): Color = when (estado) {
        EstadoContorno.CORRECTO -> CORRECTO
        EstadoContorno.AVISO -> AVISO
        EstadoContorno.ERROR -> ERROR
        EstadoContorno.PENDIENTE -> PENDIENTE
    }
}

/** Apartado -> contorno. Sin ejecutar / no verificable = gris. */
internal fun estadoContornoDe(estado: EstadoApartado?): EstadoContorno =
    when (estado) {
        EstadoApartado.CORRECTO -> EstadoContorno.CORRECTO
        EstadoApartado.ADVERTENCIA -> EstadoContorno.AVISO
        EstadoApartado.ERROR -> EstadoContorno.ERROR
        else -> EstadoContorno.PENDIENTE
    }

/** Peor estado de una lista; vacía = pendiente (aún sin ejecutar). */
internal fun peorEstadoContorno(
    estados: List<EstadoContorno>
): EstadoContorno = when {
    estados.isEmpty() -> EstadoContorno.PENDIENTE
    EstadoContorno.ERROR in estados -> EstadoContorno.ERROR
    EstadoContorno.AVISO in estados -> EstadoContorno.AVISO
    EstadoContorno.PENDIENTE in estados -> EstadoContorno.PENDIENTE
    else -> EstadoContorno.CORRECTO
}

/**
 * Evento -> contorno por gravedad. Un evento RESUELTO lleva el
 * color de su estado vigente reconciliado: correcto (verde), no
 * el de la gravedad que tuvo cuando estaba abierto.
 */
internal fun estadoContornoDeEvento(
    gravedad: GravedadDiagnostico,
    estadoEvento: String
): EstadoContorno = if (estadoEvento == "RESUELTO") {
    EstadoContorno.CORRECTO
} else when (gravedad) {
    GravedadDiagnostico.CRITICO, GravedadDiagnostico.ALTO ->
        EstadoContorno.ERROR
    GravedadDiagnostico.MEDIO, GravedadDiagnostico.BAJO ->
        EstadoContorno.AVISO
    GravedadDiagnostico.INFORMATIVO -> EstadoContorno.PENDIENTE
}

/** Lista de eventos: sin eventos = correcto; si no, el peor. */
internal fun estadoContornoDeEventos(
    eventos: List<EventoDiagnostico>
): EstadoContorno = if (eventos.isEmpty()) {
    EstadoContorno.CORRECTO
} else {
    peorEstadoContorno(
        eventos.map { estadoContornoDeEvento(it.gravedad, it.estadoEvento) }
    )
}

/**
 * Prueba anterior guardada -> contorno de su estado VIGENTE
 * reconciliado: HISTÓRICO · RESUELTO con el estado actual
 * correcto = verde; HISTÓRICO sin resolver lleva el color del
 * apartado actual relacionado (o gris si no se conoce).
 */
internal fun estadoContornoPruebaAnterior(
    estadoGuardado: String,
    estadoActual: EstadoApartado?
): EstadoContorno {
    val texto = estadoGuardado.uppercase(Locale.getDefault())
    return when {
        "RESUELTO" in texto ->
            estadoActual?.let { estadoContornoDe(it) }
                ?: EstadoContorno.CORRECTO
        texto == "CORRECTO" -> EstadoContorno.CORRECTO
        "ERROR" in texto -> EstadoContorno.ERROR
        "ADVERTENCIA" in texto || "AVISO" in texto ->
            EstadoContorno.AVISO
        "HISTÓRICO" in texto || "HISTORICO" in texto ->
            estadoActual?.let { estadoContornoDe(it) }
                ?: EstadoContorno.PENDIENTE
        else -> EstadoContorno.PENDIENTE
    }
}

/** Autoprueba de validación autónoma -> contorno según su texto real. */
internal fun estadoContornoAutoprueba(texto: String?): EstadoContorno =
    when {
        texto == null -> EstadoContorno.PENDIENTE
        "RECHAZADO" in texto || "File Guard: ERROR" in texto ->
            EstadoContorno.ERROR
        "Sin validaciones registradas" in texto ->
            EstadoContorno.PENDIENTE
        "File Guard: CORRECTO" in texto -> EstadoContorno.CORRECTO
        else -> EstadoContorno.PENDIENTE
    }

/**
 * Configuración de informes -> contorno: activada = verde,
 * desactivada o reconfigurando = amarillo, fallo = rojo.
 */
internal fun estadoContornoConfiguracion(
    configurado: Boolean,
    ultimoEstado: String
): EstadoContorno = when {
    ultimoEstado.contains("FALLO", true) -> EstadoContorno.ERROR
    !configurado -> EstadoContorno.AVISO
    ultimoEstado.contains("RECONFIGURANDO", true) ||
        ultimoEstado.contains("REINTENTO", true) ->
        EstadoContorno.AVISO
    else -> EstadoContorno.CORRECTO
}

/** Cola de informes -> contorno: vacía con envío = verde. */
internal fun estadoContornoCola(
    colaTexto: String,
    ultimoEnvioMs: Long
): EstadoContorno {
    val fallidos = Regex("(\\d+) fallido")
        .find(colaTexto)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    return when {
        fallidos > 0 -> EstadoContorno.ERROR
        colaTexto.startsWith("Cola vacía") ->
            if (ultimoEnvioMs > 0) EstadoContorno.CORRECTO
            else EstadoContorno.PENDIENTE
        colaTexto.isBlank() -> EstadoContorno.PENDIENTE
        else -> EstadoContorno.AVISO
    }
}

/** Línea del historial de envíos -> contorno según su resultado. */
internal fun estadoContornoLineaEnvio(linea: String): EstadoContorno =
    when {
        linea.contains("FALLO", true) ||
            linea.contains("ERROR", true) ||
            linea.contains("RECHAZADO", true) ->
            EstadoContorno.ERROR
        linea.contains("REINTENTO", true) ||
            linea.contains("RECONFIGURANDO", true) ||
            linea.contains("PENDIENTE", true) ->
            EstadoContorno.AVISO
        else -> EstadoContorno.CORRECTO
    }

/** Mensaje de estado de la configuración -> contorno. */
internal fun estadoContornoMensaje(texto: String): EstadoContorno = when {
    texto.contains("NO enviada", true) ||
        texto.contains("no se pudo", true) ||
        texto.contains("error", true) -> EstadoContorno.ERROR
    texto.contains("confirmada", true) ||
        texto.contains("copiado", true) ||
        texto.contains("elegido", true) -> EstadoContorno.CORRECTO
    texto.contains("detectando", true) ||
        texto.contains("reconfigurando", true) ||
        texto.contains("aún no", true) -> EstadoContorno.AVISO
    else -> EstadoContorno.PENDIENTE
}

private fun fechaTexto(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ms))

/**
 * Rectángulo con contorno del diagnóstico, con el mismo lenguaje que
 * las tarjetas de Temas: superficie y opacidad de la personalización,
 * degradado tenue en el color de la sección, redondeo elegido y
 * contorno global (labBorder respeta los contornos personalizados).
 */
@Composable
internal fun RectanguloDiagnostico(
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    accent: Color = Color(palette.accent),
    estado: EstadoContorno? = null,
    colorContornoFijo: Color? = null,
    destacado: Boolean = false,
    rellenoHorizontal: androidx.compose.ui.unit.Dp = 12.dp,
    rellenoVertical: androidx.compose.ui.unit.Dp = 10.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(
        (16f * ThemeManager.cornerScale(context)).dp
    )
    val superficie = Color(StyleConfigStore.surfaceColor(context, palette))
    // Con estado, el contorno lleva su color fijo a plena opacidad
    // (labBorder aplica grosor e intensidad personalizados); sin
    // estado se conserva el acento del tema atenuado de siempre.
    val colorContorno = colorContornoFijo
        ?: estado?.let { ColoresEstadoDiagnostico.de(it) }
    val tinte = colorContorno ?: accent
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(superficie, tinte, if (destacado) 0.22f else 0.05f)
                            .copy(alpha = superficie.alpha),
                        superficie
                    )
                )
            )
            .labBorder(colorContorno ?: accent.copy(alpha = 0.45f), shape)
            .then(
                if (onClick != null) Modifier.clickable { onClick() }
                else Modifier
            )
            .padding(
                horizontal = rellenoHorizontal,
                vertical = rellenoVertical
            ),
        content = content
    )
}

/** Filas de tres columnas uniformes para los filtros (lógica pura). */
internal fun <T> filasDeTres(opciones: List<T>): List<List<T>> =
    opciones.chunked(3)

/** Filas de N columnas uniformes (lógica pura, probable en JVM). */
internal fun <T> filasDe(columnas: Int, elementos: List<T>): List<List<T>> =
    elementos.chunked(columnas.coerceAtLeast(1))

/**
 * Rejilla de celdas con el mismo diseño que SUBSECCIONES: contornos y
 * tamaño de celda uniformes, texto completo sin recortes (envuelve) y
 * la última fila incompleta conservando el ancho de columna.
 */
@Composable
internal fun <T> RejillaDiagnostico(
    columnas: Int,
    elementos: List<T>,
    celda: @Composable (T, Modifier) -> Unit
) {
    filasDe(columnas, elementos).forEachIndexed { fila, grupo ->
        if (fila > 0) Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            grupo.forEach { elemento ->
                celda(elemento, Modifier.weight(1f).fillMaxHeight())
            }
            repeat(columnas - grupo.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Celda de texto centrada, mismo diseño que las de SUBSECCIONES. */
@Composable
internal fun CeldaTextoDiagnostico(
    palette: ThemeManager.Palette,
    texto: String,
    modifier: Modifier = Modifier,
    estado: EstadoContorno? = null,
    tamano: Float = 8.5f,
    onClick: (() -> Unit)? = null
) {
    RectanguloDiagnostico(
        palette, modifier = modifier, estado = estado,
        rellenoHorizontal = 6.dp, rellenoVertical = 8.dp,
        onClick = onClick
    ) {
        Text(
            texto,
            color = Color(palette.text),
            fontSize = fsp(tamano),
            lineHeight = fsp(tamano * 1.45f),
            fontWeight = pesoGlobal(),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Tipo de hallazgo -> color de contorno conforme a su gravedad. */
internal fun colorTipo(tipo: TipoHallazgo): Color =
    ColoresEstadoDiagnostico.de(
        when (tipo) {
            TipoHallazgo.VULNERABILIDAD_CONFIRMADA,
            TipoHallazgo.ERROR_OPERATIVO -> EstadoContorno.ERROR
            TipoHallazgo.SOSPECHA, TipoHallazgo.ANOMALIA ->
                EstadoContorno.AVISO
            TipoHallazgo.INFORMATIVO -> EstadoContorno.PENDIENTE
        }
    )

private data class OpcionFiltro(
    val etiqueta: String,
    val seleccionada: Boolean,
    val color: Color,
    val alTocar: () -> Unit
)

/**
 * Filtros en rejilla de 3 columnas de igual ancho dentro del contorno:
 * todas las opciones visibles a la vez (INFORMATIVO, ANOMALÍA y
 * VULNERABILIDAD CONFIRMADA completas), sin fila con scroll que se
 * salga ni se corte por la derecha. La última fila incompleta conserva
 * el ancho de columna.
 */
@Composable
private fun RejillaFiltros(
    palette: ThemeManager.Palette,
    opciones: List<OpcionFiltro>
) {
    // Mismo diseño, contornos y tamaño que las celdas de
    // SUBSECCIONES. El contorno lleva el color de la gravedad
    // siempre; la seleccionada se distingue con el contorno a plena
    // opacidad, relleno teñido y texto en ese color, y las demás
    // con el contorno atenuado y texto apagado.
    RejillaDiagnostico(3, opciones) { opcion, modifier ->
        RectanguloDiagnostico(
            palette,
            modifier = modifier,
            colorContornoFijo = if (opcion.seleccionada) {
                opcion.color
            } else {
                opcion.color.copy(alpha = 0.45f)
            },
            destacado = opcion.seleccionada,
            rellenoHorizontal = 6.dp,
            rellenoVertical = 8.dp,
            onClick = { opcion.alTocar() }
        ) {
            Text(
                opcion.etiqueta,
                color = if (opcion.seleccionada) {
                    opcion.color
                } else {
                    Color(palette.muted)
                },
                fontSize = fsp(8.5f),
                lineHeight = fsp(12.5f),
                fontWeight = pesoGlobal(),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Descripción (uno o varios párrafos del mismo tema) en su rectángulo. */
@Composable
internal fun TextoRectangulo(
    palette: ThemeManager.Palette,
    texto: String,
    color: Color = Color(palette.muted),
    tamano: Float = 9f,
    accent: Color = Color(palette.accent),
    centrado: Boolean = false,
    negrita: Boolean = false,
    justificado: Boolean = false,
    estado: EstadoContorno? = null
) {
    RectanguloDiagnostico(palette, accent = accent, estado = estado) {
        Text(
            texto,
            color = color,
            fontSize = fsp(tamano),
            lineHeight = fsp(tamano * 1.5f),
            fontWeight = if (negrita) pesoGlobal() else null,
            textAlign = when {
                centrado -> TextAlign.Center
                justificado -> TextAlign.Justify
                else -> null
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Título uniforme del diagnóstico: mismo tamaño que los títulos de
 * sección (12), centrado y fuera de cualquier contorno. */
@Composable
internal fun TituloDiagnostico(
    palette: ThemeManager.Palette,
    texto: String,
    color: Color = Color(palette.accent)
) {
    Text(
        texto,
        color = color,
        fontSize = fsp(12f),
        lineHeight = fsp(18f),
        fontFamily = appFontFamily(),
        fontWeight = pesoGlobal(),
        letterSpacing = fsp(2f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CentroDiagnostico(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = rememberLabPalette()
    val scope = rememberCoroutineScope()
    val listaEstado = rememberLazyListState()

    var resultados by remember { mutableStateOf<List<ResultadoApartado>>(emptyList()) }
    var eventos by remember { mutableStateOf<List<EventoDiagnostico>>(emptyList()) }
    var pruebasAnteriores by remember {
        mutableStateOf<List<DiagnosticoStore.Prueba>>(emptyList())
    }
    var ejecutando by remember { mutableStateOf(false) }
    var progreso by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var ultima by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var trabajo by remember { mutableStateOf<Job?>(null) }

    // Filtros persistentes: por defecto TODAS y TODOS; la elección se
    // guarda y se restaura al volver a abrir el diagnóstico.
    var filtroGravedad by remember {
        mutableStateOf(
            AlmacenDiagnostico.leerFiltrosHistorial(context).first
        )
    }
    var filtroTipo by remember {
        mutableStateOf(
            AlmacenDiagnostico.leerFiltrosHistorial(context).second
        )
    }
    var busqueda by remember { mutableStateOf("") }
    var pagina by remember { mutableIntStateOf(0) }
    var eventoAbierto by remember { mutableStateOf<String?>(null) }
    var tecnicoAbierto by remember { mutableStateOf<String?>(null) }
    var apartadoAbierto by remember { mutableStateOf<String?>(null) }
    var conexionTexto by remember { mutableStateOf<String?>(null) }
    var conexionOk by remember { mutableStateOf<Boolean?>(null) }
    var probandoConexion by remember { mutableStateOf(true) }
    var avisoManual by remember { mutableStateOf<String?>(null) }
    var autopruebaTexto by remember { mutableStateOf<String?>(null) }

    // Sin botones: siempre diagnóstico automático COMPLETO.
    suspend fun ejecutar() {
        ejecutando = true
        error = null
        progreso = "Preparando…"
        try {
            val nuevos = MotorDiagnostico.ejecutar(context, completo = true) { hechos, total, nombre ->
                progreso = "$hechos/$total · $nombre"
            }
            resultados = nuevos
            val fusionados = withContext(Dispatchers.IO) {
                val previos = AlmacenDiagnostico.leerEventos(context)
                // Todo estado no correcto genera informe automático,
                // también ADVERTENCIA y PENDIENTE sin evento propio.
                val detectados =
                    MotorDiagnostico.eventosDeResultados(context, nuevos)
                val fusion = LogicaHistorialDiagnostico.reconciliar(
                    LogicaHistorialDiagnostico.fusionar(
                        previos, detectados, System.currentTimeMillis()
                    ),
                    nuevos, detectados
                )
                AlmacenDiagnostico.guardarEventos(context, fusion)
                // Cada fallo/vulnerabilidad nuevo o que empeora se
                // informa automáticamente, sin repetir lo ya informado.
                LogicaHistorialDiagnostico.eventosParaInformar(
                    previos, detectados
                ).forEach { ColaInformes.encolarEvento(context, it) }
                AlmacenDiagnostico.guardarUltimaEjecucion(
                    context, "automático completo",
                    System.currentTimeMillis()
                )
                // Resumen del informe de diagnóstico: también llega al
                // bot, solo cuando su contenido cambia.
                InformesApp.resumenDiagnostico(
                    context, nuevos, "automático completo"
                )
                AlmacenDiagnostico.leerEventos(context)
            }
            eventos = fusionados
            pruebasAnteriores = DiagnosticoStore.reconciliar(
                pruebasAnteriores, nuevos
            )
            ultima = AlmacenDiagnostico.ultimaEjecucion(context)
            pagina = 0
        } catch (e: CancellationException) {
            progreso = "Diagnóstico automático interrumpido."
            throw e
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            error = "No se pudo completar el diagnóstico: " +
                (t.message ?: t.javaClass.simpleName)
        } finally {
            ejecutando = false
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            eventos = AlmacenDiagnostico.leerEventos(context)
            ultima = AlmacenDiagnostico.ultimaEjecucion(context)
        }
        pruebasAnteriores = DiagnosticoStore.leer(context)
        trabajo = scope.launch { ejecutar() }
    }

    // Bóveda oculta: se comprueba igual y, si hay error, se informa
    // automáticamente sin mostrar la opción.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val problemas = SupervisorSeguridad.verificar(context)
            if (problemas.isNotEmpty()) {
                SupervisorSeguridad.alertar(
                    context, "BOVEDA", problemas.joinToString("; ")
                )
            }
        }
    }

    // Prueba de conexión automática al abrir el diagnóstico, sin botón.
    // Si falla, el aviso queda encolado para enviarse en cuanto sea
    // posible y se refleja aquí y en el historial.
    LaunchedEffect(Unit) {
        val resultado = withContext(Dispatchers.IO) {
            PruebaConexionAutomatica.verificar(context, forzar = true)
        }
        conexionOk = resultado.ok
        conexionTexto = resultado.detalle + if (!resultado.ok) {
            " El aviso se enviará automáticamente en cuanto haya " +
                "conexión y la interfaz principal mostrará el diálogo " +
                "de aviso."
        } else ""
        probandoConexion = false
        withContext(Dispatchers.IO) {
            eventos = AlmacenDiagnostico.leerEventos(context)
        }
    }

    val correctos = resultados.count { it.estado == EstadoApartado.CORRECTO }
    val advertencias = resultados.count { it.estado == EstadoApartado.ADVERTENCIA }
    val errores = resultados.count { it.estado == EstadoApartado.ERROR }
    val pendientes = resultados.count {
        it.estado == EstadoApartado.PENDIENTE ||
            it.estado == EstadoApartado.NO_VERIFICABLE
    }
    // Solo abiertos: lo resuelto es historial, no vulnerabilidad vigente.
    val vulnerabilidades = eventos.filter {
        it.estadoEvento != "RESUELTO" &&
            (it.tipo == TipoHallazgo.VULNERABILIDAD_CONFIRMADA ||
                it.tipo == TipoHallazgo.SOSPECHA)
    }
    val eventosSeguridad = eventos.filter {
        it.estadoEvento != "RESUELTO" && it.apartado?.seguridad == true
    }
    // Historial visible: lo ya enviado sale automáticamente; lo no
    // enviado permanece siempre.
    val eventosHistorial = eventos.filter { it.enviadoMs == 0L }
    val filtrados = LogicaHistorialDiagnostico.filtrar(
        eventosHistorial, filtroGravedad, filtroTipo, busqueda = busqueda
    )
    val paginaDatos = LogicaHistorialDiagnostico.paginar(filtrados, pagina, 10)

    // Estados de contorno de cada sección (color fijo solo en el
    // contorno de cada rectángulo, según su estado real).
    val estadoGeneral = when {
        error != null -> EstadoContorno.ERROR
        resultados.isEmpty() -> EstadoContorno.PENDIENTE
        else -> peorEstadoContorno(
            resultados.map { estadoContornoDe(it.estado) }
        )
    }
    fun estadoDeApartados(ids: List<String>): EstadoContorno =
        peorEstadoContorno(
            ids.map { id ->
                estadoContornoDe(
                    resultados.firstOrNull { it.apartadoId == id }?.estado
                )
            }
        )
    val estadoIntegridad = estadoDeApartados(
        listOf(
            "integridad-app", "integridad-archivos",
            "componentes", "modificaciones"
        )
    )
    val estadoVulnerabilidades = estadoContornoDeEventos(vulnerabilidades)
    val estadoEventosSeguridad = estadoContornoDeEventos(eventosSeguridad)
    val estadoHistorial = estadoContornoDeEventos(eventosHistorial)
    val configInformes = remember(eventos, resultados) {
        AlmacenTelegram.leer(context)
    }
    val estadoConfiguracion = estadoContornoConfiguracion(
        configInformes.configurado, configInformes.ultimoEstado
    )
    val estadoConexion = when (conexionOk) {
        true -> EstadoContorno.CORRECTO
        false -> EstadoContorno.ERROR
        null -> EstadoContorno.PENDIENTE
    }
    val estadoValidacion = estadoContornoAutoprueba(autopruebaTexto)
    val estadoManual = if (resultados.isEmpty()) {
        EstadoContorno.PENDIENTE
    } else {
        EstadoContorno.CORRECTO
    }
    // Un estado por subsección, en el mismo orden de SUBSECCIONES.
    val estadosSubsecciones = listOf(
        estadoGeneral, estadoGeneral, estadoVulnerabilidades,
        estadoIntegridad, estadoEventosSeguridad, estadoHistorial,
        estadoConfiguracion, estadoConexion, estadoManual
    )

    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        LazyColumn(
            state = listaEstado,
            modifier = Modifier.fillMaxSize().testTag("centroDiagnostico"),
            contentPadding = LabScreenPadding,
            verticalArrangement = Arrangement.spacedBy(LabCardSpacing)
        ) {
            item {
                LabHeader(
                    palette = palette,
                    title = "DIAGNÓSTICO DEL SISTEMA",
                    subtitle = "CENTRO ÚNICO · 24 APARTADOS · ESTADOS REALES",
                    onBack = onBack
                )
            }
            item {
                LabCard(
                    palette, "", "SUBSECCIONES", Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(estadoGeneral)
                ) {
                    // 3 columnas × 3 filas: las 9 subsecciones ocupan
                    // un tercio del alto de la lista anterior, con el
                    // texto completo (envuelve, nunca se recorta) y
                    // el contorno en el color de estado de cada una.
                    filasDeTres(
                        SUBSECCIONES.indices.toList()
                    ).forEachIndexed { fila, indices ->
                        if (fila > 0) Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement =
                                Arrangement.spacedBy(6.dp)
                        ) {
                            indices.forEach { indice ->
                                RectanguloDiagnostico(
                                    palette,
                                    modifier = Modifier.weight(1f)
                                        .fillMaxHeight(),
                                    estado = estadosSubsecciones[indice],
                                    rellenoHorizontal = 6.dp,
                                    rellenoVertical = 8.dp,
                                    onClick = {
                                        scope.launch {
                                            listaEstado.animateScrollToItem(indice + 2 + if (indice >= 6) 1 else 0)
                                        }
                                    }
                                ) {
                                    Text(
                                        SUBSECCIONES[indice],
                                        color = Color(palette.text),
                                        fontSize = fsp(8.5f),
                                        fontWeight = pesoGlobal(),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            repeat(3 - indices.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            // Estado general
            item {
                LabCard(
                    palette, "", SUBSECCIONES[0], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(estadoGeneral)
                ) {
                    RectanguloDiagnostico(palette, estado = estadoGeneral) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ResumenCentro("CORRECTO", correctos, ColoresEstadoDiagnostico.CORRECTO)
                            ResumenCentro("AVISO", advertencias, ColoresEstadoDiagnostico.AVISO)
                            ResumenCentro("ERROR", errores, ColoresEstadoDiagnostico.ERROR)
                            ResumenCentro("PENDIENTE", pendientes, ColoresEstadoDiagnostico.PENDIENTE)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    RectanguloDiagnostico(palette, estado = estadoGeneral) {
                        Text(
                            "Versión ${Actualizaciones.versionInstalada(context)} · " +
                                "24 apartados supervisados · " +
                                "${eventosHistorial.size} informe(s) en el " +
                                "historial sin enviar",
                            color = Color(palette.text), fontSize = fsp(9.5f)
                        )
                        Text(
                            ultima?.let {
                                "Última ejecución: ${fechaTexto(it.second)} (${it.first})"
                            } ?: "Sin ejecuciones guardadas",
                            color = Color(palette.muted), fontSize = fsp(8.5f)
                        )
                        Text(
                            "Diagnóstico automático COMPLETO cada hora; " +
                                "cada vulnerabilidad o error detectado en " +
                                "cualquier apartado o sección se envía " +
                                "automáticamente, con anti-duplicados y " +
                                "también en modo OFFLINE.",
                            color = Color(palette.muted), fontSize = fsp(8.5f)
                        )
                    }
                    val porGravedad = GravedadDiagnostico.entries.mapNotNull {
                        gravedad ->
                        val cantidad = eventosHistorial.count {
                            it.gravedad == gravedad
                        }
                        if (cantidad > 0) gravedad to cantidad else null
                    }
                    if (porGravedad.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        RectanguloDiagnostico(
                            palette,
                            estado = peorEstadoContorno(
                                porGravedad.map { (gravedad, _) ->
                                    estadoContornoDeEvento(gravedad, "ABIERTO")
                                }
                            )
                        ) {
                            porGravedad.forEach { (gravedad, cantidad) ->
                                Text(
                                    "${gravedad.etiqueta}: $cantidad",
                                    color = Color(palette.text),
                                    fontSize = fsp(9f)
                                )
                            }
                        }
                    }
                    error?.let {
                        Spacer(Modifier.height(8.dp))
                        TextoRectangulo(
                            palette, it, color = Color(palette.text),
                            tamano = 9f, estado = EstadoContorno.ERROR
                        )
                    }
                }
            }
            // Diagnóstico automático + 24 apartados
            item {
                LabCard(
                    palette, "", SUBSECCIONES[1], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(estadoGeneral)
                ) {
                    TextoRectangulo(
                        palette,
                        "Diagnóstico automático COMPLETO cada hora, sin " +
                            "botones: se realiza solo, también al abrir " +
                            "esta pantalla, y se ve completo aquí abajo " +
                            "en los 24 apartados. Ejecuta binarios, " +
                            "calcula hashes, prueba WebP real y " +
                            "comprueba actualización por red, sin " +
                            "bloquear la interfaz. Todo apartado que " +
                            "detecte vulnerabilidad o error envía su " +
                            "informe automáticamente.",
                        estado = estadoGeneral
                    )
                    Spacer(Modifier.height(10.dp))
                    if (ejecutando) {
                        RectanguloDiagnostico(
                            palette, estado = EstadoContorno.PENDIENTE
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LabSpinner(
                                    palette,
                                    modifier = Modifier.height(18.dp).width(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Realizando el diagnóstico automático " +
                                        "completo… $progreso",
                                    color = Color(palette.text),
                                    fontSize = fsp(9f),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        // Único aviso: ya se realizó, con hora y resultado.
                        val aviso = ultima?.takeIf {
                            it.first.contains("completo")
                        }?.let {
                            "✓ Diagnóstico automático completo ya se " +
                                "realizó · ${fechaTexto(it.second)} · " +
                                "Resultado: $correctos/${resultados.size} " +
                                "correctos · $advertencias aviso(s) · " +
                                "$errores error(es) · " +
                                "$pendientes pendiente(s). Se repite " +
                                "automáticamente cada hora."
                        } ?: progreso.takeIf { it.isNotBlank() }
                            ?: "El diagnóstico automático completo se " +
                                "realiza solo cada hora."
                        TextoRectangulo(
                            palette, aviso, tamano = 9f,
                            estado = estadoGeneral
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    // Los 24 apartados en 3 columnas × 8 filas, celdas
                    // como las de SUBSECCIONES; el detalle del tocado
                    // se abre a lo ancho debajo de la rejilla.
                    RejillaDiagnostico(
                        3, ApartadosDiagnostico.TODOS
                    ) { apartado, modifier ->
                        CeldaApartado(
                            apartado = apartado,
                            resultado = resultados.firstOrNull {
                                it.apartadoId == apartado.id
                            },
                            palette = palette,
                            modifier = modifier,
                            onClick = {
                                apartadoAbierto =
                                    if (apartadoAbierto == apartado.id) null
                                    else apartado.id
                            }
                        )
                    }
                    ApartadosDiagnostico.TODOS.firstOrNull {
                        it.id == apartadoAbierto
                    }?.let { apartado ->
                        Spacer(Modifier.height(8.dp))
                        DetalleApartado(
                            apartado,
                            resultados.firstOrNull {
                                it.apartadoId == apartado.id
                            },
                            palette
                        )
                    }
                }
            }
            // Vulnerabilidades
            item {
                LabCard(
                    palette, "", SUBSECCIONES[2], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(
                        estadoVulnerabilidades
                    )
                ) {
                    if (vulnerabilidades.isEmpty()) {
                        TextoRectangulo(
                            palette,
                            "Sin vulnerabilidades confirmadas ni sospechas " +
                                "con evidencia en el historial. No se " +
                                "declara una vulnerabilidad sin evidencia " +
                                "directa.",
                            color = Color(palette.text), tamano = 9.5f,
                            estado = EstadoContorno.CORRECTO
                        )
                    } else {
                        RejillaDiagnostico(
                            2, vulnerabilidades.take(10)
                        ) { evento, modifier ->
                            TarjetaEvento(
                                evento, palette, modifier = modifier,
                                abierto = eventoAbierto == evento.id,
                                tecnico = tecnicoAbierto == evento.id,
                                onAbrir = {
                                    eventoAbierto =
                                        if (eventoAbierto == evento.id) null else evento.id
                                },
                                onTecnico = {
                                    tecnicoAbierto =
                                        if (tecnicoAbierto == evento.id) null else evento.id
                                }
                            )
                        }
                    }
                }
            }
            // Integridad
            item {
                LabCard(
                    palette, "", SUBSECCIONES[3], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(
                        estadoIntegridad
                    )
                ) {
                    // INTEGRIDAD en 2 columnas × 2 filas.
                    RejillaDiagnostico(
                        2,
                        listOf(
                            "integridad-app", "integridad-archivos",
                            "componentes", "modificaciones"
                        )
                    ) { id, modifier ->
                        CeldaApartado(
                            ApartadosDiagnostico.porId(id)!!,
                            resultados.firstOrNull { it.apartadoId == id },
                            palette,
                            modifier = modifier,
                            onClick = {
                                apartadoAbierto =
                                    if (apartadoAbierto == "int-$id") null else "int-$id"
                            }
                        )
                    }
                    listOf(
                        "integridad-app", "integridad-archivos",
                        "componentes", "modificaciones"
                    ).firstOrNull { apartadoAbierto == "int-$it" }
                        ?.let { id ->
                            Spacer(Modifier.height(8.dp))
                            DetalleApartado(
                                ApartadosDiagnostico.porId(id)!!,
                                resultados.firstOrNull {
                                    it.apartadoId == id
                                },
                                palette
                            )
                        }
                }
            }
            // Eventos de seguridad
            item {
                LabCard(
                    palette, "", SUBSECCIONES[4], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(
                        estadoEventosSeguridad
                    )
                ) {
                    if (eventosSeguridad.isEmpty()) {
                        TextoRectangulo(
                            palette,
                            "Sin eventos de seguridad registrados.",
                            color = Color(palette.text), tamano = 9.5f,
                            estado = EstadoContorno.CORRECTO
                        )
                    } else {
                        RejillaDiagnostico(
                            2, eventosSeguridad.take(10)
                        ) { evento, modifier ->
                            TarjetaEvento(
                                evento, palette, modifier = modifier,
                                abierto = eventoAbierto == "seg-${evento.id}",
                                tecnico = tecnicoAbierto == "seg-${evento.id}",
                                onAbrir = {
                                    val clave = "seg-${evento.id}"
                                    eventoAbierto =
                                        if (eventoAbierto == clave) null else clave
                                },
                                onTecnico = {
                                    val clave = "seg-${evento.id}"
                                    tecnicoAbierto =
                                        if (tecnicoAbierto == clave) null else clave
                                }
                            )
                        }
                    }
                }
            }
            // Historial de informes
            item {
                LabCard(
                    palette, "", SUBSECCIONES[5], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(
                        estadoHistorial
                    )
                ) {
                    TextoRectangulo(
                        palette,
                        "Filtros persistentes (por defecto TODAS y TODOS; " +
                            "tu elección se guarda). El historial se borra " +
                            "automáticamente solo cuando el informe ya se " +
                            "envió; si no se ha enviado, no se borra. " +
                            "Deduplicado por apartado y código.",
                        tamano = 8.5f, estado = estadoHistorial
                    )
                    Spacer(Modifier.height(8.dp))
                    RectanguloDiagnostico(palette, estado = estadoHistorial) {
                        Text(
                            "GRAVEDAD",
                            color = Color(palette.muted), fontSize = fsp(12f),
                            fontWeight = pesoGlobal(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        RejillaFiltros(
                            palette,
                            listOf(
                                OpcionFiltro(
                                    "TODAS", filtroGravedad == null,
                                    Color(palette.accent)
                                ) {
                                    filtroGravedad = null; pagina = 0
                                    AlmacenDiagnostico.guardarFiltrosHistorial(
                                        context, null, filtroTipo
                                    )
                                }
                            ) + GravedadDiagnostico.entries.map { gravedad ->
                                OpcionFiltro(
                                    gravedad.etiqueta,
                                    filtroGravedad == gravedad,
                                    colorGravedad(gravedad, palette)
                                ) {
                                    filtroGravedad = gravedad; pagina = 0
                                    AlmacenDiagnostico.guardarFiltrosHistorial(
                                        context, gravedad, filtroTipo
                                    )
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    RectanguloDiagnostico(palette, estado = estadoHistorial) {
                        Text(
                            "TIPO",
                            color = Color(palette.muted), fontSize = fsp(12f),
                            fontWeight = pesoGlobal(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        RejillaFiltros(
                            palette,
                            listOf(
                                OpcionFiltro(
                                    "TODOS", filtroTipo == null,
                                    Color(palette.accent)
                                ) {
                                    filtroTipo = null; pagina = 0
                                    AlmacenDiagnostico.guardarFiltrosHistorial(
                                        context, filtroGravedad, null
                                    )
                                }
                            ) + TipoHallazgo.entries.map { tipo ->
                                OpcionFiltro(
                                    tipo.etiqueta, filtroTipo == tipo,
                                    colorTipo(tipo)
                                ) {
                                    filtroTipo = tipo; pagina = 0
                                    AlmacenDiagnostico.guardarFiltrosHistorial(
                                        context, filtroGravedad, tipo
                                    )
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    RectanguloDiagnostico(palette, estado = estadoHistorial) {
                        Box(Modifier.fillMaxWidth()) {
                            if (busqueda.isEmpty()) {
                                Text(
                                    "Buscar en el historial…",
                                    color = Color(palette.muted),
                                    fontSize = fsp(9.5f)
                                )
                            }
                            BasicTextField(
                                value = busqueda,
                                onValueChange = { busqueda = it; pagina = 0 },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = Color(palette.text),
                                    fontSize = fsp(9.5f)
                                ),
                                cursorBrush = SolidColor(Color(palette.accent)),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TituloDiagnostico(
                        palette,
                        "INFORMES SIN ENVIAR · PÁGINA " +
                            "${paginaDatos.pagina + 1}/" +
                            "${paginaDatos.totalPaginas}"
                    )
                    Spacer(Modifier.height(8.dp))
                    if (paginaDatos.elementos.isEmpty()) {
                        TextoRectangulo(
                            palette,
                            "Sin informes pendientes con esos filtros. " +
                                "Los ya enviados salieron del historial " +
                                "automáticamente.",
                            color = Color(palette.text), tamano = 9.5f,
                            estado = EstadoContorno.CORRECTO
                        )
                    } else {
                        RejillaDiagnostico(
                            2, paginaDatos.elementos
                        ) { evento, modifier ->
                            TarjetaEvento(
                                evento, palette, modifier = modifier,
                                abierto = eventoAbierto == "his-${evento.id}",
                                tecnico = tecnicoAbierto == "his-${evento.id}",
                                onAbrir = {
                                    val clave = "his-${evento.id}"
                                    eventoAbierto =
                                        if (eventoAbierto == clave) null else clave
                                },
                                onTecnico = {
                                    val clave = "his-${evento.id}"
                                    tecnicoAbierto =
                                        if (tecnicoAbierto == clave) null else clave
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabAction(
                            label = "ANTERIOR",
                            style = LabActionStyle.OUTLINE_MUTED,
                            palette = palette,
                            enabled = paginaDatos.pagina > 0,
                            compact = true,
                            modifier = Modifier.weight(1f),
                            onClick = { pagina = paginaDatos.pagina - 1 }
                        )
                        LabAction(
                            label = "SIGUIENTE",
                            style = LabActionStyle.OUTLINE_MUTED,
                            palette = palette,
                            enabled = paginaDatos.pagina < paginaDatos.totalPaginas - 1,
                            compact = true,
                            modifier = Modifier.weight(1f),
                            onClick = { pagina = paginaDatos.pagina + 1 }
                        )
                    }
                    if (pruebasAnteriores.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        TituloDiagnostico(
                            palette,
                            "PRUEBAS ANTERIORES GUARDADAS · " +
                                "HISTÓRICAS, NO SON EL ESTADO ACTUAL"
                        )
                        Spacer(Modifier.height(8.dp))
                        val celdasPruebas = pruebasAnteriores.map { prueba ->
                            // Contorno del estado VIGENTE reconciliado:
                            // histórico/resuelto con el apartado actual
                            // correcto = verde, no el color antiguo.
                            val textoPrueba = (prueba.clave + " " +
                                prueba.nombre + " " + prueba.detalle)
                                .lowercase(Locale.ROOT)
                            val apartadoActual = when {
                                "socket" in textoPrueba ||
                                    "descifr" in textoPrueba ||
                                    "recibo" in textoPrueba ||
                                    "recepci" in textoPrueba ||
                                    "acuse" in textoPrueba -> "baileys"
                                "temperatura" in textoPrueba ||
                                    "térmic" in textoPrueba ||
                                    "termic" in textoPrueba -> "recursos"
                                "memoria" in textoPrueba -> "memoria"
                                "almacenamiento" in textoPrueba ->
                                    "almacenamiento"
                                else -> null
                            }
                            Triple(
                                "${prueba.nombre}: ${prueba.estado} · " +
                                    prueba.detalle,
                                estadoContornoPruebaAnterior(
                                    prueba.estado,
                                    apartadoActual?.let { id ->
                                        resultados.firstOrNull {
                                            it.apartadoId == id
                                        }?.estado
                                    }
                                ),
                                prueba.clave
                            )
                        }
                        RejillaDiagnostico(2, celdasPruebas) { celda, modifier ->
                            CeldaTextoDiagnostico(
                                palette, celda.first, modifier,
                                estado = celda.second
                            )
                        }
                    }
                }
            }

            // Validación autónoma, File Guard y recuperación
            item {
                LabCard(
                    palette, "", "VALIDACIÓN AUTÓNOMA",
                    Color(palette.accent), centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(
                        estadoValidacion
                    )
                ) {
                    TextoRectangulo(
                        palette,
                        "Cada sticker se valida tras generarse y antes de " +
                            "terminar/enviar (estructura, 512×512, tamaño, " +
                            "animación, centrado y, con audio, duración " +
                            "exacta y sincronía). Si un sticker es " +
                            "rechazado, el error se informa " +
                            "automáticamente. Las etapas de WhatsApp se " +
                            "registran separadas y ninguna se marca sin " +
                            "evidencia. File Guard protege registros, " +
                            "configuración y bases de datos con temporal " +
                            "validado por SHA-256 y reemplazo atómico.",
                        estado = estadoValidacion
                    )
                    // Autoprueba automática, sin botón: se ejecuta sola
                    // al abrir el diagnóstico y si encuentra una falla
                    // se registra el evento, que se envía al bot.
                    LaunchedEffect(Unit) {
                        if (autopruebaTexto == null) {
                                autopruebaTexto = withContext(Dispatchers.IO) {
                                    val carpeta = java.io.File(
                                        context.cacheDir, "diagnostico-tmp"
                                    ).apply { mkdirs() }
                                    val destino = java.io.File(carpeta, "autoprueba.txt")
                                    val r1 = FileGuard.reemplazarAtomico(
                                        destino, "uno".toByteArray()
                                    )
                                    val r2 = FileGuard.reemplazarAtomico(
                                        destino, "dos".toByteArray()
                                    )
                                    val matriz = MatrizLotes.ejecutar(null)
                                    val ultimas = ValidacionAutonoma
                                        .ultimasValidaciones(context, 5)
                                    val texto = buildString {
                                        appendLine(
                                            "File Guard: " +
                                                if (r1.ok && r2.ok) {
                                                    "CORRECTO (atómico + copia anterior)"
                                                } else "ERROR ${r1.detalle} ${r2.detalle}"
                                        )
                                        appendLine(
                                            "Matriz de lotes: ${matriz.size} casos " +
                                                "(1-30 × 5/10/20/30 s); en esta " +
                                                "autoprueba sin generador quedan " +
                                                "NO EJECUTADO, no aprobados."
                                        )
                                        appendLine(
                                            AlmacenEtapas.textoResumen(context)
                                        )
                                        append(
                                            if (ultimas.isEmpty()) {
                                                "Sin validaciones registradas aún."
                                            } else {
                                                "Últimas validaciones:\n" +
                                                    ultimas.joinToString("\n")
                                            }
                                        )
                                    }
                                    // La autoprueba es un informe generado
                                    // en la app: también llega al bot.
                                    InformesApp.informeGenerado(
                                        context,
                                        "Informe de autoprueba local real",
                                        texto
                                    )
                                    if (!r1.ok || !r2.ok) {
                                        AlmacenDiagnostico.registrarEvento(
                                            context,
                                            MotorDiagnostico.evento(
                                                context = context,
                                                apartadoId = "integridad-archivos",
                                                codigo = "FILE_GUARD_AUTOPRUEBA_FALLIDA",
                                                tipo = TipoHallazgo.ERROR_OPERATIVO,
                                                gravedad = GravedadDiagnostico.ALTO,
                                                problema = "File Guard: autoprueba fallida",
                                                descripcion = "${r1.detalle} ${r2.detalle}",
                                                causaProbable = "Fallo de escritura atómica en caché.",
                                                consecuencias = "La protección de archivos podría no aplicar.",
                                                componente = "File Guard",
                                                recomendacion = "Revisa espacio y repite la autoprueba.",
                                                evidencia = texto,
                                                verificaciones = "Autoprueba local real ejecutada."
                                            )
                                        )
                                    }
                                    texto
                                }
                        }
                    }
                    autopruebaTexto?.let {
                        Spacer(Modifier.height(8.dp))
                        TextoRectangulo(
                            palette, it, color = Color(palette.text),
                            estado = estadoValidacion
                        )
                    }
                }
            }
            // Configuración de Telegram (real)
            item { SeccionTelegram(palette) }
            // Bóveda criptográfica: opción oculta, función intacta.
            // Prueba de conexión automática, sin botón
            item {
                LabCard(
                    palette, "", SUBSECCIONES[7], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(
                        estadoConexion
                    )
                ) {
                    TextoRectangulo(
                        palette,
                        "Automática, sin botón: se ejecuta sola al abrir " +
                            "la app, al abrir este diagnóstico y en cada " +
                            "diagnóstico horario. Comprueba red y alcance " +
                            "HTTPS sin enviar ningún dato personal. Si no " +
                            "hay conexión o la prueba falla, el aviso se " +
                            "envía automáticamente en cuanto sea posible " +
                            "y la interfaz principal muestra un cuadro de " +
                            "diálogo avisándolo.",
                        estado = estadoConexion
                    )
                    Spacer(Modifier.height(8.dp))
                    if (probandoConexion) {
                        RectanguloDiagnostico(
                            palette, estado = EstadoContorno.PENDIENTE
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LabSpinner(
                                    palette,
                                    modifier = Modifier.height(18.dp).width(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Probando conexión automáticamente…",
                                    color = Color(palette.text),
                                    fontSize = fsp(9.5f)
                                )
                            }
                        }
                    }
                    conexionTexto?.let {
                        TextoRectangulo(
                            palette, it, color = Color(palette.text),
                            tamano = 9.5f, estado = estadoConexion
                        )
                    }
                }
            }
            // Envío de informe manual (compartir/copiar reales, como está)
            item {
                LabCard(
                    palette, "", SUBSECCIONES[8], Color(palette.accent),
                    centerTitle = true,
                    borderColor = ColoresEstadoDiagnostico.de(estadoManual)
                ) {
                    TextoRectangulo(
                        palette,
                        "Genera el informe real de esta ejecución y " +
                            "compártelo o cópialo. El envío automático usa " +
                            "la configuración de esta pantalla; el informe " +
                            "generado también llega automáticamente al " +
                            "destino configurado.",
                        estado = estadoManual
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabAction(
                            label = "COMPARTIR INFORME",
                            style = LabActionStyle.FILLED_GREEN,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val informe = informeManual(
                                    context, resultados, eventos
                                )
                                scope.launch(Dispatchers.IO) {
                                    InformesApp.informeGenerado(
                                        context,
                                        "Informe manual de diagnóstico",
                                        informe
                                    )
                                }
                                val intento = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "Informe de diagnóstico Laboratorio de Sticker"
                                    )
                                    putExtra(Intent.EXTRA_TEXT, informe)
                                }
                                runCatchingSeguro {
                                    context.startActivity(
                                        Intent.createChooser(intento, "Compartir informe")
                                    )
                                }.onFailure {
                                    avisoManual = "No hay app para compartir; usa COPIAR."
                                }
                            }
                        )
                        LabAction(
                            label = "COPIAR",
                            style = LabActionStyle.OUTLINE_GREEN,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val informe = informeManual(
                                    context, resultados, eventos
                                )
                                scope.launch(Dispatchers.IO) {
                                    InformesApp.informeGenerado(
                                        context,
                                        "Informe manual de diagnóstico",
                                        informe
                                    )
                                }
                                val portapapeles = context.getSystemService(
                                    Context.CLIPBOARD_SERVICE
                                ) as ClipboardManager
                                portapapeles.setPrimaryClip(
                                    ClipData.newPlainText(
                                        "Informe de diagnóstico", informe
                                    )
                                )
                                avisoManual = "Informe copiado al portapapeles."
                            }
                        )
                    }
                    avisoManual?.let {
                        Spacer(Modifier.height(8.dp))
                        TextoRectangulo(
                            palette, it, color = Color(palette.text),
                            estado = estadoContornoMensaje(it)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumenCentro(etiqueta: String, valor: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valor.toString(), color = color, fontSize = fsp(20f), lineHeight = fsp(29f), fontWeight = pesoGlobal())
        Text(etiqueta, color = color, fontSize = fsp(7f), lineHeight = fsp(10.5f))
    }
}

internal fun colorGravedad(
    gravedad: GravedadDiagnostico,
    palette: ThemeManager.Palette
): Color = ColoresEstadoDiagnostico.de(
    estadoContornoDeEvento(gravedad, "ABIERTO")
)

private fun colorEstado(
    estado: EstadoApartado?,
    palette: ThemeManager.Palette
): Color = ColoresEstadoDiagnostico.de(estadoContornoDe(estado))

/** Celda de apartado como las de SUBSECCIONES: nombre y estado. */
@Composable
private fun CeldaApartado(
    apartado: ApartadoDiagnostico,
    resultado: ResultadoApartado?,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    RectanguloDiagnostico(
        palette, modifier = modifier,
        estado = estadoContornoDe(resultado?.estado),
        rellenoHorizontal = 6.dp, rellenoVertical = 8.dp,
        onClick = onClick
    ) {
        Text(
            apartado.nombre,
            color = Color(palette.text), fontSize = fsp(8.5f),
            fontWeight = pesoGlobal(),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            resultado?.estado?.etiqueta ?: "SIN EJECUTAR",
            color = Color(palette.muted), fontSize = fsp(7.5f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Detalle a lo ancho del apartado tocado en la rejilla. */
@Composable
private fun DetalleApartado(
    apartado: ApartadoDiagnostico,
    resultado: ResultadoApartado?,
    palette: ThemeManager.Palette
) {
    val estado = estadoContornoDe(resultado?.estado)
    TextoRectangulo(
        palette, "${apartado.nombre}: ${apartado.descripcion}",
        tamano = 8.5f, estado = estado
    )
    resultado?.let {
        Spacer(Modifier.height(6.dp))
        RectanguloDiagnostico(palette, estado = estado) {
            Text(
                it.detalle, color = Color(palette.text),
                fontSize = fsp(9f)
            )
            Text(
                it.evidencia + " · ${it.duracionMs} ms",
                color = Color(palette.muted), fontSize = fsp(8.5f)
            )
        }
    }
}

@Composable
private fun TarjetaEvento(
    evento: EventoDiagnostico,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier,
    abierto: Boolean,
    tecnico: Boolean,
    onAbrir: () -> Unit,
    onTecnico: () -> Unit
) {
    // Sin contorno de estado: nada de contorno naranja en el aviso;
    // queda el contorno real del tema y el texto justificado a lo
    // largo de todo el ancho disponible.
    RectanguloDiagnostico(
        palette, modifier = modifier,
        rellenoHorizontal = 6.dp, rellenoVertical = 8.dp
    ) {
        Text(
            evento.resumen(), color = Color(palette.text),
            fontSize = fsp(9.5f), fontWeight = pesoGlobal(),
            textAlign = TextAlign.Justify,
            modifier = Modifier.fillMaxWidth().clickable { onAbrir() }
        )
        if (abierto) {
            Spacer(Modifier.height(6.dp))
            RectanguloDiagnostico(palette) {
                Text(
                    if (tecnico) evento.registroTecnico()
                    else evento.informeComprensible(),
                    color = Color(palette.text), fontSize = fsp(8.5f),
                    textAlign = TextAlign.Justify,
                    modifier = Modifier.fillMaxWidth(),
                    fontFamily = if (tecnico) FontFamily.Monospace
                    else FontFamily.Default
                )
            }
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (tecnico) "VER INFORME COMPRENSIBLE"
                else "VER REGISTRO TÉCNICO",
                style = LabActionStyle.OUTLINE_MUTED,
                palette = palette,
                compact = true,
                onClick = onTecnico
            )
        }
    }
}

private fun informeManual(
    context: Context,
    resultados: List<ResultadoApartado>,
    eventos: List<EventoDiagnostico>
): String = buildString {
    appendLine("INFORME DE DIAGNÓSTICO — Laboratorio de Sticker")
    appendLine(
        "Versión ${Actualizaciones.versionInstalada(context)} · " +
            fechaTexto(System.currentTimeMillis())
    )
    appendLine()
    appendLine("RESUMEN POR APARTADO (24)")
    for (apartado in ApartadosDiagnostico.TODOS) {
        val resultado = resultados.firstOrNull { it.apartadoId == apartado.id }
        appendLine(
            "${apartado.nombre}: " +
                (resultado?.estado?.etiqueta ?: "SIN EJECUTAR") +
                (resultado?.let { " — ${it.detalle}" } ?: "")
        )
    }
    appendLine()
    appendLine("EVENTOS (${eventos.size})")
    for (evento in eventos.take(50)) {
        appendLine(evento.resumen())
        appendLine(evento.informeComprensible())
        appendLine("—")
    }
}
