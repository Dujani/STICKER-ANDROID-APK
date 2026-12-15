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
 * el motor Node/FFmpeg, las salidas de proceso que expone
 * Android y los sensores del equipo. Los resultados se guardan en DataStore.
 */
class DiagnosticoActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        // Ventana de actualización compartida también en esta pantalla.
        VigilanteActualizacionGlobal.alReanudar(this)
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
        try {
            val resultado = withContext(Dispatchers.IO) { recopilarPruebas(context) }
            DiagnosticoStore.guardar(context, resultado)
            pruebas = resultado
            ultima = DiagnosticoStore.ultimaEjecucion(context)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Nunca queda «EJECUTANDO» pegado (75): error visible en español.
            error = "No se pudo completar el diagnóstico: " +
                (t.message ?: t.javaClass.simpleName)
        } finally {
            cargando = false
        }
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
                        LabSpinner(
                            palette,
                            modifier = Modifier.height(18.dp).width(18.dp)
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
            fontWeight = pesoGlobal(),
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
                    .clip(RoundedCornerShape((8f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp))
                    .background(Color(color).copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    prueba.estado,
                    color = Color(color),
                    fontSize = fsp(8f),
                    fontWeight = pesoGlobal(),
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
            val estadoDeclarado = dato.optString(
                "estado", DiagnosticoStore.Estado.PENDIENTE
            )
            val estadosValidos = setOf(
                DiagnosticoStore.Estado.CORRECTO, DiagnosticoStore.Estado.ERROR,
                DiagnosticoStore.Estado.ADVERTENCIA,
                DiagnosticoStore.Estado.PENDIENTE,
                DiagnosticoStore.Estado.BLOQUEADO,
                DiagnosticoStore.Estado.NO_VERIFICABLE
            )
            lista.add(
                prueba(
                    clave, nombre,
                    if (estadoDeclarado in estadosValidos) estadoDeclarado
                    else DiagnosticoStore.Estado.NO_VERIFICABLE,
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
    val versionNode = ejecutarVersion(node, listOf("--version"))
    val versionFfmpeg = ejecutarVersion(ffmpeg, listOf("-version"))
    val motorOk = version == TerminalEnvironment.VERSION &&
        versionNode != null && versionFfmpeg != null &&
        File(context.filesDir, "terminal/node/wa-auth.mjs").isFile
    lista.add(
        prueba(
            "motor", "Motor Node y FFmpeg",
            if (motorOk) DiagnosticoStore.Estado.CORRECTO else DiagnosticoStore.Estado.ERROR,
            if (motorOk) "Node y FFmpeg se ejecutaron y respondieron su versión."
            else "El motor no respondió al ejecutarlo o la versión no coincide.",
            "entorno=$version esperada=${TerminalEnvironment.VERSION} · " +
                "node=${versionNode ?: "sin respuesta"} · " +
                "ffmpeg=${versionFfmpeg ?: "sin respuesta"}",
            hora,
            if (motorOk) "" else "Reinstala la app o vuelve a abrir la terminal para reextraer node.zip."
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
    // Rotación del registro (75): nunca crece sin límite.
    runCatching {
        if (log.length() > 1_000_000L) {
            val anterior = File(context.filesDir, "diagnostico.anterior.log")
            anterior.delete()
            log.renameTo(anterior)
        }
    }
    var proceso: Process? = null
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
        proceso = constructor.start()
        val termino = proceso!!.waitFor(60, TimeUnit.SECONDS)
        if (!termino) {
            // Árbol completo (75): matar solo «sh» dejaba Node huérfano.
            matarArbol(proceso!!)
            ContextoAuditoria(null, "La auditoría superó 60 s y se canceló.")
        } else if (!salida.isFile) {
            ContextoAuditoria(
                null,
                "Código ${proceso!!.exitValue()}; no se escribió el resultado. " +
                    "Últimas líneas: " + log.takeLastLines(12)
            )
        } else {
            ContextoAuditoria(JSONObject(salida.readText()), "ok")
        }
    } catch (t: Throwable) {
        proceso?.let { matarArbol(it) }
        ContextoAuditoria(null, t.message ?: t.javaClass.simpleName)
    }
}

/** Ejecuta un binario del motor y devuelve su primera línea de versión. */
private fun ejecutarVersion(binario: File, argumentos: List<String>): String? {
    if (!binario.canExecute()) return null
    var proceso: Process? = null
    return try {
        proceso = ProcessBuilder(listOf(binario.absolutePath) + argumentos)
            .redirectErrorStream(true)
            .start()
        val salida = StringBuilder()
        val lector = Thread {
            runCatching {
                proceso!!.inputStream.bufferedReader().useLines { lineas ->
                    for (linea in lineas) {
                        if (salida.length < 4096) salida.appendLine(linea)
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        if (!proceso.waitFor(10, TimeUnit.SECONDS)) {
            matarArbol(proceso)
            return null
        }
        lector.join(1000)
        if (proceso.exitValue() != 0) return null
        salida.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80)
    } catch (_: Throwable) {
        proceso?.let { matarArbol(it) }
        null
    }
}

/** Mata el proceso y sus descendientes conocidos vía /proc (mismo UID). */
private fun matarArbol(proceso: Process) {
    val raiz = pidDe(proceso)
    if (raiz != null) {
        // Descendientes primero, raíz después.
        for (pid in descendientes(raiz).asReversed()) {
            runCatching { android.os.Process.killProcess(pid) }
        }
    }
    runCatching { proceso.destroy() }
    runCatching {
        if (!proceso.waitFor(2, TimeUnit.SECONDS)) proceso.destroyForcibly()
    }
    if (raiz != null) runCatching { android.os.Process.killProcess(raiz) }
}

private fun pidDe(proceso: Process): Int? = runCatching {
    val campo = proceso.javaClass.getDeclaredField("pid")
    campo.isAccessible = true
    (campo.get(proceso) as? Number)?.toInt()?.takeIf { it > 0 }
}.getOrNull()

private fun descendientes(raiz: Int): List<Int> {
    val padres = HashMap<Int, Int>()
    val dirs = File("/proc").listFiles() ?: return emptyList()
    for (dir in dirs) {
        val pid = dir.name.toIntOrNull() ?: continue
        val stat = runCatching { File(dir, "stat").readText() }.getOrNull()
            ?: continue
        // stat: pid (comm) estado ppid …; comm puede llevar espacios.
        val cierre = stat.lastIndexOf(')')
        if (cierre < 0) continue
        val resto = stat.substring(cierre + 2).split(' ')
        val ppid = resto.getOrNull(1)?.toIntOrNull() ?: continue
        padres[pid] = ppid
    }
    val resultado = ArrayList<Int>()
    var frontera = listOf(raiz)
    while (frontera.isNotEmpty()) {
        val hijos = padres.filterValues { it in frontera }.keys.toList()
        if (hijos.isEmpty()) break
        resultado.addAll(hijos)
        frontera = hijos
    }
    return resultado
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
        // Clasificación real (76): un CRASH/ANR reciente no es «CORRECTO».
        val estadoSalida = when (ultima?.reason) {
            null -> DiagnosticoStore.Estado.NO_VERIFICABLE
            ApplicationExitInfoText.CRASH,
            ApplicationExitInfoText.CRASH_NATIVE,
            ApplicationExitInfoText.ANR,
            ApplicationExitInfoText.INITIALIZATION_FAILURE ->
                DiagnosticoStore.Estado.ERROR
            ApplicationExitInfoText.LOW_MEMORY,
            ApplicationExitInfoText.EXCESSIVE_RESOURCE_USAGE,
            ApplicationExitInfoText.SIGNALED ->
                DiagnosticoStore.Estado.ADVERTENCIA
            else -> DiagnosticoStore.Estado.CORRECTO
        }
        prueba(
            "exit-info", "Salidas de proceso (ApplicationExitInfo)",
            estadoSalida,
            when (estadoSalida) {
                DiagnosticoStore.Estado.ERROR ->
                    "La última salida fue un fallo ($motivo)."
                DiagnosticoStore.Estado.ADVERTENCIA ->
                    "La última salida merece revisión ($motivo)."
                DiagnosticoStore.Estado.NO_VERIFICABLE ->
                    "Sin salidas registradas: no hay evidencia ni de fallo ni de salud."
                else -> "La última salida fue normal ($motivo)."
            },
            "${razones.size} salida(s); última: $motivo", hora,
            if (estadoSalida == DiagnosticoStore.Estado.ERROR)
                "Revisa diagnostico.log y repite la acción que falló." else ""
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
    // Temperatura correcta, sin falsa advertencia: el máximo de TODAS las
    // zonas térmicas (SoC/GPU/módem) llega a 75 °C bajo carga normal y no
    // significa sobrecalentamiento. La medida que manda es el estado
    // térmico oficial de Android (PowerManager.getCurrentThermalStatus,
    // que ya pondera piel/SoC/batería) junto a la temperatura de batería;
    // las zonas se informan solo como evidencia, nunca como alarma solas.
    val zonas = File("/sys/class/thermal").listFiles()
        ?.filter { it.name.startsWith("thermal_zone") }
        ?.mapNotNull { zona ->
            val tipo = runCatching { File(zona, "type").readText().trim() }
                .getOrDefault(zona.name)
            val temp = runCatching { File(zona, "temp").readText().trim().toIntOrNull() }
                .getOrNull()
            if (temp != null && temp in 1_000..120_000) tipo to temp / 1000.0 else null
        }
        ?: emptyList()
    val zonaMaxima = zonas.maxByOrNull { it.second }
    val bateria = runCatching {
        val intent = context.registerReceiver(
            null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        )
        val decimas = intent?.getIntExtra(
            android.os.BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE
        ) ?: Int.MIN_VALUE
        if (decimas == Int.MIN_VALUE) null else decimas / 10.0
    }.getOrNull()
    val estadoTermico = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE)
            as android.os.PowerManager
        if (Build.VERSION.SDK_INT >= 29) pm.currentThermalStatus else null
    }.getOrNull()
    val nombreTermico = when (estadoTermico) {
        null -> "no disponible"
        android.os.PowerManager.THERMAL_STATUS_NONE -> "sin restricción"
        android.os.PowerManager.THERMAL_STATUS_LIGHT -> "leve"
        android.os.PowerManager.THERMAL_STATUS_MODERATE -> "moderado"
        android.os.PowerManager.THERMAL_STATUS_SEVERE -> "grave"
        android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"
        android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "emergencia"
        android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "apagado térmico"
        else -> "código $estadoTermico"
    }
    val carga = runCatching { File("/proc/loadavg").readText().trim() }.getOrDefault("no disponible")
    val memoria = ActivityManager.MemoryInfo()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    am.getMemoryInfo(memoria)
    val almacen = StatFs(context.filesDir.absolutePath)
    val libreGb = almacen.availableBytes / 1024.0 / 1024.0 / 1024.0
    val termicoGrave = (estadoTermico ?: 0) >=
        android.os.PowerManager.THERMAL_STATUS_MODERATE
    val bateriaCaliente = (bateria ?: 0.0) >= 45.0
    val estado = when {
        estadoTermico == null && bateria == null ->
            DiagnosticoStore.Estado.NO_VERIFICABLE
        termicoGrave || bateriaCaliente ->
            DiagnosticoStore.Estado.ADVERTENCIA
        libreGb < 0.5 -> DiagnosticoStore.Estado.ADVERTENCIA
        memoria.lowMemory -> DiagnosticoStore.Estado.ADVERTENCIA
        else -> DiagnosticoStore.Estado.CORRECTO
    }
    return prueba(
        "mediciones", "Temperatura, memoria y almacenamiento", estado,
        when {
            estado == DiagnosticoStore.Estado.CORRECTO ->
                "Estado térmico $nombreTermico: el equipo está en rango para " +
                    "medir rendimiento. Una zona interna alta bajo carga no " +
                    "es sobrecalentamiento si Android no restringe."
            termicoGrave || bateriaCaliente ->
                "Android está restringiendo por calor (estado $nombreTermico" +
                    (bateria?.let { ", batería ${String.format(Locale.US, "%.1f", it)} °C" } ?: "") +
                    "); los tiempos pueden alterarse. Deja enfriar el equipo."
            estado == DiagnosticoStore.Estado.NO_VERIFICABLE ->
                "Android no entregó estado térmico ni temperatura de batería."
            else ->
                "Las condiciones pueden alterar los tiempos; revisa memoria " +
                    "y almacenamiento libre."
        },
        "estado térmico=$nombreTermico · batería=" +
            (bateria?.let { String.format(Locale.US, "%.1f °C", it) } ?: "N/D") +
            " · zona máx=" +
            (zonaMaxima?.let {
                "${it.first} ${String.format(Locale.US, "%.1f °C", it.second)}"
            } ?: "N/D") +
            " · carga=$carga · RAM libre=${memoria.availMem / 1048576} MB · " +
            "almacenamiento libre=${String.format(Locale.US, "%.1f", libreGb)} GB",
        hora,
        "Cierra apps pesadas y deja enfriar el equipo antes de comparar tiempos."
    )
}
