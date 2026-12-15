package com.dujani.soundsticker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Centro único INFORMACIÓN → DIAGNÓSTICO DEL SISTEMA (fase 2).
 *
 * Reutiliza el diagnóstico existente (resultados guardados de
 * DiagnosticoStore se muestran como pruebas anteriores) y lo unifica con
 * el motor central de 24 apartados, historial persistente con filtros,
 * búsqueda y paginación, y las subsecciones de seguridad. Telegram y la
 * bóveda quedan como entradas preparadas y honestas hasta su fase: sin
 * estados ficticios. La prueba de conexión y el envío manual (compartir/
 * copiar el informe real) sí funcionan ya.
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
                    CentroDiagnostico(onBack = { finish() })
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
    "CONFIGURACIÓN DE TELEGRAM",
    "BÓVEDA CRIPTOGRÁFICA",
    "PRUEBA DE CONEXIÓN",
    "ENVÍO DE INFORME MANUAL"
)

private fun fechaTexto(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ms))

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

    var filtroGravedad by remember { mutableStateOf<GravedadDiagnostico?>(null) }
    var filtroTipo by remember { mutableStateOf<TipoHallazgo?>(null) }
    var busqueda by remember { mutableStateOf("") }
    var pagina by remember { mutableStateOf(0) }
    var eventoAbierto by remember { mutableStateOf<String?>(null) }
    var tecnicoAbierto by remember { mutableStateOf<String?>(null) }
    var apartadoAbierto by remember { mutableStateOf<String?>(null) }
    var conexionTexto by remember { mutableStateOf<String?>(null) }
    var probandoConexion by remember { mutableStateOf(false) }
    var avisoManual by remember { mutableStateOf<String?>(null) }
    var autopruebaTexto by remember { mutableStateOf<String?>(null) }

    suspend fun ejecutar(completo: Boolean) {
        ejecutando = true
        error = null
        progreso = "Preparando…"
        try {
            val nuevos = MotorDiagnostico.ejecutar(context, completo) { hechos, total, nombre ->
                progreso = "$hechos/$total · $nombre"
            }
            resultados = nuevos
            val fusionados = withContext(Dispatchers.IO) {
                val fusion = LogicaHistorialDiagnostico.fusionar(
                    AlmacenDiagnostico.leerEventos(context),
                    nuevos.flatMap { it.eventos },
                    System.currentTimeMillis()
                )
                AlmacenDiagnostico.guardarEventos(context, fusion)
                AlmacenDiagnostico.guardarUltimaEjecucion(
                    context, if (completo) "completo" else "rápido",
                    System.currentTimeMillis()
                )
                fusion
            }
            eventos = fusionados
            ultima = AlmacenDiagnostico.ultimaEjecucion(context)
            pagina = 0
        } catch (e: CancellationException) {
            progreso = "Diagnóstico cancelado por el usuario."
            throw e
        } catch (t: Throwable) {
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
        trabajo = scope.launch { ejecutar(completo = false) }
    }

    val correctos = resultados.count { it.estado == EstadoApartado.CORRECTO }
    val advertencias = resultados.count { it.estado == EstadoApartado.ADVERTENCIA }
    val errores = resultados.count { it.estado == EstadoApartado.ERROR }
    val pendientes = resultados.count {
        it.estado == EstadoApartado.PENDIENTE ||
            it.estado == EstadoApartado.NO_VERIFICABLE
    }
    val vulnerabilidades = eventos.filter {
        it.tipo == TipoHallazgo.VULNERABILIDAD_CONFIRMADA ||
            it.tipo == TipoHallazgo.SOSPECHA
    }
    val eventosSeguridad = eventos.filter {
        it.apartado?.seguridad == true
    }
    val filtrados = LogicaHistorialDiagnostico.filtrar(
        eventos, filtroGravedad, filtroTipo, busqueda = busqueda
    )
    val paginaDatos = LogicaHistorialDiagnostico.paginar(filtrados, pagina, 10)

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
                LabCard(palette, "§", "SUBSECCIONES", Color(palette.accent)) {
                    SUBSECCIONES.forEachIndexed { indice, nombre ->
                        Text(
                            "${indice + 1}. $nombre",
                            color = Color(palette.text),
                            fontSize = fsp(10f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        listaEstado.animateScrollToItem(indice + 2)
                                    }
                                }
                                .padding(vertical = 5.dp)
                        )
                    }
                }
            }
            // 1 · Estado general
            item {
                LabCard(palette, "01", SUBSECCIONES[0], Color(palette.accent)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ResumenCentro("CORRECTO", correctos, Color(palette.green))
                        ResumenCentro("AVISO", advertencias, Color(palette.amber))
                        ResumenCentro("ERROR", errores, Color(palette.red))
                        ResumenCentro("PENDIENTE", pendientes, Color(palette.muted))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Versión ${Actualizaciones.versionInstalada(context)} · " +
                            "24 apartados supervisados · ${eventos.size} evento(s) " +
                            "en el historial",
                        color = Color(palette.text), fontSize = fsp(9.5f)
                    )
                    Text(
                        ultima?.let {
                            "Última ejecución: ${fechaTexto(it.second)} (${it.first})"
                        } ?: "Sin ejecuciones guardadas",
                        color = Color(palette.muted), fontSize = fsp(8.5f)
                    )
                    GravedadDiagnostico.entries.forEach { gravedad ->
                        val cantidad = eventos.count { it.gravedad == gravedad }
                        if (cantidad > 0) {
                            Text(
                                "${gravedad.etiqueta}: $cantidad",
                                color = colorGravedad(gravedad, palette),
                                fontSize = fsp(9f)
                            )
                        }
                    }
                    error?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = Color(palette.red), fontSize = fsp(9f))
                    }
                }
            }
            // 2 · Diagnóstico automático + 24 apartados
            item {
                LabCard(palette, "02", SUBSECCIONES[1], Color(palette.accent)) {
                    Text(
                        "Rápido: comprobaciones locales. Completo: además " +
                            "ejecuta binarios, calcula hashes, prueba WebP real " +
                            "y comprueba actualización por red. Sin bloquear la interfaz.",
                        color = Color(palette.muted), fontSize = fsp(9f)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabAction(
                            label = if (ejecutando) "EJECUTANDO…" else "DIAGNÓSTICO RÁPIDO",
                            style = LabActionStyle.FILLED_ACCENT,
                            palette = palette,
                            enabled = !ejecutando,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                trabajo = scope.launch { ejecutar(false) }
                            }
                        )
                        LabAction(
                            label = "COMPLETO",
                            style = LabActionStyle.OUTLINE_ACCENT,
                            palette = palette,
                            enabled = !ejecutando,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                trabajo = scope.launch { ejecutar(true) }
                            }
                        )
                    }
                    if (ejecutando) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LabSpinner(
                                palette,
                                modifier = Modifier.height(18.dp).width(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                progreso, color = Color(palette.text),
                                fontSize = fsp(9f), modifier = Modifier.weight(1f)
                            )
                            LabAction(
                                label = "CANCELAR",
                                style = LabActionStyle.OUTLINE_RED,
                                palette = palette,
                                compact = true,
                                onClick = { trabajo?.cancel() }
                            )
                        }
                    } else if (progreso.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            progreso, color = Color(palette.muted),
                            fontSize = fsp(8.5f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    ApartadosDiagnostico.TODOS.forEach { apartado ->
                        val resultado = resultados.firstOrNull {
                            it.apartadoId == apartado.id
                        }
                        FilaApartado(
                            apartado = apartado,
                            resultado = resultado,
                            palette = palette,
                            abierto = apartadoAbierto == apartado.id,
                            onClick = {
                                apartadoAbierto =
                                    if (apartadoAbierto == apartado.id) null
                                    else apartado.id
                            }
                        )
                    }
                }
            }
            // 3 · Vulnerabilidades
            item {
                LabCard(palette, "03", SUBSECCIONES[2], Color(palette.red)) {
                    if (vulnerabilidades.isEmpty()) {
                        Text(
                            "Sin vulnerabilidades confirmadas ni sospechas con " +
                                "evidencia en el historial. No se declara una " +
                                "vulnerabilidad sin evidencia directa.",
                            color = Color(palette.text), fontSize = fsp(9.5f)
                        )
                    } else {
                        vulnerabilidades.take(10).forEach { evento ->
                            TarjetaEvento(
                                evento, palette,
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
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
            // 4 · Integridad
            item {
                LabCard(palette, "04", SUBSECCIONES[3], Color(palette.amber)) {
                    listOf(
                        "integridad-app", "integridad-archivos",
                        "componentes", "modificaciones"
                    ).forEach { id ->
                        val apartado = ApartadosDiagnostico.porId(id)!!
                        val resultado = resultados.firstOrNull { it.apartadoId == id }
                        FilaApartado(
                            apartado, resultado, palette,
                            abierto = apartadoAbierto == "int-$id",
                            onClick = {
                                apartadoAbierto =
                                    if (apartadoAbierto == "int-$id") null else "int-$id"
                            }
                        )
                    }
                }
            }
            // 5 · Eventos de seguridad
            item {
                LabCard(palette, "05", SUBSECCIONES[4], Color(palette.amber)) {
                    if (eventosSeguridad.isEmpty()) {
                        Text(
                            "Sin eventos de seguridad registrados.",
                            color = Color(palette.text), fontSize = fsp(9.5f)
                        )
                    } else {
                        eventosSeguridad.take(10).forEach { evento ->
                            TarjetaEvento(
                                evento, palette,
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
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
            // 6 · Historial de informes
            item {
                LabCard(palette, "06", SUBSECCIONES[5], Color(palette.accent)) {
                    Text(
                        "Retención: ${LogicaHistorialDiagnostico.RETENCION_DIAS} días, " +
                            "máximo ${LogicaHistorialDiagnostico.MAX_EVENTOS} eventos, " +
                            "deduplicados por apartado y código.",
                        color = Color(palette.muted), fontSize = fsp(8.5f)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LabChip(
                            "TODAS", filtroGravedad == null, palette,
                            Color(palette.accent)
                        ) { filtroGravedad = null; pagina = 0 }
                        GravedadDiagnostico.entries.forEach { gravedad ->
                            LabChip(
                                gravedad.etiqueta, filtroGravedad == gravedad,
                                palette, colorGravedad(gravedad, palette)
                            ) { filtroGravedad = gravedad; pagina = 0 }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LabChip(
                            "TODOS", filtroTipo == null, palette,
                            Color(palette.accent)
                        ) { filtroTipo = null; pagina = 0 }
                        TipoHallazgo.entries.forEach { tipo ->
                            LabChip(
                                tipo.etiqueta, filtroTipo == tipo, palette,
                                Color(palette.amber)
                            ) { filtroTipo = tipo; pagina = 0 }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color(palette.stroke), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        if (busqueda.isEmpty()) {
                            Text(
                                "Buscar en el historial…",
                                color = Color(palette.muted), fontSize = fsp(9.5f)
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
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${paginaDatos.total} evento(s) · página " +
                            "${paginaDatos.pagina + 1}/${paginaDatos.totalPaginas}",
                        color = Color(palette.muted), fontSize = fsp(8.5f)
                    )
                    Spacer(Modifier.height(8.dp))
                    if (paginaDatos.elementos.isEmpty()) {
                        Text(
                            "Sin eventos con esos filtros.",
                            color = Color(palette.text), fontSize = fsp(9.5f)
                        )
                    } else {
                        paginaDatos.elementos.forEach { evento ->
                            TarjetaEvento(
                                evento, palette,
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
                            Spacer(Modifier.height(8.dp))
                        }
                    }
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
                    Spacer(Modifier.height(8.dp))
                    LabAction(
                        label = "BORRAR HISTORIAL",
                        style = LabActionStyle.OUTLINE_RED,
                        palette = palette,
                        compact = true,
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    AlmacenDiagnostico.borrarHistorial(context)
                                }
                                eventos = emptyList()
                                pagina = 0
                            }
                        }
                    )
                    if (pruebasAnteriores.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "PRUEBAS ANTERIORES GUARDADAS (${pruebasAnteriores.size})",
                            color = Color(palette.muted), fontSize = fsp(8.5f)
                        )
                        pruebasAnteriores.forEach { prueba ->
                            Text(
                                "${prueba.nombre}: ${prueba.estado} · ${prueba.detalle}",
                                color = Color(palette.text), fontSize = fsp(8.5f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Validación autónoma, File Guard y recuperación (fase 3)
            item {
                LabCard(palette, "FG", "VALIDACIÓN AUTÓNOMA · FILE GUARD", Color(palette.accent)) {
                    Text(
                        "Cada sticker se valida tras generarse y antes de " +
                            "terminar/enviar (estructura, 512×512, tamaño, " +
                            "animación, centrado y, con audio, duración exacta " +
                            "y sincronía). Las etapas de WhatsApp se registran " +
                            "separadas y ninguna se marca sin evidencia. File " +
                            "Guard protege registros, configuración y bases de " +
                            "datos con temporal validado por SHA-256 y " +
                            "reemplazo atómico.",
                        color = Color(palette.muted), fontSize = fsp(9f)
                    )
                    Spacer(Modifier.height(10.dp))
                    LabAction(
                        label = "AUTOPRUEBA LOCAL REAL",
                        style = LabActionStyle.FILLED_ACCENT,
                        palette = palette,
                        onClick = {
                            scope.launch {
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
                                    buildString {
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
                                        append(
                                            if (ultimas.isEmpty()) {
                                                "Sin validaciones registradas aún."
                                            } else {
                                                "Últimas validaciones:\n" +
                                                    ultimas.joinToString("\n")
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                    autopruebaTexto?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = Color(palette.text), fontSize = fsp(9f))
                    }
                }
            }
            // 7 · Configuración de Telegram (preparada, honesta)
            item {
                LabCard(palette, "07", SUBSECCIONES[6], Color(palette.muted)) {
                    Text(
                        "Estado: NO CONFIGURADO.",
                        color = Color(palette.amber), fontSize = fsp(10f),
                        fontWeight = pesoGlobal()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "La configuración se completa en la siguiente fase: " +
                            "introducirás el token una sola vez en un campo " +
                            "protegido de esta pantalla, se validará con getMe, " +
                            "se detectará el chat o lo escribirás a mano, se " +
                            "enviará un mensaje real de prueba y solo entonces " +
                            "se guardará cifrado. Nunca irá en código, APK, " +
                            "repositorio ni registros, y no lo pegues en chats.",
                        color = Color(palette.text), fontSize = fsp(9.5f)
                    )
                }
            }
            // 8 · Bóveda criptográfica (estado real del Keystore)
            item {
                val aliasBoveda = remember {
                    runCatching {
                        val ks = KeyStore.getInstance("AndroidKeyStore")
                        ks.load(null)
                        ks.aliases().toList()
                            .filter { it.contains("soundsticker", ignoreCase = true) }
                    }.getOrDefault(emptyList())
                }
                LabCard(palette, "08", SUBSECCIONES[7], Color(palette.muted)) {
                    Text(
                        if (aliasBoveda.isEmpty()) {
                            "Estado: BÓVEDA NO CREADA."
                        } else {
                            "Estado: claves en Android Keystore: " +
                                aliasBoveda.joinToString(", ")
                        },
                        color = Color(palette.amber), fontSize = fsp(10f),
                        fontWeight = pesoGlobal()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Se creará en la siguiente fase con AES-256-GCM y " +
                            "Android Keystore al guardar el token validado; " +
                            "persistirá entre actualizaciones y no se volverá " +
                            "a pedir salvo revocación o sustitución.",
                        color = Color(palette.text), fontSize = fsp(9.5f)
                    )
                }
            }
            // 9 · Prueba de conexión (real, sin token)
            item {
                LabCard(palette, "09", SUBSECCIONES[8], Color(palette.accent)) {
                    Text(
                        "Comprueba red y alcance HTTPS del servicio de " +
                            "mensajería sin token y sin enviar ningún dato.",
                        color = Color(palette.muted), fontSize = fsp(9f)
                    )
                    Spacer(Modifier.height(10.dp))
                    LabAction(
                        label = if (probandoConexion) "PROBANDO…" else "PROBAR CONEXIÓN",
                        style = LabActionStyle.FILLED_ACCENT,
                        palette = palette,
                        enabled = !probandoConexion,
                        onClick = {
                            probandoConexion = true
                            conexionTexto = null
                            scope.launch {
                                conexionTexto = withContext(Dispatchers.IO) {
                                    probarConexion(context)
                                }
                                probandoConexion = false
                            }
                        }
                    )
                    conexionTexto?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = Color(palette.text), fontSize = fsp(9.5f))
                    }
                }
            }
            // 10 · Envío de informe manual (compartir/copiar reales)
            item {
                LabCard(palette, "10", SUBSECCIONES[9], Color(palette.green)) {
                    Text(
                        "Genera el informe real de esta ejecución y compártelo " +
                            "o cópialo. El envío automático se activa con la " +
                            "configuración de la siguiente fase.",
                        color = Color(palette.muted), fontSize = fsp(9f)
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
                                val intento = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "Informe de diagnóstico SoundStickerStudio"
                                    )
                                    putExtra(Intent.EXTRA_TEXT, informe)
                                }
                                runCatching {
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
                        Text(it, color = Color(palette.green), fontSize = fsp(9f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumenCentro(etiqueta: String, valor: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valor.toString(), color = color, fontSize = fsp(20f), fontWeight = pesoGlobal())
        Text(etiqueta, color = color, fontSize = fsp(7f))
    }
}

private fun colorGravedad(
    gravedad: GravedadDiagnostico,
    palette: ThemeManager.Palette
): Color = when (gravedad) {
    GravedadDiagnostico.CRITICO -> Color(palette.red)
    GravedadDiagnostico.ALTO -> Color(palette.red)
    GravedadDiagnostico.MEDIO -> Color(palette.amber)
    GravedadDiagnostico.BAJO -> Color(palette.amber)
    GravedadDiagnostico.INFORMATIVO -> Color(palette.muted)
}

private fun colorEstado(
    estado: EstadoApartado?,
    palette: ThemeManager.Palette
): Color = when (estado) {
    EstadoApartado.CORRECTO -> Color(palette.green)
    EstadoApartado.ADVERTENCIA -> Color(palette.amber)
    EstadoApartado.ERROR -> Color(palette.red)
    else -> Color(palette.muted)
}

@Composable
private fun FilaApartado(
    apartado: ApartadoDiagnostico,
    resultado: ResultadoApartado?,
    palette: ThemeManager.Palette,
    abierto: Boolean,
    onClick: () -> Unit
) {
    val color = colorEstado(resultado?.estado, palette)
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${apartado.numero}. ${apartado.nombre}",
                color = Color(palette.text), fontSize = fsp(9.5f),
                modifier = Modifier.weight(1f)
            )
            Text(
                resultado?.estado?.etiqueta ?: "SIN EJECUTAR",
                color = color, fontSize = fsp(8f), fontWeight = pesoGlobal()
            )
        }
        if (abierto) {
            Text(
                apartado.descripcion,
                color = Color(palette.muted), fontSize = fsp(8.5f)
            )
            resultado?.let {
                Text(it.detalle, color = Color(palette.text), fontSize = fsp(9f))
                Text(
                    it.evidencia + " · ${it.duracionMs} ms",
                    color = Color(palette.muted), fontSize = fsp(8.5f)
                )
            }
        }
    }
}

@Composable
private fun TarjetaEvento(
    evento: EventoDiagnostico,
    palette: ThemeManager.Palette,
    abierto: Boolean,
    tecnico: Boolean,
    onAbrir: () -> Unit,
    onTecnico: () -> Unit
) {
    val color = colorGravedad(evento.gravedad, palette)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Text(
            evento.resumen(), color = Color(palette.text),
            fontSize = fsp(9.5f), fontWeight = pesoGlobal(),
            modifier = Modifier.fillMaxWidth().clickable { onAbrir() }
        )
        if (abierto) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (tecnico) evento.registroTecnico()
                else evento.informeComprensible(),
                color = Color(palette.text), fontSize = fsp(8.5f),
                fontFamily = if (tecnico) FontFamily.Monospace else FontFamily.Default
            )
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

private fun probarConexion(context: Context): String {
    if (ModoOperacion.esOffline(context)) {
        return "Modo OFFLINE: la prueba no se ejecuta. Cambia a ONLINE para probarla."
    }
    val inicio = System.currentTimeMillis()
    var conexion: HttpURLConnection? = null
    return try {
        conexion = URL("https://api.telegram.org/").openConnection()
            as HttpURLConnection
        conexion.connectTimeout = 8_000
        conexion.readTimeout = 8_000
        conexion.requestMethod = "GET"
        val codigo = conexion.responseCode
        val ms = System.currentTimeMillis() - inicio
        "Alcance HTTPS confirmado: el servidor respondió HTTP $codigo en " +
            "${ms} ms (sin token; un 404 en la raíz es lo esperado). " +
            "Esto prueba red y TLS, no la configuración del bot."
    } catch (t: Throwable) {
        "Sin alcance HTTPS: ${t.message ?: t.javaClass.simpleName}. " +
            "Revisa la conexión y repite la prueba."
    } finally {
        runCatching { conexion?.disconnect() }
    }
}

private fun informeManual(
    context: Context,
    resultados: List<ResultadoApartado>,
    eventos: List<EventoDiagnostico>
): String = buildString {
    appendLine("INFORME DE DIAGNÓSTICO — SoundStickerStudio")
    appendLine(
        "Versión ${Actualizaciones.versionInstalada(context)} · " +
            fechaTexto(System.currentTimeMillis())
    )
    appendLine()
    appendLine("RESUMEN POR APARTADO (24)")
    for (apartado in ApartadosDiagnostico.TODOS) {
        val resultado = resultados.firstOrNull { it.apartadoId == apartado.id }
        appendLine(
            "${apartado.numero}. ${apartado.nombre}: " +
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
