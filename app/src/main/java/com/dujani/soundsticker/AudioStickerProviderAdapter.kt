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
        audio: File,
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
            audio: File,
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

    /** Registro central: hoy sólo existe la implementación no disponible. */
    object Registry {
        private val CURRENT: AudioStickerProviderAdapter = Unavailable()

        @JvmStatic
        fun current(context: Context): AudioStickerProviderAdapter = CURRENT

        @JvmStatic
        fun anyAvailable(context: Context): Boolean = CURRENT.isAvailable(context)
    }
}
