// ============================================================================
// Sound sticker nativo de WhatsApp (campo 134) para Baileys 7.x.
// ----------------------------------------------------------------------------
// WhatsApp representa un sticker con audio como:
//
//   Message.audioStickerMessage (campo 134, FutureProofMessage)
//     └── message (campo 1, Message)
//           └── stickerMessage (campo 26)
//                 ├── ... campos normales del WebP animado
//                 ├── premium  (campo 24)
//                 ├── emojis   (campo 25)
//                 └── audioMessage (campo 26, Ogg/Opus)
//
// Baileys 7.0.0 no conoce el campo 134 ni StickerMessage.audioMessage, así que
// este módulo envuelve proto.Message.encode/decode en tiempo de ejecución sin
// modificar node_modules.
//
// Basado en wa-sound-sticker de Gymnastiar Al K (@alkhrzmy), licencia MIT:
// https://github.com/alkhrzmy/wa-sound-sticker
// ============================================================================

import fs from 'node:fs'
import { createHash } from 'node:crypto'

const INSTALLED_SYMBOL = Symbol.for('laboratorio.sound_sticker.codec')
const ATTACHMENT_SYMBOL = Symbol.for('laboratorio.sound_sticker.attachment')

const MAX_PENDING_ENTRIES = 256
const PENDING_TTL_MS = 10 * 60 * 1000

const pendingWeak = new WeakMap()
const pendingByEncHash = new Map()

export function encodeVarint(value) {
  const parts = []
  let n = value >>> 0
  while (n > 0x7f) {
    parts.push((n & 0x7f) | 0x80)
    n >>>= 7
  }
  parts.push(n)
  return Buffer.from(parts)
}

export function decodeVarint(buf, offset) {
  let value = 0
  let shift = 0
  let bytes = 0
  while (offset + bytes < buf.length) {
    const b = buf[offset + bytes]
    value |= (b & 0x7f) << shift
    bytes += 1
    if ((b & 0x80) === 0) return { value: value >>> 0, bytes, ok: true }
    shift += 7
    if (shift > 35) return { value: 0, bytes: 0, ok: false }
  }
  return { value: 0, bytes: 0, ok: false }
}

/** Recorre los campos protobuf de un buffer sin conocer el esquema. */
export function scanWireFields(buf) {
  const data = Buffer.isBuffer(buf) ? buf : Buffer.from(buf)
  const fields = []
  let i = 0
  while (i < data.length) {
    const start = i
    const tag = decodeVarint(data, i)
    if (!tag.ok) break
    i += tag.bytes
    const fieldNum = tag.value >>> 3
    const wireType = tag.value & 0x07
    if (wireType === 0) {
      const v = decodeVarint(data, i)
      if (!v.ok) break
      i += v.bytes
      fields.push({
        fieldNum,
        wireType,
        start,
        end: i,
        varintVal: v.value,
        val: data.subarray(start + tag.bytes, i)
      })
    } else if (wireType === 1) {
      if (i + 8 > data.length) break
      const val = data.subarray(i, i + 8)
      i += 8
      fields.push({ fieldNum, wireType, start, end: i, val })
    } else if (wireType === 2) {
      const len = decodeVarint(data, i)
      if (!len.ok) break
      const valStart = i + len.bytes
      const valEnd = valStart + len.value
      if (valEnd > data.length) break
      i = valEnd
      fields.push({ fieldNum, wireType, start, end: i, val: data.subarray(valStart, valEnd) })
    } else if (wireType === 5) {
      if (i + 4 > data.length) break
      const val = data.subarray(i, i + 4)
      i += 4
      fields.push({ fieldNum, wireType, start, end: i, val })
    } else {
      break
    }
  }
  return fields
}

/** Duración real de un Ogg/Opus a partir del granule de su última página. */
export function oggDurationSeconds(audioBuffer, rate = 48000) {
  if (!audioBuffer?.length) return 0
  const data = Buffer.isBuffer(audioBuffer) ? audioBuffer : Buffer.from(audioBuffer)
  // Pre-skip de OpusHead (uint16 LE tras magic+versión+canales): el granule
  // lo incluye (RFC 7845) y la duración reproducible es granule - preSkip.
  // Sin restarlo, el audio medía ~7 ms de más y la igualdad exacta fallaba.
  let preSkip = 0
  const cab = data.indexOf('OpusHead')
  if (cab >= 0 && cab + 12 <= data.length) preSkip = data.readUInt16LE(cab + 10)
  let i = 0
  let ultimo = 0
  while (i + 27 <= data.length) {
    const j = data.indexOf('OggS', i)
    if (j < 0) break
    const nseg = data[j + 26]
    if (j + 27 + nseg > data.length) break
    let cuerpo = 0
    for (let k = 0; k < nseg; k += 1) cuerpo += data[j + 27 + k]
    try {
      const granule = Number(data.readBigUInt64LE(j + 6))
      if (granule > ultimo) ultimo = granule
    } catch {
      /* página incompleta */
    }
    i = j + 27 + nseg + cuerpo
  }
  return rate > 0 ? Math.max(0, ultimo - preSkip) / rate : 0
}

const OGG_CRC_TABLE = (() => {
  const tabla = new Int32Array(256)
  for (let i = 0; i < 256; i += 1) {
    let r = i << 24
    for (let j = 0; j < 8; j += 1) {
      r = (r & 0x80000000) !== 0 ? (r << 1) ^ 0x04c11db7 : r << 1
    }
    tabla[i] = r
  }
  return tabla
})()

function crcOgg(bytes) {
  let crc = 0
  for (let i = 0; i < bytes.length; i += 1) {
    crc = (crc << 8) ^ OGG_CRC_TABLE[((crc >>> 24) & 0xff) ^ bytes[i]]
  }
  return crc >>> 0
}

/**
 * Valida la estructura Ogg/Opus que WhatsApp necesita. No basta con que
 * FFmpeg o Android lean el archivo: WhatsApp exige CRC correcto, OpusHead,
 * OpusTags, granule real en la primera página de audio y una página final EOS.
 * MediaMuxer incumple estas dos últimas condiciones y su audio no se reproduce.
 */
export function validateOggOpus(audioBuffer) {
  const data = Buffer.isBuffer(audioBuffer) ? audioBuffer : Buffer.from(audioBuffer)
  const fallo = (motivo) => ({ ok: false, motivo, durationSeconds: 0, pages: 0, packets: 0, eos: false })
  if (!data?.length) return fallo('el archivo está vacío')
  if (data.subarray(0, 4).toString('ascii') !== 'OggS') return fallo('no empieza con OggS')

  let i = 0
  let pagina = 0
  let granulePrevio = -1
  let ultimoGranule = 0
  let paquetes = 0
  let eos = false
  let head = false
  let tags = false
  let preSkip = 0

  while (i < data.length) {
    if (data.length - i < 27) return fallo('página Ogg truncada')
    const j = i
    if (data.toString('ascii', j, j + 4) !== 'OggS') return fallo('falta la firma OggS')
    if (data[j + 4] !== 0) return fallo('versión Ogg desconocida')
    const flags = data[j + 5]
    if ((flags & 0xf8) !== 0) return fallo('banderas Ogg reservadas activas')
    const nseg = data[j + 26]
    if (nseg === 0) return fallo('página Ogg sin segmentos')
    if (j + 27 + nseg > data.length) return fallo('tabla de segmentos truncada')
    let bodySize = 0
    for (let k = 0; k < nseg; k += 1) bodySize += data[j + 27 + k]
    const fin = j + 27 + nseg + bodySize
    if (fin > data.length) return fallo('cuerpo de página Ogg truncado')
    const page = data.subarray(j, fin)
    const crcLeido = page.readUInt32LE(22)
    const copia = Buffer.from(page)
    copia.writeUInt32LE(0, 22)
    if (crcOgg(copia) !== crcLeido) return fallo(`CRC Ogg inválido en la página ${pagina}`)

    const granule = Number(page.readBigUInt64LE(6))
    const body = page.subarray(27 + nseg)

    if (pagina === 0) {
      if ((flags & 0x02) === 0) return fallo('la primera página no es BOS')
      if (body.length < 19 || body.subarray(0, 8).toString('ascii') !== 'OpusHead') {
        return fallo('no contiene OpusHead')
      }
      if (body[9] !== 1) return fallo('OpusHead no es mono')
      preSkip = body.readUInt16LE(10)
      head = true
    } else if (pagina === 1) {
      if (body.length < 8 || body.subarray(0, 8).toString('ascii') !== 'OpusTags') {
        return fallo('falta OpusTags')
      }
      tags = true
    } else {
      if (pagina === 2 && granule <= 0) {
        return fallo('la primera página de audio tiene granule 0')
      }
      if (granule < granulePrevio) return fallo('granule no monotónico')
      for (let k = 0; k < nseg; k += 1) {
        if (data[j + 27 + k] < 255) paquetes += 1
      }
      granulePrevio = granule
      if (granule > ultimoGranule) ultimoGranule = granule
    }
    if ((flags & 0x04) !== 0) {
      eos = true
      if (fin !== data.length) return fallo('datos después de la página EOS')
      break
    }
    i = fin
    pagina += 1
  }

  if (!head) return fallo('no se encontró OpusHead')
  if (!tags) return fallo('no se encontró OpusTags')
  if (paquetes === 0) return fallo('no contiene paquetes de audio Opus')
  if (!eos) return fallo('falta la página final EOS')
  if (ultimoGranule <= 0) return fallo('duración nula')
  return {
    ok: true,
    motivo: '',
    durationSeconds: Math.max(0, ultimoGranule - preSkip) / 48000,
    pages: pagina + 1,
    packets: paquetes,
    eos: true
  }
}

/**
 * Waveform de 64 barras (0–100) como la que usa WhatsApp en AudioMessage.
 * Se deriva del tamaño de las páginas Ogg: en Opus VBR el tamaño del paquete
 * crece con la energía de la señal. No se inventa un patrón fijo, pero tampoco
 * se afirma que sea una medición de loudness exacta.
 */
export function buildWaveform(audioBuffer, bars = 64) {
  const data = Buffer.isBuffer(audioBuffer) ? audioBuffer : Buffer.from(audioBuffer)
  const barras = new Array(bars).fill(0)
  if (!data?.length) return Uint8Array.from(barras)
  const cuerpos = []
  let i = 0
  while (i + 27 <= data.length) {
    const j = data.indexOf('OggS', i)
    if (j < 0) break
    const nseg = data[j + 26]
    if (j + 27 + nseg > data.length) break
    let cuerpo = 0
    for (let k = 0; k < nseg; k += 1) cuerpo += data[j + 27 + k]
    cuerpos.push(cuerpo)
    i = j + 27 + nseg + cuerpo
  }
  if (cuerpos.length === 0) return Uint8Array.from(barras)
  const maximo = Math.max(...cuerpos)
  if (maximo <= 0) return Uint8Array.from(barras.map(() => 1))
  for (let b = 0; b < bars; b += 1) {
    const desde = Math.floor((b * cuerpos.length) / bars)
    const hasta = Math.max(desde + 1, Math.floor(((b + 1) * cuerpos.length) / bars))
    let suma = 0
    for (let k = desde; k < hasta && k < cuerpos.length; k += 1) suma += cuerpos[k]
    barras[b] = Math.min(100, Math.max(1, Math.round((100 * suma) / (hasta - desde) / maximo)))
  }
  return Uint8Array.from(barras)
}

/**
 * Quita "sound-sha256" del EXIF 0x5741 del WebP. Se usa en el modo
 * «sticker + audio separado» para que el receptor no muestre un icono de
 * sonido que no corresponde: el audio viaja como nota de voz aparte.
 * Si el WebP no tiene EXIF de WhatsApp, devuelve una copia intacta.
 */
export function stripSoundMetadata(webpBuffer) {
  const data = Buffer.isBuffer(webpBuffer) ? webpBuffer : Buffer.from(webpBuffer)
  if (data.length < 12 || data.toString('ascii', 0, 4) !== 'RIFF' ||
      data.toString('ascii', 8, 12) !== 'WEBP') {
    return data
  }

  const chunkEn = (inicio, fin) => ({
    id: data.toString('ascii', inicio, inicio + 4),
    size: data.readUInt32LE(inicio + 4),
    inicio,
    fin
  })

  const chunks = []
  let offset = 12
  while (offset + 8 <= data.length) {
    const tam = data.readUInt32LE(offset + 4)
    const fin = offset + 8 + tam + (tam & 1)
    if (fin > data.length) return data
    chunks.push(chunkEn(offset, fin))
    offset = fin
  }

  const exif = chunks.find((c) => c.id === 'EXIF')
  if (!exif) return data

  const payload = data.subarray(exif.inicio + 8, exif.inicio + 8 + exif.size)
  let jsonInicio = -1
  let jsonFin = -1

  if (payload.length >= 26 && payload.toString('ascii', 0, 2) === 'MM') {
    // TIFF big-endian escrito por SoundStickerWriter: un IFD con tag 0x5741.
    const ifd = payload.readUInt32BE(4)
    if (ifd + 2 <= payload.length) {
      const entradas = payload.readUInt16BE(ifd)
      for (let e = 0; e < entradas; e += 1) {
        const p = ifd + 2 + e * 12
        if (p + 12 > payload.length) break
        if (payload.readUInt16BE(p) !== 0x5741) continue
        const tipo = payload.readUInt16BE(p + 2)
        const cuenta = payload.readUInt32BE(p + 4)
        const valor = payload.readUInt32BE(p + 8)
        if (tipo === 7 && valor + cuenta <= payload.length) {
          jsonInicio = valor
          jsonFin = valor + cuenta
        }
        break
      }
    }
  } else if (payload.toString('ascii', 0, 6) === 'Exif\0\0') {
    const inicio = payload.indexOf(0x7b)
    const fin = payload.lastIndexOf(0x7d)
    if (inicio >= 0 && fin > inicio) {
      jsonInicio = inicio
      jsonFin = fin + 1
    }
  }

  if (jsonInicio < 0) return data
  let meta
  try {
    meta = JSON.parse(payload.toString('utf8', jsonInicio, jsonFin))
  } catch {
    return data
  }
  if (!meta || !Object.prototype.hasOwnProperty.call(meta, 'sound-sha256')) {
    return data
  }
  delete meta['sound-sha256']
  const nuevoJson = Buffer.from(JSON.stringify(meta), 'utf8')

  let nuevoPayload
  if (payload.toString('ascii', 0, 2) === 'MM') {
    const cabecera = Buffer.alloc(26)
    payload.copy(cabecera, 0, 0, 12)
    cabecera.writeUInt16BE(7, 12) // tipo UNDEFINED, como el EXIF original
    cabecera.writeUInt32BE(nuevoJson.length, 14)
    cabecera.writeUInt32BE(26, 18)
    cabecera.writeUInt32BE(0, 22)
    nuevoPayload = Buffer.concat([cabecera, nuevoJson])
  } else {
    nuevoPayload = Buffer.concat([
      payload.subarray(0, jsonInicio),
      nuevoJson,
      payload.subarray(jsonFin)
    ])
  }

  const partes = []
  const cabeceraRiff = Buffer.alloc(12)
  data.copy(cabeceraRiff, 0, 0, 12)
  partes.push(cabeceraRiff)
  for (const c of chunks) {
    if (c !== exif) {
      partes.push(data.subarray(c.inicio, c.fin))
      continue
    }
    const nueva = Buffer.alloc(8 + nuevoPayload.length + (nuevoPayload.length & 1))
    nueva.write('EXIF', 0, 'ascii')
    nueva.writeUInt32LE(nuevoPayload.length, 4)
    nuevoPayload.copy(nueva, 8)
    partes.push(nueva)
  }
  const salida = Buffer.concat(partes)
  salida.writeUInt32LE(salida.length - 8, 4)
  return marcarFlagExif(salida)
}

/**
 * Lee el lienzo real del WebP extendido (VP8X). WhatsApp usa width/height
 * para validar el sticker; declarar 512 cuando el archivo es 384 puede hacer
 * que lo rechace o lo muestre mal.
 */
export function webpDimensions(buffer) {
  const data = Buffer.isBuffer(buffer) ? buffer : Buffer.from(buffer)
  const chunks = chunksWebp(data)
  const vp8x = chunks && chunks.find((c) => c.id === 'VP8X')
  if (!vp8x || vp8x.size < 10) return null
  const base = vp8x.inicio + 8
  const width = data[base + 4] | (data[base + 5] << 8) | (data[base + 6] << 16)
  const height = data[base + 7] | (data[base + 8] << 8) | (data[base + 9] << 16)
  return width > 0 && height > 0 ? { width: width + 1, height: height + 1 } : null
}

/** Duración real de la animación WebP sumando los ANMF. */
export function webpDurationMs(buffer) {
  const data = Buffer.isBuffer(buffer) ? buffer : Buffer.from(buffer)
  const chunks = chunksWebp(data)
  if (!chunks) return 0
  let total = 0
  for (const c of chunks) {
    if (c.id !== 'ANMF' || c.size < 16) continue
    const p = c.inicio + 8 + 12
    total += data[p] | (data[p + 1] << 8) | (data[p + 2] << 16)
  }
  return total
}

/** Hash de audio declarado en el EXIF 0x5741, o null. */
export function soundShaDeclarado(buffer) {
  const data = Buffer.isBuffer(buffer) ? buffer : Buffer.from(buffer)
  const chunks = chunksWebp(data)
  const exif = chunks && chunks.find((c) => c.id === 'EXIF')
  if (!exif) return null
  const meta = leerMetaExif(data.subarray(exif.inicio + 8, exif.inicio + 8 + exif.size))
  return meta && typeof meta['sound-sha256'] === 'string' ? meta['sound-sha256'] : null
}

/**
 * Valida un par completo antes de enviar: WebP animado, Ogg íntegro, hash
 * EXIF igual al SHA-256 de su Ogg y duración del audio igual a la del
 * sticker (igualdad exacta, 0 ms). Un par roto no debe enviarse mudo.
 */
/** Límite estricto del WebP animado: 499 KiB = 510976 bytes (única constante,
 * alineada con AnimatedWebpEncoder.MAX_BYTES en la app). */
export const WEBP_MAX_BYTES = 510976

export function validarParBuffers(webpBuffer, audioBuffer) {
  const webp = Buffer.isBuffer(webpBuffer) ? webpBuffer : Buffer.from(webpBuffer || [])
  const audio = Buffer.isBuffer(audioBuffer) ? audioBuffer : Buffer.from(audioBuffer || [])
  const fallo = (motivo) => ({ ok: false, motivo, webpMs: 0, audioMs: 0 })
  if (!webp.length) return fallo('falta el WebP')
  if (!audio.length) return fallo('falta el audio Ogg')
  if (webp.length > WEBP_MAX_BYTES) return fallo(`el WebP supera ${WEBP_MAX_BYTES} bytes (${webp.length})`)
  const webpMs = webpDurationMs(webp)
  if (webpMs <= 0) return fallo('el WebP no es animado o no declara duración')
  const dimensiones = webpDimensions(webp)
  if (!dimensiones || dimensiones.width !== 512 || dimensiones.height !== 512) {
    return fallo(`el WebP no es 512×512 (${dimensiones ? dimensiones.width + '×' + dimensiones.height : 'sin VP8X'})`)
  }
  const ogg = validateOggOpus(audio)
  if (!ogg.ok) return fallo(`Ogg/Opus rechazado: ${ogg.motivo}`)
  const audioMs = Math.round(ogg.durationSeconds * 1000)
  const declarado = soundShaDeclarado(webp)
  const real = createHash('sha256').update(audio).digest('base64')
  // Sin hash declarado el emisor lo inyecta en memoria (pares de FFmpeg);
  // con hash declarado distinto, el par está cruzado y no debe enviarse.
  if (declarado && declarado !== real) {
    return fallo('el EXIF declara el hash de otro audio')
  }
  if (audioMs !== webpMs) {
    return fallo(`duración del audio (${audioMs} ms) distinta de la del sticker (${webpMs} ms)`)
  }
  return { ok: true, motivo: '', webpMs, audioMs }
}

function chunksWebp(data) {  if (data.length < 12 || data.toString('ascii', 0, 4) !== 'RIFF' ||
      data.toString('ascii', 8, 12) !== 'WEBP') {
    return null
  }
  const chunks = []
  let offset = 12
  while (offset + 8 <= data.length) {
    const id = data.toString('ascii', offset, offset + 4)
    const size = data.readUInt32LE(offset + 4)
    const fin = offset + 8 + size + (size & 1)
    if (fin > data.length) return null
    chunks.push({ id, size, inicio: offset, fin })
    offset = fin
  }
  return chunks
}

/** Lee el JSON del EXIF 0x5741 (formato WhatsApp) o de un EXIF genérico. */
function leerMetaExif(payload) {
  let inicio = -1
  let fin = -1
  if (payload.length >= 26 && payload.toString('ascii', 0, 2) === 'MM') {
    const ifd = payload.readUInt32BE(4)
    if (ifd + 2 <= payload.length) {
      const entradas = payload.readUInt16BE(ifd)
      for (let e = 0; e < entradas; e += 1) {
        const p = ifd + 2 + e * 12
        if (p + 12 > payload.length) break
        if (payload.readUInt16BE(p) !== 0x5741) continue
        const tipo = payload.readUInt16BE(p + 2)
        const cuenta = payload.readUInt32BE(p + 4)
        const valor = payload.readUInt32BE(p + 8)
        if (tipo === 7 && valor + cuenta <= payload.length) {
          inicio = valor
          fin = valor + cuenta
        }
        break
      }
    }
  } else if (payload.toString('ascii', 0, 6) === 'Exif\0\0') {
    inicio = payload.indexOf(0x7b)
    fin = payload.lastIndexOf(0x7d)
    if (inicio >= 0 && fin > inicio) fin += 1
  }
  if (inicio < 0 || fin <= inicio) return null
  try {
    const meta = JSON.parse(payload.toString('utf8', inicio, fin))
    return meta && typeof meta === 'object' && !Array.isArray(meta) ? meta : null
  } catch {
    return null
  }
}

/** Cabecera TIFF big-endian con un único tag 0x5741, igual que WhatsApp. */
function exifWhatsApp(meta) {
  const json = Buffer.from(JSON.stringify(meta), 'utf8')
  const cabecera = Buffer.alloc(26)
  cabecera.write('MM', 0, 'ascii')
  cabecera.writeUInt16BE(0x002a, 2)
  cabecera.writeUInt32BE(8, 4)
  cabecera.writeUInt16BE(1, 8)
  cabecera.writeUInt16BE(0x5741, 10)
  cabecera.writeUInt16BE(7, 12)
  cabecera.writeUInt32BE(json.length, 14)
  cabecera.writeUInt32BE(26, 18)
  cabecera.writeUInt32BE(0, 22)
  return Buffer.concat([cabecera, json])
}

/**
 * Garantiza que el WebP declara el SHA-256 real del Ogg/Opus en su EXIF
 * 0x5741. Los pares generados por FFmpeg no traen ese metadato y WhatsApp
 * puede mostrarlos como sticker mudo. Es reversible: no toca el archivo en
 * disco, solo el buffer que se sube.
 */
export function withSoundMetadata(webpBuffer, soundSha256Base64, options = {}) {
  const data = Buffer.isBuffer(webpBuffer) ? webpBuffer : Buffer.from(webpBuffer)
  const chunks = chunksWebp(data)
  if (!chunks || !soundSha256Base64) return data

  const exif = chunks.find((c) => c.id === 'EXIF')
  let meta = exif
    ? leerMetaExif(data.subarray(exif.inicio + 8, exif.inicio + 8 + exif.size)) || {}
    : {}
  meta = { ...meta }
  meta['sound-sha256'] = soundSha256Base64
  if (!meta.emojis) meta.emojis = [options.emoji || '🔊']
  if (!meta['sticker-pack-name']) {
    meta['sticker-pack-name'] = options.packName || 'Laboratorio de stickers'
  }
  if (!meta['sticker-pack-publisher']) {
    meta['sticker-pack-publisher'] = options.publisher || 'Laboratorio de stickers'
  }

  return escribirExif(data, meta)
}

/**
 * Escribe un EXIF 0x5741 completo sustituyendo el anterior. Conserva todos
 * los chunks de imagen y audio del WebP; solo cambia el bloque de metadatos.
 */
function escribirExif(data, meta) {
  const chunks = chunksWebp(data)
  if (!chunks) return data
  const payload = exifWhatsApp(meta)
  const nuevo = Buffer.alloc(8 + payload.length + (payload.length & 1))
  nuevo.write('EXIF', 0, 'ascii')
  nuevo.writeUInt32LE(payload.length, 4)
  payload.copy(nuevo, 8)

  const partes = [data.subarray(0, 12)]
  let vp8x = false
  for (const c of chunks) {
    if (c.id === 'EXIF') continue
    if (c.id === 'VP8X') vp8x = true
    partes.push(data.subarray(c.inicio, c.fin))
  }
  // El contenedor WebP recomienda EXIF después de la imagen (ANIM/ANMF);
  // es el orden que usa WhatsApp y evita lectores que se detienen antes.
  if (!vp8x) return data
  partes.push(nuevo)
  const salida = Buffer.concat(partes)
  salida.writeUInt32LE(salida.length - 8, 4)
  return marcarFlagExif(salida)
}

/**
 * Escribe el nombre visible y el editor en el EXIF 0x5741 sin tocar el
 * `sound-sha256` ni ningún otro campo. Sirve para el modo «sticker+audio
 * separado», donde el WebP no pasa por withSoundMetadata.
 */
export function withDisplayName(webpBuffer, packName, publisher) {
  const data = Buffer.isBuffer(webpBuffer) ? webpBuffer : Buffer.from(webpBuffer)
  const chunks = chunksWebp(data)
  if (!chunks) return data
  const exif = chunks.find((c) => c.id === 'EXIF')
  const meta = exif
    ? leerMetaExif(data.subarray(exif.inicio + 8, exif.inicio + 8 + exif.size)) || {}
    : {}
  const siguiente = { ...meta }
  if (packName) siguiente['sticker-pack-name'] = packName
  if (publisher) siguiente['sticker-pack-publisher'] = publisher
  if (!siguiente['sticker-pack-name']) return data
  return escribirExif(data, siguiente)
}

/**
 * Activa el bit EXIF (0x08) del chunk VP8X. El contenedor WebP indica con
 * ese bit que el bloque EXIF es válido; si falta, los lectores pueden
 * ignorarlo y WhatsApp trata el sticker como si no tuviera sonido.
 * Solo toca el byte de banderas: el resto del archivo queda intacto.
 */
function marcarFlagExif(salida) {
  const chunks = chunksWebp(salida)
  const vp8x = chunks && chunks.find((c) => c.id === 'VP8X')
  if (vp8x && vp8x.size >= 4) salida[vp8x.inicio + 8] |= 0x08
  return salida
}

function prunePendingCache() {
  const now = Date.now()
  for (const [k, entry] of pendingByEncHash) {
    if (now - entry.createdAt > PENDING_TTL_MS) pendingByEncHash.delete(k)
  }
  while (pendingByEncHash.size > MAX_PENDING_ENTRIES) {
    const oldest = pendingByEncHash.keys().next().value
    pendingByEncHash.delete(oldest)
  }
}

export function registerPendingSoundSticker(stickerMessage, attachment) {
  if (!stickerMessage || typeof stickerMessage !== 'object') {
    throw new Error('stickerMessage es obligatorio')
  }
  if (!attachment?.audioBytes?.length) {
    throw new Error('attachment.audioBytes es obligatorio')
  }
  const entry = {
    audioBytes: Buffer.isBuffer(attachment.audioBytes)
      ? attachment.audioBytes
      : Buffer.from(attachment.audioBytes),
    premium: attachment.premium ?? 0,
    emojis: attachment.emojis ? String(attachment.emojis) : '',
    createdAt: Date.now()
  }
  pendingWeak.set(stickerMessage, entry)
  try {
    Object.defineProperty(stickerMessage, ATTACHMENT_SYMBOL, {
      value: entry,
      enumerable: false,
      configurable: true
    })
  } catch {
    /* objeto congelado: queda el WeakMap */
  }
  if (stickerMessage.fileEncSha256) {
    prunePendingCache()
    const hex = Buffer.from(stickerMessage.fileEncSha256).toString('hex')
    pendingByEncHash.set(hex, entry)
  }
  return entry
}

function lookupPendingAttachment(stickerMessage) {
  if (!stickerMessage || typeof stickerMessage !== 'object') return null
  if (stickerMessage[ATTACHMENT_SYMBOL]) return stickerMessage[ATTACHMENT_SYMBOL]
  if (pendingWeak.has(stickerMessage)) return pendingWeak.get(stickerMessage)
  if (stickerMessage.fileEncSha256) {
    const hex = Buffer.from(stickerMessage.fileEncSha256).toString('hex')
    const entry = pendingByEncHash.get(hex)
    if (entry) {
      if (Date.now() - entry.createdAt <= PENDING_TTL_MS) return entry
      pendingByEncHash.delete(hex)
    }
  }
  return null
}

function cloneMessageOmitting(m, omittedKeys) {
  const rest = Object.create(Object.getPrototypeOf(m) || Object.prototype)
  for (const key of Object.keys(m)) {
    if (!omittedKeys.has(key)) rest[key] = m[key]
  }
  return rest
}

/**
 * Instala el códec del campo 134 sobre el proto de Baileys.
 * Es idempotente: llamarlo dos veces no duplica el parche.
 */
export function installSoundStickerCodec(proto) {
  if (!proto?.Message) throw new Error('proto.Message de Baileys no disponible')
  if (proto.Message[INSTALLED_SYMBOL]) return proto

  const origEncode = proto.Message.encode
  const origDecode = proto.Message.decode
  const hasNativeField134 = Object.prototype.hasOwnProperty.call(
    proto.Message.prototype || {},
    'audioStickerMessage'
  )
  const hasNativeStickerAudio = Object.prototype.hasOwnProperty.call(
    proto.Message.StickerMessage?.prototype || {},
    'audioMessage'
  )

  function writeStickerNodeWithAudio(w, stk, attachment) {
    // Message.stickerMessage (campo 26)
    w.uint32((26 << 3) | 2).fork()
    if (hasNativeStickerAudio) {
      const cleanStk = cloneMessageOmitting(
        stk,
        new Set(['premium', 'emojis', 'audioMessage'])
      )
      proto.Message.StickerMessage.encode(cleanStk, w)
    } else {
      proto.Message.StickerMessage.encode(stk, w)
    }
    const premium = attachment?.premium ?? stk.premium ?? 0
    const emojis = attachment?.emojis ?? stk.emojis ?? ''
    const audioBytes =
      attachment?.audioBytes ||
      (stk.audioMessage
        ? proto.Message.AudioMessage.encode(stk.audioMessage).finish()
        : null)

    // Campos nuevos dentro de StickerMessage.
    w.uint32((24 << 3) | 0).uint32(premium >>> 0)
    if (emojis) w.uint32((25 << 3) | 2).string(String(emojis))
    if (audioBytes && audioBytes.length > 0) {
      w.uint32((26 << 3) | 2).bytes(audioBytes)
    }
    w.ldelim()
  }

  proto.Message.encode = function encodeWithSoundStickers(m, w) {
    if (m && typeof m === 'object') {
      const attachment = m.stickerMessage
        ? lookupPendingAttachment(m.stickerMessage)
        : null
      if (attachment) {
        const rest = cloneMessageOmitting(
          m,
          new Set(['stickerMessage', 'audioStickerMessage'])
        )
        const writer = origEncode.call(this, rest, w)
        // Message.audioStickerMessage (134) → FutureProofMessage.message (1)
        writer.uint32((134 << 3) | 2).fork()
        writer.uint32((1 << 3) | 2).fork()
        writeStickerNodeWithAudio(writer, m.stickerMessage, attachment)
        writer.ldelim()
        writer.ldelim()
        return writer
      }

      if (!hasNativeField134 && m.audioStickerMessage?.message?.stickerMessage) {
        const innerMsg = m.audioStickerMessage.message
        const innerStk = innerMsg.stickerMessage
        const rest = cloneMessageOmitting(m, new Set(['audioStickerMessage']))
        const writer = origEncode.call(this, rest, w)
        writer.uint32((134 << 3) | 2).fork()
        writer.uint32((1 << 3) | 2).fork()
        const innerRest = cloneMessageOmitting(innerMsg, new Set(['stickerMessage']))
        origEncode.call(this, innerRest, writer)
        writeStickerNodeWithAudio(writer, innerStk, null)
        writer.ldelim()
        writer.ldelim()
        return writer
      }
    }
    return origEncode.call(this, m, w)
  }

  proto.Message.decode = function decodeWithSoundStickers(r, l, e) {
    let rawBuf = null
    let startPos = 0
    let endPos = 0
    if (r instanceof Uint8Array) {
      rawBuf = r
      startPos = 0
      endPos = l === undefined ? r.length : l
    } else if (r && r.buf instanceof Uint8Array) {
      rawBuf = r.buf
      startPos = r.pos
      endPos = l === undefined ? r.len : r.pos + l
    }

    const msg = origDecode.call(this, r, l, e)

    if (rawBuf && endPos <= rawBuf.length && endPos > startPos) {
      const topFields = scanWireFields(rawBuf.subarray(startPos, endPos))
      const f134 = topFields.find((f) => f.fieldNum === 134 && f.wireType === 2)
      if (f134) {
        const fpFields = scanWireFields(f134.val)
        const f1 = fpFields.find((f) => f.fieldNum === 1 && f.wireType === 2)
        if (f1) {
          const innerMsg = proto.Message.decode(f1.val)
          const innerFields = scanWireFields(f1.val)
          const f26 = innerFields.find((f) => f.fieldNum === 26 && f.wireType === 2)
          if (f26 && innerMsg.stickerMessage) {
            const stkFields = scanWireFields(f26.val)
            for (const sf of stkFields) {
              if (sf.fieldNum === 24 && sf.wireType === 0) {
                innerMsg.stickerMessage.premium = sf.varintVal
              } else if (sf.fieldNum === 25 && sf.wireType === 2) {
                innerMsg.stickerMessage.emojis = Buffer.from(sf.val).toString('utf8')
              } else if (
                sf.fieldNum === 26 &&
                sf.wireType === 2 &&
                proto.Message.AudioMessage
              ) {
                innerMsg.stickerMessage.audioMessage =
                  proto.Message.AudioMessage.decode(sf.val)
              }
            }
          }
          msg.audioStickerMessage = proto.Message.FutureProofMessage
            ? proto.Message.FutureProofMessage.create({ message: innerMsg })
            : { message: innerMsg }
        }
      }
    }
    return msg
  }

  Object.defineProperty(proto.Message, INSTALLED_SYMBOL, {
    value: true,
    enumerable: false
  })

  return proto
}

/**
 * Envía un sound sticker nativo usando un socket Baileys conectado.
 * Sube el WebP y el Ogg por separado, pero los publica como UN solo mensaje
 * con el campo 134. No genera ni acepta ZIP.
 */

/** true si el WebP es animado de verdad (VP8X/ANIM/ANMF), no por defecto. */
function esWebpAnimado(buffer) {
  const data = Buffer.isBuffer(buffer) ? buffer : Buffer.from(buffer || [])
  if (data.length < 12 || data.toString('ascii', 0, 4) !== 'RIFF' ||
      data.toString('ascii', 8, 12) !== 'WEBP') return false
  let offset = 12
  while (offset + 8 <= data.length) {
    const id = data.toString('ascii', offset, offset + 4)
    const size = data.readUInt32LE(offset + 4)
    if (offset + 8 + size > data.length) break
    if (id === 'ANIM' || id === 'ANMF') return true
    if (id === 'VP8X' && size >= 4 && (data[offset + 8] & 0x02)) return true
    offset += 8 + size + (size & 1)
  }
  return false
}

export async function sendSoundSticker(sock, jid, options = {}) {
  if (!sock || typeof sock.relayMessage !== 'function' || typeof sock.waUploadToServer !== 'function') {
    throw new Error('Se necesita un socket Baileys conectado (relayMessage y waUploadToServer)')
  }
  if (!jid) throw new Error('Falta el destinatario de WhatsApp')

  const baileys = options.baileys || (await import('@whiskeysockets/baileys'))
  const { proto, generateWAMessage, prepareWAMessageMedia } = baileys
  installSoundStickerCodec(proto)

  const webpBuffer = options.webpBuffer
  const audioBuffer = options.audioBuffer
  if (!webpBuffer?.length) throw new Error('Falta el WebP del sticker')
  if (!audioBuffer?.length) throw new Error('Falta el audio Ogg/Opus')
  if (
    webpBuffer.subarray(0, 4).toString('ascii') !== 'RIFF' ||
    webpBuffer.subarray(8, 12).toString('ascii') !== 'WEBP'
  ) {
    throw new Error('El archivo del sticker no es un WebP válido')
  }
  if (audioBuffer.subarray(0, 4).toString('ascii') !== 'OggS') {
    throw new Error('El audio del sound sticker no es un OGG/Opus válido')
  }
  // Ogg es solo el contenedor: el campo 134 exige Opus. Un Ogg/Vorbis con la
  // misma extensión no se reproduce como sound sticker, así que se rechaza
  // antes de subirlo a WhatsApp. También se exige estructura conforme
  // (OpusHead/OpusTags/CRC/EOS/granule): MediaMuxer genera un Ogg que Android
  // tolera pero el reproductor de WhatsApp rechaza.
  const oggValidado = validateOggOpus(audioBuffer)
  if (!oggValidado.ok) {
    throw new Error(`Ogg/Opus inválido para WhatsApp: ${oggValidado.motivo}`)
  }
  // El par completo se valida aquí dentro, no solo en el llamador: tamaño,
  // 512×512, hash EXIF declarado y duración audio = duración sticker. Un
  // par inválido nunca se degrada a sticker mudo.
  const par = validarParBuffers(webpBuffer, audioBuffer)
  if (!par.ok) {
    throw new Error(`Par WebP+Ogg inválido, no se envía: ${par.motivo}`)
  }

  const userJid = sock.authState?.creds?.me?.id || sock.user?.id
  if (!userJid) throw new Error('El socket no tiene una sesión autenticada')

  const emojis = Array.isArray(options.emojis)
    ? options.emojis
    : [options.emojis || '🔊']

  // El EXIF 0x5741 del WebP debe declarar el SHA-256 real del Ogg. Los pares
  // creados por FFmpeg no lo traen; se inyecta en memoria antes de subir.
  const soundSha = createHash('sha256').update(audioBuffer).digest('base64')
  const webpConSonido = withSoundMetadata(webpBuffer, soundSha, {
    emoji: emojis[0],
    packName: options.packName,
    publisher: options.publisher
  })

  // WhatsApp escribe siempre `seconds` y `waveform` en el AudioMessage del
  // sound sticker (FMessageStickerProtobuf). Sin waveform el mensaje puede
  // mostrarse como sticker mudo aunque el Ogg esté bien subido.
  const duracion = oggValidado.durationSeconds || oggDurationSeconds(audioBuffer)
  // Límite del protocolo (residual 95): `seconds` es un uint32 ENTERO
  // en el AudioMessage; no existe campo fraccionario que rellenar y no
  // se inventa ninguno. La mejor representación posible es el entero
  // más cercano a la duración exacta (error máximo de 0,5 s solo en
  // audios no enteros; las duraciones de la app 5/10/20/30 s son
  // exactas y coinciden). La duración exacta viaja en el propio Ogg
  // (granule Opus) y se devuelve aparte en milisegundos
  // (`duracionExactaMs`) para la interfaz y el registro.
  const duracionExactaMs = Math.round((duracion || 0) * 1000)
  const audioSeconds = Math.max(1, Math.round(
    options.audioSeconds != null ? options.audioSeconds : (duracion || 1)
  ))
  const waveform = options.waveform || buildWaveform(audioBuffer)

  const dimensiones = webpDimensions(webpBuffer) || { width: 512, height: 512 }
  const stickerContent = {
    sticker: webpConSonido,
    width: options.width || dimensiones.width,
    height: options.height || dimensiones.height,
    isAnimated: options.isAnimated != null ? Boolean(options.isAnimated) : esWebpAnimado(webpBuffer),
    mimetype: 'image/webp',
    ...(options.mentions?.length ? { mentions: options.mentions } : {})
  }

  const audioPrepared = await prepareWAMessageMedia(
    {
      audio: audioBuffer,
      mimetype: options.audioMimetype || 'audio/ogg; codecs=opus',
      ptt: false,
      seconds: audioSeconds,
      waveform
    },
    {
      upload: sock.waUploadToServer,
      logger: options.logger || sock.logger,
      jid,
      mediaUploadTimeoutMs: options.mediaUploadTimeoutMs
    }
  )
  const audioMsg = audioPrepared.audioMessage
  if (!audioMsg) throw new Error('WhatsApp no devolvió el audio preparado')
  const audioBytes = proto.Message.AudioMessage.encode(audioMsg).finish()

  const fullMsg = await generateWAMessage(jid, stickerContent, {
    userJid,
    upload: sock.waUploadToServer,
    logger: options.logger || sock.logger,
    quoted: options.quoted,
    ephemeralExpiration: options.ephemeralExpiration,
    mediaUploadTimeoutMs: options.mediaUploadTimeoutMs
  })

  if (!fullMsg.message?.stickerMessage) {
    throw new Error('Baileys no generó el stickerMessage')
  }
  fullMsg.message.stickerMessage.stickerSentTs = Date.now()
  registerPendingSoundSticker(fullMsg.message.stickerMessage, {
    audioBytes,
    premium: options.premium ?? 0,
    emojis: emojis.join('')
  })

  // Diagnóstico opcional: serializa el mensaje tal como lo verá relayMessage y
  // deja un JSON con los campos reales. No modifica el envío.
  if (options.debugDump) {
    try {
      const encoded = proto.Message.encode(fullMsg.message).finish()
      const decodificado = proto.Message.decode(encoded)
      const sticker = decodificado?.audioStickerMessage?.message?.stickerMessage
      const audioMsgDec = sticker?.audioMessage
      const b64 = (v) => (v ? Buffer.from(v).toString('base64') : null)
      const datos = {
        messageId: fullMsg.key.id,
        jid,
        bytes: encoded.length,
        camposRaiz: scanWireFields(encoded).map((f) => f.fieldNum),
        audioSticker: Boolean(decodificado?.audioStickerMessage),
        sticker: Boolean(sticker),
        stickerCampos: sticker
          ? {
              premium: sticker.premium,
              emojis: sticker.emojis,
              isAnimated: sticker.isAnimated,
              mimetype: sticker.mimetype,
              fileSha256: b64(sticker.fileSha256),
              fileEncSha256: b64(sticker.fileEncSha256)
            }
          : null,
        audio: audioMsgDec
          ? {
              ptt: audioMsgDec.ptt === true,
              seconds: audioMsgDec.seconds,
              mimetype: audioMsgDec.mimetype,
              fileLength: audioMsgDec.fileLength,
              fileSha256: b64(audioMsgDec.fileSha256),
              fileEncSha256: b64(audioMsgDec.fileEncSha256),
              mediaKey: b64(audioMsgDec.mediaKey),
              url: audioMsgDec.url || null,
              directPath: audioMsgDec.directPath || null,
              waveformBytes: audioMsgDec.waveform
                ? Buffer.from(audioMsgDec.waveform).length
                : 0
            }
          : null,
        ogg: {
          valido: oggValidado.ok,
          motivo: oggValidado.motivo,
          paginas: oggValidado.pages,
          paquetes: oggValidado.packets,
          eos: oggValidado.eos,
          duracionSegundos: Number(duracion.toFixed(3))
        },
        audioSha256Local: b64(createHash('sha256').update(audioBuffer).digest())
      }
      fs.writeFileSync(options.debugDump, JSON.stringify(datos, null, 2))
    } catch (e) {
      try {
        fs.writeFileSync(
          options.debugDump,
          JSON.stringify({ error: e.message, messageId: fullMsg.key.id })
        )
      } catch {
        /* el diagnóstico nunca debe impedir el envío */
      }
    }
  }

  // Verificación final del mensaje EXACTO que se va a transmitir: si el
  // códec no adjuntó el audio (campo 134 ausente o hash distinto), se
  // aborta con error en vez de enviar un sticker mudo en silencio.
  {
    const codificado = proto.Message.encode(fullMsg.message).finish()
    const f134 = scanWireFields(codificado).find((f) => f.fieldNum === 134)
    const f1 = f134 && scanWireFields(f134.val).find((f) => f.fieldNum === 1)
    const f26 = f1 && scanWireFields(f1.val).find((f) => f.fieldNum === 26)
    const campoAudio = f26 && scanWireFields(f26.val).find((f) => f.fieldNum === 26)
    if (!campoAudio) {
      throw new Error('el mensaje codificado no contiene el audio integrado (campo 134)')
    }
    const audioDecodificado = proto.Message.AudioMessage.decode(campoAudio.val)
    const shaTransmitido = audioDecodificado.fileSha256
      ? Buffer.from(audioDecodificado.fileSha256).toString('base64')
      : null
    const shaEsperado = createHash('sha256').update(audioBuffer).digest('base64')
    if (shaTransmitido !== shaEsperado) {
      throw new Error('el audio del mensaje no corresponde a este sticker')
    }
  }

  try {
    await sock.relayMessage(jid, fullMsg.message, {
      messageId: fullMsg.key.id,
      useCachedGroupMetadata: options.useCachedGroupMetadata,
      statusJidList: options.statusJidList
    })
  } catch (e) {
    // A partir de relayMessage la aceptación es desconocida: WhatsApp pudo
    // aceptar el mensaje aunque el socket cayera. Se marca «incierto» para
    // que nadie lo reintente automáticamente y lo duplique.
    e.incierto = true
    e.posibleEnvio = true
    e.messageIdPosible = fullMsg.key.id
    throw e
  }

  const jidUsado = fullMsg.key.remoteJid || jid
  return {
    messageId: fullMsg.key.id,
    // Se conserva el mensaje completo para responder a solicitudes de
    // reenvío (retry receipts) sin volver a subir los archivos.
    message: fullMsg,
    jidUsado,
    hasAudio: true,
    isAnimated: stickerContent.isAnimated,
    width: stickerContent.width,
    height: stickerContent.height,
    webpBytes: webpBuffer.length,
    audioBytes: audioBuffer.length,
    audioSeconds,
    duracionExactaMs,
    duracionExactaSegundos: duracion,
    waveformBytes: waveform.length,
    emojis
  }
}
