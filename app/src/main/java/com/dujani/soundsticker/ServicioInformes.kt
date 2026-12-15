package com.dujani.soundsticker

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Servicio intermediario de informes (opcional).
 *
 * Otras instalaciones pueden enviar sus informes a un servicio propio
 * que guarda las credenciales del lado del servidor: en la app no hay
 * ningún token ni secreto, solo la URL pública del servicio (endpoint
 * configurable, sin secretos). La instalación con bóveda directa
 * configurada sigue usando su envío directo; el servicio solo se usa
 * cuando no hay configuración directa.
 *
 * Sin endpoint configurado no se envía nada por esta vía.
 */
object ServicioInformes {

    /**
     * Endpoint por defecto: URL pública del servicio (no es un
     * secreto). La bóveda directa configurada sigue teniendo
     * prioridad; esta vía es para instalaciones sin configuración.
     */
    const val ENDPOINT_POR_DEFECTO =
        "https://informes.laboratoriodestickers.workers.dev/informe"

    private const val PREFS = "servicio_informes"

    fun endpoint(context: Context): String {
        val guardado = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("endpoint", "")?.trim().orEmpty()
        return guardado.ifBlank { ENDPOINT_POR_DEFECTO }
    }

    fun guardarEndpoint(context: Context, url: String): Boolean {
        val limpia = url.trim()
        if (limpia.isNotEmpty() && !esEndpointValido(limpia)) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("endpoint", limpia).apply()
        if (limpia.isNotEmpty()) TelegramWorker.programarInmediato(context)
        return true
    }

    /** Solo HTTPS, sin credenciales ni token en la URL. */
    fun esEndpointValido(url: String): Boolean = runCatching {
        val u = URL(url.trim())
        u.protocol == "https" && !u.host.isNullOrBlank() &&
            u.userInfo == null &&
            TelegramBot.extraerToken(url) == null
    }.getOrDefault(false)

    fun configurado(context: Context): Boolean =
        esEndpointValido(endpoint(context))

    /** Identificador aleatorio de instalación (no es un secreto). */
    fun instalacionId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existente = prefs.getString("instalacion", null)
        if (!existente.isNullOrBlank()) return existente
        val nuevo = UUID.randomUUID().toString()
        prefs.edit().putString("instalacion", nuevo).apply()
        return nuevo
    }

    data class Resultado(val ok: Boolean, val detalle: String)

    /** Una petición ya troceada dentro de los límites del servicio. */
    data class Peticion(
        val mensajes: List<String>,
        val esHtml: List<Boolean>,
        val claves: List<String>
    )

    /**
     * Trocea el lote dentro de los límites que valida el servicio
     * (máx. 12 mensajes por petición, 4096 caracteres por mensaje,
     * 50 claves de 128): con 18 informes el lote llevaba hasta 36
     * mensajes en una sola petición y el servicio respondía HTTP 400
     * («mensajes no válidos»), dejando la cola bloqueada para siempre.
     * Lógica pura para poder probarla.
     */
    fun prepararPeticiones(
        mensajes: List<String>,
        esHtml: List<Boolean>,
        claves: List<String>
    ): List<Peticion> {
        val trozos = mutableListOf<Pair<String, Boolean>>()
        mensajes.forEachIndexed { i, mensaje ->
            val html = esHtml.getOrElse(i) { false }
            val limpio = TelegramBot.filtrarSecretos(mensaje)
            if (limpio.length <= 3500) {
                trozos += limpio.ifBlank { " " } to html
            } else if (html) {
                // HTML largo: se manda en texto plano troceado para no
                // romper etiquetas ni superar el límite por mensaje.
                val plano = limpio.replace(Regex("<[^>]+>"), "")
                plano.chunked(3500).forEach { trozos += it to false }
            } else {
                limpio.chunked(3500).forEach { trozos += it to false }
            }
        }
        if (trozos.isEmpty()) trozos += " " to false
        val grupos = trozos.chunked(8)
        return grupos.mapIndexed { indice, grupo ->
            Peticion(
                mensajes = grupo.map { it.first },
                esHtml = grupo.map { it.second },
                claves = (claves.take(49).map { it.take(120) } +
                    "lote-${indice + 1}-de-${grupos.size}")
                    .ifEmpty { listOf("lote-${indice + 1}") }
            )
        }
    }

    /** Nombre de documento válido para el servicio (solo .txt seguro). */
    fun nombreDocumentoValido(nombre: String): String {
        val base = nombre.ifBlank { "informe.txt" }
            .replace(Regex("[^A-Za-z0-9._-]"), "-")
        val conTxt = if (base.lowercase().endsWith(".txt")) base
            else "$base.txt"
        return conTxt.take(80).ifBlank { "informe.txt" }
    }

    /**
     * Envía un lote ya agrupado (resumen con titular y bloque citado
     * + registro técnico + log completo TXT adjunto) al servicio,
     * troceado en peticiones dentro de sus límites. Ok solo si todas
     * las peticiones responden 2xx con {"ok":true}.
     */
    fun enviar(
        context: Context,
        mensajes: List<String>,
        claves: List<String>,
        gravedad: GravedadDiagnostico,
        esHtml: List<Boolean> = emptyList(),
        documentoNombre: String = "",
        documentoTxt: String = ""
    ): Resultado {
        val destino = endpoint(context)
        if (!esEndpointValido(destino)) {
            return Resultado(false, "Servicio de informes no configurado.")
        }
        val peticiones = prepararPeticiones(mensajes, esHtml, claves)
        peticiones.forEachIndexed { indice, peticion ->
            val esUltima = indice == peticiones.lastIndex
            val resultado = enviarPeticion(
                context, destino, peticion, gravedad,
                documentoNombre = if (esUltima) documentoNombre else "",
                documentoTxt = if (esUltima) documentoTxt else ""
            )
            if (!resultado.ok) return resultado
        }
        return Resultado(true, "Aceptado por el servicio de informes.")
    }

    private fun enviarPeticion(
        context: Context,
        destino: String,
        peticion: Peticion,
        gravedad: GravedadDiagnostico,
        documentoNombre: String,
        documentoTxt: String
    ): Resultado {
        var conexion: HttpURLConnection? = null
        return try {
            val cuerpo = JSONObject().apply {
                put("version", 1)
                put("instalacion", instalacionId(context))
                put("app", Actualizaciones.versionInstalada(context))
                put("gravedad", gravedad.name)
                put("claves", org.json.JSONArray(peticion.claves))
                put("mensajes", org.json.JSONArray(peticion.mensajes))
                put(
                    "formatos",
                    org.json.JSONArray(
                        peticion.esHtml.map {
                            if (it) "HTML" else "TEXTO"
                        }
                    )
                )
                if (documentoTxt.isNotBlank()) {
                    put(
                        "documento",
                        JSONObject().apply {
                            put(
                                "nombre",
                                nombreDocumentoValido(documentoNombre)
                            )
                            put(
                                "contenido",
                                TelegramBot.filtrarSecretos(documentoTxt)
                                    .take(
                                        minOf(
                                            FormatoInforme.MAX_LOG_TXT,
                                            200_000
                                        )
                                    )
                            )
                        }
                    )
                }
            }.toString()
            conexion = URL(destino).openConnection() as HttpURLConnection
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 15_000
            conexion.readTimeout = 20_000
            conexion.doOutput = true
            conexion.setRequestProperty("Content-Type", "application/json")
            conexion.outputStream.use { it.write(cuerpo.toByteArray()) }
            val codigo = conexion.responseCode
            val texto = (if (codigo in 200..299) {
                conexion.inputStream
            } else {
                conexion.errorStream
            })?.bufferedReader()?.readText().orEmpty()
            val ok = codigo in 200..299 &&
                runCatching { JSONObject(texto).optBoolean("ok") }
                    .getOrDefault(false)
            val errorServicio = runCatching {
                JSONObject(texto).optString("error")
            }.getOrDefault("")
            Resultado(
                ok,
                if (ok) "Aceptado por el servicio de informes."
                else "El servicio respondió HTTP $codigo" +
                    if (errorServicio.isNotBlank()) {
                        " ($errorServicio)."
                    } else "."
            )
        } catch (t: Throwable) {
            Resultado(false, "Sin alcance al servicio: ${t.javaClass.simpleName}")
        } finally {
            runCatching { conexion?.disconnect() }
        }
    }

    /** Archivo de estado para depuración local (sin secretos). */
    fun estadoTexto(context: Context): String {
        val destino = endpoint(context)
        return if (configurado(context)) {
            "Servicio de informes: configurado ($destino)."
        } else {
            "Servicio de informes: sin endpoint configurado."
        }
    }
}
