/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

/**
 * Selección de archivos guardados (Centro de Archivos): solo se pueden
 * seleccionar archivos del mismo formato entre sí (si es comprimido,
 * solo comprimidos; si es WebP, solo WebP), para evitar contradicciones
 * y errores al operar con la selección en el menú avanzado.
 */
object SeleccionMismoFormato {

    /**
     * Alterna [id] en la selección. Devuelve la nueva lista de ids, o
     * null si el archivo es de otro formato que el ya seleccionado
     * (la selección queda intacta y la interfaz avisa).
     */
    fun alternar(
        actuales: List<String>,
        formatoActual: String?,
        id: String,
        formato: String
    ): List<String>? {
        if (id in actuales) return actuales - id
        if (actuales.isEmpty() || formatoActual == null ||
            formatoActual.equals(formato, ignoreCase = true)
        ) {
            return actuales + id
        }
        return null
    }
}
