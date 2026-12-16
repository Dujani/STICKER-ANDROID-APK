/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/**
 * Agenda del teléfono para el selector de destinatarios.
 *
 * WhatsApp no entrega a los dispositivos vinculados la agenda completa por la
 * sincronización normal, así que la app lee los contactos con permiso explícito
 * y Baileys comprueba con `onWhatsApp` cuáles existen realmente. Nunca se
 * envía nada a un número que WhatsApp no confirme.
 */
object ContactDirectory {

    data class Contacto(val nombre: String, val numero: String)

    /**
     * Resultado con incompletitud VISIBLE: si la agenda se truncó o hay
     * números sin código de país, se dice en el selector, no solo en el log.
     */
    data class Resultado(val contactos: List<Contacto>, val aviso: String?)

    @JvmStatic
    fun tienePermiso(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /** Devuelve contactos únicos con número internacional (8–15 dígitos). */
    @JvmStatic
    fun leer(context: Context): List<Contacto> = leerConAviso(context).contactos

    /** Escapa comodines LIKE para buscar texto literal. */
    fun patronBusqueda(texto: String): String =
        "%" + texto.trim().take(80)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_") + "%"

    /**
     * Búsqueda paginada en la agenda: solo se materializa la página
     * pedida (máx. 500), no la agenda entera para filtrar en memoria.
     */
    @JvmStatic
    fun buscar(
        context: Context, texto: String, limite: Int = 200
    ): List<Contacto> {
        if (!tienePermiso(context)) return emptyList()
        val tope = limite.coerceIn(1, 500)
        val resultado = mutableListOf<Contacto>()
        val vistos = mutableSetOf<String>()
        var cursor: android.database.Cursor? = null
        try {
            cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER
                ),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME +
                    " LIKE ? ESCAPE '\\'",
                arrayOf(patronBusqueda(texto)),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
            if (cursor != null) {
                val cursor = cursor
                val colNombre = cursor.getColumnIndexOrThrow(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val colNumero = cursor.getColumnIndexOrThrow(
                    ContactsContract.CommonDataKinds.Phone.NUMBER)
                val colNormal = cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                while (cursor.moveToNext() && resultado.size < tope) {
                    val normalizado = if (colNormal >= 0) {
                        cursor.getString(colNormal)
                    } else null
                    val crudo = normalizado
                        ?: cursor.getString(colNumero) ?: continue
                    val conPais = normalizado != null ||
                        crudo.trim().startsWith("+") ||
                        crudo.trim().startsWith("00")
                    if (!conPais) continue
                    var digitos = crudo.replace(Regex("[^0-9]"), "")
                    if (crudo.trim().startsWith("00")) {
                        digitos = digitos.drop(2)
                    }
                    if (digitos.length !in 8..15 ||
                        !vistos.add(digitos)
                    ) continue
                    val nombre = cursor.getString(colNombre)
                        ?.trim().orEmpty()
                    resultado.add(
                        Contacto(
                            nombre.ifBlank { "+$digitos" }, digitos
                        )
                    )
                }
            }
        } catch (_: RuntimeException) {
            return resultado
        } finally {
            cursor?.close()
        }
        return resultado
    }

    @JvmStatic
    fun leerConAviso(context: Context): Resultado {
        if (!tienePermiso(context)) return Resultado(emptyList(), null)
        var truncado = false
        var sinPais = 0
        val vistos = mutableSetOf<String>()
        val lista = mutableListOf<Contacto>()
        val proyeccion = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER
        )
        var cursor: android.database.Cursor? = null
        try {
            cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                proyeccion,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )
            if (cursor != null) {
                val cursor = cursor
                val colNombre = cursor.getColumnIndexOrThrow(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val colNumero = cursor.getColumnIndexOrThrow(
                    ContactsContract.CommonDataKinds.Phone.NUMBER)
                val colNormal = cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                while (cursor.moveToNext()) {
                    if (lista.size >= 5000) { truncado = true; break }
                    val normalizado = if (colNormal >= 0) cursor.getString(colNormal) else null
                    val crudo = normalizado ?: cursor.getString(colNumero) ?: continue
                    // Solo números con país explícito (+… o 00… o el
                    // normalizado E.164 de Android): un número local sin
                    // país podría coincidir con otro país y recibir el
                    // nombre —o el sticker— equivocado.
                    val conPais = normalizado != null ||
                        crudo.trim().startsWith("+") ||
                        crudo.trim().startsWith("00")
                    var digitos = crudo.replace(Regex("[^0-9]"), "")
                    if (crudo.trim().startsWith("00")) digitos = digitos.drop(2)
                    if (!conPais) { sinPais++; continue }
                    if (digitos.length !in 8..15 || !vistos.add(digitos)) continue
                    val nombre = cursor.getString(colNombre)?.trim().orEmpty()
                    lista.add(
                        Contacto(
                            nombre.ifBlank { "+$digitos" },
                            digitos
                        )
                    )
                }
            }
        } catch (_: RuntimeException) {
            // Sin proveedor de contactos o cursor cerrado: se sigue con los
            // destinos que sí conoce WhatsApp (grupos y chat propio).
            return Resultado(lista,
                "No se pudo leer la agenda completa; pueden faltar contactos.")
        } finally {
            cursor?.close()
        }
        val avisos = mutableListOf<String>()
        if (truncado) avisos.add(
            "La agenda supera 5000 contactos: solo se muestran los primeros " +
                "5000 (orden alfabético).")
        if (sinPais > 0) avisos.add(
            "$sinPais número(s) de la agenda no llevan código de país y no " +
                "se ofrecen, para no asignarlos a otro país.")
        return Resultado(lista, avisos.takeIf { it.isNotEmpty() }
            ?.joinToString(" "))
    }
}
