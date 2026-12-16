/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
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
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeccionTelegram(palette: ThemeManager.Palette) {
    val portapapeles = LocalClipboardManager.current
    var codigoCopiado by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(ConfigTelegram()) }
    var token by remember { mutableStateOf("") }
    var bot by remember { mutableStateOf<TelegramBot.BotInfo?>(null) }
    var chats by remember { mutableStateOf<List<TelegramBot.ChatInfo>>(emptyList()) }
    var chatElegido by remember { mutableStateOf<TelegramBot.ChatInfo?>(null) }
    var estado by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var colaTexto by remember { mutableStateOf("") }
    var ultimoTokenValidado by remember { mutableStateOf("") }
    var codigoMostrado by remember { mutableStateOf("") }
    var consentimientoServicio by remember {
        mutableStateOf(ServicioInformes.Consentimiento.SIN_PREGUNTAR)
    }

    fun cargar() {
        config = AlmacenTelegram.leer(context)
        colaTexto = ColaInformes.estadoTexto(context)
        consentimientoServicio =
            ServicioInformes.consentimiento(context)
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
        // Destino anterior rechazado (403) o ruta principal activa:
        // cancelar ese destino y reconfigurar solo con el bot, sin
        // pedir el token de nuevo ni que Dujani agregue nada. El
        // estado viejo de fallo deja de mostrarse al recuperarse.
        val inicial = AlmacenTelegram.leer(context)
        if (inicial.hayToken &&
            (ReconfiguracionAutomatica.necesaria(inicial) ||
                inicial.rutaPrincipalServicio)
        ) {
            estado = "Reconfigurando automáticamente solo con el " +
                "bot: destino anterior cancelado…"
            val resultado = withContext(Dispatchers.IO) {
                runCatchingSeguro {
                    ReconfiguracionAutomatica.ejecutar(
                        context, forzar = true
                    )
                }.getOrNull()
            }
            withContext(Dispatchers.IO) { cargar() }
            estado = resultado?.detalle
            TelegramWorker.programarInmediato(context)
        }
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

    // Los botones CAMBIAR/DESVINCULAR/ELIMINAR y la opción de URL del
    // servicio están ocultos en la interfaz (no eliminados): la
    // configuración guardada y el envío siguen funcionando igual.
    // Con token en la bóveda nunca se vuelve a pedir: aunque el
    // destino anterior esté cancelado, la reconfiguración es
    // automática solo con el bot.
    val mostrarFormulario = !config.hayToken
    // Contorno por estado real: activada = verde, desactivada o
    // reconfigurando = amarillo, fallo = rojo. El texto no se tiñe.
    val estadoConfig = estadoContornoConfiguracion(
        config.configurado, config.ultimoEstado
    )
    LabCard(
        palette, "", "CONFIGURACIÓN",
        Color(palette.accent), centerTitle = true,
        borderColor = ColoresEstadoDiagnostico.de(estadoConfig)
    ) {
        TextoRectangulo(
            palette,
            TelegramBot.textoEstadosConfiguracion(
                config, System.currentTimeMillis()
            ),
            color = Color(palette.text),
            tamano = 10f, negrita = true, centrado = true,
            estado = estadoConfig
        )
        // Texto «Bot directo sin servidor intermediario…» oculto en
        // la interfaz pública (no borrado): la función sigue igual.
        val mostrarTextoBotDirecto = false
        if (mostrarTextoBotDirecto) {
        Spacer(Modifier.height(8.dp))
        TextoRectangulo(
            palette,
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
                "casillas ni selectores, con agrupación anti-duplicados. " +
                "También llegan automáticamente todos los informes " +
                "generados en la app y todo lo relacionado con " +
                "actualizaciones: versión detectada con sus notas, " +
                "descarga iniciada/completada/fallida e instalación " +
                "correcta o fallida.",
            estado = estadoConfig
        )
        }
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
                    focusedBorderColor = ColoresEstadoDiagnostico.de(
                        when {
                            token.isEmpty() -> EstadoContorno.PENDIENTE
                            TelegramBot.formatoTokenValido(token) ->
                                EstadoContorno.CORRECTO
                            else -> EstadoContorno.ERROR
                        }
                    ),
                    unfocusedBorderColor = ColoresEstadoDiagnostico.de(
                        when {
                            token.isEmpty() -> EstadoContorno.PENDIENTE
                            TelegramBot.formatoTokenValido(token) ->
                                EstadoContorno.CORRECTO
                            else -> EstadoContorno.ERROR
                        }
                    ),
                    focusedLabelColor = Color(palette.accent),
                    unfocusedLabelColor = Color(palette.muted),
                    focusedTextColor = Color(palette.text),
                    unfocusedTextColor = Color(palette.text),
                    cursorColor = Color(palette.accent)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (token.isNotEmpty() && !TelegramBot.formatoTokenValido(token)) {
                Spacer(Modifier.height(6.dp))
                TextoRectangulo(
                    palette,
                    "Aún no se reconoce un token: debe ser el ID " +
                        "numérico del bot, dos puntos y su parte " +
                        "secreta (puedes pegar la URL completa de la API).",
                    color = Color(palette.text), tamano = 8.5f,
                    estado = EstadoContorno.ERROR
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
                                    propietarioId = if (
                                        chat.remitenteId != 0L
                                    ) chat.remitenteId else if (
                                        chat.tipo.lowercase() == "private"
                                    ) chat.id else 0,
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
                            chatElegido = null
                            chats = emptyList()
                        }
                        withContext(Dispatchers.IO) { cargar() }
                        ocupado = false
                    }
                }
            )
        }
        // Vinculación oculta por defecto: solo aparece en la
        // instalación con configuración directa (su bot) y sin
        // identidad fijada. Otras instalaciones no generan código
        // ni se vinculan a ese bot: sus informes siguen por la
        // ruta registrada. Una vez vinculado, queda persistente
        // entre actualizaciones y no se vuelve a pedir. El estado
        // y el código se guardan cifrados en la bóveda local.
        if (config.hayToken && config.propietarioId == 0L) {
            Spacer(Modifier.height(10.dp))
            TextoRectangulo(
                palette,
                "Identidad autorizada sin fijar: los informes siguen " +
                    "saliendo por la ruta vigente, pero ningún chat " +
                    "nuevo se aceptará automáticamente ni se " +
                    "obedecerán comandos de grupo hasta vincular tu " +
                    "identidad. Genera el código de un solo uso y " +
                    "envíalo a tu bot en chat privado como " +
                    "«/vincular CÓDIGO» en menos de 15 minutos. Solo " +
                    "hace falta una vez: queda guardado cifrado y " +
                    "persistente en las actualizaciones.",
                tamano = 9f, justificado = true,
                estado = EstadoContorno.AVISO
            )
            Spacer(Modifier.height(8.dp))
            // Título sin contorno, como los demás títulos.
            Box(
                Modifier.fillMaxWidth()
                    .clickable(enabled = !ocupado) {
                    scope.launch {
                        val codigo = Vinculacion.generarCodigo()
                        withContext(Dispatchers.IO) {
                            AlmacenTelegram.actualizar(context) {
                                it.copy(
                                    codigoVinculacionHash =
                                        Vinculacion.hashCodigo(
                                            it.botId, codigo
                                        ),
                                    codigoVinculacionExpiraMs =
                                        System.currentTimeMillis() +
                                            Vinculacion.VALIDEZ_MS,
                                    intentosVinculacion = 0
                                )
                            }
                            TelegramWorker.programarInmediato(context)
                        }
                        codigoMostrado = codigo
                        codigoCopiado = false
                        withContext(Dispatchers.IO) { cargar() }
                    }
                    }
            ) {
                TituloDiagnostico(
                    palette, "GENERAR CÓDIGO DE VINCULACIÓN",
                    color = Color(
                        if (ocupado) palette.muted else palette.accent
                    )
                )
            }
            if (codigoMostrado.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                RectanguloDiagnostico(
                    palette, estado = EstadoContorno.PENDIENTE
                ) {
                    Text(
                        "Envía a tu bot en chat privado: /vincular " +
                            codigoMostrado + " (caduca en 15 minutos, " +
                            "un solo uso). Mantén presionado para " +
                            "copiarlo.",
                        color = Color(palette.text),
                        fontSize = fsp(10f),
                        fontWeight = pesoGlobal(),
                        textAlign = androidx.compose.ui.text.style
                            .TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    portapapeles.setText(
                                        AnnotatedString(
                                            "/vincular " + codigoMostrado
                                        )
                                    )
                                    codigoCopiado = true
                                }
                            )
                    )
                }
                if (codigoCopiado) {
                    Spacer(Modifier.height(6.dp))
                    TextoRectangulo(
                        palette,
                        "COPIADO AL PORTAPAPELES: /vincular " +
                            codigoMostrado,
                        color = Color(palette.text), tamano = 10f,
                        negrita = true, centrado = true,
                        estado = EstadoContorno.CORRECTO
                    )
                }
            }
        } else if (config.hayToken) {
            Spacer(Modifier.height(8.dp))
            TextoRectangulo(
                palette,
                "Identidad autorizada fijada: solo tu usuario puede " +
                    "dar comandos y solo chats revelados por ti " +
                    "pueden convertirse en destino.",
                tamano = 8.5f, estado = EstadoContorno.CORRECTO
            )
        }
        estado?.let {
            Spacer(Modifier.height(8.dp))
            TextoRectangulo(
                palette, it, color = Color(palette.text), tamano = 9.5f,
                justificado = true, estado = estadoContornoMensaje(it)
            )
        }
        Spacer(Modifier.height(10.dp))
        TituloDiagnostico(palette, "INFORMES DE OTRAS INSTALACIONES")
        Spacer(Modifier.height(8.dp))
        TextoRectangulo(
            palette,
            if (config.hayToken) {
                "Esta instalación tiene configuración directa: sus " +
                    "informes no dependen de este consentimiento y " +
                    "nunca se bloquean. El ajuste siguiente solo " +
                    "afecta a instalaciones sin configuración propia."
            } else {
                "Sin configuración directa, los diagnósticos solo " +
                    "salen si aceptas expresamente. Estado: " +
                    when (consentimientoServicio) {
                        ServicioInformes.Consentimiento.ACEPTADO ->
                            "ACEPTADO"
                        ServicioInformes.Consentimiento.RECHAZADO ->
                            "DESACTIVADO"
                        else -> "SIN PREGUNTAR"
                    } + ". Contenido minimizado: sin rutas, correos " +
                    "ni números largos; identificador aleatorio " +
                    "borrable."
            },
            tamano = 8.5f,
            estado = when {
                config.hayToken -> EstadoContorno.CORRECTO
                consentimientoServicio ==
                    ServicioInformes.Consentimiento.ACEPTADO ->
                    EstadoContorno.CORRECTO
                consentimientoServicio ==
                    ServicioInformes.Consentimiento.RECHAZADO ->
                    EstadoContorno.AVISO
                else -> EstadoContorno.PENDIENTE
            }
        )
        if (!config.hayToken) {
            Spacer(Modifier.height(8.dp))
            LabAction(
                label = if (
                    consentimientoServicio ==
                    ServicioInformes.Consentimiento.ACEPTADO
                ) "DESACTIVAR ENVÍO DE INFORMES"
                else "ACTIVAR ENVÍO DE INFORMES",
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !ocupado,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            if (
                                consentimientoServicio ==
                                ServicioInformes.Consentimiento.ACEPTADO
                            ) {
                                ServicioInformes.guardarConsentimiento(
                                    context,
                                    ServicioInformes
                                        .Consentimiento.RECHAZADO
                                )
                            } else {
                                ServicioInformes.guardarConsentimiento(
                                    context,
                                    ServicioInformes
                                        .Consentimiento.ACEPTADO
                                )
                            }
                            cargar()
                        }
                    }
                }
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "BORRAR IDENTIFICADOR DE INSTALACIÓN",
                style = LabActionStyle.OUTLINE_MUTED,
                palette = palette,
                enabled = !ocupado,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            ServicioInformes.borrarInstalacionId(context)
                            cargar()
                        }
                        estado = "Identificador de instalación " +
                            "borrado. Se generará uno nuevo solo si " +
                            "el envío sigue aceptado y sale un informe."
                    }
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        TextoRectangulo(
            palette,
            colaTexto + if (config.ultimoEnvioMs > 0) {
                " · Último envío: " + SimpleDateFormat(
                    "yyyy-MM-dd HH:mm", Locale.ROOT
                ).format(Date(config.ultimoEnvioMs))
            } else "",
            tamano = 8.5f,
            estado = estadoContornoCola(colaTexto, config.ultimoEnvioMs)
        )
        if (config.historial.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            TituloDiagnostico(palette, "HISTORIAL DE ENVÍOS")
            Spacer(Modifier.height(8.dp))
            // 3 columnas, cada envío una celda con cantidad y
            // fecha juntos, mismo diseño que SUBSECCIONES.
            RejillaDiagnostico(
                3, enviosHistorial(config.historial)
            ) { envio, modifier ->
                CeldaTextoDiagnostico(
                    palette, envio, modifier,
                    estado = estadoContornoLineaEnvio(envio)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        TextoRectangulo(
            palette,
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
            tamano = 8.5f, estado = estadoConfig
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
            // Sección de bóveda: si detecta un problema, se informa
            // automáticamente (anti-duplicados en el supervisor).
            if (problemas.isNotEmpty()) {
                SupervisorSeguridad.alertar(
                    context, "BOVEDA",
                    problemas.joinToString("; ")
                )
            }
        }
    }
    val estadoBoveda = when {
        descripcion == "Comprobando…" -> EstadoContorno.PENDIENTE
        problemas.isEmpty() -> EstadoContorno.CORRECTO
        else -> EstadoContorno.ERROR
    }
    LabCard(
        palette, "", "BÓVEDA CRIPTOGRÁFICA",
        Color(palette.accent), centerTitle = true,
        borderColor = ColoresEstadoDiagnostico.de(estadoBoveda)
    ) {
        TextoRectangulo(
            palette, descripcion,
            color = Color(palette.text), tamano = 9.5f,
            estado = estadoBoveda
        )
        Spacer(Modifier.height(8.dp))
        TextoRectangulo(
            palette,
            if (problemas.isEmpty()) {
                "Supervisor antimanipulación: sin problemas observables " +
                    "(firma/depurabilidad y clave de bóveda). Sin " +
                    "servidor ni Play Integrity no se puede probar que el " +
                    "dispositivo no esté comprometido."
            } else {
                "Supervisor: " + problemas.joinToString(" ")
            },
            color = Color(palette.text),
            estado = estadoBoveda
        )
    }
}


/**
 * Historial de envíos visible: sin líneas repetidas consecutivas del
 * mismo tipo/detalle y con fecha legible en vez del código numérico
 * de milisegundos. Lógica pura, probable en JVM.
 */
internal fun lineasHistorialEnvios(historial: List<String>): List<String> {
    val formato = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
    val unicas = mutableListOf<String>()
    var anteriorClave: String? = null
    for (linea in historial) {
        val partes = linea.split("\t", limit = 3)
        val clave = if (partes.size == 3) {
            partes[1] + "|" + partes[2]
        } else linea
        if (clave == anteriorClave) continue
        anteriorClave = clave
        unicas += if (partes.size == 3) {
            val ms = partes[0].toLongOrNull()
            val fecha = if (ms != null && ms > 0) {
                formato.format(Date(ms))
            } else partes[0]
            fecha + "  " + partes[1] + "  " + partes[2]
        } else linea
    }
    return unicas.takeLast(10).reversed()
}

/**
 * Envíos del historial para la rejilla de 3 columnas: cada envío en
 * una sola celda con cantidad y fecha juntos («1 informe(s) ·
 * 2026-12-15 15:40 · ENVIADO»), también si el registro guardado
 * venía partido en dos líneas (cantidad por un lado y fecha por
 * otro). Lógica pura, probable en JVM.
 */
internal fun enviosHistorial(historial: List<String>): List<String> {
    val formato = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
    val cantidadSuelta = Regex("^\\d+ informe\\(s\\)$")
    val envios = mutableListOf<String>()
    var cantidadPendiente: String? = null
    var anteriorClave: String? = null
    for (linea in historial) {
        val limpia = linea.trim()
        if (cantidadSuelta.matches(limpia)) {
            cantidadPendiente = limpia
            continue
        }
        val partes = linea.split("\t", limit = 3)
        val clave = if (partes.size == 3) {
            partes[1] + "|" + partes[2]
        } else linea
        if (clave == anteriorClave) {
            cantidadPendiente = null
            continue
        }
        anteriorClave = clave
        envios += if (partes.size == 3) {
            val ms = partes[0].toLongOrNull()
            val fecha = if (ms != null && ms > 0) {
                formato.format(Date(ms))
            } else partes[0]
            val detalle = partes[2].ifBlank { cantidadPendiente ?: "" }
            listOf(detalle, fecha, partes[1])
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        } else {
            listOfNotNull(cantidadPendiente, limpia)
                .joinToString(" · ")
        }
        cantidadPendiente = null
    }
    cantidadPendiente?.let { envios += it }
    return envios.takeLast(12).reversed()
}
