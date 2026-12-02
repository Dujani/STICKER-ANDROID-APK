package com.dujani.soundsticker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            val palette = rememberLabPalette()
            TerminalScreen(palette = palette, onBack = { finish() })
        }
    }
}

@Composable
private fun TerminalScreen(palette: ThemeManager.Palette, onBack: () -> Unit) {
    val context = LocalContext.current
    var spec by remember { mutableStateOf<TerminalEnvironment.Spec?>(null) }
    var session by remember { mutableStateOf<TerminalSession?>(null) }
    var terminalView by remember { mutableStateOf<TerminalView?>(null) }
    var estado by remember { mutableStateOf("Preparando entorno…") }
    var problema by remember { mutableStateOf<String?>(null) }
    var reinicios by remember { mutableIntStateOf(0) }
    var panelComandos by remember { mutableStateOf(false) }
    var panelWhatsApp by remember { mutableStateOf(false) }

    // La extracción del motor de WhatsApp (≈32 MB) se hace fuera del hilo
    // principal para no bloquear la interfaz. Si falla, se informa sin cerrar
    // la pantalla: la terminal no debe tumbar la app.
    LaunchedEffect(Unit) {
        try {
            spec = withContext(Dispatchers.IO) { TerminalEnvironment.prepare(context) }
        } catch (t: Throwable) {
            estado = "Entorno no disponible"
            problema = "No se pudo preparar el entorno: ${t.message}"
        }
    }

    // Tamaño de letra de la consola: en sp, persistido y ajustable en pantalla.
    // Antes eran 10 px reales (≈3,8 sp), ilegibles en pantallas de alta densidad.
    val prefs = remember { context.getSharedPreferences("terminal", Context.MODE_PRIVATE) }
    var letrasSp by remember {
        mutableIntStateOf(prefs.getInt("font_sp", 9).coerceIn(MIN_LETRAS_SP, MAX_LETRAS_SP))
    }
    fun letrasPx(valorSp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            valorSp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    fun cambiarLetras(delta: Int) {
        letrasSp = (letrasSp + delta).coerceIn(MIN_LETRAS_SP, MAX_LETRAS_SP)
        prefs.edit().putInt("font_sp", letrasSp).apply()
    }

    LaunchedEffect(letrasSp) {
        terminalView?.setTextSize(letrasPx(letrasSp))
    }

    DisposableEffect(Unit) {
        onDispose { session?.finishIfRunning() }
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
        actual.write(comando + "\r")
        terminalView?.requestFocus()
    }

    fun escribir(comando: String) {
        val actual = session
        if (actual == null) {
            problema = "La sesión no está iniciada."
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

    Box(Modifier.fillMaxSize()) {
        LabLegacyBackground(palette)
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
        ) {
            LabHeader(
                palette = palette,
                title = "TERMINAL INTEGRADA",
                subtitle = "entorno privado · consola local",
                onBack = onBack
            )
            Spacer(Modifier.height(12.dp))

            LabCard(
                palette = palette,
                number = "01",
                title = "SESIÓN LOCAL",
                sectionColor = Color(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    LabSectionLabel(estado, palette)
                    Spacer(Modifier.weight(1f))
                    LabAction(
                        label = "A−",
                        style = LabActionStyle.OUTLINE_MUTED,
                        palette = palette,
                        onClick = { cambiarLetras(-1) },
                        compact = true
                    )
                    Spacer(Modifier.width(6.dp))
                    LabAction(
                        label = "A+",
                        style = LabActionStyle.OUTLINE_MUTED,
                        palette = palette,
                        onClick = { cambiarLetras(1) },
                        compact = true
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
                            fontSize = 11.sp,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                    key(reinicios) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                aplicarColores(palette)
                                val view = TerminalView(ctx, null)
                                view.setBackgroundColor(palette.bg)
                                view.setTextSize(letrasPx(letrasSp))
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
                                        estado = "Sesión activa · sh"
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

                                val client = object : TerminalSessionClient {
                                    override fun onTextChanged(changedSession: TerminalSession) {
                                        view.onScreenUpdated()
                                    }

                                    override fun onTitleChanged(changedSession: TerminalSession) = Unit

                                    override fun onSessionFinished(
                                        finishedSession: TerminalSession
                                    ) {
                                        if (session === finishedSession) {
                                            estado = "La sesión ha terminado"
                                        }
                                    }

                                    override fun onCopyTextToClipboard(
                                        session: TerminalSession,
                                        text: String
                                    ) {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE)
                                            as? ClipboardManager ?: return
                                        cm.setPrimaryClip(ClipData.newPlainText("terminal", text))
                                    }

                                    override fun onPasteTextFromClipboard(
                                        session: TerminalSession
                                    ) = Unit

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

                                try {
                                    val nueva = TerminalSession(
                                        entorno.shell,
                                        entorno.cwd,
                                        arrayOf("-i"),
                                        entorno.env,
                                        4000,
                                        client
                                    )
                                    view.attachSession(nueva)
                                    session = nueva
                                    estado = "Sesión activa · sh"
                                    problema = null
                                } catch (t: Throwable) {
                                    problema = "No se pudo iniciar la terminal: ${t.message}"
                                }
                                view
                            }
                        )
                    }
                    }
                }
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

            Spacer(Modifier.height(12.dp))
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
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LabAction(
                    label = "COMANDOS",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette,
                    onClick = { panelComandos = true },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "WHATSAPP",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    onClick = { panelWhatsApp = true },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "NUEVA SESIÓN",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = {
                        session?.finishIfRunning()
                        reinicios += 1
                    },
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
                        session?.write("\u001b[2J\u001b[H")
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "CTRL+C",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = {
                        // Envía la interrupción real al PTY: cancela la
                        // vinculación por QR o una tarea en curso sin cerrar
                        // la sesión ni la aplicación.
                        session?.write("\u0003")
                        terminalView?.requestFocus()
                    },
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "CERRAR",
                    style = LabActionStyle.OUTLINE_RED,
                    palette = palette,
                    onClick = onBack,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Los binarios viven en lib/ del APK; los guiones se interpretan con sh.",
                color = Color(palette.muted),
                fontSize = 7.5.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        if (panelComandos) {
            PanelComandos(
                palette = palette,
                onCerrar = { panelComandos = false },
                onAccion = { comando, ejecutar -> ejecutarOInsertar(comando, ejecutar) }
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
                },
                onCancelar = {
                    panelWhatsApp = false
                    ocultarTeclado()
                    session?.write("\u0003")
                    terminalView?.requestFocus()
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

/** Aplica la paleta del tema al esquema del emulador antes de crearlo. */
private fun aplicarColores(palette: ThemeManager.Palette) {
    val colors = TerminalColors.COLOR_SCHEME.mDefaultColors
    colors[TextStyle.COLOR_INDEX_FOREGROUND] = palette.text
    colors[TextStyle.COLOR_INDEX_BACKGROUND] = palette.bg
    colors[TextStyle.COLOR_INDEX_CURSOR] = palette.accent
    // El negro ANSI puro desaparece sobre fondos oscuros: se deriva del tema.
    colors[0] = labBlend(palette.bg, palette.text, 0.28f).toArgb()
}
