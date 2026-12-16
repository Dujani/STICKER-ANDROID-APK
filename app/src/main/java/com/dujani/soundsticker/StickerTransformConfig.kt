/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

/**
 * Configuración de transformación 512×512 compartida entre edición y motor.
 *
 * Tres modalidades independientes, sin doble aplicación:
 * - A. Solo fotograma: [frameCrops] manda en fotogramas; el vídeo no cambia.
 * - B. Solo vídeo: [videoCrop]/[videoTrack] manda en vídeo y, si un
 *   fotograma no tiene ajuste propio, también en ese fotograma.
 * - C. Fotogramas + vídeo: cada salida usa su ajuste una sola vez; el
 *   fotograma con ajuste propio no vuelve a pasar por el del vídeo.
 *
 * Es una foto inmutable del estado de edición: el motor la recibe
 * explícitamente y no depende de variables temporales de la Activity.
 * X/Y normalizados (0..1, origen arriba-izquierda, como la vista previa),
 * zoom 1..3, salida siempre 512×512.
 */
class StickerTransformConfig(
    videoCrop: CropSettings?,
    videoTrack: MotionTrack?,
    frameCrops: Map<Long, CropSettings>?
) {
    @JvmField val videoCrop: CropSettings = videoCrop?.copy() ?: CropSettings.center()
    @JvmField val videoTrack: MotionTrack = MotionTrack(videoTrack)
    @JvmField val frameCrops: Map<Long, CropSettings> =
        frameCrops?.mapValues { it.value.copy() } ?: emptyMap()

    /** Encuadre del vídeo en un instante (claves interpoladas si existen). */
    fun cropVideoAt(timeMs: Long): CropSettings =
        if (videoTrack.isEmpty) videoCrop.copy() else videoTrack.cropAt(timeMs)

    /**
     * Encuadre efectivo de un fotograma: el propio si se centró ese
     * fotograma; si no, el del vídeo en ese instante (modalidad B).
     */
    fun cropFotogramaAt(timeMs: Long): CropSettings =
        frameCrops[timeMs]?.copy() ?: cropVideoAt(timeMs)

    /** Mapa efectivo para extraer/generar fotogramas en [times]. */
    fun cropsFotogramas(times: Collection<Long>): Map<Long, CropSettings> =
        times.associateWith { cropFotogramaAt(it) }

    fun tieneClaves(): Boolean = !videoTrack.isEmpty

    /** Firma para claves de caché: cambia si cambia cualquier parámetro. */
    fun firma(): String = buildString {
        append("v=").append(videoCrop.centerX).append(',')
            .append(videoCrop.centerY).append(',').append(videoCrop.zoom)
        for (clave in videoTrack.keyframes()) {
            append(";k").append(clave.timeMs).append('=')
                .append(clave.crop.centerX).append(',')
                .append(clave.crop.centerY).append(',')
                .append(clave.crop.zoom)
        }
        for ((tiempo, crop) in frameCrops.toSortedMap()) {
            append(";f").append(tiempo).append('=')
                .append(crop.centerX).append(',')
                .append(crop.centerY).append(',')
                .append(crop.zoom)
        }
    }

    companion object {
        @JvmStatic
        fun centro(): StickerTransformConfig =
            StickerTransformConfig(CropSettings.center(), null, null)
    }
}
