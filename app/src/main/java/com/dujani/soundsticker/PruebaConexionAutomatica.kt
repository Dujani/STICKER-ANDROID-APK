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
import java.net.HttpURLConnection
import java.net.URL

/**
 * Prueba de conexión automática, sin botón.
 *
 * Se ejecuta sola al abrir la interfaz principal, al abrir el centro de
 * diagnóstico y en cada diagnóstico automático horario. Comprueba red y
 * alcance HTTPS del servicio de mensajería sin token y sin enviar
 * ningún dato personal.
 *
 * Si no hay conexión o la prueba falla:
 * - se registra el evento en el historial y se encola su informe para
 *   enviarlo al bot en cuanto sea posible (la cola espera a que vuelva
 *   la red; también en modo OFFLINE de la app), con anti-duplicados;
 * - la interfaz principal muestra un cuadro de diálogo automático
 *   avisando de que no hay conexión o de que la prueba falló (con
 *   enfriamiento para no repetirlo en cada recomposición).
 *
 * Al recuperarse la conexión, el evento queda resuelto.
 */
object PruebaConexionAutomatica {

    private const val PREFS = "prueba_conexion_automatica"
    private const val CODIGO = "PRUEBA_CONEXION_FALLIDA"

    /** No repetir la prueba de red si la última es muy reciente. */
    private const val VENTANA_CACHE_MS = 10 * 60_000L

    /** No registrar/encolar el mismo fallo más de una vez por hora. */
    private const val VENTANA_REGISTRO_MS = 60 * 60_000L

    /** El diálogo de la interfaz principal no se repite en 30 min. */
    private const val VENTANA_DIALOGO_MS = 30 * 60_000L

    data class Resultado(
        val ok: Boolean,
        val detalle: String,
        val marcaMs: Long
    )

    /**
     * Ejecuta la prueba (o devuelve la reciente en caché si no se
     * fuerza). Debe llamarse fuera del hilo principal.
     */
    fun verificar(context: Context, forzar: Boolean = false): Resultado {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ahora = System.currentTimeMillis()
        val ultimaMarca = prefs.getLong("ultima_marca", 0L)
        if (!forzar && ahora - ultimaMarca < VENTANA_CACHE_MS &&
            ultimaMarca > 0L
        ) {
            return Resultado(
                ok = prefs.getBoolean("ultimo_ok", false),
                detalle = prefs.getString("ultimo_detalle", "") ?: "",
                marcaMs = ultimaMarca
            )
        }
        val resultado = probar()
        val antesOk = prefs.getBoolean("ultimo_ok", true)
        prefs.edit {
            putLong("ultima_marca", resultado.marcaMs)
            putBoolean("ultimo_ok", resultado.ok)
            putString("ultimo_detalle", resultado.detalle)
        }
        if (resultado.ok) {
            if (!antesOk) resolverEvento(context)
        } else {
            val ultimoRegistro = prefs.getLong("ultimo_registro", 0L)
            if (antesOk || ahora - ultimoRegistro >= VENTANA_REGISTRO_MS) {
                prefs.edit { putLong("ultimo_registro", ahora) }
                registrarFallo(context, resultado)
            }
        }
        return resultado
    }

    /** ¿Toca mostrar el diálogo automático en la interfaz principal? */
    fun debeMostrarDialogo(context: Context, resultado: Resultado): Boolean {
        if (resultado.ok) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ultimoDialogo = prefs.getLong("ultimo_dialogo", 0L)
        return System.currentTimeMillis() - ultimoDialogo >=
            VENTANA_DIALOGO_MS
    }

    fun marcarDialogoMostrado(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putLong("ultimo_dialogo", System.currentTimeMillis())
        }
    }

    private fun probar(): Resultado {
        // Exenta del modo OFFLINE, igual que el envío de informes.
        val inicio = System.currentTimeMillis()
        var conexion: HttpURLConnection? = null
        return try {
            conexion = URL("https://api.telegram.org/").openConnection()
                as HttpURLConnection
            conexion.connectTimeout = 8_000
            conexion.readTimeout = 8_000
            conexion.requestMethod = "GET"
            val codigo = conexion.responseCode
            val ms = System.currentTimeMillis() - inicio
            Resultado(
                ok = true,
                detalle = "Alcance HTTPS confirmado: el servidor " +
                    "respondió HTTP $codigo en ${ms} ms (sin token; un " +
                    "404 en la raíz es lo esperado). Esto prueba red y " +
                    "TLS, no la configuración del bot.",
                marcaMs = System.currentTimeMillis()
            )
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            Resultado(
                ok = false,
                detalle = "Sin conexión o prueba fallida: " +
                    (t.message ?: t.javaClass.simpleName) +
                    ". Revisa la conexión a internet.",
                marcaMs = System.currentTimeMillis()
            )
        } finally {
            runCatchingSeguro { conexion?.disconnect() }
        }
    }

    private fun registrarFallo(context: Context, resultado: Resultado) {
        // registrarEvento también encola el informe: saldrá hacia el
        // bot en cuanto haya conexión, sin apretar botones.
        runCatchingSeguro {
            AlmacenDiagnostico.registrarEvento(
                context,
                MotorDiagnostico.evento(
                    context = context,
                    apartadoId = "red",
                    codigo = CODIGO,
                    tipo = TipoHallazgo.ERROR_OPERATIVO,
                    gravedad = IncidenteRed.gravedadFalloConexion(
                        IncidenteRed.hayRedValidada(context)
                    ),
                    problema = "Prueba de conexión automática fallida",
                    descripcion = resultado.detalle,
                    causaProbable = "Sin red, red sin salida a internet " +
                        "o alcance HTTPS bloqueado en ese momento.",
                    consecuencias = "Los informes automáticos quedan en " +
                        "cola y se envían en cuanto vuelva la conexión.",
                    componente = "prueba de conexión automática",
                    recomendacion = "Comprueba wifi/datos; el aviso se " +
                        "enviará al bot automáticamente cuando sea posible.",
                    evidencia = resultado.detalle,
                    verificaciones = "Prueba HTTPS automática sin token " +
                        "al abrir la app, el diagnóstico y cada hora."
                )
            )
        }
    }

    private fun resolverEvento(context: Context) {
        runCatchingSeguro {
            val eventos = AlmacenDiagnostico.leerEventos(context)
            if (eventos.none {
                    it.codigo == CODIGO && it.estadoEvento != "RESUELTO"
                }
            ) return
            AlmacenDiagnostico.guardarEventos(
                context,
                eventos.map {
                    if (it.codigo == CODIGO) {
                        it.copy(estadoEvento = "RESUELTO")
                    } else it
                }
            )
        }
    }
}
