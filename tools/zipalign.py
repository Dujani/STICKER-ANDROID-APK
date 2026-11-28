#!/usr/bin/env python3
"""Alinea las entradas no comprimidas de un APK (equivalente a zipalign -f 4).

Android exige que `resources.arsc` esté almacenado sin comprimir y alineado a
4 bytes cuando targetSdk >= 30. Esta implementación no necesita el binario
`zipalign` del SDK (que sólo se distribuye para x86_64).

Uso: zipalign.py entrada.apk salida.apk [--page-align-so]
"""
import struct
import sys
import zipfile
import zlib

ALIGN = 4
SO_ALIGN = 16384  # páginas de 16 KB (Android 15+)
PAD_ID = 0xD935


def dos_datetime(dt):
    year, month, day, hour, minute, second = dt
    dtime = (hour << 11) | (minute << 5) | (second // 2)
    ddate = ((max(year, 1980) - 1980) << 9) | (month << 5) | day
    return dtime, ddate


def pad_extra(offset, name_len, align):
    """Campo extra mínimo para alinear el inicio de los datos."""
    base = offset + 30 + name_len
    rem = base % align
    if rem == 0:
        return b""
    pad = align - rem
    return struct.pack("<HH", PAD_ID, pad) + b"\x00" * pad


def deflate(data):
    compressor = zlib.compressobj(9, zlib.DEFLATED, -15)
    return compressor.compress(data) + compressor.flush()


def rebuild(src, dst, page_align_so=False):
    with zipfile.ZipFile(src) as zin:
        infos = zin.infolist()
        data_by_name = {i.filename: zin.read(i.filename) for i in infos}

    out = bytearray()
    central = []

    for info in infos:
        data = data_by_name[info.filename]
        name = info.filename.encode("utf-8")
        crc = zlib.crc32(data) & 0xFFFFFFFF
        dtime, ddate = dos_datetime(info.date_time)

        stored = info.compress_type == zipfile.ZIP_STORED
        if stored:
            align = SO_ALIGN if (page_align_so and name.endswith(b".so")) else ALIGN
            extra = pad_extra(len(out), len(name), align)
            payload = data
            method = zipfile.ZIP_STORED
        else:
            extra = b""
            payload = deflate(data)
            method = zipfile.ZIP_DEFLATED

        flags = info.flag_bits & ~0x08  # CRC y tamaños van en la cabecera
        offset = len(out)

        out += struct.pack(
            "<4sHHHHHIIIHH",
            b"PK\x03\x04",
            20,             # versión necesaria
            flags,
            method,
            dtime,
            ddate,
            crc,
            len(payload),
            len(data),
            len(name),
            len(extra),
        )
        out += name + extra + payload

        central.append((name, extra, method, flags, dtime, ddate, crc,
                        len(payload), len(data), offset))

    cd_start = len(out)
    for (name, extra, method, flags, dtime, ddate, crc,
         csize, usize, offset) in central:
        out += struct.pack(
            "<4sHHHHHHIIIHHHHHII",
            b"PK\x01\x02",
            0x031E,         # creado por Unix, versión 3.0
            20,
            flags,
            method,
            dtime,
            ddate,
            crc,
            csize,
            usize,
            len(name),
            len(extra),
            0,              # comentario
            0,              # disco
            0,              # atributos internos
            0o100644 << 16,  # atributos externos
            offset,
        )
        out += name + extra

    cd_size = len(out) - cd_start
    out += struct.pack(
        "<4sHHHHIIH",
        b"PK\x05\x06",
        0, 0,
        len(central),
        len(central),
        cd_size,
        cd_start,
        0,
    )

    with open(dst, "wb") as fh:
        fh.write(out)

    # Verificación de alineación real.
    with open(dst, "rb") as fh, zipfile.ZipFile(dst) as z:
        bad = []
        for info in z.infolist():
            if info.compress_type != zipfile.ZIP_STORED:
                continue
            fh.seek(info.header_offset)
            hdr = fh.read(30)
            name_len, extra_len = struct.unpack("<HH", hdr[26:30])
            data_off = info.header_offset + 30 + name_len + extra_len
            need = SO_ALIGN if (page_align_so and info.filename.endswith(".so")) else ALIGN
            if data_off % need:
                bad.append(info.filename)
    if bad:
        raise SystemExit("Entradas mal alineadas: " + ", ".join(bad))
    print(f"alineado: {dst} ({len(out)} bytes)")


if __name__ == "__main__":
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) != 2:
        raise SystemExit(__doc__)
    rebuild(args[0], args[1], "--page-align-so" in sys.argv[1:])
