/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import org.json.JSONArray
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

    data class Destino(
        val jid: String,
        val nombre: String,
        val esGrupo: Boolean,
        val tipo: String = if (esGrupo) "grupo" else "individual",
        val telefono: String? = null,
        val esPropio: Boolean = false
    )

    data class Destinos(
        val ok: Boolean,
        val lista: List<Destino>,
        val error: String?,
        /** Incompletitud de contactos visible en el selector. */
        val aviso: String? = null
    )

    /** Resultado real de un mensaje concreto dentro de una selección. */
    data class MensajeEnvio(
        val archivo: String? = null,
        val nombre: String? = null,
        val messageId: String? = null,
        val stickerMessageId: String? = null,
        val audioMessageId: String? = null,
        val estado: String? = null,
        val error: String? = null,
        val audioIntegrado: Boolean = false,
        /** Aceptación desconocida: pudo enviarse; no reintentar. */
        val incierto: Boolean = false
    ) {
        val estadoLegible: String
            get() = when {
                incierto -> "Estado incierto: pudo haberse enviado. " +
                    "Comprueba el chat antes de reenviar."
                error != null -> "Error: $error"
                estado == "leido" -> "Leído por WhatsApp."
                estado == "entregado" -> "Entregado por WhatsApp."
                estado == "aceptado_por_servidor" ->
                    "Aceptado por el servidor y enviado."
                messageId != null -> "Aceptado por el servidor y enviado."
                else -> "Sin confirmación."
            }
    }

    /** Resultado individual de un destinatario de la selección. */
    data class DestinoEnvio(
        val jid: String,
        val nombre: String,
        val tipo: String,
        val ok: Boolean,
        val enviados: Int,
        val fallidos: Int,
        val mensajes: List<MensajeEnvio> = emptyList()
    ) {
        val resumenLegible: String
            get() = "$enviados aceptado(s), $fallidos fallido(s)"
    }

    data class Envio(
        val ok: Boolean,
        val messageId: String?,
        val enviados: Int,
        val fallidos: Int,
        val error: String?,
        val estado: String? = null,
        val destinoNombre: String? = null,
        val destinoTipo: String? = null,
        val jid: String? = null,
        val contenido: String? = null,
        val modo: String? = null,
        val separado: Boolean = false,
        val audioIntegrado: Boolean = false,
        val operacionId: String? = null,
        val stickerMessageId: String? = null,
        val audioMessageId: String? = null,
        val estadoEntrega: String? = null,
        val estadoLectura: String? = null,
        val reproduccion: String? = null,
        val estadoOperacion: String? = null,
        val fase: String? = null,
        /** Resultado por destinatario cuando el envío fue a una selección. */
        val destinos: List<DestinoEnvio> = emptyList(),
        val correctos: Int = 0,
        val conFallos: Int = 0,
        val totalDestinos: Int = 0,
        /** Aceptación desconocida en algún mensaje: no reintentar. */
        val incierto: Boolean = false
    ) {
        /** Fase visible obligatoria, derivada del estado real del envío. */
        val faseLegible: String
            get() = fase ?: when (estadoOperacion) {
                "preparando" -> "PREPARANDO"
                "validado" -> "VALIDADO"
                "enviando" -> "ENVIANDO"
                "aceptado" -> "ACEPTADO_POR_SERVIDOR"
                "entregado" -> "ENTREGADO"
                "leido" -> "LEIDO"
                "error" -> "ERROR"
                else -> if (ok) "PENDIENTE_DE_RECIBO" else "ERROR"
            }
        /** Texto en español para la interfaz; nunca afirma más que el recibo. */
        val estadoLegible: String
            get() = when (estado) {
                "leido" -> "Leído (recibo de WhatsApp)."
                "entregado" -> "Entregado (recibo de WhatsApp)."
                "aceptado_por_servidor" -> "Aceptado por el servidor."
                "parcial" -> "Envío parcial."
                null -> if (ok) "Aceptado por el servidor."
                else "Sin confirmación."
                else -> "Sin confirmación."
            }

        /** Acuse de entrega, separado de la simple aceptación del servidor. */
        val reciboEntregaLegible: String
            get() = if (estadoEntrega == "confirmada" || estadoEntrega == "entregado" ||
                estado == "entregado" || estado == "leido"
            ) {
                "Confirmada (recibo de WhatsApp)."
            } else if (ok) {
                "Aceptado por el servidor y enviado."
            } else {
                "No confirmada."
            }

        /** Acuse de lectura, solo si WhatsApp lo entregó. */
        val reciboLecturaLegible: String
            get() = if (estadoLectura == "confirmada" || estadoLectura == "leido" ||
                estado == "leido"
            ) {
                "Confirmada (recibo de lectura)."
            } else {
                "Pendiente / no disponible."
            }

        /** WhatsApp no emite un evento de reproducción: nunca se inventa. */
        val reproduccionLegible: String
            get() = if (reproduccion == "comprobada") {
                "Comprobada en el dispositivo receptor."
            } else {
                "Pendiente de verificación en el dispositivo receptor."
            }

        /** Describe honestamente si el audio viaja integrado o como nota aparte. */
        val entregaLegible: String
            get() = if (separado || modo == "separado") {
                "Sticker + nota de voz (2 mensajes). El audio no va incrustado."
            } else if (modo == "nativo") {
                "Sound sticker con audio integrado vía Baileys (1 mensaje). Reproducción sujeta al despliegue de Meta."
            } else {
                "Entrega no confirmada."
            }
    }

    /**
     * Conecta el resultado real del envío con el registro de etapas:
     * TRANSMITIDO solo con messageId aceptado por el servidor, RECIBIDO
     * solo con recibo de entrega/lectura de WhatsApp y REPRODUCCIÓN solo
     * si el resultado trae comprobación en el receptor. Sin evidencia,
     * ninguna etapa avanza.
     */
    fun registrarEtapas(context: Context, envio: Envio) {
        runCatchingSeguro {
            val intermedia =
                "Validación previa al envío superada en el flujo de envío."
            fun registrarUno(
                nombre: String?, messageId: String?, estado: String?
            ) {
                if (nombre.isNullOrBlank() || messageId.isNullOrBlank()) return
                AlmacenEtapas.registrar(
                    context, nombre, EtapaWhatsApp.TRANSMITIDO,
                    "Aceptado por el servidor, messageId $messageId.",
                    evidenciaIntermedia = intermedia
                )
                if (estado == "entregado" || estado == "leido") {
                    AlmacenEtapas.registrar(
                        context, nombre, EtapaWhatsApp.RECIBIDO,
                        "Recibo de WhatsApp: $estado (messageId $messageId).",
                        confirmacionExterna = true
                    )
                }
            }
            for (destino in envio.destinos) {
                for (mensaje in destino.mensajes) {
                    registrarUno(
                        mensaje.nombre ?: mensaje.archivo,
                        mensaje.messageId ?: mensaje.stickerMessageId,
                        mensaje.estado
                    )
                }
            }
            registrarUno(
                envio.contenido ?: envio.operacionId,
                envio.messageId ?: envio.stickerMessageId,
                envio.estado
            )
            if (envio.reproduccion == "comprobada") {
                val nombre = envio.contenido ?: envio.operacionId
                if (!nombre.isNullOrBlank()) {
                    AlmacenEtapas.registrar(
                        context, nombre,
                        EtapaWhatsApp.REPRODUCCION_VERIFICADA,
                        "Reproducción comprobada en el dispositivo receptor.",
                        confirmacionExterna = true
                    )
                }
            }
        }
    }

    @JvmStatic
    fun log(context: Context): File {
        val registros = File(context.filesDir, "terminal/registros")
        registros.mkdirs()
        val archivo = File(registros, NOMBRE_LOG)
        // Rotación: el registro de envío no crece sin límite ni conserva
        // destinatarios de hace meses (datos personales).
        try {
            if (archivo.isFile && archivo.length() > 1024 * 1024) {
                val anterior = File(registros, "$NOMBRE_LOG.1")
                anterior.delete()
                archivo.renameTo(anterior)
            }
        } catch (_: Exception) {
        }
        return archivo
    }

    /** JID permitido: solo chat individual, LID o grupo. */
    @JvmStatic
    fun jidPermitido(jid: String?): Boolean {
        val valor = jid?.trim().orEmpty()
        if (!Regex("^[0-9A-Za-z._:-]+@(s\\.whatsapp\\.net|lid|g\\.us)$")
                .matches(valor)) return false
        val local = valor.substringBefore('@').substringBefore(':')
        return local.isNotEmpty() &&
            !local.equals("0", true) &&
            !local.equals("status", true) &&
            !local.equals("broadcast", true)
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
        val lectura = ContactDirectory.leerConAviso(context)
        val contactos = lectura.contactos
        val archivoContactos = archivoResultado(context, "contactos")
        if (contactos.isNotEmpty()) {
            val array = JSONArray()
            for (c in contactos) {
                array.put(JSONObject().put("nombre", c.nombre).put("numero", c.numero))
            }
            archivoContactos.writeText(array.toString())
        }
        val argumentos = mutableListOf(
            "whatsapp", "destinos", "--json", "--resultado", resultado.absolutePath
        )
        if (contactos.isNotEmpty()) {
            argumentos.add("--numeros")
            argumentos.add(archivoContactos.absolutePath)
        }
        // Presupuesto coherente: Node se autolimita a 100 s en destinos;
        // aquí 115 s y, si vence, se mata el árbol entero (sin Node
        // huérfano reteniendo bloqueo/sesión).
        val codigo = try {
            ejecutar(context, argumentos, 115)
        } finally {
            // Temporales con nombres/números personales: se borran al
            // terminar, no quedan en terminal/tmp.
            archivoContactos.delete()
        }
        val json = leerJson(resultado)
        resultado.delete()
        if (codigo != 0 || json == null || !json.optBoolean("ok", false)) {
            val detalle = json?.optString("error", "")
                ?.takeIf { it.isNotBlank() }
                ?: "No se pudieron leer los chats y grupos de la sesión vinculada."
            return Destinos(false, emptyList(), detalle)
        }
        val avisoNode = json.optString("contactosIncompletos", "")
            .takeIf { it.isNotBlank() }
        val aviso = listOfNotNull(lectura.aviso, avisoNode)
            .takeIf { it.isNotEmpty() }?.joinToString(" ")
        return Destinos(true, listaDestinos(json), null, aviso)
    }

    /**
     * Filtro del selector: nombre, número o JID, sin distinguir mayúsculas ni
     * acentos. «grupo» muestra solo grupos y «chat» solo chats individuales.
     */
    @JvmStatic
    fun filtrarDestinos(lista: List<Destino>, consulta: String): List<Destino> {
        val texto = sinAcentos(consulta.trim())
        if (texto.isEmpty()) return lista
        return lista.filter { destino ->
            val tipo = if (destino.esGrupo) "grupo" else "chat individual"
            sinAcentos(destino.nombre).contains(texto) ||
                destino.jid.lowercase().contains(texto) ||
                (destino.telefono ?: "").contains(texto) ||
                tipo.contains(texto)
        }
    }


    /**
     * Convierte la respuesta real del motor en destinos. Incluye contactos
     * individuales, conversaciones, el chat propio (como una opción más, nunca
     * como valor por defecto) y grupos. Descarta duplicados y JID vacíos.
     */
    @JvmStatic
    fun listaDestinos(json: JSONObject): List<Destino> {
        val lista = mutableListOf<Destino>()
        val vistos = mutableSetOf<String>()
        val individuales = json.optJSONArray("individuales")
        if (individuales != null) {
            for (i in 0 until individuales.length()) {
                val item = individuales.optJSONObject(i) ?: continue
                val jid = item.optString("jid", "")
                if (!jidPermitido(jid) || jid.endsWith("@g.us") ||
                    !vistos.add(jid)) continue
                lista.add(
                    Destino(
                        jid,
                        item.optString("nombre", jid),
                        false,
                        item.optString("tipo", "individual"),
                        item.optString("telefono", "").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
        val yo = json.optJSONObject("yo")
        if (yo != null) {
            val jid = yo.optString("jid", "")
            if (jidPermitido(jid) && !jid.endsWith("@g.us") && vistos.add(jid)) {
                lista.add(
                    Destino(
                        jid,
                        yo.optString("nombre", "Mi propio chat"),
                        false,
                        "individual",
                        jid.substringBefore('@'),
                        true
                    )
                )
            }
        }
        val grupos = json.optJSONArray("grupos")
        if (grupos != null) {
            for (i in 0 until grupos.length()) {
                val item = grupos.optJSONObject(i) ?: continue
                val jid = item.optString("jid", "")
                if (!jidPermitido(jid) || !jid.endsWith("@g.us") ||
                    !vistos.add(jid)) continue
                lista.add(Destino(jid, item.optString("nombre", jid), true, "grupo"))
            }
        }
        return lista
    }

    private fun sinAcentos(texto: String): String = texto.lowercase()
        .replace("á", "a").replace("é", "e").replace("í", "i")
        .replace("ó", "o").replace("ú", "u").replace("ü", "u")

    /** Lee el JSON que deja el motor tras un envío. */
    @JvmStatic
    fun leerEnvio(archivo: File?): Envio? {
        val json = leerJson(archivo) ?: return null
        val ok = json.optBoolean("ok", false)
        val destinos = leerDestinos(json.optJSONArray("destinos"))
        val esSeleccion = destinos.isNotEmpty()
        val todosLosMensajes = if (esSeleccion) {
            destinos.flatMap { it.mensajes }
        } else {
            leerMensajes(json.optJSONArray("mensajes"))
        }
        val messageId = json.optString("messageId", "")
            .takeIf { it.isNotBlank() }
            ?: todosLosMensajes.firstOrNull { !it.messageId.isNullOrBlank() }?.messageId
        val enviados = if (esSeleccion) {
            json.optInt("totalMensajes", destinos.sumOf { it.enviados })
        } else if (json.has("enviados")) {
            json.optInt("enviados", 0)
        } else if (ok && messageId != null) {
            1
        } else {
            0
        }
        val fallidos = if (esSeleccion) {
            json.optInt("fallidos", destinos.sumOf { it.fallidos })
        } else {
            json.optInt("fallidos", if (ok) 0 else 1)
        }
        val estado = json.optString("estado", "").takeIf { it.isNotBlank() }
        val modo = json.optString("modo", "").takeIf { it.isNotBlank() }
        val separado = json.optBoolean("separado", false) || modo == "separado"
        val primero = todosLosMensajes.firstOrNull()
        val stickerId = json.optString("stickerMessageId", "")
            .takeIf { it.isNotBlank() }
            ?: primero?.stickerMessageId?.takeIf { it.isNotBlank() }
        val audioId = json.optString("audioMessageId", "")
            .takeIf { it.isNotBlank() }
            ?: primero?.audioMessageId?.takeIf { it.isNotBlank() }
        // En modo separado se exigen AMBOS mensajes por cada par con audio: un
        // sticker sin su nota de voz no cumple la entrega. Los stickers que no
        // llevan audio (estáticos) no tienen stickerMessageId y no se exigen.
        val ambos = if (esSeleccion) {
            !separado || todosLosMensajes.all {
                it.stickerMessageId == null || it.audioMessageId != null
            }
        } else {
            !separado || (stickerId != null && audioId != null)
        }
        val correctos = if (esSeleccion) {
            json.optInt("correctos", destinos.count { it.ok })
        } else {
            0
        }
        val conFallos = if (esSeleccion) {
            json.optInt("conFallos", destinos.count { !it.ok })
        } else {
            0
        }
        // Éxito solo con ID completo por CADA mensaje: un ok del motor con
        // mensajes sin messageId (o sin ambos IDs en separado) no confirma.
        val idsCompletos = todosLosMensajes.isNotEmpty() &&
            todosLosMensajes.all { mensaje ->
                mensaje.error == null && !mensaje.messageId.isNullOrBlank() &&
                    (!separado || mensaje.stickerMessageId == null ||
                        !mensaje.audioMessageId.isNullOrBlank())
            } && (if (esSeleccion) {
                destinos.all { destino ->
                    destino.mensajes.size == destino.enviados + destino.fallidos
                } && enviados == todosLosMensajes.size
            } else {
                enviados == todosLosMensajes.size || todosLosMensajes.size == 1
            })
        val exito = if (esSeleccion) {
            ok && conFallos == 0 && destinos.all { it.ok } && enviados > 0 &&
                ambos && idsCompletos && fallidos == 0
        } else {
            ok && messageId != null && fallidos == 0 && estado != "fallido" &&
                ambos && (todosLosMensajes.isEmpty() || idsCompletos)
        }
        return Envio(
            ok = exito,
            messageId = messageId,
            enviados = enviados,
            fallidos = fallidos,
            error = json.optString("error", "").takeIf { it.isNotBlank() },
            estado = estado,
            destinoNombre = json.optString("destinoNombre", "").takeIf { it.isNotBlank() },
            destinoTipo = json.optString("destinoTipo", "").takeIf { it.isNotBlank() },
            jid = json.optString("jid", "").takeIf { it.isNotBlank() },
            contenido = json.optString("contenido", "").takeIf { it.isNotBlank() },
            modo = modo,
            separado = separado,
            audioIntegrado = json.optBoolean("audioIntegrado", !separado && modo == "nativo"),
            operacionId = json.optString("operacionId", "").takeIf { it.isNotBlank() },
            stickerMessageId = stickerId,
            audioMessageId = audioId,
            estadoEntrega = json.optString("entrega", "").takeIf { it.isNotBlank() },
            estadoLectura = json.optString("lectura", "").takeIf { it.isNotBlank() },
            reproduccion = json.optString("reproduccion", "").takeIf { it.isNotBlank() },
            estadoOperacion = json.optString("estadoOperacion", "").takeIf { it.isNotBlank() },
            fase = json.optString("fase", "").takeIf { it.isNotBlank() },
            destinos = destinos,
            correctos = correctos,
            conFallos = conFallos,
            totalDestinos = json.optInt("totalDestinos", destinos.size),
            incierto = json.optBoolean("incierto", false) ||
                todosLosMensajes.any { it.incierto }
        )
    }

    private fun leerMensajes(lista: JSONArray?): List<MensajeEnvio> {
        if (lista == null) return emptyList()
        return (0 until lista.length()).mapNotNull { i ->
            val item = lista.optJSONObject(i) ?: return@mapNotNull null
            MensajeEnvio(
                archivo = item.optString("archivo", "").takeIf { it.isNotBlank() },
                nombre = item.optString("nombre", "").takeIf { it.isNotBlank() },
                messageId = item.optString("messageId", "").takeIf { it.isNotBlank() },
                stickerMessageId = item.optString("stickerMessageId", "")
                    .takeIf { it.isNotBlank() },
                audioMessageId = item.optString("audioMessageId", "")
                    .takeIf { it.isNotBlank() },
                estado = item.optString("estado", "").takeIf { it.isNotBlank() },
                error = item.optString("error", "").takeIf { it.isNotBlank() },
                audioIntegrado = item.optBoolean("audioIntegrado", false),
                incierto = item.optBoolean("incierto", false)
            )
        }
    }

    private fun leerDestinos(lista: JSONArray?): List<DestinoEnvio> {
        if (lista == null) return emptyList()
        return (0 until lista.length()).mapNotNull { i ->
            val item = lista.optJSONObject(i) ?: return@mapNotNull null
            DestinoEnvio(
                jid = item.optString("jid", ""),
                nombre = item.optString("nombre", ""),
                tipo = item.optString("tipo", ""),
                ok = item.optBoolean("ok", false),
                enviados = item.optInt("enviados", 0),
                fallidos = item.optInt("fallidos", 0),
                mensajes = leerMensajes(item.optJSONArray("mensajes"))
            )
        }
    }

    /**
     * Guion para un sticker individual. Se ejecuta con `sh -c` en la terminal
     * integrada; no contiene números de teléfono ni pide comandos al usuario.
     */
    @JvmStatic
    @JvmOverloads
    fun guionIndividual(
        jid: String,
        webp: File,
        ogg: File,
        resultado: File,
        destinoNombre: String = "",
        destinoTipo: String = "",
        modo: String = "nativo"
    ): String {
        val extra = datosDestino(destinoNombre, destinoTipo)
        return buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando sticker…\\n'")
        appendLine(
            "sticker whatsapp enviar-audio --jid ${citar(jid)} " +
                "--webp ${citar(webp.absolutePath)} --ogg ${citar(ogg.absolutePath)} " +
                "--modo ${citar(modoValido(modo))} " +
                "$extra--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'ENVIADO · Operación terminada. Revisa la confirmación.\\n'")
        appendLine("else")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
        }
    }

    /**
     * Guion para un sticker individual generado desde el vídeo original.
     * Se usa cuando el pack tiene un solo elemento y no hay par ya generado.
     */
    @JvmStatic
    @JvmOverloads
    fun guionIndividualDesdeVideo(
        jid: String,
        video: File,
        segundos: Int,
        resultado: File,
        destinoNombre: String = "",
        destinoTipo: String = "",
        modo: String = "nativo"
    ): String {
        val extra = datosDestino(destinoNombre, destinoTipo)
        return buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando sticker…\\n'")
        appendLine(
            "sticker whatsapp enviar-audio --video ${citar(video.absolutePath)} " +
                "--duracion $segundos --jid ${citar(jid)} " +
                "--modo ${citar(modoValido(modo))} " +
                "$extra--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'ENVIADO · Operación terminada. Revisa la confirmación.\\n'")
        appendLine("else")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
        }
    }

    /**
     * Guion para un pack. Genera un par WebP + Ogg por cada segmento del
     * vídeo (audio individual) y envía todos los sound stickers al JID
     * elegido. No convierte el pack en estático ni descarta el audio.
     */
    @JvmStatic
    @JvmOverloads
    fun guionLote(
        jid: String,
        video: File,
        segundos: Int,
        cantidad: Int,
        carpetaPares: File,
        resultado: File,
        destinoNombre: String = "",
        destinoTipo: String = "",
        modo: String = "nativo"
    ): String {
        val extra = datosDestino(destinoNombre, destinoTipo)
        return buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando pack de $cantidad stickers…\\n'")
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
        appendLine(
            "sticker whatsapp enviar-lote --destino ${citar(carpetaPares.absolutePath)} " +
                "--jid ${citar(jid)} --modo ${citar(modoValido(modo))} " +
                "$extra--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'ENVIADO · Operación terminada. Revisa la confirmación.\\n'")
        appendLine("else")
        appendLine("  printf 'Error de compatibilidad o envío.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
        }
    }

    /**
     * Envía un lote usando una carpeta que ya contiene un WebP + Ogg por
     * sticker (los pares validados del pack). `enviar-lote` recorre la carpeta
     * y emite un audioStickerMessage por par; no recodifica el vídeo.
     */
    fun guionLoteDesdePares(
        jid: String,
        carpetaPares: File,
        resultado: File,
        destinoNombre: String = "",
        destinoTipo: String = "",
        modo: String = "nativo"
    ): String {
        val extra = datosDestino(destinoNombre, destinoTipo)
        return buildString {
            appendLine("#!/system/bin/sh")
            appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
            appendLine("printf 'ENVIANDO · pares validados (WebP + Ogg por sticker)…\\n'")
            appendLine(
                "sticker whatsapp enviar-lote --destino ${citar(carpetaPares.absolutePath)} " +
                    "--jid ${citar(jid)} --modo ${citar(modoValido(modo))} " +
                    "$extra--resultado ${citar(resultado.absolutePath)}"
            )
            appendLine("EST=\$?")
            appendLine("if [ \$EST -eq 0 ]; then")
            appendLine("  printf 'ENVIADO · Operación terminada. Revisa la confirmación.\\n'")
            appendLine("else")
            appendLine("  printf 'Error de compatibilidad o envío.\\n'")
            appendLine("fi")
            appendLine("exit \$EST")
        }
    }

    /**
     * Guion de selección múltiple: envía el mismo paquete (pares WebP+Ogg o
     * WebP sin audio) a todos los JID elegidos, en serie y con resultado por
     * destinatario. No recodifica ni reutiliza buffers de otro sticker.
     */
    @JvmStatic
    @JvmOverloads
    fun guionSeleccionPares(
        destinos: File,
        pares: File,
        nombres: File? = null,
        resultado: File,
        modo: String = "nativo"
    ): String = guionSeleccionBase(
        destinos, "--pares ${citar(pares.absolutePath)}", nombres, resultado, modo
    )

    /** Selección con lista explícita de pares [{webp,ogg}] en orden. */
    @JvmStatic
    @JvmOverloads
    fun guionSeleccionParesLista(
        destinos: File,
        listaPares: File,
        nombres: File? = null,
        resultado: File,
        modo: String = "nativo"
    ): String = guionSeleccionBase(
        destinos, "--pares-lista ${citar(listaPares.absolutePath)}",
        nombres, resultado, modo
    )

    /** Selección con lista explícita de WebP sin audio, en orden. */
    @JvmStatic
    @JvmOverloads
    fun guionSeleccionWebpsLista(
        destinos: File,
        listaWebps: File,
        nombres: File? = null,
        resultado: File,
        modo: String = "nativo"
    ): String = guionSeleccionBase(
        destinos, "--webp-lista ${citar(listaWebps.absolutePath)}",
        nombres, resultado, modo
    )

    @JvmStatic
    @JvmOverloads
    fun guionSeleccionWebp(
        destinos: File,
        webp: File,
        ogg: File? = null,
        nombres: File? = null,
        resultado: File,
        modo: String = "nativo"
    ): String {
        val media = buildString {
            append("--webp ").append(citar(webp.absolutePath))
            if (ogg != null) append(" --ogg ").append(citar(ogg.absolutePath))
        }
        return guionSeleccionBase(destinos, media, nombres, resultado, modo)
    }

    /**
     * Igual que [guionSeleccionPares] pero genera los pares una sola vez desde
     * el vídeo original antes de enviarlos a toda la selección.
     */
    @JvmStatic
    @JvmOverloads
    fun guionSeleccionDesdeVideo(
        destinos: File,
        video: File,
        segundos: Int,
        cantidad: Int,
        carpetaPares: File,
        nombres: File? = null,
        resultado: File,
        modo: String = "nativo"
    ): String = buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando $cantidad stickers…\\n'")
        appendLine(
            "sticker audio lote --video ${citar(video.absolutePath)} " +
                "--duracion $segundos --cantidad $cantidad " +
                "--destino ${citar(carpetaPares.absolutePath)} --sobrescribir --forzar"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -ne 0 ]; then")
        appendLine("  printf 'Error al preparar los stickers.\\n'")
        appendLine("  exit \$EST")
        appendLine("fi")
        appendLine("printf 'Enviando a la selección…\\n'")
        appendLine(
            "sticker whatsapp enviar-seleccion " +
                "--destinos ${citar(destinos.absolutePath)} " +
                "--pares ${citar(carpetaPares.absolutePath)} " +
                (if (nombres != null) "--nombres-archivo ${citar(nombres.absolutePath)} " else "") +
                "--modo ${citar(modoValido(modo))} " +
                "--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'ENVIADO A TODA LA SELECCIÓN · revisa el resumen por destinatario.\\n'")
        appendLine("else")
        appendLine("  printf 'La selección terminó con fallos; revisa cada destinatario.\\n'")
        appendLine("fi")
        appendLine("exit \$EST")
    }

    private fun guionSeleccionBase(
        destinos: File,
        media: String,
        nombres: File?,
        resultado: File,
        modo: String
    ): String = buildString {
        appendLine("#!/system/bin/sh")
        appendLine("sticker() { /system/bin/sh \"\$STICKER_HOME/bin/sticker.sh\" \"\$@\"; }")
        appendLine("printf 'Preparando envío a la selección…\n'")
        appendLine(
            "sticker whatsapp enviar-seleccion " +
                "--destinos ${citar(destinos.absolutePath)} $media " +
                (if (nombres != null) "--nombres-archivo ${citar(nombres.absolutePath)} " else "") +
                "--modo ${citar(modoValido(modo))} " +
                "--resultado ${citar(resultado.absolutePath)}"
        )
        appendLine("EST=\$?")
        appendLine("if [ \$EST -eq 0 ]; then")
        appendLine("  printf 'ENVIADO A TODA LA SELECCIÓN · revisa el resumen por destinatario.\n'")
        appendLine("else")
        appendLine("  printf 'La selección terminó con fallos; revisa cada destinatario.\n'")
        appendLine("fi")
        appendLine("exit \$EST")
    }

    private fun datosDestino(nombre: String, tipo: String): String = buildString {
        if (nombre.isNotBlank()) append("--destino-nombre ${citar(nombre)} ")
        if (tipo.isNotBlank()) append("--destino-tipo ${citar(tipo)} ")
    }

    /** Solo dos modos reales; cualquier otro valor cae en el garantizado. */
    @JvmStatic
    fun modoValido(modo: String?): String =
        if (modo == "nativo") "nativo" else "separado"

    @JvmStatic
    fun escribirGuion(context: Context, nombre: String, contenido: String): File =
        TerminalScriptManager.crear(context, nombre, contenido)

    private fun citar(texto: String): String =
        "'" + texto.replace("'", "'\\''") + "'"

    private fun ejecutar(
        context: Context,
        argumentos: List<String>,
        timeoutSegundos: Long = 120
    ): Int {
        val spec = try {
            TerminalEnvironment.prepare(context)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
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
            if (!proceso.waitFor(timeoutSegundos, TimeUnit.SECONDS)) {
                matarArbol(proceso)
                -1
            } else {
                proceso.exitValue()
            }
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            -1
        }
    }

    /**
     * Mata el proceso y todos sus descendientes (sh → sticker.sh → Node):
     * destroyForcibly sobre el shell dejaba Node huérfano con la sesión.
     * Se recorre /proc por ppid, SIGTERM y luego SIGKILL a los que queden.
     */
    private fun matarArbol(proceso: Process) {
        // Process.pid() no existe en el stub de Android: se lee el campo
        // pid de la implementación (UNIXProcess/ProcessImpl) por reflexión.
        val raiz = try {
            var clase: Class<*>? = proceso.javaClass
            var valor = -1L
            while (clase != null && valor <= 0) {
                try {
                    val campo = clase.getDeclaredField("pid")
                    campo.isAccessible = true
                    valor = (campo.get(proceso) as Number).toLong()
                } catch (t: Throwable) {
                    if (t.esFatal()) throw t
                }
                clase = clase.superclass
            }
            valor
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            -1L
        }
        val victimas = mutableListOf<Long>()
        if (raiz > 0) {
            val hijosPorPadre = mutableMapOf<Long, MutableList<Long>>()
            try {
                File("/proc").listFiles()?.forEach { entrada ->
                    val pid = entrada.name.toLongOrNull() ?: return@forEach
                    try {
                        val stat = File(entrada, "stat").readText()
                        val resto = stat.substringAfterLast(')').trim()
                            .split(Regex("\\s+"))
                        val ppid = resto.getOrNull(1)?.toLongOrNull()
                            ?: return@forEach
                        hijosPorPadre.getOrPut(ppid) { mutableListOf() }.add(pid)
                    } catch (t: Throwable) {
                        if (t.esFatal()) throw t
                    }
                }
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
            }
            val cola = ArrayDeque<Long>()
            cola.add(raiz)
            while (cola.isNotEmpty()) {
                val actual = cola.removeFirst()
                victimas.add(actual)
                hijosPorPadre[actual]?.let { cola.addAll(it) }
            }
        }
        // Primero los descendientes, después la raíz.
        for (pid in victimas.asReversed()) {
            try {
                android.os.Process.sendSignal(pid.toInt(), 15)
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
            }
        }
        try {
            proceso.waitFor(3, TimeUnit.SECONDS)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
        }
        for (pid in victimas.asReversed()) {
            if (File("/proc/$pid").exists()) {
                try {
                    android.os.Process.sendSignal(pid.toInt(), 9)
                } catch (t: Throwable) {
                    if (t.esFatal()) throw t
                }
            }
        }
        try {
            proceso.destroyForcibly()
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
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
