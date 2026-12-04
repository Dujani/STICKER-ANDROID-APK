// Prueba de protocolo del sound sticker (campo 134) sin red.
// Se ejecuta con el Node.js empaquetado desde $STICKER_HOME/node/.
import * as b from '@whiskeysockets/baileys'
import { sendSoundSticker, scanWireFields } from './sound-sticker.mjs'

const { proto } = b
const webp = Buffer.from('RIFFxxxxWEBPVP8L' + 'x'.repeat(256))
// Ogg con una página Opus válida: el campo 134 exige OpusHead, no solo OggS.
const ogg = Buffer.from('OggS' + 'y'.repeat(20) + 'OpusHead' + 'y'.repeat(230))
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
