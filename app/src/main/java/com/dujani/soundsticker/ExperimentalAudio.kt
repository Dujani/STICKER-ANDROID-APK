package com.dujani.soundsticker

import android.content.Context
import android.util.Log

/**
 * Preferencia aislada del «sonido de sticker experimental».
 *
 * Cambiar la casilla solo lee/escribe un booleano en SharedPreferences. No
 * inicializa FFmpeg, Baileys, reproductores ni servicios, que es lo que puede
 * tumbar la pantalla si se hace en el hilo principal o si un recurso todavía
 * no existe. El valor se conserva entre pantallas y reinicios.
 */
object ExperimentalAudio {

    const val PREF_KEY = "sonido_sticker_experimental"
    private const val PREFS = "sound_sticker"
    private const val TAG = "SoundStickerStudio"

    fun activo(context: Context): Boolean {
        if (context == null) return false
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(PREF_KEY, false)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo leer la preferencia experimental", e)
            false
        }
    }

    /**
     * Guarda el estado. Devuelve false solo si el almacenamiento falló; la
     * interfaz debe seguir abierta en ese caso y mostrar el aviso.
     */
    fun guardar(context: Context, activo: Boolean): Boolean {
        if (context == null) return false
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_KEY, activo)
                .commit()
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo guardar la preferencia experimental", e)
            false
        }
    }
}
