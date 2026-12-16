/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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
        public int preSkip;
        public long packetSamples;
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
            int expectedSequence = 0;
            int serial = 0;
            long previousAudioGranule = -1;
            long totalTocSamples = 0;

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
                int pageSerial = readIntLE(pageHeader, 14);
                int sequence = readIntLE(pageHeader, 18);
                if (pageIndex == 0) {
                    serial = pageSerial;
                } else if (pageSerial != serial) {
                    result.motivo = "serial Ogg distinto en la página " + pageIndex;
                    return result;
                }
                if (sequence != expectedSequence) {
                    result.motivo = "secuencia Ogg rota en la página " + pageIndex
                            + " (" + sequence + " != " + expectedSequence + ")";
                    return result;
                }
                expectedSequence++;
                if ((flags & 0x01) != 0) {
                    result.motivo = "página Ogg de continuación no soportada";
                    return result;
                }
                if (pageIndex > 0 && (flags & 0x02) != 0) {
                    result.motivo = "BOS en página posterior " + pageIndex;
                    return result;
                }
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
                    if (granule != 0) {
                        result.motivo = "granule de OpusHead distinto de 0";
                        return result;
                    }
                    if ((body[8] & 0xff) != 1) {
                        result.motivo = "versión OpusHead desconocida";
                        return result;
                    }
                    int channels = body[9] & 0xff;
                    if (channels != 1) {
                        result.motivo = "OpusHead no es mono (" + channels + " canales)";
                        return result;
                    }
                    result.preSkip = (body[10] & 0xff) | ((body[11] & 0xff) << 8);
                    if (result.preSkip > 5760) {
                        result.motivo = "pre-skip Opus fuera de rango";
                        return result;
                    }
                    if (readIntLE(body, 12) != 48_000) {
                        result.motivo = "OpusHead no declara 48 kHz";
                        return result;
                    }
                    if (body[18] != 0) {
                        result.motivo = "familia de mapeo Opus no soportada";
                        return result;
                    }
                } else if (pageIndex == 1) {
                    if (body.length < 8 || !startsWith(body, "OpusTags")) {
                        result.motivo = "falta OpusTags";
                        return result;
                    }
                    if (granule != 0) {
                        result.motivo = "granule de OpusTags distinto de 0";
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
                    // Reconstruir paquetes desde el lacing y sumar la
                    // duración TOC real de cada uno.
                    long pageTocSamples = 0;
                    int packetStart = 0;
                    int packetLength = 0;
                    for (int i = 0; i < lacing.length; i++) {
                        int segment = lacing[i] & 0xff;
                        packetLength += segment;
                        if (segment < 255) {
                            if (packetLength == 0) {
                                result.motivo = "paquete Opus vacío en la página "
                                        + pageIndex;
                                return result;
                            }
                            int samples = OpusPacket.durationSamples(
                                    body, packetStart, packetLength);
                            if (samples <= 0) {
                                result.motivo = "TOC Opus inválido en la página "
                                        + pageIndex;
                                return result;
                            }
                            pageTocSamples += samples;
                            result.packets++;
                            packetStart += packetLength;
                            packetLength = 0;
                        }
                    }
                    if (packetLength != 0) {
                        result.motivo = "paquete Opus partido entre páginas";
                        return result;
                    }
                    totalTocSamples += pageTocSamples;
                    boolean esEos = (flags & 0x04) != 0;
                    long granuleEsperado = result.preSkip + totalTocSamples;
                    if (!esEos && granule != granuleEsperado) {
                        result.motivo = "granule no coincide con TOC en la página "
                                + pageIndex + " (" + granule + " != "
                                + granuleEsperado + ")";
                        return result;
                    }
                    if (esEos && (granule > granuleEsperado
                            || granuleEsperado - granule >= pageTocSamples)) {
                        result.motivo = "granule final fuera del recorte de la "
                                + "última página";
                        return result;
                    }
                    if (result.packets > 0) sawAudio = true;
                    previousGranule = granule;
                    previousAudioGranule = granule;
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
            result.packetSamples = totalTocSamples;
            result.durationMs = Math.max(0L,
                    (previousGranule - result.preSkip) * 1000L / 48_000L);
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
