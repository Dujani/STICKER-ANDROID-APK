#!/usr/bin/env python3
"""Genera el icono de la app (PNG RGBA) sin dependencias externas."""
import math
import os
import struct
import sys
import zlib

SIZE = 512
SS = 4          # supersampling
W = SIZE * SS
H = SIZE * SS

BG_TOP = (13, 148, 136)      # teal 600
BG_BOTTOM = (15, 23, 42)     # slate 900
BARS = (255, 255, 255)
ACCENT = (251, 191, 36)      # amber 400


def lerp(a, b, t):
    return int(round(a + (b - a) * t))


def inside_round_rect(x, y, w, h, r):
    if x < 0 or y < 0 or x >= w or y >= h:
        return False
    cx = min(max(x, r), w - r)
    cy = min(max(y, r), h - r)
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r


def round_rect_mask(w, h, r):
    mask = bytearray(w * h)
    for y in range(h):
        row = y * w
        for x in range(w):
            if inside_round_rect(x, y, w, h, r):
                mask[row + x] = 1
    return mask


def blend_round_rect(pix, w, h, x0, y0, bw, bh, r, color):
    """Pinta un rectángulo redondeado con antialias por supersampling ya aplicado."""
    for y in range(max(0, int(y0)), min(h, int(y0 + bh) + 1)):
        for x in range(max(0, int(x0)), min(w, int(x0 + bw) + 1)):
            if inside_round_rect(x - x0, y - y0, bw, bh, r):
                i = (y * w + x) * 4
                pix[i] = color[0]
                pix[i + 1] = color[1]
                pix[i + 2] = color[2]
                pix[i + 3] = 255


def main(out_path):
    pix = bytearray(W * H * 4)
    for y in range(H):
        t = y / (H - 1)
        r = lerp(BG_TOP[0], BG_BOTTOM[0], t)
        g = lerp(BG_TOP[1], BG_BOTTOM[1], t)
        b = lerp(BG_TOP[2], BG_BOTTOM[2], t)
        row = y * W
        for x in range(W):
            i = (row + x) * 4
            pix[i] = r
            pix[i + 1] = g
            pix[i + 2] = b
            pix[i + 3] = 255

    # Barras de ecualizador centradas.
    heights = (0.34, 0.58, 0.82, 0.52, 0.30)
    bar_w = int(W * 0.085)
    gap = int(W * 0.045)
    total = len(heights) * bar_w + (len(heights) - 1) * gap
    x = (W - total) // 2
    for hf in heights:
        bh = int(W * hf)
        y0 = int(H * 0.53 - bh / 2)
        blend_round_rect(pix, W, H, x, y0, bar_w, bh, bar_w // 2, BARS)
        x += bar_w + gap

    # Punto de acento (el "sonido").
    cx, cy, rad = int(W * 0.735), int(H * 0.235), int(W * 0.062)
    for y in range(cy - rad, cy + rad + 1):
        for xx in range(cx - rad, cx + rad + 1):
            if 0 <= y < H and 0 <= xx < W:
                if (xx - cx) ** 2 + (y - cy) ** 2 <= rad * rad:
                    i = (y * W + xx) * 4
                    pix[i] = ACCENT[0]
                    pix[i + 1] = ACCENT[1]
                    pix[i + 2] = ACCENT[2]
                    pix[i + 3] = 255

    # Máscara de esquinas redondeadas (radio ~22 %).
    mask = round_rect_mask(W, H, int(W * 0.22))
    for y in range(H):
        row = y * W
        for x in range(W):
            if not mask[row + x]:
                pix[(row + x) * 4 + 3] = 0

    # Downscale por promedio de bloques SS x SS.
    out = bytearray(SIZE * SIZE * 4)
    for y in range(SIZE):
        for x in range(SIZE):
            r = g = b = a = 0
            for dy in range(SS):
                base = ((y * SS + dy) * W + x * SS) * 4
                for dx in range(SS):
                    i = base + dx * 4
                    r += pix[i]
                    g += pix[i + 1]
                    b += pix[i + 2]
                    a += pix[i + 3]
            n = SS * SS
            o = (y * SIZE + x) * 4
            out[o] = r // n
            out[o + 1] = g // n
            out[o + 2] = b // n
            out[o + 3] = a // n

    raw = bytearray()
    stride = SIZE * 4
    for y in range(SIZE):
        raw.append(0)
        raw += out[y * stride:(y + 1) * stride]

    def chunk(tag, data):
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
           + chunk(b"IEND", b""))

    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "wb") as fh:
        fh.write(png)
    print(out_path, len(png), "bytes")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png")
