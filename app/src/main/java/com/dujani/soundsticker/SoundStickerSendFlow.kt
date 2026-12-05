package com.dujani.soundsticker

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Ejecución real del envío de sound stickers desde la app.
 *
 * No pide números ni comandos: los destinos se obtienen de la sesión Baileys
 * ya vinculada y se identifican por JID. El envío se ejecuta en la terminal
 * integrada mediante los mismos guiones de `sticker.sh`, por lo que los
 * registros quedan visibles y no se duplica el motor de WhatsApp.
 */
object SoundStickerSendFlow {

    private const val NOMBRE_LOG = "envio-audio.log"

    data class Destino(val jid: String, val nombre: String, val esGrupo: Boolean)

    data class Destinos(
        val ok: Boolean,
        val lista: List<Destino>,
        val error: String?
    )

    data class Envio(
        val ok: Boolean,
        val messageId: String?,
        val enviados: Int,
        val fallidos: Int,
        val error: String?
    )

    @JvmStatic
    fun log(context: Context): File {
        val registros = File(context.filesDir, "terminal/registros")
        registros.mkdirs()
        return File(registros, NOMBRE_LOG)
    }

    @JvmStatic
    fun archivoResultado(context: Context, prefijo: String): File {
        val tmp = File(context.filesDir, "terminal/tmp")
        tmp.mkdirs()
        return File(tmp, "$prefijo-${System.currentTimeMillis()}.json")
    }

    /**
     * Lista los destinos reales de la sesión vinculada. El resultado lo
     * escribe `whatsapp destinos --resultado`, nunca se inventa en la app.
     */
    @JvmStatic
    fun destinos(context: Context): Destinos {
        val resultado = archivoResultado(context, "destinos")
        val codigo = ejecutar(
            context,
            listOf("whatsapp", "destinos", "--json", "--resultado", resultado.absolutePath)
        )
        val json = leerJson(resultado)
        if (codigo != 0 || json == null || !json.optBoolean("ok", false)) {
            val detalle = json?.optString("error", "")
                ?.takeIf { it.isNotBlank() }
                ?: "No se pudieron leer los chats y grupos de la sesión vinculada."
            return Destinos(false, emptyList(), detalle)
        }
        val lista = mutableListOf<Destino>()
        val yo = json.optJSONObject("yo")
        if (yo != null) {
            val jid = yo.optString("jid", "")
            if (jid.isNotBlank()) {
                lista.add(Destino(jid, yo.optString("nombre", "Mi propio chat"), false))
            }
        }
        val grupos = json.optJSONArray("grupos")
        if (grupos != null) {
            for (i in 0 until grupos.length()) {
                val item = grupos.optJSONObject(i) ?: continue
                val jid = item.optString("jid", "")
                if (jid.isBlank()) continue
                lista.add(Destino(jid, item.optString("nombre", jid), true))
            }
        }
        return Destinos(true, lista, null)
    }

    /** Lee el JSON que deja el motor tras un envío. */
    @JvmStatic
    fun leerEnvio(archivo: File?): Envio? {
        val json = leerJson(archivo) ?: return null
        val ok = json.optBoolean("ok", false)
        val mensajes = json.optJSONArray("mensajes")
        val messageId = json.optString("messageId", "")
            .takeIf { it.isNotBlank() }
            ?: mensajes?.let { lista ->
                (0 until lista.length())
                    .mapNotNull { lista.optJSONObject(it) }
                    .map { it.optString("messageId", "") }
                    .firstOrNull { it.isNotBlank() }
            }
        val enviados = if (json.has("enviados")) json.optInt("enviados", 0)
        else if (ok && messageId != null) 1 else 0
        val fallidos = json.optInt("fallidos", if (ok) 0 else 1)
        return Envio(
            ok = ok && messageId != null && fallidos == 0,
            messageId = messageId,
            enviados = enviados,
            fallidos = fallidos,
            error = json.optString("error", "").takeIf { it.isNotBlank() }
        )
    }

    /**
     * Guion para un sticker individual. Se ejecuta con `sh -c` en la terminal
     * integrada; no contiene números de teléfono ni pide comandos al usuario.
     */
    @JvmStatic
    fun guionIndividual(
        jid: String,
        webp: File,
        ogg: File,
        resultado: File
    ): String = buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando sticker…\\n'")
        appendLine("printf 'Comprobando conexión con WhatsApp…\\n'")
        appendLine("printf 'Procesando audio y movimiento…\\n'")
        appendLine("printf 'Preparando contenido para compartir…\\n'")
        appendLine("printf 'Esperando confirmación de envío…\\n'")
        appendLine(
            "sticker whatsapp enviar-audio --jid ${citar(jid)} " +
                "--webp ${citar(webp.absolutePath)} --ogg ${citar(ogg.absolutePath)} " +
                "--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'Operación terminada. Revisa la confirmación.\\n'")
        appendLine("else")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
    }

    /**
     * Guion para un sticker individual generado desde el vídeo original.
     * Se usa cuando el pack tiene un solo elemento y no hay par ya generado.
     */
    @JvmStatic
    fun guionIndividualDesdeVideo(
        jid: String,
        video: File,
        segundos: Int,
        resultado: File
    ): String = buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando sticker…\\n'")
        appendLine("printf 'Comprobando conexión con WhatsApp…\\n'")
        appendLine("printf 'Procesando audio y movimiento…\\n'")
        appendLine("printf 'Preparando contenido para compartir…\\n'")
        appendLine("printf 'Esperando confirmación de envío…\\n'")
        appendLine(
            "sticker whatsapp enviar-audio --video ${citar(video.absolutePath)} " +
                "--duracion $segundos --jid ${citar(jid)} " +
                "--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'Operación terminada. Revisa la confirmación.\\n'")
        appendLine("else")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
    }

    /**
     * Guion para un pack. Genera un par WebP + Ogg por cada segmento del
     * vídeo (audio individual) y envía todos los sound stickers al JID
     * elegido. No convierte el pack en estático ni descarta el audio.
     */
    @JvmStatic
    fun guionLote(
        jid: String,
        video: File,
        segundos: Int,
        cantidad: Int,
        carpetaPares: File,
        resultado: File
    ): String = buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando pack de $cantidad stickers…\\n'")
        appendLine("printf 'Comprobando conexión con WhatsApp…\\n'")
        appendLine("printf 'Procesando audio y movimiento…\\n'")
        appendLine(
            "sticker audio lote --video ${citar(video.absolutePath)} " +
                "--duracion $segundos --cantidad $cantidad " +
                "--destino ${citar(carpetaPares.absolutePath)} --sobrescribir --forzar"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -ne 0 ]; then")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("  exit \$EST")
        appendLine("fi")
        appendLine("printf 'Preparando contenido para compartir…\\n'")
        appendLine("printf 'Esperando confirmación de envío…\\n'")
        appendLine(
            "sticker whatsapp enviar-lote --destino ${citar(carpetaPares.absolutePath)} " +
                "--jid ${citar(jid)} --resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'Operación terminada. Revisa la confirmación.\\n'")
        appendLine("else")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
    }

    @JvmStatic
    fun escribirGuion(context: Context, nombre: String, contenido: String): File {
        val tmp = File(context.filesDir, "terminal/tmp")
        tmp.mkdirs()
        val archivo = File(tmp, "$nombre-${System.currentTimeMillis()}.sh")
        archivo.writeText(contenido)
        archivo.setReadable(true, true)
        return archivo
    }

    private fun citar(texto: String): String =
        "'" + texto.replace("'", "'\\''") + "'"

    private fun ejecutar(context: Context, argumentos: List<String>): Int {
        val spec = try {
            TerminalEnvironment.prepare(context)
        } catch (t: Throwable) {
            return -1
        }
        val comando = mutableListOf(
            "/system/bin/sh",
            File(spec.home, "bin/sticker.sh").absolutePath
        )
        comando.addAll(argumentos)
        val constructor = ProcessBuilder(comando)
        constructor.directory(File(spec.home))
        constructor.redirectErrorStream(true)
        constructor.redirectOutput(ProcessBuilder.Redirect.appendTo(log(context)))
        val entorno = constructor.environment()
        entorno.clear()
        for (entrada in spec.env) {
            val corte = entrada.indexOf('=')
            if (corte > 0) entorno[entrada.substring(0, corte)] = entrada.substring(corte + 1)
        }
        return try {
            val proceso = constructor.start()
            if (!proceso.waitFor(120, TimeUnit.SECONDS)) {
                proceso.destroyForcibly()
                -1
            } else {
                proceso.exitValue()
            }
        } catch (t: Throwable) {
            -1
        }
    }

    private fun leerJson(archivo: File?): JSONObject? {
        if (archivo == null || !archivo.isFile) return null
        return try {
            JSONObject(archivo.readText())
        } catch (_: Exception) {
            null
        }
    }
}
