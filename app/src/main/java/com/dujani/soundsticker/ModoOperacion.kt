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

    fun leer(context: Context): String? = runCatching {
        runBlocking(Dispatchers.IO) {
            context.modoOperacionDataStore.data.first()[CLAVE]
        }
    }.getOrNull()?.takeIf { it == OFFLINE || it == ONLINE }

    fun elegido(context: Context): Boolean = leer(context) != null

    fun esOffline(context: Context): Boolean = leer(context) == OFFLINE

    fun esOnline(context: Context): Boolean = leer(context) == ONLINE

    fun guardar(context: Context, modo: String): Boolean {
        if (modo != OFFLINE && modo != ONLINE) return false
        return runCatching {
            runBlocking(Dispatchers.IO) {
                context.modoOperacionDataStore.edit { it[CLAVE] = modo }
            }
            if (modo == ONLINE) {
                // Al volver a ONLINE, los informes en cola se envían ya:
                // el trabajo que en OFFLINE se consumió sin enviar se
                // reprograma de inmediato, sin esperar al próximo evento.
                TelegramWorker.programarInmediato(context)
            }
            true
        }.getOrDefault(false)
    }

    fun etiqueta(modo: String?): String = when (modo) {
        OFFLINE -> "OFFLINE COMPLETO"
        ONLINE -> "ONLINE COMPLETO"
        else -> "SIN ELEGIR"
    }
}

private val Context.modoOperacionDataStore by preferencesDataStore(name = "modo_operacion")
