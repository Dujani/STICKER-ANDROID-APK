/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Criterio de gravedad y agrupación de incidentes de red.
 *
 * Perder la red un rato no es un fallo ALTO de la app: sin red activa
 * (o sin capacidad de internet) el aviso es BAJO y un mismo corte
 * genera un único aviso agrupado con todos sus efectos (prueba de
 * conexión, comprobación de actualización, apartado de red), sin
 * perder ningún detalle.
 *
 * Con red activa y validada, en cambio, que DNS no resuelva o que TLS
 * falle sí es un problema real que debe verse: MEDIO y sin agrupar
 * con un corte transitorio.
 */
object IncidenteRed {

    /** ¿Hay red activa con internet validado por Android ahora? */
    fun hayRedValidada(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        val red = cm.activeNetwork ?: return false
        val capacidades = cm.getNetworkCapabilities(red) ?: return false
        return capacidades.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && capacidades.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    /** ¿El error es de resolución DNS o de TLS (fallo real con red)? */
    fun esFalloDnsOTls(error: Throwable?): Boolean {
        var actual: Throwable? = error
        while (actual != null) {
            if (actual is SSLException) return true
            actual = actual.cause
        }
        return false
    }

    /**
     * Gravedad de un fallo de conexión: BAJO si no hay red validada
     * (corte transitorio esperable), MEDIO si la red está validada y
     * aun así no se alcanza el servicio (DNS/TLS/bloqueo real).
     * Nunca ALTO por perder la red.
     */
    fun gravedadFalloConexion(
        hayRedValidada: Boolean,
        error: Throwable? = null
    ): GravedadDiagnostico =
        if (hayRedValidada) GravedadDiagnostico.MEDIO
        else GravedadDiagnostico.BAJO

    /** ¿El texto describe un fallo causado por no tener red? */
    fun esTextoSinRed(texto: String): Boolean {
        val t = texto.lowercase()
        return "sin red" in t || "no se pudo resolver" in t ||
            "unable to resolve host" in t || "unknownhost" in t ||
            "no address associated" in t || "sin conexión" in t ||
            "network is unreachable" in t || "no hay conexión" in t
    }

    fun esErrorSinRed(error: Throwable): Boolean =
        error is UnknownHostException ||
            esTextoSinRed(error.message ?: "")
}
