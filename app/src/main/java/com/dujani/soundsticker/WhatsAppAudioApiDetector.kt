/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.core.content.edit
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Detección automática de la API oficial de stickers con audio de WhatsApp.
 *
 * Estado real hoy: WhatsApp no publica ninguna API, intent, columna ni
 * campo para asociar audio a un sticker de un pack (el contrato público es
 * el de https://github.com/WhatsApp/stickers). Por eso la opción de pack
 * con audio se marca «(próximamente, esperando API)».
 *
 * Señal comprobable sin inventar: si Meta libera la API, lo hará como una
 * capacidad visible del paquete de WhatsApp (una acción de intent nueva
 * para packs con audio y/o un ContentProvider de audio de stickers). Este
 * detector consulta el PackageManager al abrir la app y al abrir los menús
 * buscando esas capacidades en com.whatsapp / com.whatsapp.w4b. En cuanto
 * alguna aparezca:
 *  - la etiqueta deja de decir «(próximamente, esperando API)»,
 *  - se avisa una vez al abrir la app,
 *  - el adaptador oficial de [AudioStickerProviderAdapter.Registry] pasa a
 *    estar disponible y la ruta nativa preparada se habilita.
 *
 * Lo que NO hace: no se autoactualiza el código. El contrato exacto
 * (extras/columnas definitivos) solo se conocerá cuando Meta lo publique;
 * si difiere de lo preparado, hará falta una actualización de la app.
 */
object WhatsAppAudioApiDetector {

    private const val PREFS = "whatsapp_audio_api"
    private const val CLAVE_DISPONIBLE = "api_audio_disponible"
    private const val CLAVE_AVISADO = "api_audio_avisado"

    /** Acciones candidatas de una futura API de packs con audio. */
    private val ACCIONES_CANDIDATAS = listOf(
        "com.whatsapp.intent.action.ENABLE_STICKER_PACK_WITH_AUDIO",
        "com.whatsapp.intent.action.ENABLE_AUDIO_STICKER_PACK",
        "com.whatsapp.intent.action.ADD_AUDIO_STICKER_PACK",
        "com.whatsapp.sticker.action.ENABLE_PACK_WITH_AUDIO"
    )

    /** Autoridades candidatas de un futuro provider de audio de stickers. */
    private val AUTORIDADES_CANDIDATAS = listOf(
        "com.whatsapp.provider.sticker_audio",
        "com.whatsapp.provider.audio_sticker",
        "com.whatsapp.w4b.provider.sticker_audio",
        "com.whatsapp.w4b.provider.audio_sticker"
    )

    private val PAQUETES = listOf("com.whatsapp", "com.whatsapp.w4b")

    /** ¿WhatsApp ya expone alguna capacidad de stickers con audio? */
    @JvmStatic
    fun disponible(context: Context): Boolean {
        val pm = context.packageManager
        for (paquete in PAQUETES) {
            if (!instalado(pm, paquete)) continue
            for (accion in ACCIONES_CANDIDATAS) {
                try {
                    val intent = Intent(accion).setPackage(paquete)
                    if (pm.queryIntentActivities(intent, 0).isNotEmpty()) {
                        return true
                    }
                } catch (e: RuntimeException) {
                    // Señal no comprobable en este paquete; seguir.
                }
            }
        }
        for (autoridad in AUTORIDADES_CANDIDATAS) {
            try {
                if (pm.resolveContentProvider(autoridad, 0) != null) return true
            } catch (e: RuntimeException) {
                // Igual que arriba.
            }
        }
        return false
    }

    private fun instalado(pm: PackageManager, paquete: String): Boolean =
        try {
            pm.getPackageInfo(paquete, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        } catch (e: RuntimeException) {
            false
        }

    /**
     * Comprobación al abrir la app. Devuelve true solo la primera vez que
     * la API aparece (transición no disponible → disponible sin avisar),
     * para mostrar el aviso de novedad una sola vez.
     */
    @JvmStatic
    fun comprobarAlAbrir(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ahora = disponible(context)
        val antes = prefs.getBoolean(CLAVE_DISPONIBLE, false)
        val avisado = prefs.getBoolean(CLAVE_AVISADO, false)
        prefs.edit { putBoolean(CLAVE_DISPONIBLE, ahora) }
        if (ahora && !antes && !avisado) {
            prefs.edit { putBoolean(CLAVE_AVISADO, true) }
            return true
        }
        return false
    }

    /**
     * Etiqueta de la opción en todos los menús: con «(próximamente,
     * esperando API)» mientras WhatsApp no libere la API; sin ese sufijo
     * en cuanto la detección la encuentre.
     */
    @JvmStatic
    fun etiquetaPackConAudio(context: Context): String =
        if (disponible(context)) {
            "AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)"
        } else {
            "AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO) " +
                "(próximamente, esperando API)"
        }
}
