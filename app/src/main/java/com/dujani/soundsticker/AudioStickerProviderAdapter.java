package com.dujani.soundsticker;

import android.content.Context;

import java.io.File;
import java.util.Collections;
import java.util.List;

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
 * {@link Registry}; la app, los packs y la UI no necesitan cambiar.
 */
public interface AudioStickerProviderAdapter {

    /** Identificador estable del adaptador. */
    String id();

    /** Nombre legible para diagnósticos. */
    String displayName();

    /** ¿Existe una API oficial utilizable en este dispositivo? */
    boolean isAvailable(Context context);

    /** Motivo honesto cuando no está disponible. */
    String unavailableReason(Context context);

    /** Códecs que la API aceptaría. Vacío si no hay API. */
    List<String> supportedMimeTypes();

    /** Duración máxima por sticker sonoro, en milisegundos. */
    long maxDurationMs();

    /** Tamaño máximo del audio, en bytes. */
    long maxAudioBytes();

    /**
     * Asocia un audio a un sticker concreto de un pack. Debe ser idempotente:
     * el mismo par sticker/audio no se duplica.
     */
    Result attachAudio(Context context, String packId, String stickerId,
                       File audio, long durationMs, long syncOffsetMs);

    /** Elimina la asociación sin borrar el audio máster. */
    Result detachAudio(Context context, String packId, String stickerId);

    /** ¿Este pack/sticker tiene audio asociado por la API oficial? */
    boolean hasAudio(Context context, String packId, String stickerId);

    final class Result {
        public final boolean ok;
        public final boolean officialApi;
        public final String message;

        public Result(boolean ok, boolean officialApi, String message) {
            this.ok = ok;
            this.officialApi = officialApi;
            this.message = message;
        }
    }

    /** Implementación honesta mientras no exista API pública. */
    final class Unavailable implements AudioStickerProviderAdapter {

        public static final String ID = "whatsapp-audio-sticker-unavailable";

        @Override
        public String id() {
            return ID;
        }

        @Override
        public String displayName() {
            return "Sticker sonoro nativo de WhatsApp (sin API pública)";
        }

        @Override
        public boolean isAvailable(Context context) {
            return false;
        }

        @Override
        public String unavailableReason(Context context) {
            return "WhatsApp no publica una API, ContentProvider, intent ni campo "
                    + "documentado para audioStickerMessage. El audio dentro de un pack "
                    + "nativo no está disponible desde una APK normal.";
        }

        @Override
        public List<String> supportedMimeTypes() {
            return Collections.emptyList();
        }

        @Override
        public long maxDurationMs() {
            return 10_000L;
        }

        @Override
        public long maxAudioBytes() {
            return 500L * 1024L;
        }

        @Override
        public Result attachAudio(Context context, String packId, String stickerId,
                                  File audio, long durationMs, long syncOffsetMs) {
            return new Result(false, false, unavailableReason(context));
        }

        @Override
        public Result detachAudio(Context context, String packId, String stickerId) {
            return new Result(false, false, unavailableReason(context));
        }

        @Override
        public boolean hasAudio(Context context, String packId, String stickerId) {
            return false;
        }
    }

    /** Registro central: hoy sólo existe la implementación no disponible. */
    final class Registry {
        private static final AudioStickerProviderAdapter CURRENT = new Unavailable();

        private Registry() {
        }

        public static AudioStickerProviderAdapter current(Context context) {
            return CURRENT;
        }

        public static boolean anyAvailable(Context context) {
            return CURRENT.isAvailable(context);
        }
    }
}
