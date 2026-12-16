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

/**
 * Perfil visible en WhatsApp → Dispositivos vinculados.
 *
 * WhatsApp fija el nombre del dispositivo al vincular; después no se puede
 * cambiar. Este archivo lo lee el motor Node en la siguiente vinculación.
 * El panel y la CLI escriben el mismo JSON, sin estados duplicados.
 */
object WhatsAppPerfil {

    data class Perfil(
        val nombre: String,
        val sistema: String,
        val version: String = "22.04.4"
    ) {
        val etiqueta: String
            get() = if (nombre.equals(sistema, ignoreCase = true)) nombre
            else "$nombre ($sistema)"
    }

    val POR_DEFECTO = Perfil(nombre = "Chrome", sistema = "Ubuntu")

    /** Presets que ofrece el panel; el usuario puede escribir otro nombre. */
    val PRESETS = listOf(
        Perfil("WhatsApp Web", "WhatsApp Web"),
        Perfil("Android", "Android"),
        Perfil("Linux", "Linux"),
        Perfil("Chrome", "Chrome"),
        Perfil("Ubuntu", "Ubuntu")
    )

    fun archivo(context: Context): File =
        File(context.filesDir, "terminal/whatsapp/perfil.json")

    fun leer(context: Context): Perfil {
        val archivo = archivo(context)
        if (!archivo.isFile) return POR_DEFECTO
        return runCatchingSeguro {
            val datos = JSONObject(archivo.readText())
            val nombre = datos.optString("nombre").trim().ifEmpty { POR_DEFECTO.nombre }
            val sistema = datos.optString("sistema").trim().ifEmpty { nombre }
            val version = datos.optString("version").trim().ifEmpty { POR_DEFECTO.version }
            Perfil(nombre.take(40), sistema.take(40), version.take(20))
        }.getOrDefault(POR_DEFECTO)
    }

    /**
     * Guarda el perfil de forma atómica y valida lo mismo que la CLI:
     * 1–40 caracteres, sin saltos de línea ni tabuladores.
     */
    fun guardar(context: Context, perfil: Perfil): Result<Perfil> {
        val nombre = limpiar(perfil.nombre)
        val sistema = limpiar(perfil.sistema).ifEmpty { nombre }
        if (nombre.isEmpty() || nombre.length > 40) {
            return Result.failure(IllegalArgumentException(
                "El nombre debe tener entre 1 y 40 caracteres."
            ))
        }
        if (sistema.isEmpty() || sistema.length > 40) {
            return Result.failure(IllegalArgumentException(
                "El sistema debe tener entre 1 y 40 caracteres."
            ))
        }
        val validado = Perfil(nombre, sistema, perfil.version.take(20))
        return runCatchingSeguro {
            val archivo = archivo(context)
            archivo.parentFile?.mkdirs()
            val temporal = File(archivo.parentFile, "${archivo.name}.tmp")
            val datos = JSONObject()
                .put("nombre", validado.nombre)
                .put("sistema", validado.sistema)
                .put("version", validado.version)
            temporal.writeText(datos.toString(2) + "\n")
            if (!temporal.renameTo(archivo)) {
                archivo.writeText(datos.toString(2) + "\n")
                temporal.delete()
            }
            validado
        }
    }

    private fun limpiar(valor: String): String =
        valor.replace(Regex("[\\r\\n\\t]"), " ").trim()
}
