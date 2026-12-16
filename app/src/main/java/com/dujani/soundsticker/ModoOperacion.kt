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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Modo de operación elegido en el primer arranque.
 *
 * OFFLINE no recorta ninguna función local: vídeo, recorte, WebP animado,
 * Ogg/Opus, validadores, packs, ZIP, exportación y borradores usan exactamente
 * los mismos motores y la misma calidad. Solo las funciones que hablan por red
 * (vincular/enviar por WhatsApp, comprobar actualizaciones) necesitan Internet
 * y se muestran marcadas, nunca ocultas ni simuladas.
 *
 * ONLINE habilita esas funciones. Cambiar de modo conserva todos los datos,
 * sesiones, perfiles, packs y ajustes: no crea motores duplicados.
 */
object ModoOperacion {

    const val OFFLINE = "offline"
    const val ONLINE = "online"

    private val CLAVE = stringPreferencesKey("modo")

    fun leer(context: Context): String? = runCatchingSeguro {
        runBlocking(Dispatchers.IO) {
            context.modoOperacionDataStore.data.first()[CLAVE]
        }
    }.getOrNull()?.takeIf { it == OFFLINE || it == ONLINE }

    fun elegido(context: Context): Boolean = leer(context) != null

    fun esOffline(context: Context): Boolean = leer(context) == OFFLINE

    fun esOnline(context: Context): Boolean = leer(context) == ONLINE

    fun guardar(context: Context, modo: String): Boolean {
        if (modo != OFFLINE && modo != ONLINE) return false
        return runCatchingSeguro {
            runBlocking(Dispatchers.IO) {
                context.modoOperacionDataStore.edit { it[CLAVE] = modo }
            }
            // Los informes se envían automáticamente en ambos modos
            // (OFFLINE no los bloquea); al cambiar de modo se
            // reprograma el envío por si había cola esperando red.
            TelegramWorker.programarInmediato(context)
            true
        }.getOrDefault(false)
    }

    fun etiqueta(modo: String?): String = when (modo) {
        OFFLINE -> "OFFLINE COMPLETO"
        ONLINE -> "ONLINE COMPLETO"
        else -> "SIN ELEGIR"
    }
}

/**
 * Barra de carga al elegir modo: indicador visual 0-100 durante
 * unos 5 segundos de que el modo elegido se está cargando/usando.
 * Solo es la barrita: el cambio real de modo se aplica al tocar,
 * como siempre, sin preparación ni descargas asociadas.
 */
object CargaModo {
    const val DURACION_MS = 5_000L

    fun porcentaje(transcurridoMs: Long): Int =
        ((transcurridoMs.coerceAtLeast(0L) * 100L) / DURACION_MS)
            .coerceIn(0L, 100L).toInt()
}

private val Context.modoOperacionDataStore by preferencesDataStore(name = "modo_operacion")
