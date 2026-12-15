package com.dujani.soundsticker

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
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
 * Configuración de Telegram dentro del centro de diagnóstico (fase 4).
 * El token se escribe una sola vez en el campo protegido, se valida con
 * getMe, se elige o escribe el chat, se envía un mensaje real de prueba y
 * solo entonces se guarda cifrado. Sin consentimiento explícito no se
 * envía ningún informe automático.
 */
@Composable
fun SeccionTelegram(palette: ThemeManager.Palette) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(ConfigTelegram()) }
    var token by remember { mutableStateOf("") }
    var bot by remember { mutableStateOf<TelegramBot.BotInfo?>(null) }
    var chats by remember { mutableStateOf<List<TelegramBot.ChatInfo>>(emptyList()) }
    var chatIdTexto by remember { mutableStateOf("") }
    var chatTitulo by remember { mutableStateOf("") }
    var consentimiento by remember { mutableStateOf(false) }
    var gravedad by remember { mutableStateOf(GravedadDiagnostico.MEDIO) }
    var frecuencia by remember { mutableStateOf(15) }
    var doble by remember { mutableStateOf(true) }
    var estado by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var colaTexto by remember { mutableStateOf("") }

    fun cargar() {
        config = AlmacenTelegram.leer(context)
        consentimiento = config.consentimiento
        gravedad = config.gravedadMinima
        frecuencia = config.frecuenciaMinutos
        doble = config.dobleRepresentacion
        colaTexto = ColaInformes.estadoTexto(context)
        if (config.configurado) {
            chatIdTexto = config.chatId.toString()
            chatTitulo = config.chatTitulo
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { cargar() }
    }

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
            "Bot directo sin servidor intermediario. Introduce el token de " +
                "tu bot una sola vez en el campo protegido (nunca lo pegues " +
                "en chats ni lo compartas): se valida con getMe, se detecta " +
                "el chat o lo escribes a mano, se envía un mensaje real de " +
                "prueba y solo entonces se guarda cifrado en la bóveda. No " +
                "se volverá a pedir salvo que lo revoques o lo cambies.",
            color = Color(palette.muted), fontSize = fsp(9f)
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it.trim() },
            label = { Text("Token del bot (campo protegido)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        if (token.isNotEmpty() && !TelegramBot.formatoTokenValido(token)) {
            Text(
                "Formato no válido: debe ser «número:letras» de @BotFather.",
                color = Color(palette.red), fontSize = fsp(8.5f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row {
            LabAction(
                label = "VALIDAR TOKEN (getMe)",
                style = LabActionStyle.FILLED_ACCENT,
                palette = palette,
                enabled = !ocupado && TelegramBot.formatoTokenValido(token),
                modifier = Modifier.weight(1f),
                onClick = {
                    ocupado = true
                    scope.launch {
                        val (info, error) = withContext(Dispatchers.IO) {
                            TelegramBot.getMe(token)
                        }
                        bot = info
                        estado = if (info != null) {
                            "Bot válido: @${info.username} (${info.nombre}). " +
                                "Ahora detecta el chat o escribe su ID."
                        } else {
                            TelegramBot.mensajeError(error!!)
                        }
                        ocupado = false
                    }
                }
            )
            Spacer(Modifier.width(8.dp))
            LabAction(
                label = "DETECTAR CHATS",
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !ocupado && TelegramBot.formatoTokenValido(token),
                modifier = Modifier.weight(1f),
                onClick = {
                    ocupado = true
                    scope.launch {
                        val (detectados, error) = withContext(Dispatchers.IO) {
                            TelegramBot.detectarChats(context, token)
                        }
                        chats = detectados
                        estado = when {
                            error != null -> TelegramBot.mensajeError(error)
                            detectados.isEmpty() ->
                                "Sin chats detectados: escribe un mensaje a " +
                                    "tu bot en Telegram y repite, o escribe " +
                                    "el Chat ID a mano."
                            else -> "Chats detectados: toca uno para elegirlo."
                        }
                        ocupado = false
                    }
                }
            )
        }
        chats.forEach { chat ->
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "${chat.titulo} · ${chat.tipo} · ${chat.id}",
                style = if (chatIdTexto == chat.id.toString()) {
                    LabActionStyle.FILLED_GREEN
                } else LabActionStyle.OUTLINE_MUTED,
                palette = palette,
                compact = true,
                onClick = {
                    chatIdTexto = chat.id.toString()
                    chatTitulo = chat.titulo
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = chatIdTexto,
            onValueChange = { chatIdTexto = it.trim() },
            label = { Text("Chat ID (manual o detectado)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = consentimiento,
                onCheckedChange = { consentimiento = it }
            )
            Text(
                "Autorizo el envío automático de informes de diagnóstico " +
                    "a este chat. Puedo retirarlo cuando quiera.",
                color = Color(palette.text), fontSize = fsp(9f),
                modifier = Modifier.weight(1f)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = doble, onCheckedChange = { doble = it })
            Text(
                "Doble representación: resumen comprensible + registro técnico.",
                color = Color(palette.text), fontSize = fsp(9f),
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Row {
            LabAction(
                label = "GRAVEDAD MÍNIMA: ${gravedad.etiqueta}",
                style = LabActionStyle.OUTLINE_MUTED,
                palette = palette, compact = true,
                modifier = Modifier.weight(1f),
                onClick = {
                    val valores = GravedadDiagnostico.entries
                    gravedad = valores[(gravedad.ordinal + 1) % valores.size]
                }
            )
            Spacer(Modifier.width(8.dp))
            LabAction(
                label = "FRECUENCIA: $frecuencia MIN",
                style = LabActionStyle.OUTLINE_MUTED,
                palette = palette, compact = true,
                modifier = Modifier.weight(1f),
                onClick = {
                    frecuencia = when (frecuencia) {
                        0 -> 5; 5 -> 15; 15 -> 30; 30 -> 60; else -> 0
                    }
                }
            )
        }
        Spacer(Modifier.height(10.dp))
        LabAction(
            label = "ENVIAR PRUEBA REAL Y GUARDAR CIFRADO",
            style = LabActionStyle.FILLED_GREEN,
            palette = palette,
            enabled = !ocupado && bot != null &&
                chatIdTexto.toLongOrNull() != null,
            onClick = {
                ocupado = true
                scope.launch {
                    estado = withContext(Dispatchers.IO) {
                        val chatId = chatIdTexto.toLong()
                        val (mensajeId, error) = TelegramBot.enviarTexto(
                            token, chatId,
                            "SoundStickerStudio: mensaje de prueba del " +
                                "diagnóstico. Si lo recibes, la configuración " +
                                "queda guardada cifrada en tu teléfono."
                        )
                        if (error != null || mensajeId == null) {
                            "Prueba NO enviada: " +
                                TelegramBot.mensajeError(error!!) +
                                " No se guardó nada."
                        } else {
                            val cifrado = BovedaSegura.cifrar(
                                token.toByteArray(Charsets.UTF_8)
                            )
                            val nueva = ConfigTelegram(
                                botId = bot!!.id,
                                botUsername = bot!!.username,
                                chatId = chatId,
                                chatTitulo = chatTitulo,
                                tokenIv = cifrado.ivBase64,
                                tokenCifrado = cifrado.datosBase64,
                                consentimiento = consentimiento,
                                gravedadMinima = gravedad,
                                frecuenciaMinutos = frecuencia,
                                dobleRepresentacion = doble,
                                configuradoMs = System.currentTimeMillis(),
                                ultimoEnvioMs = System.currentTimeMillis(),
                                ultimoEstado = "PRUEBA RECIBIDA (mensaje " +
                                    "$mensajeId)",
                                historial = config.historial +
                                    "${System.currentTimeMillis()}\tPRUEBA\t" +
                                    "mensaje $mensajeId"
                            )
                            val guardado = AlmacenTelegram.guardar(context, nueva)
                            if (guardado.ok) {
                                SupervisorSeguridad.registrar(
                                    context, "CONFIGURADO",
                                    "Bot @${bot!!.username} chat $chatId"
                                )
                                "Prueba enviada y confirmada por Telegram " +
                                    "(mensaje $mensajeId). Configuración " +
                                    "guardada cifrada; no se pedirá de nuevo."
                            } else {
                                "Prueba enviada, pero no se pudo guardar: " +
                                    guardado.detalle
                            }
                        }
                    }
                    token = ""
                    withContext(Dispatchers.IO) { cargar() }
                    ocupado = false
                }
            }
        )
        if (config.configurado) {
            Spacer(Modifier.height(8.dp))
            Row {
                LabAction(
                    label = "GUARDAR POLÍTICA",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette, compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AlmacenTelegram.guardar(
                                    context, config.copy(
                                        consentimiento = consentimiento,
                                        gravedadMinima = gravedad,
                                        frecuenciaMinutos = frecuencia,
                                        dobleRepresentacion = doble,
                                        ultimoEstado = if (consentimiento) {
                                            config.ultimoEstado
                                        } else "ENVÍO AUTOMÁTICO DESACTIVADO"
                                    )
                                )
                                cargar()
                            }
                            estado = "Política guardada."
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                LabAction(
                    label = "ENVIAR PENDIENTES",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette, compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        TelegramWorker.programar(context)
                        estado = "Envío programado con WorkManager: saldrá " +
                            "con red y solo se marcará enviado tras la " +
                            "respuesta de Telegram. $colaTexto"
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row {
                LabAction(
                    label = "CAMBIAR",
                    style = LabActionStyle.OUTLINE_MUTED,
                    palette = palette, compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        token = ""; bot = null; chats = emptyList()
                        estado = "Escribe el nuevo token/chat y repite la " +
                            "prueba; lo guardado no cambia hasta que la " +
                            "nueva prueba se confirme."
                    }
                )
                Spacer(Modifier.width(8.dp))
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
                                        consentimiento = false,
                                        ultimoEstado = "DESVINCULADO"
                                    )
                                )
                                BovedaSegura.eliminarClave()
                                cargar()
                            }
                            estado = "Desvinculado: credencial borrada y " +
                                "envíos detenidos. La política se conserva."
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
                            token = ""; bot = null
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
            "Limitaciones honestas: sin servidor no hay recepción de " +
                "comandos; si el bot tiene webhook, la detección de chats " +
                "se respeta y se usa Chat ID manual; Telegram puede " +
                "limitar la frecuencia (429) y entonces se espera lo que " +
                "indique. En modo OFFLINE no se envía nada.",
            color = Color(palette.muted), fontSize = fsp(8.5f)
        )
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
                    "(firma/depurabilidad, clave y consentimiento). Sin " +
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
