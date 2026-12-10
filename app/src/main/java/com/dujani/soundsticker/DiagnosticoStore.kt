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
 * real (CLI de WhatsApp, Shizuku, motor Node/FFmpeg, sensores del dispositivo)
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

    suspend fun ultimaEjecucion(context: Context): String? =
        context.datos.data.first()[HORA]
}
