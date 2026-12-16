/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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
    data class ChatInfo(
        val id: Long,
        val titulo: String,
        val tipo: String,
        // Usuario que escribió el mensaje que reveló este chat
        // (from.id). La reconfiguración automática solo acepta
        // destinos revelados por la identidad autorizada.
        val remitenteId: Long = 0
    )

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
            val texto = leerFlujoTextoConTope(flujo)
            val json = runCatchingSeguro { JSONObject(texto) }.getOrNull()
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
            if (t.esFatal()) throw t
            ResultadoApi.Error(0, t.javaClass.simpleName)
        } finally {
            runCatchingSeguro { conexion?.disconnect() }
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
    fun leerOffset(context: Context, botId: Long): Long = runCatchingSeguro {
        val json = JSONObject(
            archivoOffset(context).leerTextoConTope(65_536) ?: "{}"
        )
        if (json.optLong("botId") == botId) json.optLong("offset") else 0L
    }.getOrDefault(0L)

    fun guardarOffset(context: Context, botId: Long, offset: Long) {
        runCatchingSeguro {
            archivoOffset(context).parentFile?.mkdirs()
            val json = JSONObject()
                .put("botId", botId).put("offset", offset)
            FileGuard.reemplazarAtomico(
                archivoOffset(context), json.toString().toByteArray()
            )
        }
    }

    fun borrarOffset(context: Context) {
        runCatchingSeguro { archivoOffset(context).delete() }
        runCatchingSeguro { File(archivoOffset(context).path + ".anterior").delete() }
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
                            val objeto = upd.optJSONObject(clave)
                                ?: continue
                            val chat = objeto.optJSONObject("chat")
                                ?: continue
                            val remitente = objeto
                                .optJSONObject("from")?.optLong("id") ?: 0L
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
                                    chat.optString("type"),
                                    remitente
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

    /**
     * Comando válido para ESTE bot (lógica pura): si el texto trae
     * «/comando@OtroBot», no es para nosotros y se ignora; sin
     * sufijo o con el username propio, vale.
     */
    fun comandoParaEsteBot(texto: String, botUsername: String): String? {
        val primera = texto.trim().split(Regex("\\s+")).firstOrNull()
            ?.lowercase() ?: return null
        val sufijo = primera.substringAfter('@', "")
        if (sufijo.isNotEmpty() && botUsername.isNotBlank() &&
            !sufijo.equals(botUsername, ignoreCase = true)
        ) {
            return null
        }
        return comandoDe(texto)
    }

    // Límite de frecuencia de comandos por remitente (en memoria):
    // como mucho una respuesta cada 5 s por usuario.
    private val ultimoComandoMs = HashMap<Long, Long>()

    @Synchronized
    fun comandoPermitidoPorFrecuencia(
        remitenteId: Long, ahoraMs: Long
    ): Boolean {
        val ultimo = ultimoComandoMs[remitenteId] ?: 0L
        if (ahoraMs - ultimo < 5_000L) return false
        ultimoComandoMs[remitenteId] = ahoraMs
        if (ultimoComandoMs.size > 200) {
            ultimoComandoMs.entries.removeIf {
                ahoraMs - it.value > 3_600_000L
            }
        }
        return true
    }

    /** Comandos reconocidos del bot (lógica pura). */
    fun comandoDe(texto: String): String? {
        val primera = texto.trim().split(Regex("\\s+")).firstOrNull()
            ?.lowercase() ?: return null
        val sinBot = primera.substringBefore('@')
        return sinBot.takeIf {
            it in setOf("/estado", "/diagnostico", "/pendientes", "/ayuda",
                "/start", "/vincular")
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
        val vinculacionPendiente =
            config.codigoVinculacionHash.isNotBlank() &&
                System.currentTimeMillis() <
                config.codigoVinculacionExpiraMs
        if (!config.hayToken ||
            (config.chatId == 0L && !vinculacionPendiente)
        ) {
            return "sin chat directo vigente"
        }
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
                    val tipoChat = mensaje.optJSONObject("chat")
                        ?.optString("type").orEmpty()
                    val remitenteId = mensaje.optJSONObject("from")
                        ?.optLong("id") ?: 0L
                    val textoMensaje = mensaje.optString("text")
                    // Vinculación de un solo uso: solo en chat privado
                    // y con el código mostrado en la app. Al acertar,
                    // esa identidad queda fijada como autorizada y
                    // ese chat privado como destino directo.
                    if (vinculacionPendiente &&
                        comandoDe(textoMensaje) == "/vincular"
                    ) {
                        if (tipoChat == "private" && remitenteId != 0L &&
                            Vinculacion.codigoCorrecto(
                                config, textoMensaje,
                                System.currentTimeMillis()
                            )
                        ) {
                            AlmacenTelegram.actualizar(context) {
                                it.copy(
                                    propietarioId = remitenteId,
                                    chatId = chatId,
                                    chatTitulo = "Chat privado " +
                                        "vinculado",
                                    rutaPrincipalServicio = false,
                                    destinoRechazado = false,
                                    codigoVinculacionHash = "",
                                    codigoVinculacionExpiraMs = 0,
                                    intentosVinculacion = 0,
                                    ultimoEstado = "IDENTIDAD " +
                                        "AUTORIZADA VINCULADA"
                                )
                            }
                            enviarTexto(
                                token, chatId,
                                "SoundStickerStudio: identidad " +
                                    "autorizada vinculada. Los " +
                                    "informes llegarán a este chat " +
                                    "y solo tus comandos se obedecen."
                            )
                            respondidos++
                        } else {
                            // Intento fallido: se cuenta y el código
                            // se invalida al quinto fallo.
                            AlmacenTelegram.actualizar(context) {
                                val intentos =
                                    it.intentosVinculacion + 1
                                if (intentos >=
                                    Vinculacion.MAX_INTENTOS
                                ) it.copy(
                                    codigoVinculacionHash = "",
                                    codigoVinculacionExpiraMs = 0,
                                    intentosVinculacion = 0
                                ) else it.copy(
                                    intentosVinculacion = intentos
                                )
                            }
                        }
                        continue
                    }
                    if (chatId != config.chatId) continue
                    // Solo la identidad autorizada manda comandos. Sin
                    // identidad fijada, solo el propio chat privado
                    // (chat.id == from.id); en grupo/canal, nadie
                    // hasta vincular.
                    val autorizado = if (config.propietarioId != 0L) {
                        remitenteId == config.propietarioId
                    } else {
                        tipoChat == "private" && remitenteId == chatId
                    }
                    if (!autorizado) continue
                    val comando = comandoParaEsteBot(
                        textoMensaje, config.botUsername
                    ) ?: continue
                    if (comando == "/vincular") continue
                    if (!comandoPermitidoPorFrecuencia(
                            remitenteId,
                            System.currentTimeMillis()
                        )
                    ) continue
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

    /**
     * ¿El último estado guardado dice que el destino anterior fue
     * rechazado (403: bot fuera del grupo/canal, bloqueado o sin
     * permiso; o chat no encontrado)? Lógica pura. Es la señal para
     * cancelar ese destino y reconfigurar solo con el bot, sin pedir
     * token ni que Dujani vuelva a agregar nada.
     */
    fun destinoRechazado(ultimoEstado: String): Boolean {
        val e = ultimoEstado.uppercase()
        return e.contains("403") || e.contains("YA NO ESTÁ EN ESE") ||
            e.contains("BOT_BLOQUEADO") || e.contains("CHAT NO ENCONTRADO") ||
            e.contains("CHAT_NOT_FOUND") ||
            (e.contains("FALLO") && e.contains("NO SE GUARDÓ NADA"))
    }

    /**
     * Tres líneas de estado en mayúsculas según el estado real
     * guardado (lógica pura): configuración activada solo con token
     * en bóveda y destino vigente; envío principal activado solo si
     * además el envío automático está autorizado; informes de
     * errores activados en ese mismo caso, con la fecha y hora del
     * último envío o, si aún no hubo ninguno, la de la comprobación.
     */
    fun textoEstadosConfiguracion(
        config: ConfigTelegram,
        ahoraMs: Long,
        envioDominioActivo: Boolean = false
    ): String {
        // Sin token: el envío va directo al dominio propio y queda
        // activado según ese estado real, no según la bóveda.
        val configuracion = envioDominioActivo || config.configurado
        val envioPrincipal = envioDominioActivo ||
            (configuracion && config.consentimiento)
        val informes = envioPrincipal
        val fecha = java.text.SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()
        ).format(
            java.util.Date(
                if (config.ultimoEnvioMs > 0) config.ultimoEnvioMs
                else ahoraMs
            )
        )
        fun estado(activa: Boolean) =
            if (activa) "ACTIVADA" else "DESACTIVADA"
        return "CONFIGURACIÓN: ${estado(configuracion)}" +
            "\nENVÍO PRINCIPAL: ${estado(envioPrincipal)}" +
            "\nINFORMES DE ERRORES: ${estado(informes)} · $fecha"
    }

    /** «ENVIADO AL BOT · N INFORME(S) · fecha hora» (lógica pura). */
    fun textoUltimoEnvio(informes: Int, ahoraMs: Long): String {
        val fecha = java.text.SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()
        ).format(java.util.Date(ahoraMs))
        return "ENVIADO · INFORMES: $fecha · CONFIGURACIÓN: ENVIADO"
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
            val texto = leerFlujoTextoConTope(flujo)
            val json = runCatchingSeguro { JSONObject(texto) }.getOrNull()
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
            if (t.esFatal()) throw t
            null to ResultadoApi.Error(0, t.javaClass.simpleName)
        } finally {
            runCatchingSeguro { conexion?.disconnect() }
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
    val historial: List<String> = emptyList(),
    // Reconfiguración automática: el destino anterior rechazado (403)
    // se cancela (chatId = 0) sin borrar el token de la bóveda; hasta
    // verificar un chat directo nuevo, la ruta del servicio es el
    // envío principal. destinoRechazado recuerda que hay que seguir
    // intentándolo aunque el estado visible ya no sea el fallo viejo.
    val rutaPrincipalServicio: Boolean = false,
    val destinoRechazado: Boolean = false,
    val destinoCanceladoMs: Long = 0,
    val ultimoIntentoReconfiguracionMs: Long = 0,
    val avisoReconfiguracionMs: Long = 0,
    val informesEnviadosTotal: Int = 0,
    // Identidad autorizada fija (from.id del propietario). La
    // reconfiguración automática y los comandos solo obedecen a
    // esta identidad; ningún chat nuevo se acepta sin ella o sin
    // código de vinculación de un solo uso.
    val propietarioId: Long = 0,
    // Código de vinculación pendiente: solo su hash SHA-256 y su
    // caducidad; el código en claro solo se muestra una vez en la
    // interfaz. Intentos fallidos limitados.
    val codigoVinculacionHash: String = "",
    val codigoVinculacionExpiraMs: Long = 0,
    val intentosVinculacion: Int = 0
) {
    /** Token guardado cifrado en la bóveda (no se pide de nuevo). */
    val hayToken: Boolean
        get() = tokenCifrado.isNotBlank() && tokenIv.isNotBlank()

    /**
     * Configurado con el bot: token en bóveda y un destino vigente,
     * sea el chat directo verificado o la ruta principal del servicio
     * tras cancelar el destino anterior rechazado.
     */
    val configurado: Boolean
        get() = hayToken && (chatId != 0L || rutaPrincipalServicio)

    /** Chat directo verificado y vigente (sin ruta principal). */
    val directoVigente: Boolean
        get() = hayToken && chatId != 0L && !rutaPrincipalServicio
}

/**
 * Vinculación de identidad autorizada con código de un solo uso.
 *
 * El código se genera en la app, se muestra una sola vez y solo se
 * guarda su hash SHA-256 con caducidad corta. El propietario lo
 * envía al bot en chat privado («/vincular XXXX-XXXX»); al acertar,
 * su from.id queda fijado y ningún otro chat o miembro puede
 * convertirse en destino ni dar comandos.
 */
/** Serialización pura del estado de vinculación que se cifra. */
object VinculacionCifrada {
    data class Estado(
        val propietarioId: Long,
        val hash: String,
        val expiraMs: Long,
        val intentos: Int
    )

    fun serializar(
        propietarioId: Long, hash: String, expiraMs: Long, intentos: Int
    ): String = listOf(
        propietarioId.toString(), hash, expiraMs.toString(),
        intentos.toString()
    ).joinToString("|")

    fun deserializar(texto: String): Estado? {
        val partes = texto.split("|")
        if (partes.size != 4) return null
        return Estado(
            partes[0].toLongOrNull() ?: return null,
            partes[1],
            partes[2].toLongOrNull() ?: return null,
            partes[3].toIntOrNull() ?: return null
        )
    }
}

object Vinculacion {

    const val VALIDEZ_MS = 15 * 60 * 1000L
    const val MAX_INTENTOS = 5
    private const val ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    /** Código legible XXXX-XXXX con aleatoriedad segura. */
    fun generarCodigo(): String {
        val aleatorio = java.security.SecureRandom()
        val crudo = buildString {
            repeat(8) {
                append(ALFABETO[aleatorio.nextInt(ALFABETO.length)])
            }
        }
        return crudo.substring(0, 4) + "-" + crudo.substring(4)
    }

    fun normalizar(codigo: String): String =
        codigo.uppercase().filter { it.isLetterOrDigit() }

    /** Hash del código ligado al bot; nunca se guarda en claro. */
    fun hashCodigo(botId: Long, codigo: String): String {
        val datos = "vinculacion:$botId:${normalizar(codigo)}"
            .toByteArray(Charsets.UTF_8)
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest(datos).joinToString("") { "%02x".format(java.util.Locale.US, it) }
    }

    /** Extrae el código de «/vincular XXXX-XXXX» (lógica pura). */
    fun codigoDeTexto(texto: String): String? {
        val partes = texto.trim().split(Regex("\\s+"))
        if (partes.size < 2) return null
        if (partes[0].substringBefore('@').lowercase() != "/vincular") {
            return null
        }
        return normalizar(partes[1]).takeIf { it.length == 8 }
    }

    /** Comparación en tiempo constante y caducidad (lógica pura). */
    fun codigoCorrecto(
        config: ConfigTelegram, texto: String, ahoraMs: Long
    ): Boolean {
        if (config.codigoVinculacionHash.isBlank()) return false
        if (ahoraMs >= config.codigoVinculacionExpiraMs) return false
        val codigo = codigoDeTexto(texto) ?: return false
        val calculado = hashCodigo(config.botId, codigo)
        return java.security.MessageDigest.isEqual(
            calculado.toByteArray(Charsets.UTF_8),
            config.codigoVinculacionHash.toByteArray(Charsets.UTF_8)
        )
    }

    /**
     * ¿Puede este chat convertirse en destino sin confirmación?
     * Solo si lo reveló la identidad autorizada (escribió allí) o es
     * su propio chat privado. Sin identidad fijada: ninguno.
     */
    fun destinoAutorizado(
        candidato: TelegramBot.ChatInfo, propietarioId: Long
    ): Boolean {
        if (propietarioId == 0L) return false
        if (candidato.remitenteId == propietarioId) return true
        return candidato.tipo.lowercase() == "private" &&
            candidato.id == propietarioId
    }
}

object AlmacenTelegram {

    /** Candado global: leer/guardar/actualizar no se pisan entre hilos. */
    private val candado = Any()

    // Caché de lectura (M1): la interfaz lee la configuración en
    // composición; sin caché cada lectura era E/S + parseo JSON en
    // el hilo principal. Se invalida por mtime+tamaño del archivo.
    private var cacheConfig: ConfigTelegram? = null
    private var cacheMarca: Long = -1L
    private var cacheTamano: Long = -1L

    private fun archivo(context: Context): File =
        File(context.filesDir, "diagnostico/telegram_config.json")

    fun leer(context: Context): ConfigTelegram =
        synchronized(candado) { leerSinCandado(context) }

    private fun leerSinCandado(context: Context): ConfigTelegram {
        val f = archivo(context)
        if (!f.isFile) {
            cacheConfig = null
            return ConfigTelegram()
        }
        val marca = f.lastModified()
        val tamano = f.length()
        cacheConfig?.let { cacheada ->
            if (marca == cacheMarca && tamano == cacheTamano) {
                return cacheada
            }
        }
        val leida = leerDeDisco(context, f)
        cacheConfig = leida
        cacheMarca = marca
        cacheTamano = tamano
        return leida
    }

    private fun leerDeDisco(
        context: Context, f: java.io.File
    ): ConfigTelegram {
        val json = runCatchingSeguro {
            JSONObject(f.leerTextoConTope(262_144) ?: "")
        }.getOrNull()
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
            gravedadMinima = runCatchingSeguro {
                GravedadDiagnostico.valueOf(json.optString("gravedadMinima"))
            }.getOrDefault(GravedadDiagnostico.MEDIO),
            frecuenciaMinutos = json.optInt("frecuenciaMinutos", 15),
            dobleRepresentacion = json.optBoolean("dobleRepresentacion", true),
            configuradoMs = json.optLong("configuradoMs"),
            ultimoEnvioMs = json.optLong("ultimoEnvioMs"),
            ultimoEstado = json.optString("ultimoEstado", "NO CONFIGURADO"),
            historial = historial,
            rutaPrincipalServicio = json.optBoolean("rutaPrincipalServicio"),
            destinoRechazado = json.optBoolean("destinoRechazado"),
            destinoCanceladoMs = json.optLong("destinoCanceladoMs"),
            ultimoIntentoReconfiguracionMs =
                json.optLong("ultimoIntentoReconfiguracionMs"),
            avisoReconfiguracionMs = json.optLong("avisoReconfiguracionMs"),
            informesEnviadosTotal = json.optInt("informesEnviadosTotal"),
            propietarioId = json.optLong("propietarioId"),
            codigoVinculacionHash =
                json.optString("codigoVinculacionHash"),
            codigoVinculacionExpiraMs =
                json.optLong("codigoVinculacionExpiraMs"),
            intentosVinculacion = json.optInt("intentosVinculacion")
        )
        // Vinculación cifrada en la bóveda: propietario, hash del
        // código, caducidad e intentos viajan en un bloque cifrado
        // AES-256-GCM con la clave Keystore de esta instalación;
        // en el JSON no queda nada de eso en claro.
        val vinculacion = runCatchingSeguro {
            val iv = json.optString("vinculacionIv")
            val datos = json.optString("vinculacionCifrada")
            if (iv.isBlank() || datos.isBlank()) null else {
                val plano = BovedaSegura.descifrar(
                    BovedaSegura.Cifrado(iv, datos)
                ) ?: return@runCatchingSeguro null
                val texto = String(plano, Charsets.UTF_8)
                plano.fill(0)
                VinculacionCifrada.deserializar(texto)
            }
        }.getOrNull()
        val leidaConVinculacion = if (vinculacion != null) {
            leida.copy(
                propietarioId = vinculacion.propietarioId,
                codigoVinculacionHash = vinculacion.hash,
                codigoVinculacionExpiraMs = vinculacion.expiraMs,
                intentosVinculacion = vinculacion.intentos
            )
        } else leida
        // Migración: una configuración anterior con chat privado ya
        // verificado fija la identidad autorizada en ese mismo
        // usuario (en un chat privado, chat.id == from.id). Con
        // grupo/canal no se inventa identidad: hará falta el código
        // de vinculación, sin dejar de enviar por la ruta vigente.
        val conPropietario =
            if (leidaConVinculacion.propietarioId == 0L &&
                leidaConVinculacion.chatId > 0
            ) leidaConVinculacion.copy(
                propietarioId = leidaConVinculacion.chatId
            ) else leidaConVinculacion
        return if (conPropietario.hayToken) {
            conPropietario.copy(
                consentimiento = true,
                gravedadMinima = GravedadDiagnostico.BAJO,
                frecuenciaMinutos = 0,
                dobleRepresentacion = true
            )
        } else conPropietario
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
        if (config.hayToken) {
            require(config.botId != 0L) {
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
            put("rutaPrincipalServicio", config.rutaPrincipalServicio)
            put("destinoRechazado", config.destinoRechazado)
            put("destinoCanceladoMs", config.destinoCanceladoMs)
            put(
                "ultimoIntentoReconfiguracionMs",
                config.ultimoIntentoReconfiguracionMs
            )
            put("avisoReconfiguracionMs", config.avisoReconfiguracionMs)
            put("informesEnviadosTotal", config.informesEnviadosTotal)
            // Nada de la vinculación en claro: campos a cero/vacíos
            // y bloque cifrado con la clave de la bóveda local. Sin
            // la configuración cifrada de esta instalación no hay
            // clave en la APK que lo descifre.
            put("propietarioId", 0)
            put("codigoVinculacionHash", "")
            put("codigoVinculacionExpiraMs", 0)
            put("intentosVinculacion", 0)
            val bloqueVinculacion = runCatchingSeguro {
                BovedaSegura.cifrar(
                    VinculacionCifrada.serializar(
                        config.propietarioId,
                        config.codigoVinculacionHash,
                        config.codigoVinculacionExpiraMs,
                        config.intentosVinculacion
                    ).toByteArray(Charsets.UTF_8)
                )
            }.getOrNull()
            put("vinculacionIv", bloqueVinculacion?.ivBase64 ?: "")
            put(
                "vinculacionCifrada",
                bloqueVinculacion?.datosBase64 ?: ""
            )
        }
        archivo(context).parentFile?.mkdirs()
        val resultado = FileGuard.reemplazarAtomico(
            archivo(context), json.toString().toByteArray()
        )
        cacheConfig = null
        return resultado
    }

    fun eliminar(context: Context) {
        synchronized(candado) {
            cacheConfig = null
            runCatchingSeguro { archivo(context).delete() }
            runCatchingSeguro { File(archivo(context).path + ".anterior").delete() }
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
        // Basta el token de la bóveda: con el destino anterior
        // cancelado también hace falta para getMe/detectar chats.
        if (!config.hayToken) return null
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
        if (!config.hayToken) return null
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
 * Reconfiguración automática solo con el bot (sin pedir token ni que
 * Dujani vuelva a agregar nada).
 *
 * Causa del 403 «el bot ya no está en ese grupo o canal»: el chatId
 * guardado apuntaba a un grupo/canal donde el bot ya no es miembro, y
 * cada envío directo a ese destino era rechazado. La recuperación de
 * 2.65.80 solo actuaba al enviar un lote encolado y solo aceptaba el
 * mismo título con otro id; con la cola vacía nunca se ejecutaba y el
 * estado viejo de fallo seguía mostrándose.
 *
 * Ahora: en cuanto se detecta el destino rechazado (estado guardado o
 * error 403/chat-no-encontrado al enviar), ese destino se CANCELA
 * (chatId = 0, sin tocar el token cifrado de la bóveda), se verifica
 * el bot con getMe usando el token ya guardado, se detectan chats con
 * getUpdates y se prueba de verdad cada candidato (primero el chat
 * privado con el bot); el primero que acepta el mensaje real queda
 * como destino directo. Si ninguno se detecta o acepta, la ruta del
 * servicio queda como envío principal, se manda un aviso real de
 * reconfiguración por esa ruta (una sola vez por cancelación) y el
 * estado pasa a «ENVIADO AL BOT · conteo · hora», sin mostrar el
 * fallo viejo. La cola pendiente sale por la ruta que funcione.
 */
object ReconfiguracionAutomatica {

    data class Resultado(
        val reconfigurado: Boolean,
        val detalle: String,
        val chatNuevo: TelegramBot.ChatInfo? = null,
        val rutaServicio: Boolean = false
    )

    /** ¿Hay que cancelar el destino anterior y reconfigurar? */
    fun necesaria(config: ConfigTelegram): Boolean =
        config.hayToken && (config.destinoRechazado ||
            TelegramBot.destinoRechazado(config.ultimoEstado))

    /**
     * Candidatos a destino nuevo (lógica pura): nunca el chat viejo
     * rechazado; primero el chat privado con el bot, después
     * supergrupos/grupos/canales.
     */
    fun candidatos(
        chats: List<TelegramBot.ChatInfo>, chatViejoId: Long
    ): List<TelegramBot.ChatInfo> = chats
        .filter { it.id != 0L && it.id != chatViejoId }
        .distinctBy { it.id }
        .sortedWith(
            compareBy<TelegramBot.ChatInfo> {
                when (it.tipo.lowercase()) {
                    "private" -> 0
                    "supergroup" -> 1
                    "group" -> 2
                    "channel" -> 3
                    else -> 4
                }
            }.thenBy { it.titulo.lowercase() }
        )

    /**
     * Ejecuta la reconfiguración. [forzar] salta la espera entre
     * intentos (al abrir el diagnóstico o tras un 403 en vivo); sin
     * forzar, con la ruta principal ya activa, reintenta detectar un
     * chat directo como mucho cada 6 horas.
     */
    fun ejecutar(context: Context, forzar: Boolean = false): Resultado {
        val inicial = AlmacenTelegram.leer(context)
        if (!inicial.hayToken) {
            return Resultado(false, "Sin token guardado en la bóveda.")
        }
        val ahora = System.currentTimeMillis()
        val pendiente = necesaria(inicial)
        if (!pendiente && inicial.directoVigente) {
            return Resultado(false, "Destino directo vigente; sin cambios.")
        }
        // Ya cancelado, ruta principal activa y aviso enviado: no
        // repetir la reconfiguración en cada apertura (era la causa
        // de las líneas «RECONFIGURACION» repetidas en el historial
        // con códigos numéricos distintos: cada apertura forzaba el
        // proceso y registraba otra línea idéntica). Solo se
        // reintenta detectar chat directo cada 6 horas.
        val yaCancelado = inicial.chatId == 0L &&
            inicial.destinoCanceladoMs > 0 &&
            inicial.avisoReconfiguracionMs >=
                inicial.destinoCanceladoMs
        if (!pendiente && yaCancelado &&
            ahora - inicial.ultimoIntentoReconfiguracionMs <
            6 * 60 * 60 * 1000L
        ) {
            return Resultado(
                true,
                "Sin chat directo detectable ahora; la ruta " +
                    "principal queda como envío principal.",
                rutaServicio = true
            )
        }
        if (!pendiente && !forzar && inicial.rutaPrincipalServicio &&
            ahora - inicial.ultimoIntentoReconfiguracionMs <
            6 * 60 * 60 * 1000L
        ) {
            return Resultado(
                false, "Ruta principal activa; reintento programado.",
                rutaServicio = true
            )
        }
        // 1) Cancelar el destino anterior rechazado de inmediato: el
        // estado viejo de fallo deja de mostrarse y la ruta del
        // servicio queda como envío principal provisional. El token
        // cifrado y el bot se conservan intactos.
        val chatViejoId = inicial.chatId
        AlmacenTelegram.actualizar(context) { actual ->
            actual.copy(
                chatId = 0,
                chatTitulo = "",
                rutaPrincipalServicio = true,
                destinoRechazado = true,
                destinoCanceladoMs = if (actual.destinoCanceladoMs > 0 &&
                    chatViejoId == 0L
                ) actual.destinoCanceladoMs else ahora,
                ultimoIntentoReconfiguracionMs = ahora,
                ultimoEstado = "RECONFIGURANDO AUTOMÁTICAMENTE SOLO " +
                    "CON EL BOT · DESTINO ANTERIOR CANCELADO",
                historial = if (chatViejoId != 0L) {
                    actual.historial +
                        "$ahora\tRECONFIGURACION\tDestino anterior " +
                        "cancelado; reconfigurando solo con el bot"
                } else actual.historial
            )
        }
        val tokenChars = AlmacenTelegram.tokenParaEnviarChars(context)
            ?: run {
                AlmacenTelegram.actualizar(context) { actual ->
                    actual.copy(
                        ultimoEstado = "CONFIGURADO CON EL BOT · " +
                            "DESTINO ANTERIOR CANCELADO · " +
                            "REINTENTO AUTOMÁTICO"
                    )
                }
                return Resultado(
                false,
                "CONFIGURADO CON EL BOT · DESTINO ANTERIOR CANCELADO · " +
                    "CREDENCIAL NO DESCIFRABLE, REINTENTO AUTOMÁTICO",
                    rutaServicio = true
                )
            }
        val token = String(tokenChars)
        try {
            // 2) Detectar el bot conectado con el token ya guardado.
            val (bot, errorBot) = TelegramBot.getMe(token)
            if (bot != null) {
                AlmacenTelegram.actualizar(context) { actual ->
                    actual.copy(
                        botId = bot.id, botUsername = bot.username
                    )
                }
            } else if (errorBot?.clase == "TOKEN_INVALIDO") {
                // Token revocado: no se borra nada; la ruta principal
                // sigue enviando y el estado lo dice sin el fallo viejo.
                return cerrarConRutaPrincipal(
                    context,
                    "El token guardado ya no es válido (401); los " +
                        "informes llegan por la ruta principal."
                )
            }
            // 3) Detectar chats y probar de verdad cada candidato.
            val (chats, _) = runCatchingSeguro {
                TelegramBot.detectarChats(context, token)
            }.getOrDefault(emptyList<TelegramBot.ChatInfo>() to null)
            // Identidad autorizada fija: ningún chat nuevo se acepta
            // porque «responda» si no lo reveló el propietario. Sin
            // identidad fijada no se acepta destino nuevo: se sigue
            // por la ruta principal y la vinculación se hace con el
            // código de un solo uso desde la interfaz.
            val autorizados = candidatos(chats, chatViejoId).filter {
                Vinculacion.destinoAutorizado(it, inicial.propietarioId)
            }
            for (candidato in autorizados) {
                val (mensajeId, error) = TelegramBot.enviarTexto(
                    token, candidato.id,
                    "SoundStickerStudio: configuración automática " +
                        "con tu bot confirmada. El destino anterior " +
                        "quedó cancelado y los informes llegarán a " +
                        "este chat."
                )
                if (error == null && mensajeId != null) {
                    val envioMs = System.currentTimeMillis()
                    AlmacenTelegram.actualizar(context) { actual ->
                        actual.copy(
                            chatId = candidato.id,
                            chatTitulo = candidato.titulo,
                            rutaPrincipalServicio = false,
                            destinoRechazado = false,
                            ultimoEnvioMs = envioMs,
                            ultimoEstado = TelegramBot.textoUltimoEnvio(
                                actual.informesEnviadosTotal, envioMs
                            ),
                            historial = actual.historial +
                                "$envioMs\tRECONFIGURADO\tChat directo " +
                                "verificado con prueba real " +
                                "(mensaje $mensajeId)"
                        )
                    }
                    return Resultado(
                        true,
                        "Reconfigurado solo con el bot: chat directo " +
                            "verificado con prueba real.",
                        chatNuevo = candidato
                    )
                }
            }
            // 4) Sin chat directo detectable: ruta principal + aviso
            // real una sola vez por cancelación.
            return cerrarConRutaPrincipal(
                context,
                "Sin chat directo detectable ahora; la ruta " +
                    "principal queda como envío principal."
            )
        } finally {
            tokenChars.fill('\u0000')
        }
    }

    /**
     * Cierra la reconfiguración con la ruta del servicio como envío
     * principal: manda el aviso real de reconfiguración (una vez por
     * cancelación) y deja el estado en «ENVIADO AL BOT · conteo ·
     * hora». Si el servicio no alcanza, el estado lo dice sin mostrar
     * el fallo viejo y se reintentará automáticamente.
     */
    private fun cerrarConRutaPrincipal(
        context: Context, motivo: String
    ): Resultado {
        val config = AlmacenTelegram.leer(context)
        if (!ServicioInformes.configurado(context)) {
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    ultimoEstado = "CONFIGURADO CON EL BOT · DESTINO " +
                        "ANTERIOR CANCELADO · REINTENTO AUTOMÁTICO"
                )
            }
            return Resultado(false, motivo, rutaServicio = true)
        }
        if (config.avisoReconfiguracionMs >= config.destinoCanceladoMs &&
            config.avisoReconfiguracionMs > 0
        ) {
            // Aviso ya enviado para esta cancelación: no repetir y
            // restaurar el estado de enviado (no dejar RECONFIGURANDO).
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    destinoRechazado = false,
                    ultimoEstado = TelegramBot.textoUltimoEnvio(
                        actual.informesEnviadosTotal,
                        maxOf(actual.ultimoEnvioMs,
                            actual.avisoReconfiguracionMs)
                    )
                )
            }
            return Resultado(true, motivo, rutaServicio = true)
        }
        val aviso = ServicioInformes.enviar(
            context,
            listOf(
                "CONFIGURACIÓN AUTOMÁTICA CON TU BOT\n\n" +
                    "El destino anterior de los informes quedó " +
                    "cancelado porque ya no aceptaba envíos. La " +
                    "configuración se rehízo solo con el bot, sin " +
                    "pedir el token de nuevo: los informes llegan " +
                    "por la ruta principal y la cola pendiente sale " +
                    "por esa ruta."
            ),
            listOf("reconfiguracion-" + config.destinoCanceladoMs),
            GravedadDiagnostico.BAJO
        )
        val envioMs = System.currentTimeMillis()
        return if (aviso.ok) {
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    destinoRechazado = false,
                    avisoReconfiguracionMs = envioMs,
                    ultimoEnvioMs = envioMs,
                    ultimoEstado = TelegramBot.textoUltimoEnvio(
                        actual.informesEnviadosTotal, envioMs
                    ),
                    historial = actual.historial +
                        "$envioMs\tRECONFIGURADO\tRuta principal " +
                        "activa; aviso enviado"
                )
            }
            Resultado(true, motivo, rutaServicio = true)
        } else {
            AlmacenTelegram.actualizar(context) { actual ->
                actual.copy(
                    ultimoEstado = "CONFIGURADO CON EL BOT · DESTINO " +
                        "ANTERIOR CANCELADO · RUTA PRINCIPAL EN " +
                        "REINTENTO AUTOMÁTICO"
                )
            }
            Resultado(false, motivo, rutaServicio = true)
        }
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
        runCatchingSeguro {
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
        val info = runCatchingSeguro {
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
