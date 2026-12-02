#!/usr/bin/env node
/**
 * Puente de escritorio/Termux para enviar un sound sticker NATIVO de WhatsApp
 * (campo 134: WebP animado + Ogg/Opus en UN solo mensaje) con Baileys 7.x.
 *
 * La app Android ya hace esto desde su terminal interna:
 *   sticker whatsapp enviar-audio --video VIDEO.mp4 --chat 5215512345678
 *
 * Este puente sirve para probar el mismo protocolo desde Termux. No usa ZIP
 * en el flujo nuevo; el --zip se conserva solo para archivos antiguos.
 *
 * Uso:
 *   node bridge.js --video VIDEO.mp4 [--audio AUDIO.mp3] --to 5215512345678
 *   node bridge.js --webp sticker.webp --ogg sticker.ogg --to 5215512345678
 *   node bridge.js --webp sticker.webp --ogg sticker.ogg --grupo "Mi grupo"
 *   node bridge.js --zip STK_PK-....zip --to 5215512345678   (compatibilidad)
 *
 * --to es el número internacional con prefijo de país, solo dígitos:
 *   52 = México, 1 = EE. UU./Canadá, 34 = España, 57 = Colombia…
 *   Ejemplo: 5215512345678 = país 52 + número 15512345678.
 *   Se aceptan +, espacios y guiones; el script los elimina y comprueba con
 *   WhatsApp que la cuenta exista antes de enviar.
 *
 * La primera vez muestra un QR. La sesión se guarda en .auth/.
 */
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import makeWASocket, {
  useMultiFileAuthState,
  DisconnectReason,
  proto,
  generateWAMessage,
  prepareWAMessageMedia
} from '@whiskeysockets/baileys'
import qrcode from 'qrcode-terminal'
import { sendSoundSticker } from '../terminal/sound-sticker.mjs'

const BAILEYS = { proto, generateWAMessage, prepareWAMessageMedia }

const args = process.argv.slice(2)
const get = (name, fallback = '') => {
  const index = args.indexOf(name)
  return index >= 0 && args[index + 1] ? args[index + 1] : fallback
}
const flag = (name) => args.includes(name)

if (flag('--help') || flag('-h') || args.length === 0) {
  console.log(`Uso:
  node bridge.js --video VIDEO.mp4 [--audio AUDIO.mp3] --to NUMERO
  node bridge.js --webp sticker.webp --ogg sticker.ogg --to NUMERO
  node bridge.js --webp sticker.webp --ogg sticker.ogg --grupo "NOMBRE"
  node bridge.js --zip ANTIGUO.zip --to NUMERO

--to  Número internacional con prefijo de país, solo dígitos.
      Ejemplo: 5215512345678 (52 país + 15512345678 número).
      También se acepta un JID: 5215512345678@s.whatsapp.net
      Con «--to yo» se envía a tu propio chat, sin escribir el número.

--video/--audio  Genera el WebP 512×512 a 15 fps y el Ogg/Opus 48 kHz mono
                 con el ffmpeg del sistema. El audio se alinea a la animación.
--webp/--ogg     Envía un par ya generado (por ejemplo, por la app Android).
--grupo          Busca el grupo por nombre en lugar de --to.`)
  process.exit(0)
}

const to = get('--to')
const grupo = get('--grupo')
if ((!to && !grupo) || (to && grupo)) {
  console.error('Indica un solo destino: --to NUMERO o --grupo "NOMBRE".')
  process.exit(1)
}

function normalizarNumero(valor) {
  if (valor.includes('@')) return valor
  const digitos = valor.replace(/[^0-9]/g, '')
  if (digitos.length < 8 || digitos.length > 15) return null
  return `${digitos}@s.whatsapp.net`
}

function ffmpeg(...argumentos) {
  execFileSync('ffmpeg', ['-hide_banner', '-loglevel', 'error', '-y', ...argumentos], {
    stdio: 'inherit'
  })
}

function duracionReal(archivo) {
  try {
    const salida = execFileSync(
      'ffprobe',
      ['-v', 'error', '-show_entries', 'format=duration', '-of', 'default=nw=1:nk=1', archivo],
      { encoding: 'utf8' }
    ).trim()
    const valor = Number(salida)
    return Number.isFinite(valor) && valor > 0 ? valor.toFixed(2) : null
  } catch {
    return null
  }
}

/** Genera el par WebP + OGG con FFmpeg, sin ZIP. */
function generarPar(video, audioFuente, duracion) {
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'sound-sticker-'))
  const webp = path.join(temp, 'sound_sticker.webp')
  const ogg = path.join(temp, 'sound_sticker.ogg')
  console.log(`Generando WebP 512×512 a 15 fps (${duracion} s)…`)
  ffmpeg(
    '-t', String(duracion),
    '-i', video,
    '-an',
    '-vf', 'fps=15,scale=512:512:force_original_aspect_ratio=increase,crop=512:512',
    '-c:v', 'libwebp_anim',
    '-quality', '82',
    '-loop', '0',
    '-f', 'webp',
    webp
  )
  const real = duracionReal(webp) || String(duracion)
  console.log(`Alineando audio a ${real} s…`)
  ffmpeg(
    '-i', audioFuente || video,
    '-vn',
    '-af', 'apad',
    '-t', real,
    '-c:a', 'libopus',
    '-b:a', '96k',
    '-ar', '48000',
    '-ac', '1',
    '-f', 'ogg',
    ogg
  )
  return { webp, ogg, temp }
}

/** Compatibilidad: extrae sound_sticker.webp + sound_sticker.ogg de un ZIP. */
function extraerZip(zip) {
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'sound-sticker-zip-'))
  execFileSync('unzip', ['-o', zip, '-d', temp], { stdio: 'ignore' })
  const webp = path.join(temp, 'sound_sticker.webp')
  const ogg = path.join(temp, 'sound_sticker.ogg')
  if (!fs.existsSync(webp) || !fs.existsSync(ogg)) {
    throw new Error('El ZIP no contiene sound_sticker.webp + sound_sticker.ogg')
  }
  return { webp, ogg, temp }
}

let par
let limpiar = null
if (get('--webp') || get('--ogg')) {
  const webp = get('--webp')
  const ogg = get('--ogg')
  if (!webp || !ogg) {
    console.error('Indica los dos archivos: --webp y --ogg.')
    process.exit(1)
  }
  if (!fs.existsSync(webp) || !fs.existsSync(ogg)) {
    console.error('No existe el WebP o el OGG indicado.')
    process.exit(1)
  }
  par = { webp, ogg }
} else if (get('--zip')) {
  const zip = get('--zip')
  if (!fs.existsSync(zip)) {
    console.error('No existe el ZIP:', zip)
    process.exit(1)
  }
  console.log('AVISO: --zip es compatibilidad; el flujo nuevo genera WebP+OGG directos.')
  par = extraerZip(zip)
  limpiar = par.temp
} else if (get('--video')) {
  const video = get('--video')
  if (!fs.existsSync(video)) {
    console.error('No existe el vídeo:', video)
    process.exit(1)
  }
  const audio = get('--audio')
  if (audio && !fs.existsSync(audio)) {
    console.error('No existe el audio:', audio)
    process.exit(1)
  }
  const duracion = Number(get('--duracion', '5'))
  if (!Number.isInteger(duracion) || duracion < 1 || duracion > 10) {
    console.error('--duracion debe ser un entero entre 1 y 10 segundos.')
    process.exit(1)
  }
  par = generarPar(video, audio, duracion)
  limpiar = par.temp
} else {
  console.error('Indica --video, --webp/--ogg o --zip. Usa --help para ver la ayuda.')
  process.exit(1)
}

const webpBuffer = fs.readFileSync(par.webp)
const audioBuffer = fs.readFileSync(par.ogg)
console.log(`WebP: ${webpBuffer.length} bytes · OGG: ${audioBuffer.length} bytes`)

function validarPar(webp, ogg) {
  if (webp.subarray(0, 4).toString('ascii') !== 'RIFF' ||
      webp.subarray(8, 12).toString('ascii') !== 'WEBP') {
    throw new Error('El archivo indicado como WebP no lo es.')
  }
  if (ogg.subarray(0, 4).toString('ascii') !== 'OggS') {
    throw new Error('El archivo indicado como OGG/Opus no lo es.')
  }
}
try {
  validarPar(webpBuffer, audioBuffer)
} catch (e) {
  console.error('ERROR:', e.message)
  if (limpiar) fs.rmSync(limpiar, { recursive: true, force: true })
  process.exit(2)
}

if (flag('--dry-run')) {
  console.log('DRY-RUN: par generado y validado; no se conecta a WhatsApp.')
  console.log(`WebP: ${par.webp}`)
  console.log(`OGG:  ${par.ogg}`)
  if (limpiar) fs.rmSync(limpiar, { recursive: true, force: true })
  process.exit(0)
}

async function main() {
  const { state, saveCreds } = await useMultiFileAuthState(
    path.join(process.cwd(), '.auth')
  )
  const sock = makeWASocket({
    auth: state,
    printQRInTerminal: false,
    markOnlineOnConnect: false
  })
  sock.ev.on('creds.update', saveCreds)

  let enviado = false
  sock.ev.on('connection.update', async (update) => {
    const { connection, lastDisconnect, qr } = update
    if (qr) {
      console.log('Escanea este QR desde WhatsApp > Dispositivos vinculados:')
      qrcode.generate(qr, { small: true })
    }
    if (connection === 'open' && !enviado) {
      enviado = true
      try {
        let jid
        if (grupo) {
          const todos = await sock.groupFetchAllParticipating()
          const buscado = grupo.trim().toLowerCase()
          const coincidencias = Object.values(todos).filter((g) =>
            (g.subject || '').toLowerCase().includes(buscado)
          )
          if (coincidencias.length === 0) {
            throw new Error(`No se encontró ningún grupo que contenga «${grupo}».`)
          }
          if (coincidencias.length > 1) {
            throw new Error(
              'El nombre coincide con varios grupos: ' +
                coincidencias.map((g) => g.subject).join(' · ')
            )
          }
          jid = coincidencias[0].id
        } else if (/^(yo|mismo|mi|mí)$/i.test((to || '').trim())) {
          const numero = (sock.user?.id || '').split(':')[0].split('@')[0]
          if (!numero) {
            throw new Error('No se pudo determinar tu propio número en esta sesión.')
          }
          jid = `${numero}@s.whatsapp.net`
          console.log(`Destino: tu propio chat (${jid})`)
        } else {
          jid = normalizarNumero(to)
          if (!jid) {
            throw new Error(
              'El número debe tener prefijo de país y entre 8 y 15 dígitos. ' +
                'Ejemplo: 5215512345678.'
            )
          }
          if (!to.includes('@') && typeof sock.onWhatsApp === 'function') {
            const [info] = (await sock.onWhatsApp(jid.split('@')[0])) || []
            if (info?.exists === false) {
              throw new Error(`El número ${to} no está registrado en WhatsApp.`)
            }
            if (info?.jid) jid = info.jid
          }
        }

        console.log(`Enviando a ${jid}…`)
        const resultado = await sendSoundSticker(sock, jid, {
          webpBuffer,
          audioBuffer,
          isAnimated: true,
          emojis: ['🔊'],
          baileys: BAILEYS
        })
        console.log('SOUND STICKER ENVIADO')
        console.log(JSON.stringify({
          messageId: resultado.messageId,
          hasAudio: resultado.hasAudio,
          isAnimated: resultado.isAnimated,
          webpBytes: resultado.webpBytes,
          audioBytes: resultado.audioBytes
        }, null, 2))
        setTimeout(() => process.exit(0), 1500)
      } catch (e) {
        console.error('Error enviando:', e.message || e)
        process.exit(1)
      }
    }
    if (connection === 'close') {
      const code = lastDisconnect?.error?.output?.statusCode
      if (code === DisconnectReason.loggedOut) {
        console.error('Sesión cerrada. Borra .auth y vuelve a escanear.')
        process.exit(1)
      }
      console.error('Conexión cerrada, código:', code)
    }
  })
}

main().catch((e) => {
  console.error(e)
  if (limpiar) fs.rmSync(limpiar, { recursive: true, force: true })
  process.exit(1)
})
