/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.ClipData
import androidx.core.content.edit
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Terminal integrada. Conserva la identidad visual del panel principal
 * (LabLegacyBackground, LabHeader, LabCard, LabAction) y solo el contenido
 * interno de la consola usa monoespaciado, como exige el requisito 10.1.
 *
 * La emulación y el PTY provienen de las bibliotecas de Termux (Apache 2.0),
 * sin incrustar la aplicación Termux ni depender de ella.
 */
class TerminalActivity : ComponentActivity() {

    companion object {
        /** Última sesión PTY, expuesta solo para las pruebas instrumentadas. */
        @Volatile
        var sesionPrueba: TerminalSession? = null

        /** Comando que la terminal ejecuta automáticamente al abrirse. */
        const val EXTRA_COMANDO = "comando_automatico"

        /** JSON de resultado que se lee al terminar el comando automático. */
        const val EXTRA_RESULTADO = "resultado_automatico"

        /** Guion .sh que se valida antes de lanzar el comando automático. */
        const val EXTRA_SCRIPT = "script_automatico"

        /** Subtítulo opcional para identificar el flujo automático. */
        const val EXTRA_TITULO = "titulo_automatico"
    }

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
        // Órdenes «segundo-plano» por archivo: vía sin Binder cuando
        // «am broadcast» es rechazado por el servicio activity.
        OrdenesTerminalFondo.iniciar(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val comando = intent.getStringExtra(EXTRA_COMANDO)
        val resultado = intent.getStringExtra(EXTRA_RESULTADO)
        val script = intent.getStringExtra(EXTRA_SCRIPT)
        val titulo = intent.getStringExtra(EXTRA_TITULO)
        setContent {
            AppTypographyScope {
                val palette = rememberLabPalette()
                MiuixAppTheme(palette = palette) {
                    CabinaShell("TERMINAL") {
                    TerminalScreen(
                        palette = palette,
                        onBack = { finish() },
                        comandoAutomatico = comando,
                        resultadoAutomatico = resultado,
                        scriptAutomatico = script,
                        tituloAutomatico = titulo
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalScreen(
    palette: ThemeManager.Palette,
    onBack: () -> Unit,
    comandoAutomatico: String? = null,
    resultadoAutomatico: String? = null,
    scriptAutomatico: String? = null,
    tituloAutomatico: String? = null
) {
    val context = LocalContext.current
    var spec by remember { mutableStateOf<TerminalEnvironment.Spec?>(null) }
    var terminalView by remember { mutableStateOf<TerminalView?>(null) }
    var estado by remember { mutableStateOf("Preparando entorno…") }
    var problema by remember { mutableStateOf<String?>(null) }
    // Varias sesiones PTY conviven: NUEVA SESIÓN no cierra la anterior y los
    // botones S1, S2… permiten alternar entre ellas sin perder su historial.
    val sesiones = remember { mutableStateListOf<SesionAbierta>() }
    var activaId by remember { mutableIntStateOf(0) }
    var siguienteId by remember { mutableIntStateOf(1) }
    val activa = sesiones.firstOrNull { it.id == activaId }
    val session = activa?.session
    // Numeración viva de sesiones: la etiqueta refleja la posición real
    // entre las sesiones abiertas. Al cerrar una, las demás se renumeran
    // (20 abiertas → cerrar la activa deja «Sesión 19»; una sola abierta
    // es siempre «Sesión 1»), sin conservar el número de la última abierta.
    fun etiquetaSesion(id: Int): String {
        val posicion = sesiones.indexOfFirst { it.id == id } + 1
        return "Sesión ${if (posicion > 0) posicion else sesiones.size}"
    }
    var panelComandos by remember { mutableStateOf(false) }
    var panelPersonalizar by remember { mutableStateOf(false) }
    var panelWhatsApp by remember { mutableStateOf(false) }
    var panelPermisos by remember { mutableStateOf(false) }
    // Sesión automática del envío: no se cierra al terminar, para que el
    // usuario pueda leer todos los registros. El resultado solo se declara
    // «completado» si el JSON contiene un messageId real.
    var sesionAutoId by remember { mutableIntStateOf(0) }
    var envioAuto by remember { mutableStateOf<SoundStickerSendFlow.Envio?>(null) }
    var errorAuto by remember { mutableStateOf<String?>(null) }
    var resultadoAutoLeido by remember { mutableStateOf(false) }
    // Confirmación pendiente para acciones destructivas (LIMPIAR/CERRAR/SALIR).
    var confirmacion by remember {
        mutableStateOf<Triple<String, String, () -> Unit>?>(null)
    }
    /**
     * ¿La sesión está ejecutando algo? La automática en curso, o un proceso
     * en primer plano distinto del shell (tpgid de /proc/<pid>/stat).
     * Escribir un comando en una sesión ocupada lo inyectaría en la entrada
     * del programa en curso.
     */
    fun sesionOcupada(item: SesionAbierta): Boolean {
        if (item.id == sesionAutoId && !resultadoAutoLeido) return true
        val pid = item.session.shellPid
        if (pid <= 0) return false
        return try {
            val stat = java.io.File("/proc/$pid/stat").readText()
            val resto = stat.substringAfterLast(')').trim()
                .split(Regex("\\s+"))
            val tpgid = resto.getOrNull(5)?.toIntOrNull() ?: pid
            tpgid != pid
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            false
        }
    }

    fun activaOcupada(): Boolean = activa?.let { sesionOcupada(it) } ?: false


    // La extracción del motor de WhatsApp (≈32 MB) se hace fuera del hilo
    // principal para no bloquear la interfaz. Si falla, se informa sin cerrar
    // la pantalla: la terminal no debe tumbar la app.
    LaunchedEffect(Unit) {
        try {
            spec = withContext(Dispatchers.IO) { TerminalEnvironment.prepare(context) }
            // Si ya hay una sesión vinculada, se mantiene conectada al cerrar
            // la pantalla (servicio en primer plano, con notificación).
            WhatsAppFondo.autoIniciar(context)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            estado = "Entorno no disponible"
            problema = "No se pudo preparar el entorno: ${t.message}"
        }
    }

    // Tamaño de letra de la consola: en sp, persistido y ajustable en pantalla.
    // Antes eran 10 px reales (≈3,8 sp), ilegibles en pantallas de alta densidad.
    val recursos = LocalResources.current
    val prefs = remember { context.getSharedPreferences("terminal", Context.MODE_PRIVATE) }
    var letrasSp by remember {
        mutableIntStateOf(prefs.getInt("font_sp", 9).coerceIn(MIN_LETRAS_SP, MAX_LETRAS_SP))
    }
    // La escala global de TEMAS → TIPOGRAFÍA multiplica también la consola;
    // el botón propio de la terminal sigue ajustando el valor base.
    val apariencia by AppearanceStore.estado.collectAsStateWithLifecycle()
    val factorGlobal = apariencia.typography.sizeSp / UiText.FUNCTION_SP
    fun letrasPx(valorSp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            (valorSp * factorGlobal).coerceIn(MIN_LETRAS_SP.toFloat(), 40f),
            recursos.displayMetrics
        ).toInt()
    // Nombre del prompt («sticker>» por defecto), personalizable desde
    // PERSONALIZAR y persistido entre aperturas.
    var promptNombre by remember {
        mutableStateOf(prefs.getString("prompt_nombre", "sticker") ?: "sticker")
    }
    fun guardarPrompt(nombreCrudo: String) {
        // Sin comillas ni saltos: el nombre va dentro de export PS1='…'
        // y en el entorno; un nombre con ' rompería la sesión ociosa.
        val nombre = nombreCrudo.filter {
            it.isLetterOrDigit() || it in " _-."
        }.trim().take(24).ifBlank { "sticker" }
        promptNombre = nombre
        prefs.edit { putString("prompt_nombre", nombre) }
        // Se aplica ya a las sesiones interactivas OCIOSAS (no a la
        // automática ni a una ocupada ejecutando algo: interrumpirla con
        // Ctrl+C destruiría su trabajo) y las nuevas nacen con él desde
        // el entorno (STICKER_PROMPT).
        for (item in sesiones.toList()) {
            if (item.id != sesionAutoId && !sesionOcupada(item)) {
                item.session.write("\u0015export PS1='$nombre> '\r")
            }
        }
        panelPersonalizar = false
        terminalView?.requestFocus()
    }
    fun cambiarLetras(delta: Int) {
        letrasSp = (letrasSp + delta).coerceIn(MIN_LETRAS_SP, MAX_LETRAS_SP)
        prefs.edit { putInt("font_sp", letrasSp) }
    }

    LaunchedEffect(letrasSp, apariencia.typography) {
        // Primero el tamaño (crea el renderer) y después la familia.
        terminalView?.setTextSize(letrasPx(letrasSp))
        val sintesis = AppearanceStore.sintesisActual(context)
        terminalView?.setTypeface(
            AppearanceStore.fuenteActual(context),
            sintesis.negritaSintetica, sintesis.inclinacion
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            // Al salir de la terminal se cierran todas las sesiones locales.
            for (item in sesiones.toList()) item.session.finishIfRunning()
        }
    }

    fun mostrarTeclado() {
        val view = terminalView ?: return
        view.requestFocus()
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE)
            as? InputMethodManager ?: return
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }


    fun enviar(comando: String) {
        val actual = session
        if (actual == null) {
            problema = "La sesión no está iniciada."
            return
        }
        if (activaOcupada()) {
            problema = "La sesión está ocupada ejecutando un proceso. " +
                "Espera a que termine, cancélalo con CTRL+C o abre NUEVA SESIÓN."
            return
        }
        // Ctrl+U limpia una línea a medio escribir: sin esto el
        // comando del botón se pegaba a lo tecleado y ejecutaba otra
        // cosa («sticker ay» + «sticker diagnostico»).
        actual.write("\u0015" + comando + "\r")
        terminalView?.requestFocus()
    }

    fun escribir(comando: String) {
        val actual = session
        if (actual == null) {
            problema = "La sesión no está iniciada."
            return
        }
        if (activaOcupada()) {
            problema = "La sesión está ocupada ejecutando un proceso. " +
                "Espera a que termine, cancélalo con CTRL+C o abre NUEVA SESIÓN."
            return
        }
        actual.write(comando)
        terminalView?.requestFocus()
        mostrarTeclado()
    }

    fun ocultarTeclado() {
        val view = terminalView ?: return
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE)
            as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    fun ejecutarOInsertar(comando: String, ejecutar: Boolean) {
        panelComandos = false
        if (ejecutar) {
            ocultarTeclado()
            enviar(comando)
        } else {
            escribir(comando)
        }
    }

    fun crearCliente(view: TerminalView): TerminalSessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            view.onScreenUpdated()
        }

        override fun onTitleChanged(changedSession: TerminalSession) = Unit

        override fun onSessionFinished(finishedSession: TerminalSession) {
            val indice = sesiones.indexOfFirst { it.session === finishedSession }
            if (indice < 0) return
            val item = sesiones[indice]
            if (item.id == sesionAutoId) {
                // La sesión automática terminó: se conserva en pantalla para
                // poder leer los registros y se valida el JSON real.
                if (!resultadoAutoLeido) {
                    resultadoAutoLeido = true
                    envioAuto = resultadoAutomatico
                        ?.let { SoundStickerSendFlow.leerEnvio(java.io.File(it)) }
                    envioAuto?.let {
                        SoundStickerSendFlow.registrarEtapas(context, it)
                    }
                    val codigo = finishedSession.exitStatus
                    errorAuto = when {
                        envioAuto?.ok == true -> null
                        codigo == 127 -> "El guion no llegó a ejecutarse (código 127). " +
                                "La terminal no pudo abrir el archivo del envío."
                        else -> envioAuto?.error
                    }
                    estado = when {
                        envioAuto?.ok == true -> when (envioAuto?.estado) {
                            "entregado" -> "Envío entregado."
                            else -> "Envío aceptado por el servidor."
                        }
                        errorAuto != null -> "Error de compatibilidad o envío."
                        envioAuto == null -> "Error: no se recibió confirmación."
                        else -> "Error de compatibilidad o envío."
                    }
                }
                return
            }
            sesiones.removeAt(indice)
            if (activaId != item.id) return
            val siguiente = sesiones.getOrNull(indice) ?: sesiones.lastOrNull()
            if (siguiente == null) {
                activaId = 0
                TerminalActivity.sesionPrueba = null
                terminalView?.attachSession(null)
                estado = "Sin sesión abierta"
            } else {
                activaId = siguiente.id
                terminalView?.attachSession(siguiente.session)
                TerminalActivity.sesionPrueba = siguiente.session
                estado = etiquetaSesion(siguiente.id)
            }
        }

        override fun onCopyTextToClipboard(
            session: TerminalSession,
            text: String
        ) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("terminal", text))
        }

        override fun onPasteTextFromClipboard(
            session: TerminalSession
        ) {
            // 97: pegar de verdad (antes era un no-op). Se limita el
            // tamaño y se normalizan saltos a CR, como un terminal.
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                as? ClipboardManager ?: return
            val texto = cm.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()
                ?: return
            if (texto.isEmpty()) return
            session.write(
                texto.take(65536).replace("\r\n", "\r").replace('\n', '\r')
            )
        }

        override fun onBell(session: TerminalSession) = Unit
        override fun onColorsChanged(session: TerminalSession) = Unit
        override fun onTerminalCursorStateChange(visible: Boolean) = Unit
        override fun getTerminalCursorStyle(): Int =
            com.termux.terminal.TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK
        override fun logError(tag: String, message: String) = Unit
        override fun logWarn(tag: String, message: String) = Unit
        override fun logInfo(tag: String, message: String) = Unit
        override fun logDebug(tag: String, message: String) = Unit
        override fun logVerbose(tag: String, message: String) = Unit
        override fun logStackTraceWithMessage(
            tag: String,
            message: String,
            e: Exception
        ) = Unit

        override fun logStackTrace(tag: String, e: Exception) = Unit
}

    fun crearSesion(automatica: Boolean = false) {
        val entorno = spec
        if (entorno == null) {
            if (!automatica) {
                problema = "El entorno de la terminal aún se está " +
                    "preparando; espera un momento y pulsa NUEVA SESIÓN."
            }
            return
        }
        val view = terminalView ?: return
        // 97: tope de sesiones vivas; cada una es un proceso PTY.
        if (!automatica && sesiones.size >= MAX_SESIONES) {
            estado = "Máximo de $MAX_SESIONES sesiones; cierra una primero."
            return
        }
        if (automatica && scriptAutomatico != null) {
            val archivoGuion = java.io.File(scriptAutomatico)
            val problemaGuion = TerminalScriptManager.validar(archivoGuion)
            if (problemaGuion != null) {
                problema = "No se pudo ejecutar el envío: $problemaGuion"
                estado = "No se pudo ejecutar el envío."
                return
            }
            if (!TerminalScriptManager.reclamarEjecucion(context, archivoGuion)) {
                // La pantalla se recreó (rotación, tema, muerte del proceso):
                // el guion ya se lanzó y no se repite para no duplicar el
                // envío. Se muestra el resultado real si ya está escrito.
                resultadoAutoLeido = true
                envioAuto = resultadoAutomatico
                    ?.let { SoundStickerSendFlow.leerEnvio(java.io.File(it)) }
                    envioAuto?.let {
                        SoundStickerSendFlow.registrarEtapas(context, it)
                    }
                estado = when {
                    envioAuto?.ok == true -> "El envío ya se había completado."
                    envioAuto != null -> "El envío ya se había ejecutado."
                    else -> "El envío ya se había iniciado; no se repite."
                }
                return
            }
        }
        try {
            val id = siguienteId
            // El JNI de la terminal NO antepone el shell a argv: argv[0] debe
            // ser el propio intérprete. Con solo "-c", mksh interpreta el
            // comando como un nombre de archivo y termina con código 127.
            val argumentos = if (automatica && comandoAutomatico != null) {
                arrayOf(entorno.shell, "-c", comandoAutomatico)
            } else {
                arrayOf(entorno.shell, "-i")
            }
            if (automatica && comandoAutomatico != null) {
                sesionAutoId = id
                estado = "Ejecutando envío automático…"
            }
            val entornoSesion = entorno.env
                .filterNot { it.startsWith("STICKER_PROMPT=") }
                .toTypedArray() + "STICKER_PROMPT=$promptNombre"
            val nueva = TerminalSession(
                entorno.shell,
                entorno.cwd,
                argumentos,
                entornoSesion,
                4000,
                crearCliente(view)
            )
            siguienteId = id + 1
            sesiones.add(SesionAbierta(id, nueva))
            activaId = id
            if (!automatica || comandoAutomatico == null) {
                estado = etiquetaSesion(id)
            }
            view.attachSession(nueva)
            TerminalActivity.sesionPrueba = nueva
            problema = null
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            problema = "No se pudo iniciar la terminal: ${t.message}"
        }
    }

    fun activarSesion(id: Int) {
        val item = sesiones.firstOrNull { it.id == id } ?: return
        activaId = id
        terminalView?.attachSession(item.session)
        TerminalActivity.sesionPrueba = item.session
        estado = etiquetaSesion(id)
        terminalView?.requestFocus()
    }

    fun cerrarSesionActual() {
        val item = activa
        if (item == null) {
            problema = "No hay sesión abierta que cerrar."
            return
        }
        val indice = sesiones.indexOf(item)
        if (indice < 0) return
        sesiones.removeAt(indice)
        item.session.finishIfRunning()
        val siguiente = sesiones.getOrNull(indice) ?: sesiones.lastOrNull()
        if (siguiente == null) {
            activaId = 0
            TerminalActivity.sesionPrueba = null
            terminalView?.attachSession(null)
            estado = "Sin sesión abierta"
            ocultarTeclado()
        } else {
            activaId = siguiente.id
            terminalView?.attachSession(siguiente.session)
            TerminalActivity.sesionPrueba = siguiente.session
            estado = etiquetaSesion(siguiente.id)
        }
    }

    LaunchedEffect(spec, terminalView) {
        if (sesiones.isEmpty() && spec != null && terminalView != null) {
            crearSesion(automatica = comandoAutomatico != null)
        }
    }

    // Tras un envío verificado se abre WhatsApp para que el usuario vea el
    // chat. El destinatario ya se eligió en la app por JID real, porque
    // WhatsApp no ofrece un selector público que conserve el sound sticker.
    // El panel de resultado sigue disponible al volver.
    LaunchedEffect(envioAuto?.ok) {
        if (envioAuto?.ok == true) {
            estado = "Abriendo WhatsApp…"
            (context as? android.app.Activity)?.let {
                WhatsAppIntegrationManager.openWhatsApp(it)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
        ) {
            LabHeader(
                palette = palette,
                title = "TERMINAL",
                subtitle = tituloAutomatico ?: "",
                onBack = onBack
            )
            Spacer(Modifier.height(12.dp))

            LabCard(
                palette = palette,
                number = "",
                title = "",
                sectionColor = Color(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    LabSectionLabel(estado, palette)
                    Spacer(Modifier.weight(1f))
                    LabAction(
                        label = "−",
                        style = LabActionStyle.OUTLINE_MUTED,
                        palette = palette,
                        onClick = { cambiarLetras(-1) },
                        compact = true,
                        mini = true,
                        modifier = Modifier.width(30.dp)
                    )
                    // Valor centrado uniformemente entre los botones − y +.
                    Text(
                        "$letrasSp sp",
                        color = Color(palette.accent),
                        fontSize = fsp(12f),
                        fontWeight = pesoGlobal(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.width(56.dp)
                    )
                    LabAction(
                        label = "+",
                        style = LabActionStyle.OUTLINE_MUTED,
                        palette = palette,
                        onClick = { cambiarLetras(1) },
                        compact = true,
                        mini = true,
                        modifier = Modifier.width(30.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    LabAction(
                        label = "TECLADO",
                        style = LabActionStyle.OUTLINE_ACCENT,
                        palette = palette,
                        onClick = { mostrarTeclado() },
                        compact = true
                    )
                }
                if (sesiones.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for ((indice, item) in sesiones.withIndex()) {
                            LabAction(
                                label = "S${indice + 1}",
                                style = if (item.id == activaId) {
                                    LabActionStyle.OUTLINE_ACCENT
                                } else {
                                    LabActionStyle.OUTLINE_MUTED
                                },
                                palette = palette,
                                onClick = { activarSesion(item.id) },
                                compact = true
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("terminal_host")
                ) {
                    val entorno = spec
                    if (entorno == null) {
                        Text(
                            problema ?: "Preparando el entorno de la terminal…",
                            color = Color(if (problema == null) palette.muted else palette.red),
                            fontSize = fsp(11f),
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                aplicarColores(palette)
                                val view = TerminalView(ctx, null)
                                view.setBackgroundColor(palette.bg)
                                view.setTextSize(letrasPx(letrasSp))
                                val sintesisTerminal = AppearanceStore.sintesisActual(ctx)
                                view.setTypeface(
                                    AppearanceStore.fuenteActual(ctx),
                                    sintesisTerminal.negritaSintetica,
                                    sintesisTerminal.inclinacion
                                )
                                view.isFocusable = true
                                view.isFocusableInTouchMode = true
                                terminalView = view

                                view.setTerminalViewClient(object : TerminalViewClient {
                                    override fun onScale(scale: Float) = scale
                                    override fun onSingleTapUp(e: MotionEvent) = mostrarTeclado()
                                    override fun shouldBackButtonBeMappedToEscape() = false
                                    override fun shouldEnforceCharBasedInput() = false
                                    override fun shouldUseCtrlSpaceWorkaround() = false
                                    override fun isTerminalViewSelected() = view.hasFocus()
                                    override fun copyModeChanged(copyMode: Boolean) = Unit
                                    override fun onKeyDown(
                                        keyCode: Int,
                                        e: KeyEvent,
                                        session: TerminalSession
                                    ) = false

                                    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
                                    override fun onLongPress(event: MotionEvent) = false
                                    override fun readControlKey() = false
                                    override fun readAltKey() = false
                                    override fun readShiftKey() = false
                                    override fun readFnKey() = false
                                    override fun onCodePoint(
                                        codePoint: Int,
                                        ctrlDown: Boolean,
                                        session: TerminalSession
                                    ) = false

                                    override fun onEmulatorSet() {
                                        if (activaId > 0 &&
                                            sesiones.any { it.id == activaId }
                                        ) {
                                            estado = etiquetaSesion(activaId)
                                        }
                                    }

                                    override fun logError(tag: String, message: String) = Unit
                                    override fun logWarn(tag: String, message: String) = Unit
                                    override fun logInfo(tag: String, message: String) = Unit
                                    override fun logDebug(tag: String, message: String) = Unit
                                    override fun logVerbose(tag: String, message: String) = Unit
                                    override fun logStackTraceWithMessage(
                                        tag: String,
                                        message: String,
                                        e: Exception
                                    ) = Unit

                                    override fun logStackTrace(tag: String, e: Exception) = Unit
                                })

                                view
                            }
                        )
                        if (spec != null && sesiones.isEmpty()) {
                            Text(
                                "No hay ninguna sesión abierta.\n" +
                                    "Pulsa NUEVA SESIÓN para crear una.",
                                color = Color(palette.muted),
                                fontSize = fsp(11f),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            if (resultadoAutoLeido) {
                Spacer(Modifier.height(10.dp))
                val envio = envioAuto
                LabCard(
                    palette = palette,
                    number = "02",
                    title = "RESULTADO DEL ENVÍO",
                    sectionColor = Color(
                        if (envio?.ok == true) palette.green else palette.red
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val parcial = envio != null && !envio.ok &&
                        envio.destinos.isNotEmpty() && envio.correctos > 0
                    Text(
                        when {
                            envio == null -> "Error de compatibilidad o envío."
                            envio.ok -> "Envío confirmado. " + envio.estadoLegible
                            parcial -> "Envío parcial. " + envio.estadoLegible
                            else -> "Error de compatibilidad o envío."
                        },
                        color = Color(
                            when {
                                envio?.ok == true -> palette.green
                                parcial -> palette.amber
                                else -> palette.red
                            }
                        ),
                        fontSize = fsp(12f),
                        fontWeight = pesoGlobal()
                    )
                    if (envio != null && envio.destinos.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Destinatarios: ${envio.totalDestinos}" +
                                " · correctos: ${envio.correctos}" +
                                " · con fallos: ${envio.conFallos}",
                            color = Color(palette.text),
                            fontSize = fsp(10f),
                            fontWeight = pesoGlobal()
                        )
                        envio.destinos.forEach { destino ->
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "• ${destino.nombre} · ${destino.tipo}\n" +
                                    "  ${destino.jid}\n" +
                                    "  ${if (destino.ok) "Correcto" else "Con fallos"}" +
                                    " · ${destino.resumenLegible}",
                                color = Color(
                                    if (destino.ok) palette.green else palette.red
                                ),
                                fontSize = fsp(9f)
                            )
                            destino.mensajes.forEach { mensaje ->
                                Text(
                                    "   ${mensaje.nombre ?: mensaje.archivo ?: "sticker"}" +
                                        " · ${mensaje.estadoLegible}" +
                                        (mensaje.messageId?.let { "\n   Mensaje: $it" } ?: "") +
                                        (mensaje.stickerMessageId
                                            ?.let { "\n   Sticker: $it" } ?: "") +
                                        (mensaje.audioMessageId
                                            ?.let { "\n   Audio: $it" } ?: ""),
                                    color = Color(palette.muted),
                                    fontSize = fsp(8f)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Fase: ${envio.faseLegible}" +
                                "\nReproducción: ${envio.reproduccionLegible}",
                            color = Color(palette.muted),
                            fontSize = fsp(8f)
                        )
                        envio.error?.let {
                            Text(it, color = Color(palette.red), fontSize = fsp(9f))
                        }
                    } else if (envio != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Destinatario: " + (envio.destinoNombre ?: "sin nombre") +
                                " · " + (envio.destinoTipo ?: "?") +
                                "\nJID: " + (envio.jid ?: "sin JID") +
                                "\nContenido: " + envio.entregaLegible +
                                "\nFase: " + envio.faseLegible +
                                "\nAceptación: " + envio.estadoLegible +
                                "\nEntrega: " + envio.reciboEntregaLegible +
                                "\nLectura: " + envio.reciboLecturaLegible +
                                "\nReproducción: " + envio.reproduccionLegible +
                                (envio.operacionId?.let { "\nOperación: $it" } ?: ""),
                            color = Color(palette.text),
                            fontSize = fsp(9f)
                        )
                        Text(
                            "Confirmados por WhatsApp: ${envio.enviados}" +
                                if (envio.fallidos > 0) " · fallidos: ${envio.fallidos}" else "",
                            color = Color(palette.muted),
                            fontSize = fsp(9f)
                        )
                        envio.messageId?.let {
                            Text(
                                "Mensaje: $it",
                                color = Color(palette.muted),
                                fontSize = fsp(8f),
                            )
                        }
                        if (envio.separado) {
                            Text(
                                "Sticker: ${envio.stickerMessageId ?: "?"}\n" +
                                    "Audio: ${envio.audioMessageId ?: "?"}",
                                color = Color(palette.muted),
                                fontSize = fsp(8f),
                            )
                        }
                        envio.error?.let {
                            Text(
                                it,
                                color = Color(palette.red),
                                fontSize = fsp(9f)
                            )
                        }
                    } else {
                        Text(
                            errorAuto ?: ("El motor no dejó un resultado verificable. " +
                                "No se puede afirmar que el envío se completara."),
                            color = Color(palette.muted),
                            fontSize = fsp(9f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LabAction(
                            label = "ABRIR WHATSAPP",
                            style = LabActionStyle.OUTLINE_GREEN,
                            palette = palette,
                            onClick = {
                                (context as? android.app.Activity)?.let {
                                    WhatsAppIntegrationManager.openWhatsApp(it)
                                }
                            },
                            compact = true,
                            modifier = Modifier.weight(1f)
                        )
                        LabAction(
                            label = "VOLVER",
                            style = LabActionStyle.OUTLINE_ACCENT,
                            palette = palette,
                            // VOLVER regresa a la terminal sin cerrarla:
                            // solo se oculta el resultado; la sesión y su
                            // información quedan intactas para leerlas.
                            // Salir de la terminal es solo con SALIR.
                            onClick = { resultadoAutoLeido = false },
                            compact = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (!resultadoAutoLeido && envioAuto != null) {
                Spacer(Modifier.height(10.dp))
                LabAction(
                    label = "VER RESULTADO DEL ENVÍO",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    onClick = { resultadoAutoLeido = true },
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            problema?.let { texto ->
                Spacer(Modifier.height(10.dp))
                LabMessage(
                    text = texto,
                    palette = palette,
                    color = Color(palette.red),
                    onDismiss = { problema = null }
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LabAction(
                    label = "AYUDA",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette,
                    onClick = { enviar("sticker ayuda") },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "DIAGNÓSTICO",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    onClick = { enviar("sticker diagnostico") },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "ESTADO AUDIO",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = { enviar("sticker audio estado") },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                // PERSONALIZAR ocupa el lugar de COMANDOS en la
                // cuadrícula, mismo tamaño y estética; los comandos
                // siguen existiendo en la terminal y en AYUDA.
                LabAction(
                    label = "PERSONALIZAR",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette,
                    onClick = { panelPersonalizar = true },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LabAction(
                    label = "WHATSAPP",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    onClick = { panelWhatsApp = true },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "ESTADO",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = { enviar("sticker whatsapp estado") },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "NUEVA SESIÓN",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = { crearSesion() },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "PERMISOS",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette,
                    onClick = { panelPermisos = true },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LabAction(
                    label = "LIMPIAR",
                    style = LabActionStyle.OUTLINE_MUTED,
                    palette = palette,
                    onClick = {
                        confirmacion = Triple(
                            "LIMPIAR RESTOS",
                            "Se borrarán candados obsoletos, códigos de " +
                                "vinculación pendientes y credenciales " +
                                "incompletas si no hay sesión vinculada. " +
                                "La sesión vinculada no se toca. ¿Continuar?"
                        ) { enviar("sticker whatsapp limpiar") }
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "CTRL+C",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = {
                        if (session == null) {
                            problema = "No hay sesión abierta. " +
                                "Pulsa NUEVA SESIÓN para crear una."
                        } else {
                            session?.write("\u0003")
                            terminalView?.requestFocus()
                        }
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "CERRAR",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = {
                        if (activaOcupada()) {
                            confirmacion = Triple(
                                "CERRAR SESIÓN OCUPADA",
                                "Esta sesión está ejecutando un proceso y " +
                                    "se interrumpirá al cerrarla. ¿Continuar?"
                            ) { cerrarSesionActual() }
                        } else {
                            cerrarSesionActual()
                        }
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "SALIR",
                    style = LabActionStyle.OUTLINE_RED,
                    palette = palette,
                    onClick = {
                        val ocupadas = sesiones.count { sesionOcupada(it) }
                        if (ocupadas > 0) {
                            confirmacion = Triple(
                                "SALIR DE LA TERMINAL",
                                "Hay $ocupadas sesión(es) ejecutando " +
                                    "procesos; al salir se cierran TODAS " +
                                    "las sesiones y se interrumpen. ¿Continuar?"
                            ) { onBack() }
                        } else {
                            onBack()
                        }
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Los binarios viven en lib/ del APK; los guiones se interpretan.",
                color = Color(palette.muted),
                fontSize = fsp(7.5f),
            )
        }

        confirmacion?.let { (titulo, texto, accion) ->
            // Mismo diseño e interfaz que el diálogo de actualización
            // detectada: PanelEnvio principal, cabecera con icono
            // animado y «×», texto y botones BotonEnvio; temas,
            // contornos y tipografía se aplican igual. Ancho 92 %,
            // como la ventana de actualización.
            Dialog(
                onDismissRequest = { confirmacion = null },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false
                )
            ) {
                val contextoDialogo = LocalContext.current
                Column(
                    Modifier
                        .fillMaxWidth(0.92f)
                        .verticalScroll(rememberScrollState())
                ) {
                    PanelEnvio(
                        palette,
                        variantePrincipal = true,
                        rellenoHorizontal = 20,
                        rellenoVertical = 18
                    ) {
                        AyudaModoActualizacionCompose.Cabecera(
                            null, 16f, "contraste", titulo, 13f, true
                        ) { confirmacion = null }
                        TextoEnvio(
                            texto,
                            palette.text,
                            tamanoBase = AppearanceStore.descripcionesSp(),
                            descripcion = true,
                            modifier = Modifier.padding(
                                top = 12.dp, bottom = 4.dp
                            )
                        )
                        BotonEnvio(
                            "SÍ, CONTINUAR",
                            estiloAccionPrincipal(
                                contextoDialogo, "SÍ, CONTINUAR", true,
                                palette.red, palette.red, palette
                            ),
                            margenSuperiorDp = 6,
                            rellenoHorizontal = 14,
                            rellenoVertical = 10,
                            espaciadoLetras = true,
                            onClick = {
                                confirmacion = null
                                accion()
                            }
                        )
                        BotonEnvio(
                            "CANCELAR",
                            estiloAccionPrincipal(
                                contextoDialogo, "CANCELAR", false,
                                palette.text, palette.text, palette
                            ),
                            margenSuperiorDp = 6,
                            rellenoHorizontal = 14,
                            rellenoVertical = 10,
                            espaciadoLetras = true,
                            onClick = { confirmacion = null }
                        )
                    }
                }
            }
        }
        if (panelPersonalizar) {
            PanelPersonalizarPrompt(
                palette = palette,
                nombreActual = promptNombre,
                onCerrar = { panelPersonalizar = false },
                onGuardar = { nombre -> guardarPrompt(nombre) }
            )
        }
        if (panelComandos) {
            PanelComandos(
                palette = palette,
                onCerrar = { panelComandos = false },
                onAccion = { comando, ejecutar -> ejecutarOInsertar(comando, ejecutar) }
            )
        }
        if (panelPermisos) {
            PanelPermisos(
                palette = palette,
                onCerrar = { panelPermisos = false }
            )
        }
        if (panelWhatsApp) {
            PanelWhatsApp(
                palette = palette,
                onCerrar = { panelWhatsApp = false },
                onComando = { comando ->
                    panelWhatsApp = false
                    ocultarTeclado()
                    enviar(comando)
                }
            )
        }
    }
}

/**
 * Límites del tamaño de letra de la consola, en sp. El máximo permite usar la
 * terminal con poca vista; el mínimo mantiene al menos ~90 columnas.
 */
private const val MIN_LETRAS_SP = 7
private const val MAX_LETRAS_SP = 18
private const val MAX_SESIONES = 8

/** Aplica la paleta del tema al esquema del emulador antes de crearlo. */
private fun aplicarColores(palette: ThemeManager.Palette) {
    val colors = TerminalColors.COLOR_SCHEME.mDefaultColors
    colors[TextStyle.COLOR_INDEX_FOREGROUND] = palette.text
    colors[TextStyle.COLOR_INDEX_BACKGROUND] = palette.bg
    colors[TextStyle.COLOR_INDEX_CURSOR] = palette.accent
    // El negro ANSI puro desaparece sobre fondos oscuros: se deriva del tema.
    colors[0] = labBlend(palette.bg, palette.text, 0.28f).toArgb()
}

/** Una sesión PTY abierta, independiente de las demás. */
private data class SesionAbierta(val id: Int, val session: TerminalSession)
