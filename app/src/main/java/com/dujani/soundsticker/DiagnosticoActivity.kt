package com.dujani.soundsticker

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Panel de diagnóstico real.
 *
 * Cada fila sale de una comprobación ejecutada ahora: la auditoría de WhatsApp
 * (credenciales, claves Signal, Bad MAC, propiedad del socket y recibos), el
 * estado de Shizuku, el motor Node/FFmpeg, las salidas de proceso que expone
 * Android y los sensores del equipo. Los resultados se guardan en DataStore.
 */
class DiagnosticoActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme() {
                    PanelDiagnostico(onBack = { finish() })
                }
            }
        }
    }
}

private val NOMBRES_INDICADORES = listOf(
    "SOCKET_CONECTADO" to "Socket conectado",
    "SESIÓN_VINCULADA" to "Sesión vinculada",
    "CREDENCIALES_PERSISTIDAS" to "Credenciales y claves",
    "DESCIFRADO_FUNCIONAL" to "Descifrado de mensajes",
    "RECIBOS_FUNCIONALES" to "Recibos de WhatsApp",
    "ENVÍO_CONFIRMADO" to "Envío con identificador",
    "RECEPCIÓN_CONFIRMADA" to "Recepción confirmada",
    "REPRODUCCION_VERIFICADA" to "Reproducción de audio"
)

@Composable
private fun PanelDiagnostico(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = rememberLabPalette()
    val scope = rememberCoroutineScope()
    var pruebas by remember { mutableStateOf<List<DiagnosticoStore.Prueba>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var ultima by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun ejecutar() {
        cargando = true
        error = null
        val resultado = withContext(Dispatchers.IO) { recopilarPruebas(context) }
        DiagnosticoStore.guardar(context, resultado)
        pruebas = resultado
        ultima = DiagnosticoStore.ultimaEjecucion(context)
        cargando = false
    }

    LaunchedEffect(Unit) {
        val guardadas = DiagnosticoStore.leer(context)
        if (guardadas.isNotEmpty()) pruebas = guardadas
        ultima = DiagnosticoStore.ultimaEjecucion(context)
        ejecutar()
    }

    val correctos = pruebas.count { it.estado == DiagnosticoStore.Estado.CORRECTO }
    val errores = pruebas.count { it.estado == DiagnosticoStore.Estado.ERROR }
    val avisos = pruebas.count {
        it.estado == DiagnosticoStore.Estado.ADVERTENCIA ||
            it.estado == DiagnosticoStore.Estado.PENDIENTE
    }
    val bloqueados = pruebas.count {
        it.estado == DiagnosticoStore.Estado.BLOQUEADO ||
            it.estado == DiagnosticoStore.Estado.NO_VERIFICABLE
    }

    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("panelDiagnostico"),
            contentPadding = LabScreenPadding,
            verticalArrangement = Arrangement.spacedBy(LabCardSpacing)
        ) {
            item {
                LabHeader(
                    palette = palette,
                    title = "DIAGNÓSTICO DEL SISTEMA",
                    subtitle = "ESTADOS REALES · SIN DATOS SIMULADOS",
                    onBack = onBack
                )
            }
            item {
                LabCard(palette, "DG", "RESUMEN", Color(palette.accent)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Resumen("CORRECTO", correctos, Color(palette.green))
                        Resumen("ERROR", errores, Color(palette.red))
                        Resumen("AVISO", avisos, Color(palette.amber))
                        Resumen("EXTERNO", bloqueados, Color(palette.muted))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (ultima != null) "Última ejecución: $ultima"
                        else "Sin ejecuciones guardadas",
                        color = Color(palette.muted),
                        fontSize = fsp(8.5f),
                    )
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            error.orEmpty(),
                            color = Color(palette.red),
                            fontSize = fsp(9f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LabAction(
                        label = if (cargando) "EJECUTANDO PRUEBAS…" else "REPETIR PRUEBAS",
                        style = LabActionStyle.FILLED_ACCENT,
                        palette = palette,
                        enabled = !cargando,
                        onClick = { scope.launch { ejecutar() } }
                    )
                    if (cargando) {
                        Spacer(Modifier.height(10.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.height(18.dp).width(18.dp),
                            color = Color(palette.accent),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }
            if (pruebas.isEmpty() && !cargando) {
                item {
                    LabCard(palette, "!!", "SIN RESULTADOS", Color(palette.red)) {
                        Text(
                            "No se pudo ejecutar la auditoría. Revisa el registro " +
                                "diagnostico.log en el almacén de la app.",
                            color = Color(palette.text),
                            fontSize = fsp(10f)
                        )
                    }
                }
            }
            items(pruebas, key = { it.clave + it.hora }) { prueba ->
                PruebaCard(prueba, palette)
            }
            item {
                LabCard(palette, "EX", "DEPENDENCIA EXTERNA", Color(palette.amber)) {
                    Text(
                        "La recepción y la reproducción del audio solo se confirman " +
                            "en un segundo dispositivo con WhatsApp autorizado. Este " +
                            "panel no las marca como correctas sin esa evidencia.",
                        color = Color(palette.text),
                        fontSize = fsp(9.5f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Shizuku con UID 2000 no puede leer /data/data de WhatsApp; " +
                            "el panel informa el permiso real y no intenta eludirlo.",
                        color = Color(palette.muted),
                        fontSize = fsp(8.5f),
                    )
                }
            }
        }
    }
}

private fun horaLocal(texto: String): String {
    if (texto.isBlank()) return texto
    val formato = java.time.format.DateTimeFormatter
        .ofPattern("dd/MM HH:mm:ss", Locale.getDefault())
    return try {
        if (texto.contains("T")) {
            val fecha = java.time.OffsetDateTime.parse(texto.replace("Z", "+00:00"))
            formato.format(fecha.atZoneSameInstant(java.time.ZoneId.systemDefault()))
        } else {
            val fecha = java.time.LocalDateTime.parse(
                texto, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            )
            formato.format(fecha)
        }
    } catch (_: Exception) {
        texto
    }
}

@Composable
private fun Resumen(etiqueta: String, valor: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            valor.toString(),
            color = color,
            fontSize = fsp(20f),
            fontWeight = FontWeight.Bold,
        )
        Text(
            etiqueta,
            color = color,
            fontSize = fsp(7f),
        )
    }
}

@Composable
private fun PruebaCard(prueba: DiagnosticoStore.Prueba, palette: ThemeManager.Palette) {
    val color = when (prueba.estado) {
        DiagnosticoStore.Estado.CORRECTO -> palette.green
        DiagnosticoStore.Estado.ERROR -> palette.red
        DiagnosticoStore.Estado.ADVERTENCIA -> palette.amber
        DiagnosticoStore.Estado.BLOQUEADO -> palette.amber
        DiagnosticoStore.Estado.NO_VERIFICABLE -> palette.muted
        else -> palette.muted
    }
    val iniciales = prueba.nombre
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "??" }
    LabCard(palette, iniciales, prueba.nombre.uppercase(), Color(color)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(color).copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    prueba.estado,
                    color = Color(color),
                    fontSize = fsp(8f),
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                horaLocal(prueba.hora),
                color = Color(palette.muted),
                fontSize = fsp(8f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            prueba.detalle,
            color = Color(palette.text),
            fontSize = fsp(10f)
        )
        if (prueba.evidencia.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                prueba.evidencia,
                color = Color(palette.muted),
                fontSize = fsp(8.5f),
            )
        }
        if (prueba.solucion.isNotBlank() &&
            prueba.estado != DiagnosticoStore.Estado.CORRECTO
        ) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Solución: ${prueba.solucion}",
                color = Color(color),
                fontSize = fsp(8.5f)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Comprobaciones reales
// ---------------------------------------------------------------------------

private data class ContextoAuditoria(
    val json: JSONObject?,
    val log: String
)

private fun recopilarPruebas(context: Context): List<DiagnosticoStore.Prueba> {
    val hora = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        .format(Date())
    val lista = mutableListOf<DiagnosticoStore.Prueba>()

    val auditoria = ejecutarAuditoria(context)
    val json = auditoria.json
    val recomendaciones = json
        ?.optJSONArray("recomendaciones")
        ?.let { arreglo ->
            (0 until arreglo.length()).mapNotNull { arreglo.optString(it).takeIf(String::isNotBlank) }
        }
        ?.joinToString(" ")
        .orEmpty()

    if (json == null) {
        lista.add(
            prueba(
                "auditoria", "Auditoría de WhatsApp", DiagnosticoStore.Estado.ERROR,
                "No se pudo ejecutar «sticker whatsapp auditar».",
                auditoria.log.take(400), hora,
                "Comprueba que el motor Node está instalado y vuelve a ejecutar."
            )
        )
    } else {
        val indicadores = json.optJSONObject("indicadores")
        val soluciones = mapOf(
            "SOCKET_CONECTADO" to
                "Activa el segundo plano en el panel WHATSAPP y comprueba que no haya otra CLI con la sesión.",
            "SESIÓN_VINCULADA" to
                "Vincula el dispositivo desde WhatsApp → Dispositivos vinculados.",
            "CREDENCIALES_PERSISTIDAS" to
                "Ejecuta «sticker whatsapp respaldo» y revisa los archivos corruptos antes de tocar nada.",
            "DESCIFRADO_FUNCIONAL" to
                "Deja un solo socket: cierra la CLI y permite que el fondo sea el único dueño del almacén Signal.",
            "RECIBOS_FUNCIONALES" to
                "Un recibo 0 no es entrega: espera el código 3 (entrega) con un receptor real.",
            "ENVÍO_CONFIRMADO" to
                "Revisa los errores de envío; un identificador local no confirma la aceptación del servidor.",
            "RECEPCIÓN_CONFIRMADA" to
                "Se necesita un segundo dispositivo autorizado; no se puede suplir desde el emisor.",
            "REPRODUCCION_VERIFICADA" to
                "Se necesita un segundo dispositivo autorizado; no se puede suplir desde el emisor."
        )
        for ((clave, nombre) in NOMBRES_INDICADORES) {
            val dato = indicadores?.optJSONObject(clave)
            if (dato == null) {
                lista.add(
                    prueba(
                        clave, nombre, DiagnosticoStore.Estado.NO_VERIFICABLE,
                        "La auditoría no devolvió este indicador.", "indicadores.$clave", hora,
                        "Actualiza el motor de WhatsApp y repite las pruebas."
                    )
                )
                continue
            }
            lista.add(
                prueba(
                    clave, nombre, dato.optString("estado", DiagnosticoStore.Estado.PENDIENTE),
                    dato.optString("detalle"),
                    dato.optString("evidencia"),
                    dato.optString("hora", hora),
                    soluciones[clave] ?: recomendaciones
                )
            )
        }
    }

    // Motor Node y FFmpeg empaquetados.
    val version = runCatching {
        File(context.filesDir, "terminal/node/.version").readText().trim()
    }.getOrNull()
    val lib = context.applicationInfo.nativeLibraryDir ?: ""
    val node = File(lib, "libnode.so")
    val ffmpeg = File(lib, "libffmpeg.so")
    val motorOk = version == TerminalEnvironment.VERSION &&
        node.canExecute() && ffmpeg.canExecute() &&
        File(context.filesDir, "terminal/node/wa-auth.mjs").isFile
    lista.add(
        prueba(
            "motor", "Motor Node y FFmpeg",
            if (motorOk) DiagnosticoStore.Estado.CORRECTO else DiagnosticoStore.Estado.ERROR,
            if (motorOk) "Entorno extraído y ejecutable."
            else "El entorno no coincide con la versión esperada.",
            "versión=$version esperada=${TerminalEnvironment.VERSION} · " +
                "node=${node.canExecute()} · ffmpeg=${ffmpeg.canExecute()}",
            hora,
            if (motorOk) "" else "Reinstala la app o vuelve a abrir la terminal para reextraer node.zip."
        )
    )

    // Shizuku: solo se informa lo que el binder y el permiso permiten.
    val shizukuDisponible = runCatching { ShizukuEngine.disponible() }.getOrDefault(false)
    val permiso = runCatching { ShizukuEngine.permisoConcedido() }.getOrDefault(false)
    val uid = runCatching { rikka.shizuku.Shizuku.getUid() }.getOrDefault(-1)
    val shizukuEstado = when {
        !ShizukuEngine.instalado(context) -> DiagnosticoStore.Estado.BLOQUEADO
        !shizukuDisponible -> DiagnosticoStore.Estado.PENDIENTE
        permiso -> DiagnosticoStore.Estado.CORRECTO
        else -> DiagnosticoStore.Estado.PENDIENTE
    }
    lista.add(
        prueba(
            "shizuku", "Shizuku", shizukuEstado,
            when (shizukuEstado) {
                DiagnosticoStore.Estado.CORRECTO ->
                    "PERMISO_CONCEDIDO: operaciones de solo lectura autorizadas."
                DiagnosticoStore.Estado.PENDIENTE ->
                    "PERMISO_DENEGADO o servicio detenido: no se ejecutan comandos."
                else -> "OPERACIÓN_NO_COMPATIBLE: Shizuku no está instalado."
            },
            "servicio=${if (shizukuDisponible) "activo" else "detenido"} · " +
                "permiso=${if (permiso) "concedido" else "denegado"} · UID=$uid" +
                if (uid == 2000) " (ADB, sin acceso a /data/data de WhatsApp)" else "",
            hora,
            "Con UID 2000 no se puede leer el almacén privado de WhatsApp; " +
                "no se intenta eludir el aislamiento de Android."
        )
    )

    // Salidas de proceso: alternativa real a un Logcat vacío.
    lista.add(pruebaExitInfo(context, hora))

    // Mediciones del equipo: temperatura, memoria, almacenamiento y carga.
    lista.add(pruebaMediciones(context, hora))

    return lista
}

private fun prueba(
    clave: String,
    nombre: String,
    estado: String,
    detalle: String,
    evidencia: String,
    hora: String,
    solucion: String
) = DiagnosticoStore.Prueba(
    clave = clave,
    nombre = nombre,
    estado = estado,
    detalle = detalle,
    evidencia = evidencia,
    hora = hora,
    solucion = solucion
)

private fun ejecutarAuditoria(context: Context): ContextoAuditoria {
    val salida = File(context.filesDir, "diagnostico-auditoria.json")
    salida.delete()
    val log = File(context.filesDir, "diagnostico.log")
    return try {
        val spec = TerminalEnvironment.prepare(context)
        val comando = listOf(
            "/system/bin/sh",
            File(spec.home, "bin/sticker.sh").absolutePath,
            "whatsapp", "auditar", "--json",
            "--resultado", salida.absolutePath
        )
        val constructor = ProcessBuilder(comando)
        constructor.directory(File(spec.home))
        constructor.redirectErrorStream(true)
        constructor.redirectOutput(ProcessBuilder.Redirect.appendTo(log))
        val entorno = constructor.environment()
        entorno.clear()
        for (entrada in spec.env) {
            val corte = entrada.indexOf('=')
            if (corte > 0) entorno[entrada.substring(0, corte)] = entrada.substring(corte + 1)
        }
        val proceso = constructor.start()
        val termino = proceso.waitFor(60, TimeUnit.SECONDS)
        if (!termino) {
            proceso.destroyForcibly()
            ContextoAuditoria(null, "La auditoría superó 60 s y se canceló.")
        } else if (!salida.isFile) {
            ContextoAuditoria(
                null,
                "Código ${proceso.exitValue()}; no se escribió el resultado. " +
                    "Últimas líneas: " + log.takeLastLines(12)
            )
        } else {
            ContextoAuditoria(JSONObject(salida.readText()), "ok")
        }
    } catch (t: Throwable) {
        ContextoAuditoria(null, t.message ?: t.javaClass.simpleName)
    }
}

private fun File.takeLastLines(cantidad: Int): String = try {
    readLines().takeLast(cantidad).joinToString(" · ")
} catch (_: Exception) {
    "sin registro"
}

private fun pruebaExitInfo(context: Context, hora: String): DiagnosticoStore.Prueba {
    if (Build.VERSION.SDK_INT < 30) {
        return prueba(
            "exit-info", "Salidas de proceso (ApplicationExitInfo)",
            DiagnosticoStore.Estado.NO_VERIFICABLE,
            "Android anterior a 11 no expone ApplicationExitInfo.",
            "API ${Build.VERSION.SDK_INT}", hora, ""
        )
    }
    return try {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val razones = am.getHistoricalProcessExitReasons(context.packageName, 0, 8)
        val ultima = razones.maxByOrNull { it.timestamp }
        val motivo = ultima?.let { describirSalida(it.reason) } ?: "sin salidas registradas"
        prueba(
            "exit-info", "Salidas de proceso (ApplicationExitInfo)",
            DiagnosticoStore.Estado.CORRECTO,
            "El sistema permite leer el historial de salidas de la app.",
            "${razones.size} salida(s); última: $motivo", hora,
            ""
        )
    } catch (t: Throwable) {
        prueba(
            "exit-info", "Salidas de proceso (ApplicationExitInfo)",
            DiagnosticoStore.Estado.NO_VERIFICABLE,
            "Android no entregó el historial de salidas a esta app.",
            t.message ?: t.javaClass.simpleName, hora,
            "Un Logcat vacío no prueba ausencia de errores; usa este historial y diagnostico.log."
        )
    }
}

private object ApplicationExitInfoText {
    // Valores de android.app.ApplicationExitInfo (API 30).
    const val EXIT_SELF = 1
    const val SIGNALED = 2
    const val LOW_MEMORY = 3
    const val CRASH = 4
    const val CRASH_NATIVE = 5
    const val ANR = 6
    const val INITIALIZATION_FAILURE = 7
    const val PERMISSION_CHANGE = 8
    const val EXCESSIVE_RESOURCE_USAGE = 9
    const val USER_REQUESTED = 10
    const val USER_STOPPED = 11
    const val DEPENDENCY_DIED = 12
    const val OTHER = 13
    const val FREEZER = 14
    const val PACKAGE_STATE_CHANGE = 15
    const val PACKAGE_UPDATED = 16
    const val PACKAGE_REMOVED = 17
}

private fun describirSalida(razon: Int): String = when (razon) {
    ApplicationExitInfoText.CRASH -> "CRASH"
    ApplicationExitInfoText.CRASH_NATIVE -> "CRASH_NATIVO"
    ApplicationExitInfoText.ANR -> "ANR"
    ApplicationExitInfoText.LOW_MEMORY -> "MEMORIA_BAJA"
    ApplicationExitInfoText.SIGNALED -> "SEÑAL"
    ApplicationExitInfoText.EXIT_SELF -> "SALIDA_PROPIA"
    ApplicationExitInfoText.INITIALIZATION_FAILURE -> "FALLO_DE_INICIALIZACIÓN"
    ApplicationExitInfoText.PERMISSION_CHANGE -> "CAMBIO_DE_PERMISOS"
    ApplicationExitInfoText.EXCESSIVE_RESOURCE_USAGE -> "RECURSOS_EXCESIVOS"
    ApplicationExitInfoText.USER_REQUESTED -> "SOLICITADA_POR_USUARIO"
    ApplicationExitInfoText.USER_STOPPED -> "DETENIDA_POR_USUARIO"
    ApplicationExitInfoText.DEPENDENCY_DIED -> "DEPENDENCIA_MUERTA"
    ApplicationExitInfoText.FREEZER -> "CONGELADA"
    ApplicationExitInfoText.PACKAGE_STATE_CHANGE -> "CAMBIO_DE_ESTADO"
    ApplicationExitInfoText.PACKAGE_UPDATED -> "ACTUALIZACIÓN_DE_APP"
    ApplicationExitInfoText.PACKAGE_REMOVED -> "APP_DESINSTALADA"
    ApplicationExitInfoText.OTHER -> "OTRA"
    else -> "CÓDIGO_$razon"
}

private fun pruebaMediciones(context: Context, hora: String): DiagnosticoStore.Prueba {
    val temperaturas = File("/sys/class/thermal").listFiles()
        ?.filter { it.name.startsWith("thermal_zone") }
        ?.mapNotNull { zona ->
            runCatching { File(zona, "temp").readText().trim().toIntOrNull() }.getOrNull()
        }
        ?.filter { it in 1_000..120_000 }
        ?: emptyList()
    val maxima = temperaturas.maxOrNull()
    val carga = runCatching { File("/proc/loadavg").readText().trim() }.getOrDefault("no disponible")
    val memoria = ActivityManager.MemoryInfo()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    am.getMemoryInfo(memoria)
    val almacen = StatFs(context.filesDir.absolutePath)
    val libreGb = almacen.availableBytes / 1024.0 / 1024.0 / 1024.0
    val temperaturaC = maxima?.let { it / 1000.0 }
    val estado = when {
        temperaturaC == null -> DiagnosticoStore.Estado.NO_VERIFICABLE
        temperaturaC >= 45.0 -> DiagnosticoStore.Estado.ADVERTENCIA
        libreGb < 0.5 -> DiagnosticoStore.Estado.ADVERTENCIA
        else -> DiagnosticoStore.Estado.CORRECTO
    }
    return prueba(
        "mediciones", "Temperatura, memoria y almacenamiento", estado,
        if (estado == DiagnosticoStore.Estado.CORRECTO)
            "El equipo está en rango para medir rendimiento."
        else "Las condiciones pueden alterar los tiempos; repite la medición en frío.",
        "temp máx=${temperaturaC?.let { String.format(Locale.US, "%.1f", it) } ?: "N/D"} °C · " +
            "carga=$carga · RAM libre=${memoria.availMem / 1048576} MB · " +
            "almacenamiento libre=${String.format(Locale.US, "%.1f", libreGb)} GB",
        hora,
        "Cierra apps pesadas y deja enfriar el equipo antes de comparar tiempos."
    )
}
