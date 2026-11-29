package com.dujani.soundsticker;

import android.content.Context;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.RandomAccessFile;

/**
 * Valida un pack con las reglas públicas de WhatsApp:
 * 3–30 stickers, 512×512, WebP estático ≤100 KB o animado ≤500 KB,
 * sin mezclar tipos, y portada PNG 96×96 ≤50 KB.
 */
public final class PackValidator {

    public static final int STATIC_MAX_BYTES = 100 * 1024;
    public static final int ANIMATED_MAX_BYTES = 500 * 1024;
    public static final long ANIMATED_MAX_DURATION_MS = 10_000L;
    public static final int TRAY_MAX_BYTES = 50 * 1024;
    public static final int MIN_STICKERS = 3;
    public static final int MAX_STICKERS = 30;

    public static final class Result {
        public final boolean ok;
        public final String message;

        Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private PackValidator() {
    }

    public static Result validate(Context context, StickerPackBuilder.Pack pack) {
        if (pack == null) return new Result(false, "No hay pack.");
        int count = pack.stickers == null ? 0 : pack.stickers.size();
        if (count < MIN_STICKERS || count > MAX_STICKERS) {
            return new Result(false, "WhatsApp exige entre " + MIN_STICKERS + " y "
                    + MAX_STICKERS + " stickers. Este pack tiene " + count + ".");
        }
        File dir = StickerPackBuilder.dir(context, pack.id);
        int animatedCount = 0;
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            File file = new File(dir, sticker.fileName);
            if (!file.isFile() || file.length() == 0) {
                return new Result(false, "Falta el sticker " + sticker.fileName + ".");
            }
            boolean animated = isAnimatedWebp(file);
            if (animated) animatedCount++;
            long max = animated ? ANIMATED_MAX_BYTES : STATIC_MAX_BYTES;
            if (file.length() > max) {
                return new Result(false, "«" + sticker.fileName + "» ocupa "
                        + (file.length() / 1024) + " KB y el límite "
                        + (animated ? "animado" : "estático") + " es "
                        + (max / 1024) + " KB.");
            }
            if (animated) {
                long duration = animationDurationMs(file);
                if (duration > ANIMATED_MAX_DURATION_MS) {
                    return new Result(false, "«" + sticker.fileName + "» dura "
                            + String.format(java.util.Locale.US, "%.1f",
                            duration / 1000.0) + " s y WhatsApp admite máximo 10 s "
                            + "por sticker animado. Usa 5 s o 10 s, o comparte el MP4 "
                            + "con audio.");
                }
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (options.outWidth != 512 || options.outHeight != 512) {
                return new Result(false, "«" + sticker.fileName + "» no es 512×512 ("
                        + options.outWidth + "×" + options.outHeight + ").");
            }
        }
        if (animatedCount != 0 && animatedCount != count) {
            return new Result(false, "El pack mezcla stickers estáticos y animados. "
                    + "WhatsApp exige que todos sean del mismo tipo.");
        }
        if ((animatedCount > 0) != pack.animated) {
            return new Result(false, "El tipo del pack no coincide con sus archivos: "
                    + (animatedCount > 0 ? "los stickers son animados" : "los stickers son estáticos")
                    + ". Vuelve a crear el pack.");
        }
        File tray = new File(dir, pack.trayFile == null ? "tray.png" : pack.trayFile);
        if (!tray.isFile() || tray.length() == 0) {
            return new Result(false, "Falta la portada del pack (tray.png).");
        }
        if (tray.length() > TRAY_MAX_BYTES) {
            return new Result(false, "La portada ocupa " + (tray.length() / 1024)
                    + " KB y el límite es 50 KB.");
        }
        BitmapFactory.Options trayOptions = new BitmapFactory.Options();
        trayOptions.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(tray.getAbsolutePath(), trayOptions);
        if (trayOptions.outWidth != 96 || trayOptions.outHeight != 96) {
            return new Result(false, "La portada debe ser 96×96 (actual "
                    + trayOptions.outWidth + "×" + trayOptions.outHeight + ").");
        }
        return new Result(true, "Pack válido: " + count + " stickers, "
                + (animatedCount > 0 ? "animados" : "estáticos") + ", portada 96×96.");
    }

    /** Lee los chunks RIFF/WebP para saber si contiene animación (VP8X/ANIM). */
    public static boolean isAnimatedWebp(File file) {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] header = new byte[12];
            raf.readFully(header);
            if (!fourCC(header, 0, "RIFF") || !fourCC(header, 8, "WEBP")) return false;
            long length = raf.length();
            long offset = 12;
            while (offset + 8 <= length) {
                raf.seek(offset);
                byte[] chunk = new byte[8];
                raf.readFully(chunk);
                String id = new String(chunk, 0, 4, java.nio.charset.StandardCharsets.US_ASCII);
                long size = (chunk[4] & 0xFFL) | ((chunk[5] & 0xFFL) << 8)
                        | ((chunk[6] & 0xFFL) << 16) | ((chunk[7] & 0xFFL) << 24);
                if ("ANIM".equals(id)) return true;
                if ("VP8X".equals(id) && size >= 1) {
                    int flags = raf.read();
                    if ((flags & 0x02) != 0) return true;
                }
                offset += 8 + size + (size & 1);
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /** Suma las duraciones ANMF de un WebP animado. Devuelve -1 si no se puede. */
    public static long animationDurationMs(File file) {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] header = new byte[12];
            raf.readFully(header);
            if (!fourCC(header, 0, "RIFF") || !fourCC(header, 8, "WEBP")) return -1;
            long length = raf.length();
            long offset = 12;
            long total = 0;
            while (offset + 8 <= length) {
                raf.seek(offset);
                byte[] chunk = new byte[8];
                raf.readFully(chunk);
                String id = new String(chunk, 0, 4,
                        java.nio.charset.StandardCharsets.US_ASCII);
                long size = (chunk[4] & 0xFFL) | ((chunk[5] & 0xFFL) << 8)
                        | ((chunk[6] & 0xFFL) << 16) | ((chunk[7] & 0xFFL) << 24);
                if ("ANMF".equals(id) && size >= 16) {
                    byte[] frame = new byte[16];
                    raf.readFully(frame);
                    total += (frame[12] & 0xFFL) | ((frame[13] & 0xFFL) << 8)
                            | ((frame[14] & 0xFFL) << 16);
                }
                offset += 8 + size + (size & 1);
            }
            return total;
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static boolean fourCC(byte[] data, int offset, String value) {
        if (data.length < offset + 4) return false;
        return data[offset] == value.charAt(0)
                && data[offset + 1] == value.charAt(1)
                && data[offset + 2] == value.charAt(2)
                && data[offset + 3] == value.charAt(3);
    }
}
