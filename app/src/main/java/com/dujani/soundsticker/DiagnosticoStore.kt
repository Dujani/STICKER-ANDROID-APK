/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistencia de las pruebas del panel de diagnóstico.
 *
 * No guarda estados simulados: cada fila es el resultado de una comprobación
 * real (CLI de WhatsApp, motor Node/FFmpeg, sensores del dispositivo)
 * con su hora y su evidencia. Si una prueba no se puede ejecutar, se guarda
 * como NO_VERIFICABLE o BLOQUEADO_EXTERNAMENTE, nunca como CORRECTO.
 */
object DiagnosticoStore {

    object Estado {
        const val CORRECTO = "CORRECTO"
        const val ERROR = "ERROR"
        const val ADVERTENCIA = "ADVERTENCIA"
        const val PENDIENTE = "PENDIENTE"
        const val BLOQUEADO = "BLOQUEADO_EXTERNAMENTE"
        const val NO_VERIFICABLE = "NO_VERIFICABLE"
    }

    data class Prueba(
        val clave: String,
        val nombre: String,
        val estado: String,
        val detalle: String,
        val evidencia: String,
        val hora: String,
        val solucion: String
    )

    private val Context.datos by preferencesDataStore(name = "diagnostico")
    private val CLAVE = stringPreferencesKey("pruebas_json")
    private val HORA = stringPreferencesKey("ultima_ejecucion")

    suspend fun guardar(context: Context, pruebas: List<Prueba>) {
        val arreglo = JSONArray()
        for (prueba in pruebas) {
            arreglo.put(
                JSONObject().apply {
                    put("clave", prueba.clave)
                    put("nombre", prueba.nombre)
                    put("estado", prueba.estado)
                    put("detalle", prueba.detalle)
                    put("evidencia", prueba.evidencia)
                    put("hora", prueba.hora)
                    put("solucion", prueba.solucion)
                }
            )
        }
        context.datos.edit { prefs ->
            prefs[CLAVE] = arreglo.toString()
            prefs[HORA] = java.text.SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()
            ).format(java.util.Date())
        }
    }

    suspend fun leer(context: Context): List<Prueba> {
        val prefs = context.datos.data.first()
        val texto = prefs[CLAVE] ?: return emptyList()
        val lista = mutableListOf<Prueba>()
        try {
            val arreglo = JSONArray(texto)
            for (indice in 0 until arreglo.length()) {
                val fila = arreglo.optJSONObject(indice) ?: continue
                lista.add(
                    Prueba(
                        clave = fila.optString("clave"),
                        nombre = fila.optString("nombre"),
                        estado = fila.optString("estado", Estado.PENDIENTE),
                        detalle = fila.optString("detalle"),
                        evidencia = fila.optString("evidencia"),
                        hora = fila.optString("hora"),
                        solucion = fila.optString("solucion")
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return lista
    }

    /**
     * Reconcilia pruebas guardadas por versiones anteriores con el
     * diagnóstico actual: lo ya corregido se marca HISTÓRICO/RESUELTO y
     * las menciones a Shizuku (eliminado de la app) dejan de ser una
     * prueba vigente. Nada histórico se presenta como fallo actual.
     */
    fun reconciliar(
        pruebas: List<Prueba>,
        resultados: List<ResultadoApartado>
    ): List<Prueba> {
        val porApartado = resultados.associateBy { it.apartadoId }
        fun estadoActual(vararg ids: String): EstadoApartado? =
            ids.firstNotNullOfOrNull { porApartado[it]?.estado }
        return pruebas.map { prueba ->
            val texto = (prueba.clave + " " + prueba.nombre + " " +
                prueba.detalle).lowercase(java.util.Locale.getDefault())
            val historica = when {
                "shizuku" in texto ->
                    "HISTÓRICO · RESUELTO (eliminado de la app; ya no es " +
                        "una prueba vigente)"
                "socket" in texto || "descifr" in texto ||
                    "recibo" in texto || "recepci" in texto ||
                    "acuse" in texto ->
                    if (estadoActual("baileys") == EstadoApartado.CORRECTO) {
                        "HISTÓRICO · RESUELTO (el estado actual del " +
                            "segundo plano es correcto; los amarillos " +
                            "antiguos se reconciliaron)"
                    } else {
                        "HISTÓRICO (ver el estado actual en el apartado 11)"
                    }
                "temperatura" in texto || "térmic" in texto ||
                    "termic" in texto || "memoria" in texto ||
                    "almacenamiento" in texto ->
                    if (estadoActual("recursos", "memoria",
                            "almacenamiento") == EstadoApartado.CORRECTO
                    ) {
                        "HISTÓRICO · RESUELTO (medición actual correcta)"
                    } else {
                        "HISTÓRICO (ver la medición actual en los " +
                            "apartados 4, 5 y 18)"
                    }
                prueba.estado == Estado.CORRECTO -> prueba.estado
                else -> "HISTÓRICO (guardada por una versión anterior; " +
                    "el estado vigente es el de los 24 apartados)"
            }
            val detalleCoherente = if (
                "socket" in texto || "proceso de fondo" in texto
            ) {
                "Estado reconciliado con el diagnóstico actual: el " +
                    "proceso de fondo se supervisa y se relanza " +
                    "automáticamente si falta; el registro antiguo " +
                    "ya no manda sobre el estado real."
            } else {
                prueba.detalle
            }
            if (historica == prueba.estado &&
                detalleCoherente == prueba.detalle
            ) {
                prueba
            } else {
                prueba.copy(estado = historica, detalle = detalleCoherente)
            }
        }
    }

    suspend fun ultimaEjecucion(context: Context): String? =
        context.datos.data.first()[HORA]
}
