// Prueba de protocolo del sound sticker (campo 134) sin red.
// Se ejecuta con el Node.js empaquetado desde $STICKER_HOME/node/.
import * as b from '@whiskeysockets/baileys'
import { sendSoundSticker, scanWireFields } from './sound-sticker.mjs'

const { proto } = b
// Par sintético válido: WebP animado de 5 s y Ogg/Opus mono de 5 s con
// CRC correcto (la validación previa al envío rechaza fixtures falsos).
const tablaCrc = []
for (let n = 0; n < 256; n += 1) {
  let c = n << 24
  for (let k = 0; k < 8; k += 1) c = (c & 0x80000000) ? ((c << 1) ^ 0x04c11db7) : (c << 1)
  tablaCrc.push(c >>> 0)
}
const crcOgg = (buf) => {
  let crc = 0
  for (const b of buf) crc = ((crc << 8) ^ tablaCrc[((crc >>> 24) ^ b) & 0xff]) >>> 0
  return crc
}
const paginaOgg = (flags, granule, seq, cuerpo) => {
  const segs = []
  let resto = cuerpo.length
  while (resto >= 255) { segs.push(255); resto -= 255 }
  segs.push(resto)
  const cab = Buffer.alloc(27 + segs.length)
  cab.write('OggS', 0, 'ascii')
  cab[5] = flags
  cab.writeBigUInt64LE(BigInt(granule), 6)
  cab.writeUInt32LE(0x1234, 14)
  cab.writeUInt32LE(seq, 18)
  cab[26] = segs.length
  segs.forEach((s, i) => { cab[27 + i] = s })
  const pagina = Buffer.concat([cab, cuerpo])
  pagina.writeUInt32LE(crcOgg(pagina), 22)
  return pagina
}
const opusHead = Buffer.alloc(19)
opusHead.write('OpusHead', 0, 'ascii')
opusHead[8] = 1
opusHead[9] = 1 // mono
const oggValido = Buffer.concat([
  paginaOgg(0x02, 0, 0, opusHead),
  paginaOgg(0x00, 0, 1, Buffer.from('OpusTags' + '\0'.repeat(16))),
  paginaOgg(0x04, 240000, 2, Buffer.from([0xfc, 1, 2, 3])) // 5 s a 48 kHz
])

const webpDeTamano = (total) => {
  const anmf = Buffer.alloc(8 + 16)
  anmf.write('ANMF', 0, 'ascii')
  anmf.writeUInt32LE(16, 4)
  anmf[8 + 12] = 5000 & 0xff
  anmf[8 + 13] = (5000 >> 8) & 0xff
  anmf[8 + 14] = (5000 >> 16) & 0xff
  const vp8x = Buffer.alloc(8 + 10)
  vp8x.write('VP8X', 0, 'ascii')
  vp8x.writeUInt32LE(10, 4)
  vp8x[8] = 0x02 // animado
  vp8x.writeUIntLE(511, 8 + 4, 3) // ancho-1
  vp8x.writeUIntLE(511, 8 + 7, 3) // alto-1
  const anim = Buffer.alloc(8 + 6)
  anim.write('ANIM', 0, 'ascii')
  anim.writeUInt32LE(6, 4)
  const relleno = total - 12 - vp8x.length - anim.length - anmf.length - 8
  const junk = Buffer.alloc(8 + relleno)
  junk.write('JUNK', 0, 'ascii')
  junk.writeUInt32LE(relleno, 4)
  const cab = Buffer.alloc(12)
  cab.write('RIFF', 0, 'ascii')
  cab.writeUInt32LE(total - 8, 4)
  cab.write('WEBP', 8, 'ascii')
  return Buffer.concat([cab, vp8x, anim, anmf, junk])
}

const webp = webpDeTamano(4096)
const ogg = oggValido
let capturado = null

const sock = {
  authState: { creds: { me: { id: '5215512345678:1@s.whatsapp.net' } } },
  user: { id: '5215512345678:1@s.whatsapp.net' },
  logger: {
    debug() {}, info() {}, warn() {}, error() {}, trace() {},
    child() { return this }
  },
  waUploadToServer: async (_ruta, opciones) => ({
    mediaUrl: `https://mmg.whatsapp.net/prueba-${opciones.mediaType || 'x'}`,
    directPath: `/v/prueba/${opciones.mediaType || 'x'}`
  }),
  relayMessage: async (jid, mensaje, opciones) => {
    capturado = { jid, mensaje, opciones }
    return 'OK'
  }
}

const resultado = await sendSoundSticker(
  sock,
  '5215512345678@s.whatsapp.net',
  {
    webpBuffer: webp,
    audioBuffer: ogg,
    isAnimated: true,
    emojis: ['🔊'],
    baileys: b
  }
)

if (!capturado) throw new Error('relayMessage no recibió el mensaje')

const bytes = proto.Message.encode(capturado.mensaje).finish()
const f134 = scanWireFields(bytes).find((f) => f.fieldNum === 134)
if (!f134) throw new Error('el mensaje no contiene el campo 134')
const f1 = scanWireFields(f134.val).find((f) => f.fieldNum === 1)
if (!f1) throw new Error('el campo 134 no contiene FutureProofMessage.message')
const f26 = scanWireFields(f1.val).find((f) => f.fieldNum === 26)
if (!f26) throw new Error('no contiene stickerMessage')
const audioField = scanWireFields(f26.val).find((f) => f.fieldNum === 26)
if (!audioField) throw new Error('el sticker no contiene audioMessage')
const audioMsg = proto.Message.AudioMessage.decode(audioField.val)
if (!audioMsg.url) throw new Error('el audio no tiene URL de descarga')

const stickerMsg = proto.Message.decode(f1.val).stickerMessage
if (!stickerMsg?.isAnimated) throw new Error('el sticker no está marcado como animado')
if (stickerMsg.width !== 512 || stickerMsg.height !== 512) {
  throw new Error('el sticker no es 512×512')
}

console.log('PROTOCOLO_OK')
console.log(`mensaje=${resultado.messageId}`)
console.log(`campo134=${f134.fieldNum}`)
console.log(`audio=${audioMsg.mimetype}`)
console.log(`animado=${stickerMsg.isAnimated}`)
console.log(`tamano=${stickerMsg.width}x${stickerMsg.height}`)

// --- Regresión límite WebP (error real 2026-12-14): un WebP válido de
// 500250 bytes está dentro del límite estricto 499 KiB = 510976 bytes y
// debe pasar la validación de envío; uno de 510977 debe seguir bloqueado.
{
  const { validarParBuffers, WEBP_MAX_BYTES } = await import('./sound-sticker.mjs')
  if (WEBP_MAX_BYTES !== 510976) throw new Error(`WEBP_MAX_BYTES=${WEBP_MAX_BYTES}`)
  const dentro = validarParBuffers(webpDeTamano(500250), oggValido)
  if (!dentro.ok) throw new Error(`500250 bytes debe pasar: ${dentro.motivo}`)
  const limite = validarParBuffers(webpDeTamano(510976), oggValido)
  if (!limite.ok) throw new Error(`510976 bytes debe pasar: ${limite.motivo}`)
  const fuera = validarParBuffers(webpDeTamano(510977), oggValido)
  if (fuera.ok || !fuera.motivo.includes('510976')) {
    throw new Error(`510977 bytes debe bloquearse: ${JSON.stringify(fuera)}`)
  }
  console.log('LIMITE_WEBP_OK 500250=pasa 510976=pasa 510977=bloqueado')
}

// --- Regresión duración exacta (2.65.15): audio y sticker deben durar
// exactamente lo mismo; 4950 ms contra 5000 ms se bloquea, y el granule
// con pre-skip (240312 = 312 + 240000) mide exactamente 5000 ms.
{
  const { validarParBuffers } = await import("./sound-sticker.mjs")
  const oggCorto = Buffer.concat([
    paginaOgg(0x02, 0, 0, opusHead),
    paginaOgg(0x00, 0, 1, Buffer.from("OpusTags" + "\0".repeat(16))),
    paginaOgg(0x04, 237600, 2, Buffer.from([0xfc, 1, 2, 3])) // 4950 ms
  ])
  const corto = validarParBuffers(webpDeTamano(4096), oggCorto)
  if (corto.ok) throw new Error("4950 ms contra 5000 ms debe bloquearse")
  const headPreSkip = Buffer.from(opusHead)
  headPreSkip.writeUInt16LE(312, 10)
  const oggPreSkip = Buffer.concat([
    paginaOgg(0x02, 0, 0, headPreSkip),
    paginaOgg(0x00, 0, 1, Buffer.from("OpusTags" + "\0".repeat(16))),
    paginaOgg(0x04, 240312, 2, Buffer.from([0xfc, 1, 2, 3]))
  ])
  const exacto = validarParBuffers(webpDeTamano(4096), oggPreSkip)
  if (!exacto.ok || exacto.audioMs !== 5000 || exacto.webpMs !== 5000) {
    throw new Error("granule con pre-skip debe medir 5000 exactos: " +
      JSON.stringify(exacto))
  }
  console.log("DURACION_EXACTA_OK 4950=bloqueado preskip312=5000")
}
