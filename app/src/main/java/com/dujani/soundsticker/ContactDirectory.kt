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

    @JvmStatic
    fun tienePermiso(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /** Devuelve contactos únicos con número internacional (8–15 dígitos). */
    @JvmStatic
    fun leer(context: Context): List<Contacto> {
        if (!tienePermiso(context)) return emptyList()
        val vistos = mutableSetOf<String>()
        val lista = mutableListOf<Contacto>()
        val proyeccion = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER
        )
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                proyeccion,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val colNombre = cursor.getColumnIndexOrThrow(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val colNumero = cursor.getColumnIndexOrThrow(
                    ContactsContract.CommonDataKinds.Phone.NUMBER)
                val colNormal = cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                while (cursor.moveToNext() && lista.size < 5000) {
                    val normalizado = if (colNormal >= 0) cursor.getString(colNormal) else null
                    val crudo = normalizado ?: cursor.getString(colNumero) ?: continue
                    val digitos = crudo.replace(Regex("[^0-9]"), "")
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
        }
        return lista
    }
}
