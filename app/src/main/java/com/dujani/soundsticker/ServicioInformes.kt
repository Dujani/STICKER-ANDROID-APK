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

    /**
     * Envía un lote ya agrupado (resumen con titular y bloque citado
     * + registro técnico + log completo TXT adjunto) al servicio. Ok solo con
     * respuesta 2xx y {"ok":true} del servicio.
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
        var conexion: HttpURLConnection? = null
        return try {
            val cuerpo = JSONObject().apply {
                put("version", 1)
                put("instalacion", instalacionId(context))
                put("app", Actualizaciones.versionInstalada(context))
                put("gravedad", gravedad.name)
                put("claves", org.json.JSONArray(claves))
                put(
                    "mensajes",
                    org.json.JSONArray(
                        mensajes.map { TelegramBot.filtrarSecretos(it) }
                    )
                )
                // Formato por mensaje: HTML = titular + bloque citado.
                put(
                    "formatos",
                    org.json.JSONArray(
                        mensajes.indices.map {
                            if (esHtml.getOrElse(it) { false }) {
                                "HTML"
                            } else {
                                "TEXTO"
                            }
                        }
                    )
                )
                // Log completo TXT adjunto, filtrado de secretos.
                if (documentoTxt.isNotBlank()) {
                    put(
                        "documento",
                        JSONObject().apply {
                            put(
                                "nombre",
                                documentoNombre.ifBlank { "informe.txt" }
                            )
                            put(
                                "contenido",
                                TelegramBot.filtrarSecretos(documentoTxt)
                                    .take(FormatoInforme.MAX_LOG_TXT)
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
            Resultado(
                ok,
                if (ok) "Aceptado por el servicio de informes."
                else "El servicio respondió HTTP $codigo."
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
