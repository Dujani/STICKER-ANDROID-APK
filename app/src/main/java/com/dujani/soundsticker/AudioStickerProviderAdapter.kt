/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import java.io.File

/**
 * Punto único de extensión para una futura API oficial de stickers sonoros.
 *
 * Estado real (noviembre de 2026): WhatsApp no publica ningún ContentProvider,
 * intent, columna ni campo para asociar audio a un sticker. El mensaje
 * audioStickerMessage sólo existe en el protobuf interno de WhatsApp y no es
 * accesible desde una APK normal. Por eso la implementación incluida informa
 * SIEMPRE de que no está disponible y nunca simula éxito.
 *
 * Cuando Meta publique una API, basta con registrar otra implementación en
 * [Registry]; la app, los packs y la UI no necesitan cambiar.
 */
interface AudioStickerProviderAdapter {

    /** Identificador estable del adaptador. */
    fun id(): String

    /** Nombre legible para diagnósticos. */
    fun displayName(): String

    /** ¿Existe una API oficial utilizable en este dispositivo? */
    fun isAvailable(context: Context): Boolean

    /** Motivo honesto cuando no está disponible. */
    fun unavailableReason(context: Context): String

    /** Códecs que la API aceptaría. Vacío si no hay API. */
    fun supportedMimeTypes(): List<String>

    /** Duración máxima por sticker sonoro, en milisegundos. */
    fun maxDurationMs(): Long

    /** Tamaño máximo del audio, en bytes. */
    fun maxAudioBytes(): Long

    /**
     * Asocia un audio a un sticker concreto de un pack. Debe ser idempotente:
     * el mismo par sticker/audio no se duplica.
     */
    fun attachAudio(
        context: Context,
        packId: String,
        stickerId: String,
        audio: File?,
        durationMs: Long,
        syncOffsetMs: Long
    ): Result

    /** Elimina la asociación sin borrar el audio máster. */
    fun detachAudio(context: Context, packId: String, stickerId: String): Result

    /** ¿Este pack/sticker tiene audio asociado por la API oficial? */
    fun hasAudio(context: Context, packId: String, stickerId: String): Boolean

    class Result(
        @JvmField val ok: Boolean,
        @JvmField val officialApi: Boolean,
        @JvmField val message: String
    )

    /** Implementación honesta mientras no exista API pública. */
    class Unavailable : AudioStickerProviderAdapter {

        override fun id(): String = ID

        override fun displayName(): String =
            "Sticker sonoro nativo de WhatsApp (sin API pública)"

        override fun isAvailable(context: Context): Boolean = false

        override fun unavailableReason(context: Context): String =
            "WhatsApp no publica una API, ContentProvider, intent ni campo " +
                "documentado para audioStickerMessage. El audio dentro de un pack " +
                "nativo no está disponible desde una APK normal."

        override fun supportedMimeTypes(): List<String> = emptyList()

        override fun maxDurationMs(): Long = 10_000L

        override fun maxAudioBytes(): Long = 500L * 1024L

        override fun attachAudio(
            context: Context,
            packId: String,
            stickerId: String,
            audio: File?,
            durationMs: Long,
            syncOffsetMs: Long
        ): Result = Result(false, false, unavailableReason(context))

        override fun detachAudio(
            context: Context,
            packId: String,
            stickerId: String
        ): Result = Result(false, false, unavailableReason(context))

        override fun hasAudio(
            context: Context,
            packId: String,
            stickerId: String
        ): Boolean = false

        companion object {
            const val ID = "whatsapp-audio-sticker-unavailable"
        }
    }

    /**
     * Ruta oficial preparada detrás de la detección automática: solo se
     * activa cuando [WhatsAppAudioApiDetector] encuentra la capacidad en
     * el WhatsApp instalado. El contrato exacto (extras/columnas) solo se
     * conocerá cuando Meta lo publique; hasta entonces esta clase no se
     * usa y la opción se marca «(próximamente, esperando API)».
     */
    class Official : AudioStickerProviderAdapter {

        override fun id(): String = ID

        override fun displayName(): String =
            "Sticker con audio por la API oficial de WhatsApp"

        // DESHABILITADO hasta conocer el contrato real publicado por Meta.
        // El detector heurístico puede sospechar una capacidad, pero sin
        // extras/columnas documentados no se puede asociar audio ni
        // declarar éxito: attachAudio/hasAudio jamás fingen.
        override fun isAvailable(context: Context): Boolean = false

        override fun unavailableReason(context: Context): String =
            "La API oficial de stickers con audio no tiene todavía un " +
                "contrato público conocido (extras/columnas), así que esta " +
                "ruta permanece deshabilitada aunque el detector sospeche " +
                "una capacidad. El audio se envía con Baileys."

        override fun supportedMimeTypes(): List<String> = emptyList()

        override fun maxDurationMs(): Long = 0L

        override fun maxAudioBytes(): Long = 0L

        override fun attachAudio(
            context: Context,
            packId: String,
            stickerId: String,
            audio: File?,
            durationMs: Long,
            syncOffsetMs: Long
        ): Result = Result(false, false, unavailableReason(context))

        override fun detachAudio(
            context: Context,
            packId: String,
            stickerId: String
        ): Result = Result(false, false, unavailableReason(context))

        override fun hasAudio(
            context: Context,
            packId: String,
            stickerId: String
        ): Boolean = false

        companion object {
            const val ID = "whatsapp-audio-sticker-official"
        }
    }

    /**
     * Registro central: devuelve la ruta oficial en cuanto la detección
     * automática encuentra la API en el WhatsApp instalado; mientras
     * tanto, la implementación honesta de no disponible.
     */
    object Registry {
        private val UNAVAILABLE: AudioStickerProviderAdapter = Unavailable()
        private val OFFICIAL: AudioStickerProviderAdapter = Official()

        @JvmStatic
        fun current(context: Context): AudioStickerProviderAdapter =
            // Hasta que exista contrato real, siempre la implementación
            // honesta de no disponible.
            UNAVAILABLE

        @JvmStatic
        fun anyAvailable(context: Context): Boolean =
            current(context).isAvailable(context)
    }
}
