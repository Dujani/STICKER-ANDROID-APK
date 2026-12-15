package com.dujani.soundsticker

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Configuración de Telegram dentro del centro de diagnóstico.
 *
 * Flujo automático pedido por Dujani: pega el token tal cual (suelto, con
 * «bot» delante o la URL completa de la API) y la app lo extrae, lo valida
 * con getMe y detecta los chats donde está el bot sin pasos extra. Al
 * elegir un chat la lista desaparece. Sin casillas ni selectores: el envío
 * automático de informes, la doble representación y la gravedad automática
 * quedan activos siempre; cada fallo detectado se informa con agrupación
 * anti-duplicados. El token se guarda cifrado tras la prueba real y
 * persiste en todas las actualizaciones sin volver a pedirlo.
 */
@Composable
fun SeccionTelegram(palette: ThemeManager.Palette) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(ConfigTelegram()) }
    var token by remember { mutableStateOf("") }
    var bot by remember { mutableStateOf<TelegramBot.BotInfo?>(null) }
    var chats by remember { mutableStateOf<List<TelegramBot.ChatInfo>>(emptyList()) }
    var chatElegido by remember { mutableStateOf<TelegramBot.ChatInfo?>(null) }
    var cambiando by remember { mutableStateOf(false) }
    var estado by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var colaTexto by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var endpointTexto by remember { mutableStateOf<String?>(null) }
    var ultimoTokenValidado by remember { mutableStateOf("") }

    fun cargar() {
        config = AlmacenTelegram.leer(context)
        colaTexto = ColaInformes.estadoTexto(context)
        endpoint = ServicioInformes.endpoint(context)
    }

    suspend fun detectar(tokenReal: String) {
        val (detectados, error) = withContext(Dispatchers.IO) {
            TelegramBot.detectarChats(context, tokenReal)
        }
        chats = if (chatElegido == null) detectados else emptyList()
        estado = when {
            error != null -> TelegramBot.mensajeError(error)
            detectados.isEmpty() ->
                "Bot válido, pero aún no se detectan chats: escribe un " +
                    "mensaje en el chat donde está tu bot (o agrégalo al " +
                    "grupo/canal como administrador con permiso de " +
                    "publicación, escribe allí un mensaje) y toca " +
                    "DETECTAR CHATS."
            else ->
                "Chats donde está agregado tu bot: toca uno para " +
                    "elegirlo. Al elegirlo, la lista desaparece."
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { cargar() }
    }
    // El token escrito no queda en memoria al salir de la sección.
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { token = ""; ultimoTokenValidado = "" }
    }

    // Validación automática al pegar/introducir el token: getMe y, si es
    // válido, detección automática de chats sin pasos extra.
    LaunchedEffect(token) {
        val tokenReal = TelegramBot.extraerToken(token) ?: return@LaunchedEffect
        if (tokenReal == ultimoTokenValidado || ocupado) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        if (TelegramBot.extraerToken(token) != tokenReal) return@LaunchedEffect
        ocupado = true
        ultimoTokenValidado = tokenReal
        val (info, error) = withContext(Dispatchers.IO) {
            TelegramBot.getMe(tokenReal)
        }
        bot = info
        if (info == null) {
            estado = TelegramBot.mensajeError(error!!)
            chats = emptyList()
        } else {
            estado = "Bot válido: @${info.username} (${info.nombre}). " +
                "Detectando chats…"
            detectar(tokenReal)
        }
        ocupado = false
    }

    val mostrarFormulario = !config.configurado || cambiando
    LabCard(palette, "07", "CONFIGURACIÓN DE TELEGRAM", Color(palette.accent)) {
        Text(
            if (config.configurado) {
                "Estado: CONFIGURADO · @${config.botUsername} → " +
                    "${config.chatTitulo.ifBlank { config.chatId.toString() }} · " +
                    config.ultimoEstado
            } else {
                "Estado: NO CONFIGURADO."
            },
            color = Color(if (config.configurado) palette.green else palette.amber),
            fontSize = fsp(10f), fontWeight = pesoGlobal()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Bot directo sin servidor intermediario. Pega el token de tu " +
                "bot tal cual —suelto, con «bot» delante o la URL completa " +
                "de la API— en el campo protegido: se extrae, se valida y " +
                "se detectan los chats automáticamente. Al elegir el chat " +
                "se envía un mensaje real de prueba y solo entonces el " +
                "token queda guardado cifrado en la bóveda, permanente en " +
                "todas las actualizaciones sin volver a agregarlo. El " +
                "envío automático de informes queda autorizado siempre: " +
                "cada fallo, vulnerabilidad o error detectado se informa " +
                "con resumen comprensible + registro técnico, sin " +
                "casillas ni selectores, con agrupación anti-duplicados.",
            color = Color(palette.muted), fontSize = fsp(9f)
        )
        if (mostrarFormulario) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { pegado ->
                    // Aceptarlo tal como lo pegue: si trae la URL o el
                    // prefijo «bot», se guarda solo el token extraído.
                    token = TelegramBot.extraerToken(pegado) ?: pegado.trim()
                },
                label = { Text("Token del bot (campo protegido)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(palette.accent),
                    unfocusedBorderColor = Color(palette.stroke),
                    focusedLabelColor = Color(palette.accent),
                    unfocusedLabelColor = Color(palette.muted),
                    focusedTextColor = Color(palette.text),
                    unfocusedTextColor = Color(palette.text),
                    cursorColor = Color(palette.accent)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (token.isNotEmpty() && !TelegramBot.formatoTokenValido(token)) {
                Text(
                    "Aún no se reconoce un token: debe ser el ID numérico " +
                        "del bot, dos puntos y su parte secreta (puedes " +
                        "pegar la URL completa de la API).",
                    color = Color(palette.red), fontSize = fsp(8.5f)
                )
            }
            Spacer(Modifier.height(8.dp))
            LabAction(
                label = "DETECTAR CHATS",
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !ocupado && TelegramBot.formatoTokenValido(token),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    ocupado = true
                    scope.launch {
                        val tokenReal = TelegramBot.extraerToken(token) ?: token
                        if (bot == null) {
                            val (info, error) = withContext(Dispatchers.IO) {
                                TelegramBot.getMe(tokenReal)
                            }
                            bot = info
                            if (info == null) {
                                estado = TelegramBot.mensajeError(error!!)
                                ocupado = false
                                return@launch
                            }
                            ultimoTokenValidado = tokenReal
                        }
                        chatElegido = null
                        detectar(tokenReal)
                        ocupado = false
                    }
                }
            )
            if (chatElegido == null) {
                chats.forEach { chat ->
                    Spacer(Modifier.height(6.dp))
                    LabAction(
                        label = "${chat.titulo} · ${chat.tipo}",
                        style = LabActionStyle.OUTLINE_MUTED,
                        palette = palette,
                        compact = true,
                        onClick = {
                            // Elección de una sola vez: la lista desaparece
                            // y queda oculto el chat elegido.
                            chatElegido = chat
                            chats = emptyList()
                            estado = "Chat elegido: ${chat.titulo} " +
                                "(${chat.tipo}). Toca ENVIAR PRUEBA REAL " +
                                "para confirmar y guardar cifrado."
                        }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LabAction(
                label = "ENVIAR PRUEBA REAL Y GUARDAR CIFRADO",
                style = LabActionStyle.FILLED_GREEN,
                palette = palette,
                enabled = !ocupado && bot != null && chatElegido != null,
                onClick = {
                    ocupado = true
                    scope.launch {
                        estado = withContext(Dispatchers.IO) {
                            val tokenReal = TelegramBot.extraerToken(token)
                                ?: token
                            val chat = chatElegido!!
                            val (mensajeId, error) = TelegramBot.enviarTexto(
                                tokenReal, chat.id,
                                "SoundStickerStudio: mensaje de prueba " +
                                    "del diagnóstico. Si lo recibes, la " +
                                    "configuración queda guardada cifrada " +
                                    "en tu teléfono."
                            )
                            if (error != null || mensajeId == null) {
                                "Prueba NO enviada: " +
                                    TelegramBot.mensajeError(error!!)
                            } else {
                                val cifrado = BovedaSegura.cifrar(
                                    tokenReal.toByteArray(Charsets.UTF_8)
                                )
                                val nueva = ConfigTelegram(
                                    botId = bot!!.id,
                                    botUsername = bot!!.username,
                                    chatId = chat.id,
                                    chatTitulo = chat.titulo,
                                    tokenIv = cifrado.ivBase64,
                                    tokenCifrado = cifrado.datosBase64,
                                    configuradoMs = System.currentTimeMillis(),
                                    ultimoEnvioMs = System.currentTimeMillis(),
                                    ultimoEstado = "PRUEBA RECIBIDA " +
                                        "(mensaje $mensajeId)",
                                    historial = config.historial +
                                        "${System.currentTimeMillis()}" +
                                        "\tPRUEBA\tmensaje $mensajeId"
                                )
                                val guardado =
                                    AlmacenTelegram.guardar(context, nueva)
                                if (guardado.ok) {
                                    SupervisorSeguridad.registrar(
                                        context, "CONFIGURADO",
                                        "Bot @${bot!!.username} " +
                                            "chat ${chat.id}"
                                    )
                                    TelegramWorker.programarInmediato(context)
                                    "Prueba enviada y confirmada por " +
                                        "Telegram (mensaje $mensajeId). " +
                                        "Token guardado cifrado y " +
                                        "permanente: no se pedirá de nuevo " +
                                        "en las actualizaciones."
                                } else {
                                    "Prueba enviada, pero no se pudo " +
                                        "guardar: " + guardado.detalle
                                }
                            }
                        }
                        if (estado?.startsWith("Prueba enviada") == true) {
                            token = ""
                            ultimoTokenValidado = ""
                            cambiando = false
                            chatElegido = null
                            chats = emptyList()
                        }
                        withContext(Dispatchers.IO) { cargar() }
                        ocupado = false
                    }
                }
            )
        }
        if (config.configurado) {
            Spacer(Modifier.height(8.dp))
            Row {
                LabAction(
                    label = "CAMBIAR",
                    style = LabActionStyle.OUTLINE_MUTED,
                    palette = palette, compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        token = ""; bot = null; chats = emptyList()
                        chatElegido = null; ultimoTokenValidado = ""
                        cambiando = true
                        estado = "Pega el nuevo token: se valida y se " +
                            "detectan los chats automáticamente. Lo " +
                            "guardado no cambia hasta que la nueva " +
                            "prueba se confirme."
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row {
                LabAction(
                    label = "DESVINCULAR",
                    style = LabActionStyle.OUTLINE_RED,
                    palette = palette, compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AlmacenTelegram.guardar(
                                    context, config.copy(
                                        chatId = 0, chatTitulo = "",
                                        tokenIv = "", tokenCifrado = "",
                                        ultimoEstado = "DESVINCULADO"
                                    )
                                )
                                ColaInformes.borrarPlan(context)
                                TelegramBot.borrarOffset(context)
                                BovedaSegura.eliminarClave()
                                cargar()
                            }
                            cambiando = false
                            estado = "Desvinculado: credencial borrada y " +
                                "envíos detenidos."
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                LabAction(
                    label = "ELIMINAR",
                    style = LabActionStyle.OUTLINE_RED,
                    palette = palette, compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AlmacenTelegram.eliminar(context)
                                cargar()
                            }
                            token = ""; bot = null; cambiando = false
                            estado = "Configuración y clave eliminadas."
                        }
                    }
                )
            }
        }
        estado?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(palette.text), fontSize = fsp(9.5f))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            colaTexto + if (config.ultimoEnvioMs > 0) {
                " · Último envío: " + SimpleDateFormat(
                    "yyyy-MM-dd HH:mm", Locale.getDefault()
                ).format(Date(config.ultimoEnvioMs))
            } else "",
            color = Color(palette.muted), fontSize = fsp(8.5f)
        )
        if (config.historial.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "HISTORIAL DE ENVÍOS",
                color = Color(palette.muted), fontSize = fsp(8.5f)
            )
            config.historial.takeLast(10).reversed().forEach { linea ->
                Text(
                    linea, color = Color(palette.text),
                    fontSize = fsp(8.5f),
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Envío automático total: cada advertencia, pendiente, error, " +
                "fallo, bug, vulnerabilidad o alteración de la " +
                "credencial se envía en cuanto se detecta, sin apretar " +
                "botones y con anti-duplicados. También en modo OFFLINE: " +
                "los informes quedan exentos y salen en cuanto hay " +
                "internet. Comandos del bot (/estado, /diagnostico, " +
                "/pendientes, /ayuda) se reciben con getUpdates sin " +
                "servidor cuando el bot no tiene webhook; si lo tiene, " +
                "no se toca el webhook y esa vía queda bloqueada por " +
                "Telegram. Limitación real restante: con la app forzada " +
                "a detenerse no hay recepción ni envío hasta reabrirla, " +
                "y Telegram puede limitar la frecuencia (429).",
            color = Color(palette.muted), fontSize = fsp(8.5f)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "SERVICIO DE INFORMES (OPCIONAL, SIN TOKEN EN LA APP)",
            color = Color(palette.text), fontSize = fsp(9f),
            fontWeight = pesoGlobal()
        )
        Text(
            "Otras instalaciones pueden enviar sus informes a un " +
                "servicio propio que guarda las credenciales del lado " +
                "del servidor. Aquí solo va su URL pública HTTPS (no " +
                "es un secreto). Si esta instalación ya tiene su bot " +
                "directo configurado, manda el envío directo.",
            color = Color(palette.muted), fontSize = fsp(8.5f)
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = endpoint,
            onValueChange = { endpoint = it.trim() },
            label = { Text("URL del servicio de informes (HTTPS)") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(palette.accent),
                unfocusedBorderColor = Color(palette.stroke),
                focusedLabelColor = Color(palette.accent),
                unfocusedLabelColor = Color(palette.muted),
                focusedTextColor = Color(palette.text),
                unfocusedTextColor = Color(palette.text),
                cursorColor = Color(palette.accent)
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        LabAction(
            label = "GUARDAR URL DEL SERVICIO",
            style = LabActionStyle.OUTLINE_ACCENT,
            palette = palette, compact = true,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                endpointTexto = if (
                    ServicioInformes.guardarEndpoint(context, endpoint)
                ) {
                    if (endpoint.isBlank()) {
                        "Servicio desactivado en esta instalación."
                    } else {
                        "URL guardada: los informes se enviarán " +
                            "automáticamente por el servicio."
                    }
                } else {
                    "URL no válida: debe ser HTTPS, sin credenciales " +
                        "ni token en la dirección."
                }
            }
        )
        endpointTexto?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Color(palette.text), fontSize = fsp(9f))
        }
    }
}

@Composable
fun SeccionBoveda(palette: ThemeManager.Palette) {
    val context = LocalContext.current
    var descripcion by remember { mutableStateOf("Comprobando…") }
    var problemas by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            descripcion = BovedaSegura.descripcion(context)
            problemas = SupervisorSeguridad.verificar(context)
        }
    }
    LabCard(palette, "08", "BÓVEDA CRIPTOGRÁFICA", Color(palette.accent)) {
        Text(
            descripcion, color = Color(palette.text), fontSize = fsp(9.5f)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (problemas.isEmpty()) {
                "Supervisor antimanipulación: sin problemas observables " +
                    "(firma/depurabilidad y clave de bóveda). Sin " +
                    "servidor ni Play Integrity no se puede probar que el " +
                    "dispositivo no esté comprometido."
            } else {
                "Supervisor: " + problemas.joinToString(" ")
            },
            color = Color(
                if (problemas.isEmpty()) palette.muted else palette.red
            ),
            fontSize = fsp(9f)
        )
    }
}
