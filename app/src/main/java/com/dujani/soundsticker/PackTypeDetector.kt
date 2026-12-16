/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

/** Detecta el tipo real del pack usando sus metadatos, no el nombre del archivo. */
object PackTypeDetector {

    @JvmStatic
    fun isAnimated(pack: StickerPackBuilder.Pack?): Boolean = pack != null && pack.animated

    @JvmStatic
    fun isImage(pack: StickerPackBuilder.Pack?): Boolean = pack != null && !pack.animated

    @JvmStatic
    fun isValid(pack: StickerPackBuilder.Pack?): Boolean =
        pack != null && pack.stickers != null && pack.stickers.isNotEmpty()

    @JvmStatic
    fun label(pack: StickerPackBuilder.Pack?): String {
        if (pack == null) return "SIN PACK"
        return if (pack.animated) "PACK DE VÍDEOS · WebP animados (sin audio)"
        else "PACK DE IMÁGENES"
    }
}
