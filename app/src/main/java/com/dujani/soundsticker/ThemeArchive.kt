/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.content.edit
import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Guarda y restaura el tema aplicado en un ZIP propio de la app.
 *
 * El ZIP contiene `tema.json` (preferencias del tema) y `LEEME.txt`. Al
 * restaurar solo se aceptan las claves conocidas del tema y sus tipos; un ZIP
 * ajeno, corrupto o de una versión más nueva se rechaza sin tocar el tema
 * actual. El idioma no forma parte del tema: vive en `app_locale`.
 */
object ThemeArchive {

    const val MIME = "application/zip"
    const val EXTENSION = "zip"
    const val FORMATO = "laboratorio-stickers-tema"
    const val VERSION = 1
    const val ENTRY = "tema.json"
    const val LEEME = "LEEME.txt"

    private const val MAX_JSON = 1_048_576

    data class Resultado(val ok: Boolean, val mensaje: String)

    /** Nombre estable y legible para el selector de documentos. */
    fun nombreSugerido(): String {
        val fecha = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "tema-laboratorio-$fecha.$EXTENSION"
    }

    fun guardar(context: Context, uri: Uri): Resultado = try {
        val salida = context.contentResolver.openOutputStream(uri, "wt")
            ?: return Resultado(false, "No se pudo abrir el destino del ZIP.")
        salida.use { escribir(context, it) }
        Resultado(true, "Tema guardado en el ZIP.")
    } catch (e: Exception) {
        Resultado(false, "No se pudo guardar: ${e.message ?: "error desconocido"}")
    }

    /**
     * 119: exporta una combinación concreta SIN aplicarla: el ZIP lleva
     * sus colores/fondo/contornos sobre la base del tema actual, y la
     * pantalla no cambia aunque el selector se cancele (esto solo se
     * llama con un destino ya elegido).
     */
    fun guardarCombinacion(
        context: Context,
        uri: Uri,
        combinacion: ThemeCombination
    ): Resultado = try {
        val salida = context.contentResolver.openOutputStream(uri, "wt")
            ?: return Resultado(false, "No se pudo abrir el destino del ZIP.")
        salida.use { escribirCombinacion(context, it, combinacion) }
        Resultado(true, "Combinación exportada en el ZIP (sin aplicarla).")
    } catch (e: Exception) {
        Resultado(false, "No se pudo exportar: ${e.message ?: "error desconocido"}")
    }

    fun escribirCombinacion(
        context: Context,
        salida: OutputStream,
        combinacion: ThemeCombination
    ) {
        val valores = JSONObject()
        for ((clave, valor) in prefs(context).all) {
            if (clave == "preset_index") continue
            if (clave == "diseno_futurista_activo") continue
            when (valor) {
                is Int -> valores.put(clave, valor)
                is Long -> valores.put(clave, valor)
                is Boolean -> valores.put(clave, valor)
                is Float -> valores.put(clave, valor.toDouble())
                is String -> valores.put(clave, valor)
                else -> Unit
            }
        }
        valores.put("theme_mode", ThemeManager.MODE_CUSTOM)
        valores.put("custom_bg", combinacion.bg)
        valores.put("custom_card", combinacion.card)
        valores.put("custom_stroke", combinacion.stroke)
        valores.put("custom_text", combinacion.text)
        valores.put("custom_muted", combinacion.muted)
        valores.put("custom_accent", combinacion.accent)
        valores.put("custom_green", combinacion.green)
        valores.put("custom_amber", combinacion.amber)
        valores.put("custom_red", combinacion.red)
        valores.put("custom_sec1", combinacion.sec1)
        valores.put("custom_sec2", combinacion.sec2)
        valores.put("custom_sec3", combinacion.sec3)
        valores.put("custom_sec4", combinacion.sec4)
        valores.put("bg_style", combinacion.bgStyle)
        valores.put("corner_percent", combinacion.cornerPercent)
        valores.put("card_opacity", combinacion.cardOpacity)
        valores.put("glass_blur", combinacion.blur)
        valores.put("opt_global_mode", combinacion.optionMode)
        valores.put("ui_style", ThemeManager.getUiStyle(context))
        val json = JSONObject()
            .put("formato", FORMATO)
            .put("version", VERSION)
            .put("app", context.packageName)
            .put("creado", System.currentTimeMillis())
            .put("preferencias", valores)
        ZipOutputStream(BufferedOutputStream(salida)).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY))
            zip.write(json.toString(2).toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(LEEME))
            zip.write(textoLeeme().toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
        }
    }

    fun restaurar(context: Context, uri: Uri): Resultado = try {
        val entrada = context.contentResolver.openInputStream(uri)
            ?: return Resultado(false, "No se pudo abrir el ZIP.")
        entrada.use { leer(context, it) }
        Resultado(true, "Tema restaurado desde el ZIP.")
    } catch (e: Exception) {
        Resultado(false, "No se pudo restaurar: ${e.message ?: "archivo no válido"}")
    }

    fun resetear(context: Context): Resultado {
        // commit=true comprobado: no se declara restablecido si el
        // borrado no llegó a disco.
        prefs(context).edit(commit = true) { clear() }
        if (prefs(context).all.isNotEmpty()) {
            return Resultado(false, "No se pudo borrar el tema actual.")
        }
        // El estilo de interfaz vive en DataStore: borrar SharedPreferences no
        // basta. Se devuelve al valor por defecto para que resetear el tema
        // también desactive MIUIX de forma coherente.
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_M3)
        MiuixStore.save(context, MiuixStore.load(context).copy(enabled = false))
        StyleConfigStore.adoptarMotores(context)
        return Resultado(true, "Tema restablecido a los valores por defecto.")
    }

    /** Escribe el ZIP; visible para las pruebas sin pasar por SAF. */
    fun escribir(context: Context, salida: OutputStream) {
        val valores = JSONObject()
        for ((clave, valor) in prefs(context).all) {
            // `preset_index` es una clave muerta de los antiguos presets:
            // no se escribe en el ZIP ni se restaura.
            if (clave == "preset_index") continue
            if (clave == "diseno_futurista_activo") continue
            when (valor) {
                is Int -> valores.put(clave, valor)
                is Long -> valores.put(clave, valor)
                is Boolean -> valores.put(clave, valor)
                is Float -> valores.put(clave, valor.toDouble())
                is String -> valores.put(clave, valor)
                else -> Unit
            }
        }
        val json = JSONObject()
            .put("formato", FORMATO)
            .put("version", VERSION)
            .put("app", context.packageName)
            .put("creado", System.currentTimeMillis())
            .put("preferencias", valores.put("ui_style", ThemeManager.getUiStyle(context)))

        ZipOutputStream(BufferedOutputStream(salida)).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY))
            zip.write(json.toString(2).toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(LEEME))
            zip.write(textoLeeme().toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
        }
    }

    /** Lee el ZIP y aplica el tema de forma atómica; visible para pruebas. */
    private val candadoTema = Any()

    fun leer(context: Context, entrada: InputStream) {
        // Una restauración cada vez: dos ZIP simultáneos no se pisan.
        synchronized(candadoTema) { leerSinCandado(context, entrada) }
    }

    private fun leerSinCandado(context: Context, entrada: InputStream) {
        var bytes: ByteArray? = null
        // Límites: máx. 16 entradas y 2 MB descomprimidos en total,
        // contando también las entradas que se saltan.
        var entradas = 0
        var bytesSaltados = 0L
        ZipInputStream(BufferedInputStream(entrada)).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                if (++entradas > 16) {
                    throw IllegalArgumentException(
                        "El ZIP del tema tiene demasiadas entradas."
                    )
                }
                if (!entry.isDirectory &&
                    (entry.name == ENTRY || entry.name.endsWith("/$ENTRY"))
                ) {
                    bytes = leerLimitado(zip, MAX_JSON)
                    break
                }
                val bufer = ByteArray(8192)
                while (true) {
                    val leidos = zip.read(bufer)
                    if (leidos < 0) break
                    bytesSaltados += leidos
                    if (bytesSaltados > 2L * 1024 * 1024) {
                        throw IllegalArgumentException(
                            "El ZIP del tema es demasiado grande."
                        )
                    }
                }
                entry = zip.nextEntry
            }
        }
        val contenido = bytes ?: throw IllegalArgumentException(
            "El ZIP no contiene $ENTRY."
        )
        val json = try {
            JSONObject(String(contenido, StandardCharsets.UTF_8))
        } catch (e: Exception) {
            throw IllegalArgumentException("El archivo $ENTRY no es JSON válido.")
        }
        if (json.optString("formato") != FORMATO) {
            throw IllegalArgumentException(
                "El ZIP no es un tema de SoundStickerStudio."
            )
        }
        val version = json.optInt("version", -1)
        if (version < 1) {
            throw IllegalArgumentException("El tema no indica su versión.")
        }
        if (version > VERSION) {
            throw IllegalArgumentException(
                "El tema es de una versión más nueva ($version)."
            )
        }
        val valores = json.optJSONObject("preferencias")
            ?: throw IllegalArgumentException("El tema no contiene preferencias.")

        // commit=true comprobado: la restauración solo se declara si
        // llegó a disco; si la validación lanza dentro, no se confirma
        // ni el clear() ni ningún valor.
        var estiloRestaurado: Int? = null
        prefs(context).edit(commit = true) {
            clear()
            val claves = valores.keys()
            var aplicadas = 0
            while (claves.hasNext()) {
                val clave = claves.next()
                if (!esClaveTema(clave)) continue
                val valor = valores.opt(clave)
                when {
                    clave.endsWith("_outline") -> {
                        if (valor !is Boolean) {
                            throw IllegalArgumentException("Valor no válido para $clave.")
                        }
                        putBoolean(clave, valor)
                    }
                    valor is Int -> {
                        validarRango(clave, valor)
                        if (clave == "ui_style") {
                            // Ya no se persiste en SharedPreferences: se aplica a
                            // DataStore al terminar, para no tener dos verdades.
                            estiloRestaurado = valor
                        } else {
                            putInt(clave, valor)
                        }
                    }
                    valor is Number -> {
                        val numero = valor.toInt()
                        validarRango(clave, numero)
                        if (clave == "ui_style") {
                            estiloRestaurado = numero
                        } else {
                            putInt(clave, numero)
                        }
                    }
                    else -> throw IllegalArgumentException("Valor no válido para $clave.")
                }
                aplicadas++
            }
            if (aplicadas == 0) {
                throw IllegalArgumentException("El tema no tiene ajustes compatibles.")
            }
        }
        // `ui_style` es la única clave que ya no vive en SharedPreferences:
        // se materializa en DataStore y se sincroniza con los ajustes MIUIX.
        estiloRestaurado?.let { estilo ->
            ThemeManager.setUiStyle(context, estilo)
            val actual = MiuixStore.load(context)
            MiuixStore.save(
                context,
                actual.copy(
                    enabled = estilo == ThemeManager.STYLE_MIUIX,
                    previousStyle = if (estilo == ThemeManager.STYLE_MIUIX) {
                        actual.previousStyle
                    } else {
                        estilo
                    }
                )
            )
        }
        // El archivo trae sus propios valores de redondeo/opacidad/desenfoque:
        // se adoptan como configuración del estilo restaurado en vez de dejar
        // una copia antigua que los sobrescribiría al cambiar de estilo.
        StyleConfigStore.adoptarMotores(context)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    private fun esClaveTema(clave: String): Boolean =
        clave in CONOCIDAS ||
            clave.startsWith("custom_") ||
            clave == "opt_global_mode" ||
            clave.startsWith("opt_global_c") ||
            clave == "opt_global_stroke" ||
            (clave.startsWith("opt_") && clave.endsWith("_mode")) ||
            (clave.startsWith("opt_") && clave.endsWith("_c1")) ||
            (clave.startsWith("opt_") && clave.endsWith("_c2")) ||
            (clave.startsWith("opt_") && clave.endsWith("_stroke")) ||
            (clave.startsWith("opt_") && clave.endsWith("_outline"))

    private fun validarRango(clave: String, valor: Int) {
        val valido = when {
            clave == "theme_mode" -> valor in 0..4
            clave == "bg_style" -> valor in 0 until ThemeManager.BG_NAMES.size
            clave == "ui_style" -> valor in 0..2
            clave == "corner_percent" -> valor in 1..100
            clave == "card_opacity" -> valor in 0..255
            clave == "glass_blur" -> valor in 0..100
            clave == "bottom_style" -> valor in 0..2
            clave.endsWith("_mode") -> valor in 0..3
            else -> true
        }
        if (!valido) {
            throw IllegalArgumentException("Valor fuera de rango para $clave.")
        }
    }

    private fun leerLimitado(entrada: InputStream, maximo: Int): ByteArray {
        val salida = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val leidos = entrada.read(buffer)
            if (leidos < 0) break
            total += leidos
            if (total > maximo) {
                throw IllegalArgumentException("El tema es demasiado grande.")
            }
            salida.write(buffer, 0, leidos)
        }
        return salida.toByteArray()
    }

    private fun textoLeeme(): String = """
        SoundStickerStudio — ARCHIVO DE TEMA
        =========================================

        Este ZIP guarda el tema aplicado de SoundStickerStudio.
        Contiene tema.json con los colores, fondo, contornos, estilo y
        opciones. LEEME.txt solo explica el archivo.

        Restaurar: abre TEMAS Y FONDOS y pulsa RESTAURAR TEMA.
        No edites tema.json a mano: el formato se valida al restaurar.

        El idioma de la app no forma parte del tema.
    """.trimIndent() + "\n"

    private val CONOCIDAS = setOf(
        "theme_mode",
        "bg_style",
        "ui_style",
        "corner_percent",
        "card_opacity",
        "glass_blur",
        "bottom_style"
    )
}
