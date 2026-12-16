/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import java.io.File

/** VÍDEO/audio importado desde un ZIP o desde un archivo compartido. */
class MediaItem {
    @JvmField var file: File
    @JvmField var name: String
    @JvmField var mime: String
    @JvmField var durationMs: Long
    @JvmField var hasAudio: Boolean
    @JvmField var audioFile: File? = null
    @JvmField var soundSticker: Boolean = false

    constructor(
        file: File,
        name: String,
        mime: String,
        durationMs: Long,
        hasAudio: Boolean
    ) {
        this.file = file
        this.name = name
        this.mime = mime
        this.durationMs = durationMs
        this.hasAudio = hasAudio
    }

    constructor(webp: File, audio: File, name: String, durationMs: Long) {
        this.file = webp
        this.audioFile = audio
        this.name = name
        this.mime = "application/x-whatsapp-sound-sticker"
        this.durationMs = durationMs
        this.hasAudio = true
        this.soundSticker = true
    }
}
