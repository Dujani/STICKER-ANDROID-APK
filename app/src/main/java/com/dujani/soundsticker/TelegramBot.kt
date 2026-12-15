package com.dujani.soundsticker

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * Telegram directo (fase 4): Bot API oficial sin servidor intermediario.
 *
 * El token lo introduce Dujani una sola vez en el campo protegido de la app;
 * nunca va en código, APK, repositorio ni registros. Se valida con getMe,
 * se detectan chats con getUpdates solo si el bot no tiene webhook (si lo
 * tiene, no se toca), se envía un mensaje real de prueba y solo entonces se
 * guarda cifrado en la bóveda. «Enviado» solo tras respuesta satisfactoria
 * de Telegram (ok=true con message_id).
 */
object TelegramBot {

    // Formato real: ID numérico del bot, dos puntos y parte secreta de
    // letras/números/guiones. La longitud total es variable según el bot;
    // no se exige un total fijo.
    private val FORMATO_TOKEN = Regex("^\\d{5,}:[A-Za-z0-9_-]{20,}$")
    private val PATRON_TOKEN_EN_TEXTO =
        Regex("\\d{5,}:[A-Za-z0-9_-]{20,}")

    /**
     * Extrae el token tal como lo pegue Dujani: suelto, con prefijo «bot» o
     * dentro de la URL completa de la API
     * (https://api.telegram.org/bot<token>/getMe). Null si no hay token
     * con formato real en el texto.
     */
    fun extraerToken(texto: String): String? =
        PATRON_TOKEN_EN_TEXTO.find(texto.trim())?.value

    fun formatoTokenValido(token: String): Boolean =
        FORMATO_TOKEN.matches(token.trim())

    /** Filtra cualquier secreto con forma de token de un texto a registrar. */
    fun filtrarSecretos(texto: String, tokenConocido: String? = null): String {
        var limpio = PATRON_TOKEN_EN_TEXTO.replace(texto, "[TOKEN OCULTO]")
        if (!tokenConocido.isNullOrBlank()) {
            limpio = limpio.replace(tokenConocido, "[TOKEN OCULTO]")
        }
        return limpio
    }

    data class BotInfo(val id: Long, val username: String, val nombre: String)
    data class ChatInfo(val id: Long, val titulo: String, val tipo: String)

    sealed class ResultadoApi {
        data class Ok(val json: JSONObject) : ResultadoApi()
        data class Error(
            val codigoHttp: Int,
            val descripcion: String,
            val reintentarTrasS: Long = 0,
            val clase: String = clasificar(codigoHttp, descripcion)
        ) : ResultadoApi()
    }

    /** Clasificación honesta de errores (lógica pura, probable sin red). */
    fun clasificar(codigoHttp: Int, descripcion: String): String = when {
        codigoHttp == 401 -> "TOKEN_INVALIDO"
        codigoHttp == 403 -> "BOT_BLOQUEADO_O_SIN_PERMISO"
        codigoHttp == 429 -> "LIMITE_FRECUENCIA"
        codigoHttp == 400 && descripcion.contains("chat not found", true) ->
            "CHAT_NO_ENCONTRADO"
        codigoHttp == 400 -> "PETICION_INVALIDA"
        codigoHttp in 500..599 -> "ERROR_SERVIDOR_TELEGRAM"
        codigoHttp == 0 -> "SIN_RED"
        else -> "ERROR_DESCONOCIDO"
    }

    fun mensajeError(error: ResultadoApi.Error): String {
        val d = error.descripcion.lowercase()
        return when {
            error.codigoHttp == 409 || d.contains("webhook") ->
                "El bot tiene un webhook activo: Telegram no permite leer " +
                    "chats con getUpdates y no se toca el webhook. Quita el " +
                    "webhook de tu bot o usa otro bot sin webhook; después " +
                    "escribe un mensaje en el chat y toca DETECTAR CHATS."
            error.clase == "TOKEN_INVALIDO" ->
                "Token no válido o revocado (401). Genera uno nuevo con " +
                    "@BotFather y pégalo tal cual; no se guardó nada."
            d.contains("bot was blocked") || d.contains("blocked by the user") ->
                "El bot está bloqueado en ese chat (403): abre el chat con " +
                    "tu bot en Telegram, desbloquéalo, escríbele un mensaje " +
                    "y vuelve a detectar chats. No se guardó nada."
            d.contains("not enough rights") ||
                d.contains("need administrator rights") ||
                d.contains("no rights to send") ||
                d.contains("have no rights") ->
                "El bot no tiene permiso de publicación en ese grupo o " +
                    "canal (403): hazlo administrador con permiso para " +
                    "enviar/publicar mensajes y repite la prueba. No se " +
                    "guardó nada."
            d.contains("bot is not a member") ||
                d.contains("bot was kicked") ||
                d.contains("not a member of") ->
                "El bot ya no está en ese grupo o canal (403): vuelve a " +
                    "agregarlo como administrador, escribe un mensaje en " +
                    "el chat y toca DETECTAR CHATS. No se guardó nada."
            error.clase == "BOT_BLOQUEADO_O_SIN_PERMISO" ->
                "Telegram rechaza el envío (403): el bot está bloqueado o " +
                    "sin permiso en ese chat. Desbloquéalo o hazlo " +
                    "administrador con permiso de publicación. No se " +
                    "guardó nada."
            error.clase == "LIMITE_FRECUENCIA" ->
                "Límite de frecuencia (429). Se reintentará tras " +
                    "${error.reintentarTrasS} s indicados por Telegram."
            error.clase == "CHAT_NO_ENCONTRADO" ||
                d.contains("chat not found") ->
                "Chat no encontrado: el bot aún no conoce ese chat. " +
                    "Escribe un mensaje en el chat donde está el bot (o " +
                    "agrégalo al grupo/canal como administrador) y toca " +
                    "DETECTAR CHATS para elegirlo de la lista."
            error.clase == "SIN_RED" ->
                "Sin red o sin alcance HTTPS. El informe queda en cola y " +
                    "se enviará al recuperar la conexión."
            else -> filtrarSecretos(
                "Error ${error.codigoHttp}: ${error.descripcion}"
            )
        }
    }

    /**
     * Llamada directa a la Bot API. El token viaja solo en la ruta HTTPS que
     * exige la API; jamás se registra la URL ni el token.
     */
    fun llamar(
        token: String,
        metodo: String,
        parametros: Map<String, String> = emptyMap()
    ): ResultadoApi {
        var conexion: HttpURLConnection? = null
        return try {
            val tokenReal = extraerToken(token) ?: token.trim()
            val url = URL("https://api.telegram.org/bot$tokenReal/$metodo")
            conexion = url.openConnection() as HttpURLConnection
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 15_000
            conexion.readTimeout = 20_000
            conexion.doOutput = true
            conexion.setRequestProperty(
                "Content-Type", "application/x-www-form-urlencoded"
            )
            val cuerpo = parametros.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k, "UTF-8") + "=" +
                    URLEncoder.encode(v, "UTF-8")
            }
            conexion.outputStream.use { it.write(cuerpo.toByteArray()) }
            val codigo = conexion.responseCode
            val flujo = if (codigo in 200..299) {
                conexion.inputStream
            } else {
                conexion.errorStream
            }
            val texto = flujo?.bufferedReader()?.readText().orEmpty()
            val json = runCatching { JSONObject(texto) }.getOrNull()
            if (json != null && json.optBoolean("ok", false)) {
                ResultadoApi.Ok(json)
            } else {
                val descripcion = json?.optString("description")
                    ?: "Respuesta no válida de Telegram"
                val reintentar = json?.optJSONObject("parameters")
                    ?.optLong("retry_after", 0L) ?: 0L
                ResultadoApi.Error(codigo, descripcion, reintentar)
            }
        } catch (t: Throwable) {
            ResultadoApi.Error(0, t.javaClass.simpleName)
        } finally {
            runCatching { conexion?.disconnect() }
        }
    }

    fun getMe(token: String): Pair<BotInfo?, ResultadoApi.Error?> =
        when (val r = llamar(token, "getMe")) {
            is ResultadoApi.Ok -> {
                val u = r.json.optJSONObject("result")
                if (u == null) {
                    null to ResultadoApi.Error(200, "getMe sin resultado")
                } else {
                    BotInfo(
                        u.optLong("id"),
                        u.optString("username"),
                        u.optString("first_name")
                    ) to null
                }
            }
            is ResultadoApi.Error -> null to r
        }

    /** URL de webhook si existe; cadena vacía = sin webhook. No se modifica. */
    fun webhookActual(token: String): Pair<String?, ResultadoApi.Error?> =
        when (val r = llamar(token, "getWebhookInfo")) {
            is ResultadoApi.Ok -> {
                val info = r.json.optJSONObject("result")
                (info?.optString("url").orEmpty()) to null
            }
            is ResultadoApi.Error -> null to r
        }

    /** Siguiente offset tras consumir actualizaciones (lógica pura). */
    fun siguienteOffset(offsetActual: Long, updateIds: List<Long>): Long {
        val mayor = updateIds.maxOrNull() ?: return offsetActual
        return maxOf(offsetActual, mayor + 1)
    }

    private fun archivoOffset(context: Context): File =
        File(context.filesDir, "diagnostico/telegram_offset.json")

    /** Offset guardado para este bot; 0 si es otro bot o no hay registro. */
    fun leerOffset(context: Context, botId: Long): Long = runCatching {
        val json = JSONObject(archivoOffset(context).readText())
        if (json.optLong("botId") == botId) json.optLong("offset") else 0L
    }.getOrDefault(0L)

    fun guardarOffset(context: Context, botId: Long, offset: Long) {
        runCatching {
            archivoOffset(context).parentFile?.mkdirs()
            val json = JSONObject()
                .put("botId", botId).put("offset", offset)
            FileGuard.reemplazarAtomico(
                archivoOffset(context), json.toString().toByteArray()
            )
        }
    }

    fun borrarOffset(context: Context) {
        runCatching { archivoOffset(context).delete() }
        runCatching { File(archivoOffset(context).path + ".anterior").delete() }
    }

    /**
     * Chats detectados con getUpdates. Si hay webhook activo devuelve error
     * explicativo y NO llama a getUpdates (respetando el webhook ajeno).
     * Con offset persistente por bot: las actualizaciones ya vistas se
     * consumen y no vuelven a mostrar chats antiguos en cada detección.
     */
    fun detectarChats(
        context: Context, token: String
    ): Pair<List<ChatInfo>, ResultadoApi.Error?> {
        val (webhook, errorWebhook) = webhookActual(token)
        if (errorWebhook != null) return emptyList<ChatInfo>() to errorWebhook
        if (!webhook.isNullOrBlank()) {
            return emptyList<ChatInfo>() to ResultadoApi.Error(
                409,
                "El bot tiene un webhook activo; no se usa getUpdates ni se " +
                    "modifica el webhook. Escribe el Chat ID a mano."
            )
        }
        val (bot, errorBot) = getMe(token)
        if (errorBot != null || bot == null) {
            return emptyList<ChatInfo>() to (errorBot
                ?: ResultadoApi.Error(200, "getMe sin resultado"))
        }
        val offset = leerOffset(context, bot.id)
        val parametros = mutableMapOf("limit" to "100", "timeout" to "0")
        if (offset > 0) parametros["offset"] = offset.toString()
        return when (val r = llamar(token, "getUpdates", parametros)) {
            is ResultadoApi.Ok -> {
                val chats = LinkedHashMap<Long, ChatInfo>()
                val updateIds = mutableListOf<Long>()
                val lista = r.json.optJSONArray("result")
                if (lista != null) {
                    for (i in 0 until lista.length()) {
                        val upd = lista.optJSONObject(i) ?: continue
                        updateIds += upd.optLong("update_id")
                        for (clave in listOf(
                            "message", "edited_message", "channel_post",
                            "my_chat_member", "chat_member"
                        )) {
                            val chat = upd.optJSONObject(clave)
                                ?.optJSONObject("chat") ?: continue
                            val id = chat.optLong("id")
                            if (id != 0L) {
                                chats[id] = ChatInfo(
                                    id,
                                    chat.optString("title")
                                        .ifBlank {
                                            listOf(
                                                chat.optString("first_name"),
                                                chat.optString("username")
                                            ).filter { it.isNotBlank() }
                                                .joinToString(" ")
                                        }
                                        .ifBlank { "Chat $id" },
                                    chat.optString("type")
                                )
                            }
                        }
                    }
                }
                // Consumir lo visto: la próxima detección parte del
                // siguiente update y no repite chats antiguos.
                guardarOffset(
                    context, bot.id, siguienteOffset(offset, updateIds)
                )
                chats.values.toList() to null
            }
            is ResultadoApi.Error -> emptyList<ChatInfo>() to r
        }
    }

    /** Comandos reconocidos del bot (lógica pura). */
    fun comandoDe(texto: String): String? {
        val primera = texto.trim().split(Regex("\\s+")).firstOrNull()
            ?.lowercase() ?: return null
        val sinBot = primera.substringBefore('@')
        return sinBot.takeIf {
            it in setOf("/estado", "/diagnostico", "/pendientes", "/ayuda",
                "/start")
        }
    }

    /**
     * Recepción de comandos sin servidor mediante getUpdates.
     *
     * Solo si el bot no tiene webhook: si lo tiene, no se llama a
     * getUpdates ni se modifica el webhook (limitación real de la Bot
     * API: webhook y getUpdates son excluyentes). Solo se obedecen
     * mensajes del chat configurado. Se ejecuta cuando el worker corre
     * (al enviar informes, al abrir la app y periódicamente); con la
     * app forzada a detenerse no hay recepción hasta reabrirla: esa es
     * la única limitación que queda sin servidor.
     */
    fun procesarComandos(context: Context): String {
        val config = AlmacenTelegram.leer(context)
        if (!config.configurado) return "sin configuración"
        val tokenChars = AlmacenTelegram.tokenParaEnviarChars(context)
            ?: return "credencial no descifrable"
        val token = String(tokenChars)
        try {
            val (webhook, errorWebhook) = webhookActual(token)
            if (errorWebhook != null) {
                return "webhook no comprobable: " +
                    mensajeError(errorWebhook)
            }
            if (!webhook.isNullOrBlank()) {
                return "webhook activo: no se usa getUpdates ni se " +
                    "modifica el webhook"
            }
            val offset = leerOffset(context, config.botId)
            val parametros = mutableMapOf("limit" to "50", "timeout" to "0")
            if (offset > 0) parametros["offset"] = offset.toString()
            val r = llamar(token, "getUpdates", parametros)
            if (r is ResultadoApi.Error) return mensajeError(r)
            val lista = (r as ResultadoApi.Ok).json.optJSONArray("result")
            val updateIds = mutableListOf<Long>()
            var respondidos = 0
            if (lista != null) {
                for (i in 0 until lista.length()) {
                    val upd = lista.optJSONObject(i) ?: continue
                    updateIds += upd.optLong("update_id")
                    val mensaje = upd.optJSONObject("message") ?: continue
                    val chatId = mensaje.optJSONObject("chat")
                        ?.optLong("id") ?: 0L
                    if (chatId != config.chatId) continue
                    val comando = comandoDe(mensaje.optString("text"))
                        ?: continue
                    val respuesta = respuestaComando(context, comando)
                    val (_, error) = enviarTexto(
                        token, chatId, respuesta,
                        formatoHtml = comando == "/diagnostico"
                    )
                    if (error == null) respondidos++
                }
            }
            guardarOffset(
                context, config.botId, siguienteOffset(offset, updateIds)
            )
            return "comandos respondidos: $respondidos"
        } finally {
            tokenChars.fill('\u0000')
        }
    }

    private fun respuestaComando(context: Context, comando: String): String {
        val eventos = AlmacenDiagnostico.leerEventos(context)
            .filter { it.estadoEvento != "RESUELTO" }
        return when (comando) {
            "/ayuda", "/start" ->
                "SoundStickerStudio · comandos: /estado, /diagnostico, " +
                    "/pendientes, /ayuda. Los informes de fallos se " +
                    "envían automáticamente, también en modo OFFLINE."
            "/pendientes" -> ColaInformes.estadoTexto(context)
            "/diagnostico" -> {
                val ultima = AlmacenDiagnostico.ultimaEjecucion(context)
                val ultimoTexto = ultima?.let {
                    java.text.SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss",
                        java.util.Locale.getDefault()
                    ).format(java.util.Date(it.second)) + " (${it.first})"
                } ?: "sin ejecuciones"
                buildString {
                    append("<b><i>Diagnóstico: ${eventos.size} ")
                    append("evento(s) abierto(s)</i></b>\n\n<blockquote>")
                    append("- <b>Último diagnóstico:</b> ")
                    append(FormatoInforme.escaparHtml(ultimoTexto))
                    eventos.take(10).forEach {
                        append("\n- ")
                        append(
                            FormatoInforme.escaparHtml(
                                filtrarSecretos(it.resumen()).take(300)
                            )
                        )
                    }
                    append("\n- <b>Cola:</b> ")
                    append(
                        FormatoInforme.escaparHtml(
                            ColaInformes.estadoTexto(context)
                        )
                    )
                    append("</blockquote>")
                }
            }
            else -> // /estado
                "SoundStickerStudio ${Actualizaciones.versionInstalada(context)} · " +
                    "eventos abiertos: ${eventos.size} · " +
                    ColaInformes.estadoTexto(context)
        }
    }

    /** Trozos de un mensaje según el límite de Telegram (lógica pura). */
    fun trozos(texto: String): List<String> =
        if (texto.isEmpty()) listOf("") else texto.chunked(4096)

    /**
     * Envía texto troceado a 4096 desde [desdeTrozo], avisando tras cada
     * trozo confirmado para persistir el progreso. Un reintento con el
     * progreso guardado no reenvía trozos ya entregados. Ok solo con
     * ok=true y message_id de Telegram.
     */
    fun enviarTexto(
        token: String,
        chatId: Long,
        texto: String,
        desdeTrozo: Int = 0,
        formatoHtml: Boolean = false,
        alConfirmarTrozo: ((Int) -> Unit)? = null
    ): Pair<Long?, ResultadoApi.Error?> {
        var ultimoId: Long? = null
        // Los resúmenes HTML ya caben en un mensaje por construcción
        // (FormatoInforme recorta los puntos): no se trocean para no
        // partir etiquetas ni entidades.
        val partes = if (formatoHtml) listOf(texto) else trozos(texto)
        for (indice in desdeTrozo.coerceIn(0, partes.size) until partes.size) {
            val trozo = partes[indice]
            val parametros = mutableMapOf(
                "chat_id" to chatId.toString(),
                "text" to trozo,
                "disable_web_page_preview" to "true"
            )
            if (formatoHtml) parametros["parse_mode"] = "HTML"
            when (val r = llamar(token, "sendMessage", parametros)) {
                is ResultadoApi.Ok -> {
                    ultimoId = r.json.optJSONObject("result")
                        ?.optLong("message_id")
                    if (ultimoId == null || ultimoId == 0L) {
                        return null to ResultadoApi.Error(
                            200, "Telegram no devolvió message_id"
                        )
                    }
                    alConfirmarTrozo?.invoke(indice)
                }
                is ResultadoApi.Error -> return null to r
            }
        }
        return ultimoId to null
    }

    /**
     * Envía el log completo como documento TXT adjunto (sendDocument
     * multipart). El contenido va filtrado de secretos y el nombre se
     * sanea a un .txt seguro. Ok solo con ok=true y message_id.
     */
    fun enviarDocumento(
        token: String,
        chatId: Long,
        nombre: String,
        contenido: String,
        pie: String = "Log completo del informe (.txt)"
    ): Pair<Long?, ResultadoApi.Error?> {
        val nombreSeguro = nombre
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(80)
            .ifBlank { "informe.txt" }
            .let { if (it.endsWith(".txt", true)) it else "$it.txt" }
        val datos = filtrarSecretos(contenido).toByteArray(Charsets.UTF_8)
        var conexion: HttpURLConnection? = null
        return try {
            val tokenReal = extraerToken(token) ?: token.trim()
            val url = URL("https://api.telegram.org/bot$tokenReal/sendDocument")
            val frontera = "----SoundStickerStudio" +
                UUID.randomUUID().toString().replace("-", "")
            conexion = url.openConnection() as HttpURLConnection
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 15_000
            conexion.readTimeout = 30_000
            conexion.doOutput = true
            conexion.setRequestProperty(
                "Content-Type", "multipart/form-data; boundary=$frontera"
            )
            conexion.outputStream.use { salida ->
                fun campo(nombreCampo: String, valor: String) {
                    salida.write(
                        ("--$frontera\r\n" +
                            "Content-Disposition: form-data; " +
                            "name=\"$nombreCampo\"\r\n\r\n" +
                            valor + "\r\n").toByteArray(Charsets.UTF_8)
                    )
                }
                campo("chat_id", chatId.toString())
                campo("caption", filtrarSecretos(pie).take(1024))
                salida.write(
                    ("--$frontera\r\n" +
                        "Content-Disposition: form-data; " +
                        "name=\"document\"; filename=\"$nombreSeguro\"\r\n" +
                        "Content-Type: text/plain; charset=utf-8\r\n\r\n")
                        .toByteArray(Charsets.UTF_8)
                )
                salida.write(datos)
                salida.write("\r\n--$frontera--\r\n".toByteArray(Charsets.UTF_8))
            }
            val codigo = conexion.responseCode
            val flujo = if (codigo in 200..299) {
                conexion.inputStream
            } else {
                conexion.errorStream
            }
            val texto = flujo?.bufferedReader()?.readText().orEmpty()
            val json = runCatching { JSONObject(texto) }.getOrNull()
            if (json != null && json.optBoolean("ok", false)) {
                val id = json.optJSONObject("result")?.optLong("message_id")
                if (id == null || id == 0L) {
                    null to ResultadoApi.Error(
                        200, "Telegram no devolvió message_id"
                    )
                } else {
                    id to null
                }
            } else {
                val descripcion = json?.optString("description")
                    ?: "Respuesta no válida de Telegram"
                val reintentar = json?.optJSONObject("parameters")
                    ?.optLong("retry_after", 0L) ?: 0L
                null to ResultadoApi.Error(codigo, descripcion, reintentar)
            }
        } catch (t: Throwable) {
            null to ResultadoApi.Error(0, t.javaClass.simpleName)
        } finally {
            runCatching { conexion?.disconnect() }
        }
    }
}

/** Configuración persistente; el token solo existe cifrado. */
data class ConfigTelegram(
    val botId: Long = 0,
    val botUsername: String = "",
    val chatId: Long = 0,
    val chatTitulo: String = "",
    val tokenIv: String = "",
    val tokenCifrado: String = "",
    // Política automática (decisión de Dujani): envío autorizado siempre,
    // doble representación siempre, sin frecuencia que esperar y gravedad
    // automática según lo detectado. Los campos se conservan por
    // compatibilidad con configuraciones guardadas, pero leer() los
    // normaliza a estos valores.
    val consentimiento: Boolean = true,
    val gravedadMinima: GravedadDiagnostico = GravedadDiagnostico.BAJO,
    val frecuenciaMinutos: Int = 0,
    val dobleRepresentacion: Boolean = true,
    val configuradoMs: Long = 0,
    val ultimoEnvioMs: Long = 0,
    val ultimoEstado: String = "NO CONFIGURADO",
    val historial: List<String> = emptyList()
) {
    val configurado: Boolean
        get() = chatId != 0L && tokenCifrado.isNotBlank()
}

object AlmacenTelegram {

    /** Candado global: leer/guardar/actualizar no se pisan entre hilos. */
    private val candado = Any()

    private fun archivo(context: Context): File =
        File(context.filesDir, "diagnostico/telegram_config.json")

    fun leer(context: Context): ConfigTelegram =
        synchronized(candado) { leerSinCandado(context) }

    private fun leerSinCandado(context: Context): ConfigTelegram {
        val f = archivo(context)
        if (!f.isFile) return ConfigTelegram()
        val json = runCatching { JSONObject(f.readText()) }.getOrNull()
            ?: return ConfigTelegram(ultimoEstado = "CONFIGURACIÓN ILEGIBLE")
        val historial = mutableListOf<String>()
        json.optJSONArray("historial")?.let { arr ->
            for (i in 0 until arr.length()) historial += arr.optString(i)
        }
        val leida = ConfigTelegram(
            botId = json.optLong("botId"),
            botUsername = json.optString("botUsername"),
            chatId = json.optLong("chatId"),
            chatTitulo = json.optString("chatTitulo"),
            tokenIv = json.optString("tokenIv"),
            tokenCifrado = json.optString("tokenCifrado"),
            consentimiento = json.optBoolean("consentimiento", false),
            gravedadMinima = runCatching {
                GravedadDiagnostico.valueOf(json.optString("gravedadMinima"))
            }.getOrDefault(GravedadDiagnostico.MEDIO),
            frecuenciaMinutos = json.optInt("frecuenciaMinutos", 15),
            dobleRepresentacion = json.optBoolean("dobleRepresentacion", true),
            configuradoMs = json.optLong("configuradoMs"),
            ultimoEnvioMs = json.optLong("ultimoEnvioMs"),
            ultimoEstado = json.optString("ultimoEstado", "NO CONFIGURADO"),
            historial = historial
        )
        return if (leida.configurado) {
            leida.copy(
                consentimiento = true,
                gravedadMinima = GravedadDiagnostico.BAJO,
                frecuenciaMinutos = 0,
                dobleRepresentacion = true
            )
        } else leida
    }

    /**
     * Guarda con File Guard y rechazo sin parciales: se valida la
     * configuración completa antes de escribir; si falta algo, no se toca
     * la anterior.
     */
    fun guardar(
        context: Context, config: ConfigTelegram
    ): FileGuard.ResultadoGuardia =
        synchronized(candado) { guardarSinCandado(context, config) }

    /** Leer-modificar-guardar atómico sobre la configuración fresca. */
    fun actualizar(
        context: Context,
        transformacion: (ConfigTelegram) -> ConfigTelegram
    ): ConfigTelegram = synchronized(candado) {
        val nueva = transformacion(leerSinCandado(context))
        guardarSinCandado(context, nueva)
        nueva
    }

    private fun guardarSinCandado(
        context: Context, config: ConfigTelegram
    ): FileGuard.ResultadoGuardia {
        if (config.configurado) {
            require(config.botId != 0L && config.tokenIv.isNotBlank()) {
                "Configuración incompleta: no se guarda a medias."
            }
        }
        val json = JSONObject().apply {
            put("botId", config.botId)
            put("botUsername", config.botUsername)
            put("chatId", config.chatId)
            put("chatTitulo", config.chatTitulo)
            put("tokenIv", config.tokenIv)
            put("tokenCifrado", config.tokenCifrado)
            put("consentimiento", config.consentimiento)
            put("gravedadMinima", config.gravedadMinima.name)
            put("frecuenciaMinutos", config.frecuenciaMinutos)
            put("dobleRepresentacion", config.dobleRepresentacion)
            put("configuradoMs", config.configuradoMs)
            put("ultimoEnvioMs", config.ultimoEnvioMs)
            put("ultimoEstado", TelegramBot.filtrarSecretos(config.ultimoEstado))
            put(
                "historial",
                org.json.JSONArray(
                    config.historial.takeLast(50)
                        .map { TelegramBot.filtrarSecretos(it) }
                )
            )
        }
        archivo(context).parentFile?.mkdirs()
        return FileGuard.reemplazarAtomico(
            archivo(context), json.toString().toByteArray()
        )
    }

    fun eliminar(context: Context) {
        synchronized(candado) {
            runCatching { archivo(context).delete() }
            runCatching { File(archivo(context).path + ".anterior").delete() }
        }
        // Sin configuración no queda plan de envío ni offset huérfanos.
        ColaInformes.borrarPlan(context)
        TelegramBot.borrarOffset(context)
        BovedaSegura.eliminarClave()
    }

    /**
     * Descifra el token solo para el envío inmediato como CharArray que el
     * llamante borra al terminar; el arreglo de bytes se borra aquí.
     */
    fun tokenParaEnviarChars(context: Context): CharArray? {
        val config = leer(context)
        if (!config.configurado) return null
        val plano = BovedaSegura.descifrar(
            BovedaSegura.Cifrado(config.tokenIv, config.tokenCifrado)
        ) ?: run {
            SupervisorSeguridad.alertar(
                context, "BOVEDA_MANIPULADA_O_CLAVE_INVALIDADA",
                "No se pudo descifrar la credencial guardada (posible " +
                    "manipulación o clave invalidada). No se borró nada; " +
                    "reconfigura para seguir enviando."
            )
            return null
        }
        val chars = String(plano, Charsets.UTF_8).toCharArray()
        plano.fill(0)
        return chars
    }

    /** Descifra el token solo para el envío inmediato; borra el arreglo. */
    fun tokenParaEnviar(context: Context): String? {
        val config = leer(context)
        if (!config.configurado) return null
        val plano = BovedaSegura.descifrar(
            BovedaSegura.Cifrado(config.tokenIv, config.tokenCifrado)
        ) ?: run {
            SupervisorSeguridad.alertar(
                context, "BOVEDA_MANIPULADA_O_CLAVE_INVALIDADA",
                "No se pudo descifrar la credencial guardada (posible " +
                    "manipulación o clave invalidada). No se borró nada; " +
                    "reconfigura para seguir enviando."
            )
            return null
        }
        val token = String(plano, Charsets.UTF_8)
        plano.fill(0)
        return token
    }
}

/**
 * Supervisor antimanipulación: vigila firma/depurabilidad frente a la línea
 * base, rechaza configuraciones parciales y registra alertas sin secretos.
 * Limitación honesta: sin Play Integrity ni servidor, no puede probar que
 * el dispositivo no esté comprometido; detecta cambios observables.
 */
object SupervisorSeguridad {

    fun registrar(context: Context, codigo: String, detalle: String) {
        runCatching {
            val f = File(context.filesDir, "diagnostico/seguridad.log")
            f.parentFile?.mkdirs()
            synchronized(this) {
                f.appendText(
                    "${System.currentTimeMillis()}\t$codigo\t" +
                        TelegramBot.filtrarSecretos(detalle) + "\n"
                )
            }
        }
    }

    fun alertar(context: Context, codigo: String, detalle: String) {
        registrar(context, codigo, detalle)
        // Anti-duplicados: si la misma alerta ya está abierta en el
        // historial, no se vuelve a registrar ni a encolar.
        val yaAbierta = AlmacenDiagnostico.leerEventos(context).any {
            it.codigo == "seguridad-" + codigo.lowercase() &&
                it.estadoEvento != "RESUELTO"
        }
        if (yaAbierta) return
        AlmacenDiagnostico.registrarEvento(
            context,
            MotorDiagnostico.evento(
                context, "privacidad", "seguridad-${codigo.lowercase()}",
                TipoHallazgo.SOSPECHA, GravedadDiagnostico.ALTO,
                "Alerta de seguridad: $codigo", detalle,
                "Cambio observable frente a lo esperado; requiere revisión.",
                "Los envíos automáticos se detienen hasta reconfigurar.",
                "SupervisorSeguridad",
                "Revisa la configuración y reconfigura si procede.",
                evidencia = TelegramBot.filtrarSecretos(detalle)
            )
        )
    }

    /** Comprobaciones observables; devuelve lista de problemas (vacía = ok). */
    fun verificar(context: Context): List<String> {
        val problemas = mutableListOf<String>()
        val info = runCatching {
            context.packageManager.getPackageInfo(
                context.packageName, 0
            )
        }.getOrNull()
        if (info != null &&
            (info.applicationInfo?.flags ?: 0) and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            !BuildConfig.DEBUG
        ) {
            problemas += "La app publicada aparece como depurable."
        }
        val config = AlmacenTelegram.leer(context)
        if (config.configurado &&
            BovedaSegura.estado() == BovedaSegura.EstadoBoveda.CLAVE_INVALIDADA
        ) {
            problemas += "Clave de bóveda invalidada; reconfigurar."
        }
        // Firma contra la línea base de integridad: si el certificado
        // cambió respecto al registrado, no se envía nada hasta revisar.
        val firmaBase = AlmacenDiagnostico.leerLineaBase(context)
            ?.optString("firma").orEmpty()
        if (firmaBase.isNotBlank()) {
            val firmaActual = MotorDiagnostico.hashFirma(context)
            if (firmaActual != null && firmaActual != firmaBase) {
                problemas += "La firma de la app no coincide con la " +
                    "línea base registrada; envíos detenidos."
                registrar(
                    context, "FIRMA_DISTINTA",
                    "base=${firmaBase.take(16)} actual=" +
                        firmaActual.take(16)
                )
            }
        }
        return problemas
    }
}
