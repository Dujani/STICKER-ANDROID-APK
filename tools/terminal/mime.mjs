// ============================================================================
// Tipo MIME real de los archivos que envía la CLI de WhatsApp.
// ----------------------------------------------------------------------------
// La extensión sola no basta: un MP4 renombrado a .webp o un archivo de texto
// renombrado a .mp4 no deben anunciarse con un tipo que WhatsApp no reproduce.
// Para los formatos multimedia conocidos se comprueba la firma binaria antes
// de enviar; application/octet-stream queda reservado a lo realmente
// desconocido, nunca a MP3, WebP, OGG, MP4, M4A ni ZIP.
// ============================================================================

import fs from 'node:fs'
import path from 'node:path'

export const UNKNOWN = 'application/octet-stream'
export const WASTICKERS = 'application/wastickers'
export const STK = 'application/x-sticker-whatsapp'
export const ZIP = 'application/zip'
export const WEBP = 'image/webp'
export const PNG = 'image/png'
export const JPEG = 'image/jpeg'
export const GIF = 'image/gif'
export const MP4 = 'video/mp4'
export const WEBM = 'video/webm'
export const MATROSKA = 'video/x-matroska'
export const OGG = 'audio/ogg'
export const MP3 = 'audio/mpeg'
export const M4A = 'audio/mp4'
export const WAV = 'audio/wav'
export const AAC = 'audio/aac'
export const FLAC = 'audio/flac'
export const PDF = 'application/pdf'
export const JSON = 'application/json'
export const TEXT = 'text/plain'

/** MIME por extensión, sin tocar el disco. */
export function forName (name) {
  const lower = String(name || '').toLowerCase()
  if (lower.endsWith('.wastickers')) return WASTICKERS
  if (lower.endsWith('.stk')) return STK
  if (lower.endsWith('.webp')) return WEBP
  if (lower.endsWith('.png')) return PNG
  if (lower.endsWith('.jpg') || lower.endsWith('.jpeg')) return JPEG
  if (lower.endsWith('.gif')) return GIF
  if (lower.endsWith('.mp4')) return MP4
  if (lower.endsWith('.webm')) return WEBM
  if (lower.endsWith('.mkv')) return MATROSKA
  if (lower.endsWith('.ogg') || lower.endsWith('.opus')) return OGG
  if (lower.endsWith('.mp3')) return MP3
  if (lower.endsWith('.m4a')) return M4A
  if (lower.endsWith('.wav')) return WAV
  if (lower.endsWith('.aac')) return AAC
  if (lower.endsWith('.flac')) return FLAC
  if (lower.endsWith('.zip')) return ZIP
  if (lower.endsWith('.pdf')) return PDF
  if (lower.endsWith('.json')) return JSON
  if (lower.endsWith('.txt') || lower.endsWith('.md')) return TEXT
  return UNKNOWN
}

/** MIME deducido de los primeros bytes, o null si no se reconoce. */
export function sniff (file) {
  let h
  try {
    const fd = fs.openSync(file, 'r')
    h = Buffer.alloc(16)
    const n = fs.readSync(fd, h, 0, h.length, 0)
    fs.closeSync(fd)
    if (n < 8) return null
    h = h.subarray(0, n)
  } catch (_) {
    return null
  }
  const ascii = (start, end) => h.subarray(start, end).toString('ascii')

  if (ascii(0, 4) === 'RIFF' && ascii(8, 12) === 'WEBP') return WEBP
  if (ascii(0, 4) === 'RIFF' && ascii(8, 12) === 'WAVE') return WAV
  if (ascii(0, 4) === 'OggS') return OGG
  if (ascii(0, 4) === 'fLaC') return FLAC
  if (ascii(0, 4) === 'GIF8') return GIF
  if (h[0] === 0x89 && ascii(1, 4) === 'PNG' &&
      h[4] === 0x0d && h[5] === 0x0a && h[6] === 0x1a && h[7] === 0x0a) {
    return PNG
  }
  if (h[0] === 0xff && h[1] === 0xd8 && h[2] === 0xff) return JPEG
  if (h[0] === 0x50 && h[1] === 0x4b &&
      (h[2] === 0x03 || h[2] === 0x05 || h[2] === 0x07)) {
    return ZIP
  }
  if (ascii(4, 8) === 'ftyp') {
    const brand = ascii(8, 12).toUpperCase()
    if (brand.startsWith('M4A') || brand.startsWith('F4A')) return M4A
    return MP4
  }
  if (h[0] === 0x1a && h[1] === 0x45 && h[2] === 0xdf && h[3] === 0xa3) {
    return WEBM
  }
  if (ascii(0, 3) === 'ID3') return MP3
  if (h[0] === 0xff && (h[1] & 0xf6) === 0xf0) return AAC
  if (h[0] === 0xff && (h[1] & 0xe0) === 0xe0) return MP3
  if (ascii(0, 5) === '%PDF-') return PDF
  return null
}

function family (mime) {
  const slash = String(mime || '').indexOf('/')
  return slash > 0 ? mime.slice(0, slash) : null
}

function sameFormat (declared, real) {
  if (declared === ZIP || declared === STK || declared === WASTICKERS) {
    return real === ZIP
  }
  if (declared === M4A) return real === M4A || real === MP4
  if (declared === MATROSKA) return real === WEBM || real === MATROSKA
  return declared === real
}

function isMedia (mime) {
  return String(mime || '').startsWith('image/') ||
    String(mime || '').startsWith('video/') ||
    String(mime || '').startsWith('audio/')
}

/**
 * Resuelve y valida el MIME de un archivo existente.
 *
 * Lanza un Error con un mensaje en español si la firma binaria contradice al
 * tipo declarado; nunca devuelve application/octet-stream para un formato que
 * sí se pudo identificar.
 */
export function resolve (file, requested) {
  if (!file || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
    throw new Error('El archivo no existe')
  }
  if (fs.statSync(file).size <= 0) {
    throw new Error('El archivo está vacío')
  }
  let declared = String(requested || '').trim()
  if (!declared || declared === '*/*' || declared === UNKNOWN) {
    declared = forName(path.basename(file))
  }
  const real = sniff(file)
  if (real == null) {
    if (isMedia(declared)) {
      throw new Error(`El archivo no tiene una firma válida para ${declared}; no se enviará como BIN.`)
    }
    return declared
  }
  if (declared === UNKNOWN) return real
  const fd = family(declared)
  const fr = family(real)
  if (fd && fr && fd !== fr) {
    throw new Error(`El contenido real es ${real}, no ${declared}. Corrige la conversión antes de enviar.`)
  }
  const containerOrMedia = isMedia(declared) ||
    declared === ZIP || declared === STK || declared === WASTICKERS
  if (containerOrMedia && !sameFormat(declared, real)) {
    throw new Error(`El archivo se llama ${path.basename(file)} pero contiene ${real}; no se anunciará como ${declared}.`)
  }
  return declared
}
