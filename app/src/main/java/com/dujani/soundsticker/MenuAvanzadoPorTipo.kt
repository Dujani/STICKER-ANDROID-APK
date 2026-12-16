/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

/**
 * Opciones del MENÚ AVANZADO según el tipo real detectado. Con audio
 * manda Baileys y se anuncia la futura API de pack con audio; con
 * movimiento sin audio y estático manda el añadido nativo de WhatsApp
 * y desaparece todo lo de audio/Baileys.
 */
object MenuAvanzadoPorTipo {

    const val REPRODUCIR = "REPRODUCIR STICKER + AUDIO"
    const val BAILEYS = "AÑADIR AUDIO (BAILEYS)"
    const val ENVIAR_ZIP = "ENVIAR ZIP A CHAT O GRUPO"
    const val ENVIAR_STK = "ENVIAR .STK (ABRE SOLO CON LA APP)"
    const val COMPARTIR_ZIP = "COMPARTIR ZIP CON OTRA APP"
    const val COMPARTIR_STK = "COMPARTIR .STK CON OTRA APP"
    const val PACK_SIN_AUDIO = "AÑADIR PACK ANIMADO A WHATSAPP (SIN AUDIO)"
    const val PACK_CON_AUDIO =
        "AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO) " +
            "(PRÓXIMAMENTE, ESPERANDO API)"
    const val PACK_ESTATICO = "AÑADIR PACK ESTÁTICO A WHATSAPP"
    const val ENLACE = "CREAR ENLACE DE PACK (APP LINK)"
    const val WEBP_ANIMADOS = "COMPARTIR WEBP ANIMADOS (CUALQUIER APP)"
    const val WEBP_ESTATICOS = "COMPARTIR WEBP ESTÁTICOS (CUALQUIER APP)"
    const val GUARDAR_COMO = "GUARDAR ZIP COMO… (ELEGIR CARPETA)"
    const val GUARDAR_DESCARGAS = "GUARDAR ZIP EN DESCARGAS"
    const val CERRAR = "CERRAR"

    fun opciones(tipo: TipoArchivoGuardado): List<String> = when (tipo) {
        TipoArchivoGuardado.CON_AUDIO,
        TipoArchivoGuardado.ESTATICO_CON_AUDIO -> listOf(
            REPRODUCIR, BAILEYS, ENVIAR_ZIP, ENVIAR_STK, COMPARTIR_ZIP,
            COMPARTIR_STK, PACK_CON_AUDIO, ENLACE, WEBP_ANIMADOS,
            GUARDAR_COMO, GUARDAR_DESCARGAS, CERRAR
        )
        TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO -> listOf(
            ENVIAR_ZIP, ENVIAR_STK, COMPARTIR_ZIP, COMPARTIR_STK,
            PACK_SIN_AUDIO, ENLACE, WEBP_ANIMADOS, GUARDAR_COMO,
            GUARDAR_DESCARGAS, CERRAR
        )
        TipoArchivoGuardado.ESTATICO -> listOf(
            ENVIAR_ZIP, ENVIAR_STK, COMPARTIR_ZIP, COMPARTIR_STK,
            PACK_ESTATICO, ENLACE, WEBP_ESTATICOS, GUARDAR_COMO,
            GUARDAR_DESCARGAS, CERRAR
        )
        else -> listOf(
            ENVIAR_ZIP, COMPARTIR_ZIP, GUARDAR_DESCARGAS, CERRAR
        )
    }

    /** Tipo del menú a partir del pack y sus pares verificados. */
    fun tipoDePack(animado: Boolean, paresConAudio: Int): TipoArchivoGuardado =
        when {
            paresConAudio > 0 && animado -> TipoArchivoGuardado.CON_AUDIO
            paresConAudio > 0 -> TipoArchivoGuardado.ESTATICO_CON_AUDIO
            animado -> TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
            else -> TipoArchivoGuardado.ESTATICO
        }
}
