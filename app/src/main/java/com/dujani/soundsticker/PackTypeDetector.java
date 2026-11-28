package com.dujani.soundsticker;

/** Detecta el tipo real del pack usando sus metadatos, no el nombre del archivo. */
public final class PackTypeDetector {

    private PackTypeDetector() {
    }

    public static boolean isAnimated(StickerPackBuilder.Pack pack) {
        return pack != null && pack.animated;
    }

    public static boolean isImage(StickerPackBuilder.Pack pack) {
        return pack != null && !pack.animated;
    }

    public static boolean isValid(StickerPackBuilder.Pack pack) {
        return pack != null && pack.stickers != null && !pack.stickers.isEmpty();
    }

    public static String label(StickerPackBuilder.Pack pack) {
        if (pack == null) return "SIN PACK";
        return pack.animated ? "PACK DE VÍDEOS · WebP animados (sin audio)"
                : "PACK DE IMÁGENES";
    }
}
