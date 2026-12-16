/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Muxer Ogg/Opus mínimo y conforme al RFC 3533 / RFC 7845.
 *
 * <p>MediaMuxer escribe un Ogg que Android y FFmpeg toleran, pero WhatsApp no:
 * la primera página de datos lleva granule 0 (señal de «ningún paquete
 * completo»), no existe página EOS y cada página contiene un único paquete.
 * El reproductor de WhatsApp rechaza ese contenedor con «No se pudo reproducir
 * el sonido del sticker» aunque los paquetes Opus sean válidos.</p>
 *
 * <p>Esta clase conserva MediaCodec para codificar y escribe el contenedor a
 * mano: OpusHead + OpusTags + páginas de audio con granule acumulado real y
 * bandera EOS en la última página. El CRC Ogg se calcula con el polinomio
 * 0x04C11DB7, sin reflejar y sin XOR final, como exige el formato.</p>
 */
final class OggOpusWriter {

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

    /** Máximo de paquetes por página: ~1 s de audio a 20 ms por paquete. */
    private static final int MAX_PACKETS_PER_PAGE = 50;
    /** Límite de seguridad para no superar los 255 segmentos de una página. */
    private static final int MAX_SEGMENTS_PER_PAGE = 250;
    private static final int MAX_BODY_PER_PAGE = 60_000;

    private final OutputStream out;
    private final int sampleRate;
    private final int channels;
    private final int serial;
    private final int preSkip;
    private long totalPacketSamples;
    private int packetCount;
    private final List<byte[]> pending = new ArrayList<>();
    private int pendingSegments;
    private int pendingBody;
    private long sequence;
    private boolean headersWritten;
    private boolean finished;

    OggOpusWriter(File file, int sampleRate, int channels, int serial) throws IOException {
        this(file, sampleRate, channels, serial, 312);
    }

    OggOpusWriter(File file, int sampleRate, int channels, int serial, int preSkip)
            throws IOException {
        this.out = new BufferedOutputStream(new FileOutputStream(file));
        this.sampleRate = sampleRate > 0 ? sampleRate : 48_000;
        this.channels = channels > 0 ? channels : 1;
        this.serial = serial;
        this.preSkip = Math.max(0, Math.min(65_535, preSkip));
    }

    int preSkip() {
        return preSkip;
    }

    void begin() throws IOException {
        if (headersWritten) return;
        byte[] head = new byte[19];
        head[0] = 'O';
        head[1] = 'p';
        head[2] = 'u';
        head[3] = 's';
        head[4] = 'H';
        head[5] = 'e';
        head[6] = 'a';
        head[7] = 'd';
        head[8] = 1;                    // versión
        head[9] = (byte) channels;
        // Pre-skip real del codificador (csd-0 de MediaCodec); el granule
        // de cada página es preSkip + muestras reproducibles (RFC 7845).
        head[10] = (byte) (preSkip & 0xff);
        head[11] = (byte) ((preSkip >> 8) & 0xff);
        writeIntLE(head, 12, sampleRate);       // frecuencia de entrada
        writeShortLE(head, 16, 0);              // ganancia de salida
        head[18] = 0;                           // familia de mapeo 0 (mono/estéreo)
        writePage(0x02, 0L, List.of(head));     // BOS

        byte[] vendor = "SoundStickerStudio".getBytes(StandardCharsets.UTF_8);
        byte[] tags = new byte[8 + 4 + vendor.length + 4];
        System.arraycopy("OpusTags".getBytes(StandardCharsets.US_ASCII), 0, tags, 0, 8);
        writeIntLE(tags, 8, vendor.length);
        System.arraycopy(vendor, 0, tags, 12, vendor.length);
        writeIntLE(tags, 12 + vendor.length, 0); // sin comentarios
        writePage(0x00, 0L, List.of(tags));
        headersWritten = true;
    }

    /**
     * Añade un paquete Opus. {@code granule} es el total de muestras a 48 kHz
     * decodificadas hasta el final de este paquete (incluido el pre-skip).
     */
    void writePacket(byte[] packet, long granule) throws IOException {
        if (!headersWritten) begin();
        if (packet == null || packet.length == 0) return;
        if (finished) throw new IOException("El Ogg ya está cerrado");
        int segments = packet.length / 255 + 1;
        if (!pending.isEmpty() && (pending.size() >= MAX_PACKETS_PER_PAGE
                || pendingSegments + segments > MAX_SEGMENTS_PER_PAGE
                || pendingBody + packet.length > MAX_BODY_PER_PAGE)) {
            flushPending(granuleOfLastPending(), false);
        }
        int packetSamples = OpusPacket.durationSamples(packet, 0, packet.length);
        if (packetSamples <= 0) {
            throw new IOException("Paquete Opus con TOC inválido");
        }
        totalPacketSamples += packetSamples;
        packetCount++;
        pending.add(packet.clone());
        pendingSegments += segments;
        pendingBody += packet.length;
        lastGranule = granule;
    }

    private long lastGranule;

    private long granuleOfLastPending() {
        return lastGranule;
    }

    /**
     * Cierra el flujo con una última página EOS. El granule final debe ser el
     * número exacto de muestras de entrada: el codificador rellena la última
     * trama y WhatsApp usa este valor para recortar el padding.
     */
    void finish(long finalGranule) throws IOException {
        if (finished) return;
        if (!headersWritten) begin();
        if (packetCount == 0) {
            throw new IOException("Ogg/Opus sin paquetes de audio");
        }
        long maxGranule = preSkip + totalPacketSamples;
        long granule = finalGranule > 0 ? finalGranule : maxGranule;
        if (granule < preSkip || granule > maxGranule) {
            throw new IOException("Granule final fuera de rango: " + granule
                    + " (preSkip=" + preSkip + ", paquetes=" + totalPacketSamples + ")");
        }
        if (granule < lastGranule && pending.isEmpty()) {
            throw new IOException("Granule final no monotónico");
        }
        if (!pending.isEmpty()) {
            flushPending(granule, true);
        } else {
            // EOS sin paquetes: página con cero segmentos de cuerpo no es
            // válida en este muxer; el último flush ya debió llevar EOS.
            throw new IOException("Ogg/Opus cerrado sin página EOS");
        }
        out.flush();
        finished = true;
    }

    boolean isFinished() {
        return finished;
    }

    void close() {
        try {
            out.close();
        } catch (IOException ignored) {
        }
    }

    private void flushPending(long granule, boolean eos) throws IOException {
        List<byte[]> page = new ArrayList<>(pending);
        pending.clear();
        pendingSegments = 0;
        pendingBody = 0;
        writePage(eos ? 0x04 : 0x00, granule, page);
    }

    private void writePage(int flags, long granule, List<byte[]> packets) throws IOException {
        List<Integer> lacing = new ArrayList<>();
        int bodySize = 0;
        for (byte[] packet : packets) {
            int remaining = packet.length;
            while (remaining >= 255) {
                lacing.add(255);
                remaining -= 255;
            }
            lacing.add(remaining);
            bodySize += packet.length;
        }
        if (lacing.isEmpty()) lacing.add(0);
        if (lacing.size() > 255) throw new IOException("Demasiados segmentos en una página Ogg");

        byte[] header = new byte[27 + lacing.size()];
        System.arraycopy("OggS".getBytes(StandardCharsets.US_ASCII), 0, header, 0, 4);
        header[4] = 0;                            // versión
        header[5] = (byte) flags;
        writeLongLE(header, 6, granule);
        writeIntLE(header, 14, serial);
        writeIntLE(header, 18, (int) (sequence++ & 0xffffffffL));
        writeIntLE(header, 22, 0);                // CRC provisional
        header[26] = (byte) lacing.size();
        for (int i = 0; i < lacing.size(); i++) header[27 + i] = (byte) (int) lacing.get(i);

        int crc = 0;
        for (byte b : header) crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) & 0xff) ^ (b & 0xff)];
        for (byte[] packet : packets) {
            for (byte b : packet) crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) & 0xff) ^ (b & 0xff)];
        }
        writeIntLE(header, 22, crc);

        out.write(header);
        for (byte[] packet : packets) out.write(packet);
    }

    private static void writeIntLE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >>> 8) & 0xff);
        b[off + 2] = (byte) ((v >>> 16) & 0xff);
        b[off + 3] = (byte) ((v >>> 24) & 0xff);
    }

    private static void writeShortLE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >>> 8) & 0xff);
    }

    private static void writeLongLE(byte[] b, int off, long v) {
        for (int i = 0; i < 8; i++) b[off + i] = (byte) ((v >>> (8 * i)) & 0xff);
    }
}
