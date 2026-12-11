package com.dujani.soundsticker;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Validador estructural de Ogg/Opus para sound stickers.
 *
 * <p>{@link AudioProbe} abre el archivo con MediaExtractor, que tolera
 * contenedores incompletos. WhatsApp no: exige páginas Ogg con CRC válido,
 * granule acumulado, OpusHead/OpusTags y una página final EOS. Este validador
 * reproduce esas condiciones antes de enviar y devuelve un motivo en español
 * para que el usuario sepa qué sticker exacto quedó sin audio.</p>
 */
final class OggOpusValidator {

    public static final class Result {
        public boolean valido;
        public String motivo = "";
        public long durationMs;
        public int packets;
        public boolean eos;
        public int pages;
    }

    private static final int[] CRC_TABLE = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int j = 0; j < 8; j++) {
                r = (r & 0x80000000) != 0 ? (r << 1) ^ 0x04C11DB7 : r << 1;
            }
            CRC_TABLE[i] = r;
        }
    }

    private OggOpusValidator() {
    }

    public static Result validar(File file) {
        Result result = new Result();
        if (file == null || !file.isFile() || file.length() == 0) {
            result.motivo = "el archivo no existe o está vacío";
            return result;
        }
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(file, "r");
            long length = raf.length();
            long pos = 0;
            int pageIndex = 0;
            long previousGranule = -1;
            boolean sawHead = false;
            boolean sawTags = false;
            boolean sawAudio = false;

            while (pos < length) {
                if (length - pos < 27) {
                    result.motivo = "página Ogg truncada";
                    return result;
                }
                byte[] pageHeader = new byte[27];
                raf.seek(pos);
                raf.readFully(pageHeader);
                if (pageHeader[0] != 'O' || pageHeader[1] != 'g'
                        || pageHeader[2] != 'g' || pageHeader[3] != 'S') {
                    result.motivo = "falta la firma OggS";
                    return result;
                }
                if (pageHeader[4] != 0) {
                    result.motivo = "versión Ogg desconocida";
                    return result;
                }
                int flags = pageHeader[5] & 0xff;
                if ((flags & 0xf8) != 0) {
                    result.motivo = "banderas Ogg reservadas activas";
                    return result;
                }
                long granule = readLongLE(pageHeader, 6);
                int segments = pageHeader[26] & 0xff;
                if (segments == 0) {
                    result.motivo = "página Ogg sin segmentos";
                    return result;
                }
                if (length - pos - 27 < segments) {
                    result.motivo = "tabla de segmentos truncada";
                    return result;
                }
                byte[] lacing = new byte[segments];
                raf.readFully(lacing);
                int bodySize = 0;
                for (byte b : lacing) bodySize += b & 0xff;
                if (length - pos - 27 - segments < bodySize) {
                    result.motivo = "cuerpo de página Ogg truncado";
                    return result;
                }
                byte[] body = new byte[bodySize];
                raf.readFully(body);

                // CRC sobre cabecera + tabla + cuerpo, con el campo CRC a cero.
                int crc = 0;
                for (int i = 0; i < pageHeader.length; i++) {
                    int value = (i >= 22 && i < 26) ? 0 : (pageHeader[i] & 0xff);
                    crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) & 0xff) ^ value];
                }
                for (byte b : lacing) {
                    crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) & 0xff) ^ (b & 0xff)];
                }
                for (byte b : body) {
                    crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) & 0xff) ^ (b & 0xff)];
                }
                int declared = readIntLE(pageHeader, 22);
                if (crc != declared) {
                    result.motivo = "CRC Ogg inválido en la página " + pageIndex;
                    return result;
                }

                if (pageIndex == 0) {
                    if ((flags & 0x02) == 0) {
                        result.motivo = "la primera página no es BOS";
                        return result;
                    }
                    if (body.length < 19 || !startsWith(body, "OpusHead")) {
                        result.motivo = "no contiene OpusHead";
                        return result;
                    }
                    sawHead = true;
                    int channels = body[9] & 0xff;
                    if (channels != 1) {
                        result.motivo = "OpusHead no es mono (" + channels + " canales)";
                        return result;
                    }
                    int preSkip = (body[10] & 0xff) | ((body[11] & 0xff) << 8);
                    if (preSkip < 0) {
                        result.motivo = "pre-skip Opus inválido";
                        return result;
                    }
                } else if (pageIndex == 1) {
                    if (body.length < 8 || !startsWith(body, "OpusTags")) {
                        result.motivo = "falta OpusTags";
                        return result;
                    }
                    sawTags = true;
                } else {
                    if (pageIndex == 2 && granule <= 0) {
                        result.motivo = "la primera página de audio tiene granule 0";
                        return result;
                    }
                    if (granule < previousGranule) {
                        result.motivo = "granule no monotónico en la página " + pageIndex;
                        return result;
                    }
                    // Paquetes completos: cada segmento < 255 cierra un paquete.
                    for (int i = 0; i < lacing.length; i++) {
                        if ((lacing[i] & 0xff) < 255) result.packets++;
                    }
                    if (result.packets > 0) sawAudio = true;
                    previousGranule = granule;
                }

                result.pages++;
                if ((flags & 0x04) != 0) {
                    result.eos = true;
                    pos += 27L + segments + bodySize;
                    if (pos != length) {
                        result.motivo = "datos después de la página EOS";
                        return result;
                    }
                    break;
                }
                pos += 27L + segments + bodySize;
                pageIndex++;
            }

            if (!sawHead) {
                result.motivo = "no se encontró OpusHead";
                return result;
            }
            if (!sawTags) {
                result.motivo = "no se encontró OpusTags";
                return result;
            }
            if (!sawAudio || result.packets == 0) {
                result.motivo = "no contiene paquetes de audio Opus";
                return result;
            }
            if (!result.eos) {
                result.motivo = "falta la página final EOS";
                return result;
            }
            if (previousGranule <= 0) {
                result.motivo = "duración Ogg nula";
                return result;
            }
            result.durationMs = previousGranule * 1000L / 48_000L;
            result.valido = true;
            return result;
        } catch (IOException e) {
            result.motivo = "no se pudo leer el Ogg: " + e.getMessage();
            return result;
        } finally {
            if (raf != null) {
                try {
                    raf.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Devuelve un motivo legible, o cadena vacía si el archivo es válido. */
    public static String describir(File file) {
        Result r = validar(file);
        return r.valido ? "" : r.motivo;
    }

    private static boolean startsWith(byte[] data, String text) {
        if (data.length < text.length()) return false;
        for (int i = 0; i < text.length(); i++) {
            if (data[i] != (byte) text.charAt(i)) return false;
        }
        return true;
    }

    private static int readIntLE(byte[] b, int off) {
        return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8)
                | ((b[off + 2] & 0xff) << 16) | ((b[off + 3] & 0xff) << 24);
    }

    private static long readLongLE(byte[] b, int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) v |= (long) (b[off + i] & 0xff) << (8 * i);
        return v;
    }
}
