/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.telephony.TelephonyManager
import org.json.JSONArray
import java.util.Locale

/**
 * Catálogo de países y prefijos internacionales.
 *
 * El mismo archivo (`assets/terminal/paises.json`) lo usa el motor Node, de
 * modo que la lista de la interfaz y la de la CLI no pueden divergir. Incluye
 * los 250 países y territorios de la base ISO, con su nombre en español.
 */
object WhatsAppPaises {

    data class Pais(
        val iso: String,
        val nombre: String,
        val codigo: String,
        val emoji: String
    ) {
        val etiqueta: String
            get() = "$emoji $nombre (+$codigo)"
    }

    @Volatile
    private var cache: List<Pais>? = null

    fun leer(context: Context): List<Pais> {
        cache?.let { return it }
        val lista = runCatchingSeguro {
            val texto = context.assets.open("terminal/paises.json")
                .bufferedReader()
                .use { it.readText() }
            val array = JSONArray(texto)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val iso = item.optString("iso").uppercase(Locale.ROOT)
                    val codigo = item.optString("codigo")
                    if (iso.length != 2 || codigo.isEmpty()) continue
                    add(
                        Pais(
                            iso = iso,
                            nombre = item.optString("nombre", iso),
                            codigo = codigo,
                            emoji = item.optString("emoji")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        // Un fallo de lectura no se cachea: la próxima llamada reintenta.
        if (lista.isNotEmpty()) cache = lista
        return lista
    }

    fun porIso(context: Context, iso: String): Pais? {
        val buscado = iso.trim().uppercase(Locale.ROOT)
        return leer(context).firstOrNull { it.iso == buscado }
    }

    /** Todos los países con ese prefijo (+1, +7, +44… son compartidos). */
    fun porCodigoTodos(context: Context, codigo: String): List<Pais> {
        val buscado = codigo.filter { it.isDigit() }
        return leer(context).filter { it.codigo == buscado }
    }

    /**
     * País de un prefijo solo si es inequívoco; si el prefijo lo
     * comparten varios países devuelve null en vez de afirmar el
     * primero de la lista.
     */
    fun porCodigo(context: Context, codigo: String): Pais? =
        porCodigoTodos(context, codigo).singleOrNull()

    /**
     * País probable a partir de la red móvil, la SIM o el idioma del sistema.
     * No pide permisos ni afirma conocer la nacionalidad del usuario: solo
     * propone un valor que el panel permite cambiar.
     */
    fun detectar(context: Context): Pais {
        val lista = leer(context)
        val gestor = context.getSystemService(TelephonyManager::class.java)
        val candidatos = sequenceOf(
            gestor?.networkCountryIso,
            gestor?.simCountryIso,
            Locale.getDefault().country
        )
        for (iso in candidatos) {
            if (iso.isNullOrBlank() || iso.length != 2) continue
            lista.firstOrNull { it.iso.equals(iso, ignoreCase = true) }?.let { return it }
        }
        return lista.firstOrNull() ?: Pais("MX", "México", "52", "🇲🇽")
    }
}
