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
import android.util.Log

/**
 * Preferencia del audio integrado en el sticker (`audioStickerMessage`).
 *
 * El valor predeterminado es `true`: un solo mensaje con el Ogg completo
 * dentro del campo 134. La casilla permite volver al modo separado
 * (sticker + nota de voz) como alternativa, pero el flujo principal ya no
 * depende de activar nada. Cambiarla solo lee/escribe un booleano; no
 * inicializa FFmpeg, Baileys ni servicios.
 */
object ExperimentalAudio {

    const val PREF_KEY = "sonido_sticker_experimental"
    private const val PREFS = "sound_sticker"
    private const val TAG = "SoundStickerStudio"

    fun activo(context: Context): Boolean {
        if (context == null) return true
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(PREF_KEY, true)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo leer la preferencia de audio integrado", e)
            true
        }
    }

    /**
     * Guarda el estado. Devuelve false solo si el almacenamiento falló; la
     * interfaz debe seguir abierta en ese caso y mostrar el aviso.
     */
    fun guardar(context: Context, activo: Boolean): Boolean {
        if (context == null) return false
        return try {
            // commit=true: el contrato devuelve si el guardado en disco
            // tuvo éxito; apply() no puede informar del fallo.
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit(commit = true) { putBoolean(PREF_KEY, activo) }
            prefs.getBoolean(PREF_KEY, !activo) == activo
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo guardar la preferencia experimental", e)
            false
        }
    }
}
