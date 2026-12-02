#!/usr/bin/env node
// ============================================================================
// Motor de WhatsApp (Baileys) del Laboratorio de Stickers.
// ----------------------------------------------------------------------------
// Se ejecuta con el Node.js ARM64 empaquetado en lib/ del APK:
//     libnode.so <STICKER_HOME>/node/whatsapp.mjs <comando> [parámetros]
//
// Vincula un DISPOSITIVO SECUNDARIO (multidispositivo): la sesión principal
// del teléfono no se cierra ni se sustituye. Las credenciales se guardan solo
// en el almacén privado de la app.
//
// Comandos: estado | iniciar | cerrar | grupos | enviar
// ============================================================================

import makeWASocket, {
  useMultiFileAuthState,
  DisconnectReason,
  Browsers,
  proto,
  generateWAMessage,
  prepareWAMessageMedia
} from '@whiskeysockets/baileys'
import qrcode from 'qrcode-terminal'
import pino from 'pino'
import fs from 'node:fs'
import path from 'node:path'
import { sendSoundSticker } from './sound-sticker.mjs'

const HOME = process.env.STICKER_HOME || path.resolve(process.cwd())
const BAILEYS = { proto, generateWAMessage, prepareWAMessageMedia }
const WA = path.join(HOME, 'whatsapp')
const AUTH = path.join(WA, 'auth')
const ESTADO = path.join(WA, 'estado.txt')
const BLOQUEO = path.join(WA, 'bloqueo')
fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })

const SALIDA_OK = 0
const SALIDA_USO = 1
const SALIDA_ARCHIVO = 2
const SALIDA_DEPENDENCIA = 3
const SALIDA_OPERACION = 4
const SALIDA_CANCELADA = 5

function error(texto) {
  process.stderr.write(`ERROR: ${texto}\n`)
}
function aviso(texto) {
  process.stdout.write(`AVISO: ${texto}\n`)
}

const args = process.argv.slice(2)
const comando = args.shift() || ''

function parametro(nombre) {
  const i = args.indexOf(nombre)
  return i >= 0 && i + 1 < args.length ? args[i + 1] : null
}
function bandera(nombre) {
  return args.includes(nombre)
}

function credenciales() {
  try {
    const texto = fs.readFileSync(path.join(AUTH, 'creds.json'), 'utf8')
    const creds = JSON.parse(texto)
    // Un QR cancelado deja claves y a veces `me`, pero registered=false.
    // Solo una sesión confirmada por WhatsApp cuenta como vinculada.
    if (creds && creds.registered === true && creds.me && creds.me.id) {
      return {
        vinculado: true,
        id: creds.me.id,
        nombre: creds.me.name || creds.me.notify || ''
      }
    }
    return { vinculado: false, incompleta: Boolean(creds && creds.me && creds.me.id) }
  } catch (_) {
    /* sin credenciales */
  }
  return { vinculado: false }
}

function guardarEstado(texto) {
  try {
    fs.writeFileSync(ESTADO, texto + '\n')
  } catch (_) {
    /* el estado es informativo */
  }
}

function bloquear() {
  try {
    const pid = Number(fs.readFileSync(BLOQUEO, 'utf8').trim())
    if (pid > 0) {
      try {
        process.kill(pid, 0)
        return pid
      } catch (_) {
        /* proceso anterior terminado */
      }
    }
  } catch (_) {
    /* sin bloqueo */
  }
  fs.writeFileSync(BLOQUEO, String(process.pid))
  return 0
}

function desbloquear() {
  try {
    if (Number(fs.readFileSync(BLOQUEO, 'utf8').trim()) === process.pid) {
      fs.unlinkSync(BLOQUEO)
    }
  } catch (_) {
    /* nada que liberar */
  }
}

process.on('exit', desbloquear)
process.on('SIGINT', () => {
  process.stdout.write('\nOperación cancelada.\n')
  process.exit(SALIDA_CANCELADA)
})

function crearSocket(state) {
  return makeWASocket({
    auth: state,
    logger: pino({ level: 'silent' }),
    browser: Browsers.ubuntu('Chrome'),
    syncFullHistory: false,
    markOnlineOnConnect: false,
    generateHighQualityLinkPreview: false
  })
}

/** Espera a que la conexión quede abierta; devuelve el socket listo. */
function esperarConexion(sock, limiteMs) {
  return new Promise((resolve, reject) => {
    let terminado = false
    const limite = setTimeout(() => {
      if (terminado) return
      terminado = true
      reject(new Error('tiempo de espera agotado'))
    }, limiteMs)

    sock.ev.on('connection.update', (u) => {
      if (terminado) return
      if (u.connection === 'open') {
        terminado = true
        clearTimeout(limite)
        resolve(sock)
      } else if (u.connection === 'close') {
        const codigo = u.lastDisconnect?.error?.output?.statusCode
        if (codigo === DisconnectReason.loggedOut) {
          terminado = true
          clearTimeout(limite)
          reject(new Error('la sesión fue cerrada desde el teléfono'))
        }
      }
    })
  })
}

async function estado() {
  const c = credenciales()
  process.stdout.write('ESTADO DE WHATSAPP\n')
  process.stdout.write('──────────────────\n')
  if (c.vinculado) {
    process.stdout.write('Sesión:       VINCULADA\n')
    process.stdout.write(`Dispositivo:  ${c.nombre || 'sin nombre'} (${c.id})\n`)
  } else {
    process.stdout.write('Sesión:       SIN VINCULAR\n')
    if (c.incompleta) {
      process.stdout.write('Aviso:        hay restos de una vinculación cancelada;\n')
      process.stdout.write('              «sticker whatsapp iniciar» la descartará.\n')
    }
    process.stdout.write('Para vincular: sticker whatsapp iniciar\n')
    process.stdout.write('Con código:    sticker whatsapp iniciar --codigo <telefono>\n')
  }
  process.stdout.write('Almacén:      privado de la app (whatsapp/auth)\n')
  process.stdout.write('\nEsto usa un dispositivo secundario: tu sesión principal sigue activa.\n')
  return SALIDA_OK
}

async function iniciar() {
  const telefono = parametro('--codigo')
  const c = credenciales()
  if (c.vinculado) {
    process.stdout.write('La sesión ya está vinculada.\n')
    process.stdout.write(`Dispositivo: ${c.nombre || 'sin nombre'} (${c.id})\n`)
    process.stdout.write('Usa «sticker whatsapp cerrar» para desvincularla.\n')
    return SALIDA_OK
  }
  const otro = bloquear()
  if (otro) {
    error(`Ya hay un proceso de vinculación en curso (pid ${otro}).`)
    return SALIDA_OPERACION
  }

  if (c.incompleta) {
    // Restos de un QR cancelado: se empieza de cero para no reutilizar
    // claves de una vinculación que WhatsApp nunca confirmó.
    fs.rmSync(AUTH, { recursive: true, force: true })
    fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
    process.stdout.write('Se descartó una vinculación incompleta anterior.\n\n')
  }

  if (telefono && !/^[0-9]{8,15}$/.test(telefono.replace(/[^0-9]/g, ''))) {
    error('El número de teléfono debe incluir el prefijo del país y solo dígitos.')
    process.stdout.write('       Ejemplo: sticker whatsapp iniciar --codigo 5215512345678\n')
    return SALIDA_USO
  }

  process.stdout.write('VINCULACIÓN DE WHATSAPP\n')
  process.stdout.write('───────────────────────\n')
  process.stdout.write('Se vinculará este dispositivo como secundario.\n')
  process.stdout.write('Tu sesión principal de WhatsApp NO se cierra.\n\n')

  const { state, saveCreds } = await useMultiFileAuthState(AUTH)
  const sock = crearSocket(state)
  sock.ev.on('creds.update', saveCreds)

  let codigoPedido = false
  let qrImpreso = false
  let resuelto = false

  const pedirCodigo = async () => {
    if (codigoPedido || !telefono) return
    codigoPedido = true
    try {
      const numero = telefono.replace(/[^0-9]/g, '')
      const codigo = await sock.requestPairingCode(numero)
      process.stdout.write('\nCÓDIGO DE VINCULACIÓN\n')
      process.stdout.write(`  ${codigo}\n\n`)
      process.stdout.write('En el teléfono: WhatsApp → Dispositivos vinculados →\n')
      process.stdout.write('Vincular un dispositivo → «Vincular con número de teléfono».\n')
      process.stdout.write(`Introduce el código. Esperando confirmación…\n`)
    } catch (e) {
      error(`No se pudo generar el código: ${e.message}`)
      resuelto = true
      process.exit(SALIDA_OPERACION)
    }
  }

  sock.ev.on('connection.update', async (u) => {
    if (u.qr && !telefono) {
      if (!qrImpreso) {
        process.stdout.write('Escanea este código desde WhatsApp →\n')
        process.stdout.write('Dispositivos vinculados → Vincular un dispositivo.\n\n')
        qrImpreso = true
      } else {
        process.stdout.write('\nEl código anterior caducó; aquí tienes uno nuevo:\n\n')
      }
      qrcode.generate(u.qr, { small: true })
      process.stdout.write('\nEsperando confirmación… (Ctrl+C para cancelar)\n')
    }
    if (u.qr && telefono) await pedirCodigo()
    if (u.connection === 'open') {
      const c2 = credenciales()
      process.stdout.write('\nSESIÓN VINCULADA CORRECTAMENTE\n')
      process.stdout.write(`Dispositivo: ${c2.nombre || 'sin nombre'} (${c2.id})\n`)
      process.stdout.write('La sesión principal del teléfono sigue activa.\n')
      guardarEstado('vinculado')
      resuelto = true
      setTimeout(() => process.exit(SALIDA_OK), 300)
    }
    if (u.connection === 'close') {
      const codigo = u.lastDisconnect?.error?.output?.statusCode
      if (codigo === DisconnectReason.loggedOut) {
        error('WhatsApp rechazó la vinculación (sesión cerrada desde el teléfono).')
        resuelto = true
        process.exit(SALIDA_OPERACION)
      }
    }
  })

  if (telefono) setTimeout(pedirCodigo, 2500)

  setTimeout(() => {
    if (resuelto) return
    error('No se completó la vinculación en el tiempo previsto.')
    process.stdout.write('       Vuelve a intentarlo con «sticker whatsapp iniciar».\n')
    process.exit(SALIDA_OPERACION)
  }, 180000)

  await new Promise(() => {})
}

async function conectarConSesion(limiteMs = 60000) {
  const { state, saveCreds } = await useMultiFileAuthState(AUTH)
  const sock = crearSocket(state)
  sock.ev.on('creds.update', saveCreds)
  await esperarConexion(sock, limiteMs)
  return sock
}

async function cerrar() {
  const c = credenciales()
  if (!c.vinculado) {
    process.stdout.write('No hay ninguna sesión vinculada.\n')
    return SALIDA_OK
  }
  process.stdout.write('Cerrando la sesión de este dispositivo…\n')
  try {
    const sock = await conectarConSesion(45000)
    await sock.logout()
    process.stdout.write('WhatsApp confirmó el cierre de esta sesión.\n')
  } catch (e) {
    aviso(`No se pudo confirmar con el servidor: ${e.message}`)
    process.stdout.write('Se eliminarán las credenciales locales.\n')
  }
  fs.rmSync(AUTH, { recursive: true, force: true })
  fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
  guardarEstado('sin-sesion')
  process.stdout.write('Sesión local eliminada. La sesión principal no se ha tocado.\n')
  return SALIDA_OK
}

async function grupos() {
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    error(`No se pudo conectar: ${e.message}`)
    return SALIDA_OPERACION
  }
  const todos = await sock.groupFetchAllParticipating()
  const lista = Object.values(todos)
  if (lista.length === 0) {
    process.stdout.write('No participas en ningún grupo.\n')
    return SALIDA_OK
  }
  process.stdout.write('GRUPOS DISPONIBLES\n')
  process.stdout.write('──────────────────\n')
  for (const g of lista.sort((a, b) => (a.subject || '').localeCompare(b.subject || ''))) {
    process.stdout.write(`  ${g.subject}\n`)
  }
  return SALIDA_OK
}

function jidDeChat(destino) {
  if (destino.includes('@')) return destino
  const digitos = destino.replace(/[^0-9]/g, '')
  if (digitos.length < 8 || digitos.length > 15) return null
  return `${digitos}@s.whatsapp.net`
}

/** «yo», «mismo» o «mi» = el propio número vinculado, sin escribirlo. */
function esDestinoPropio(destino) {
  return /^(yo|mismo|mi|mí)$/i.test((destino || '').trim())
}

function jidPropio(sock) {
  const id = sock?.user?.id || ''
  const numero = id.split(':')[0].split('@')[0]
  return numero ? `${numero}@s.whatsapp.net` : null
}

/**
 * Resuelve el destinatario. --chat es un número internacional con prefijo de
 * país (solo dígitos; se aceptan +, espacios y guiones). Se normaliza y, si
 * WhatsApp responde, se comprueba que la cuenta exista antes de enviar.
 */
async function resolverJid(sock, chat, grupo) {
  if (chat) {
    if (esDestinoPropio(chat)) {
      const propio = jidPropio(sock)
      if (!propio) {
        error('No se pudo determinar tu propio número en esta sesión.')
        return { jid: null, codigo: SALIDA_OPERACION }
      }
      process.stdout.write(`Destino: tu propio chat (${propio})\n`)
      return { jid: propio, codigo: SALIDA_OK }
    }
    const jid = jidDeChat(chat)
    if (!jid) {
      error('El contacto debe ser un número con prefijo de país (8–15 dígitos).')
      process.stdout.write('       Ejemplo: --chat 5215512345678 (52 país, 155… número).\n')
      return { jid: null, codigo: SALIDA_USO }
    }
    if (!chat.includes('@') && typeof sock.onWhatsApp === 'function') {
      try {
        const numero = chat.replace(/[^0-9]/g, '')
        const [info] = (await sock.onWhatsApp(numero)) || []
        if (info?.exists === false) {
          error(`El número ${numero} no está registrado en WhatsApp.`)
          return { jid: null, codigo: SALIDA_ARCHIVO }
        }
        if (info?.jid) {
          process.stdout.write(`Contacto verificado: ${info.jid}\n`)
          return { jid: info.jid, codigo: SALIDA_OK }
        }
      } catch (e) {
        aviso(`No se pudo verificar el número: ${e.message}`)
      }
    }
    return { jid, codigo: SALIDA_OK }
  }

  const todos = await sock.groupFetchAllParticipating()
  const buscado = grupo.trim().toLowerCase()
  const coincidencias = Object.values(todos).filter((g) =>
    (g.subject || '').toLowerCase().includes(buscado)
  )
  if (coincidencias.length === 0) {
    error(`No se encontró ningún grupo que contenga «${grupo}».`)
    process.stdout.write('       Consulta «sticker whatsapp grupos».\n')
    return { jid: null, codigo: SALIDA_ARCHIVO }
  }
  if (coincidencias.length > 1) {
    error('El nombre coincide con varios grupos; sé más específico.')
    for (const g of coincidencias) process.stdout.write(`       ${g.subject}\n`)
    return { jid: null, codigo: SALIDA_USO }
  }
  return { jid: coincidencias[0].id, codigo: SALIDA_OK }
}

async function enviar() {
  const chat = parametro('--chat')
  const grupo = parametro('--grupo')
  const archivo = parametro('--archivo')
  const texto = parametro('--texto')
  const audio = parametro('--audio')

  if ((!chat && !grupo) || (chat && grupo)) {
    error('Indica un solo destinatario: --chat <número> o --grupo <nombre>.')
    return SALIDA_USO
  }
  if (!archivo) {
    error('Falta --archivo <ruta>.')
    return SALIDA_USO
  }
  if (!fs.existsSync(archivo) || !fs.statSync(archivo).isFile()) {
    error('No se encontró el archivo indicado.')
    process.stdout.write(`       Ruta recibida: ${archivo}\n`)
    return SALIDA_ARCHIVO
  }
  if (audio && (!fs.existsSync(audio) || !fs.statSync(audio).isFile())) {
    error('No se encontró el audio indicado.')
    process.stdout.write(`       Ruta recibida: ${audio}\n`)
    return SALIDA_ARCHIVO
  }
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }

  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const destino = await resolverJid(sock, chat, grupo)
  if (!destino.jid) return destino.codigo
  const jid = destino.jid

  const extension = path.extname(archivo).toLowerCase()
  const contenido = fs.readFileSync(archivo)
  const mensaje = {}
  if (extension === '.webp') {
    mensaje.sticker = contenido
  } else if (extension === '.ogg' || extension === '.opus') {
    mensaje.audio = contenido
    mensaje.mimetype = 'audio/ogg; codecs=opus'
    mensaje.ptt = true
  } else if (['.png', '.jpg', '.jpeg'].includes(extension)) {
    mensaje.image = contenido
    if (texto) mensaje.caption = texto
  } else if (extension === '.mp4') {
    mensaje.video = contenido
    if (texto) mensaje.caption = texto
  } else {
    mensaje.document = contenido
    mensaje.fileName = path.basename(archivo)
    mensaje.mimetype = 'application/octet-stream'
  }

  try {
    if (audio && extension === '.webp') {
      // Un solo mensaje nativo: WebP animado + Ogg/Opus (campo 134).
      const resultado = await sendSoundSticker(sock, jid, {
        webpBuffer: contenido,
        audioBuffer: fs.readFileSync(audio),
        isAnimated: true,
        emojis: ['🔊'],
        baileys: BAILEYS
      })
      process.stdout.write('SOUND STICKER ENVIADO\n')
      process.stdout.write(`Mensaje: ${resultado.messageId}\n`)
      process.stdout.write(`Destino: ${jid}\n`)
      process.stdout.write(`WebP: ${resultado.webpBytes} bytes · ${resultado.width}×${resultado.height}\n`)
      process.stdout.write(`Audio: ${resultado.audioBytes} bytes · integrado en el mensaje\n`)
      return SALIDA_OK
    }

    await sock.sendMessage(jid, mensaje)
    if (texto && extension === '.webp') {
      await sock.sendMessage(jid, { text: texto })
    }
    process.stdout.write('ENVIADO\n')
    process.stdout.write(`Archivo: ${archivo}\n`)
    process.stdout.write(`Destino: ${jid}\n`)
    process.stdout.write('Un archivo por operación, como exige WhatsApp.\n')
    return SALIDA_OK
  } catch (e) {
    error(`WhatsApp rechazó el envío: ${e.message}`)
    return SALIDA_OPERACION
  }
}

/**
 * Envía un par WebP + Ogg/Opus ya generado como UN sound sticker nativo.
 * La CLI interna genera ambos con FFmpeg antes de llamar aquí; nunca hay ZIP.
 */
async function enviarAudio() {
  const chat = parametro('--chat')
  const grupo = parametro('--grupo')
  const webp = parametro('--webp')
  const ogg = parametro('--ogg')

  if ((!chat && !grupo) || (chat && grupo)) {
    error('Indica un solo destinatario: --chat <número> o --grupo <nombre>.')
    return SALIDA_USO
  }
  if (!webp || !ogg) {
    error('Faltan --webp <ruta> y --ogg <ruta>.')
    process.stdout.write('       Genera el par con «sticker audio crear».\n')
    return SALIDA_USO
  }
  for (const [nombre, ruta] of [['WebP', webp], ['audio', ogg]]) {
    if (!fs.existsSync(ruta) || !fs.statSync(ruta).isFile()) {
      error(`No se encontró el ${nombre}: ${ruta}`)
      return SALIDA_ARCHIVO
    }
  }
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }

  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const destino = await resolverJid(sock, chat, grupo)
  if (!destino.jid) return destino.codigo

  try {
    const resultado = await sendSoundSticker(sock, destino.jid, {
      webpBuffer: fs.readFileSync(webp),
      audioBuffer: fs.readFileSync(ogg),
      isAnimated: true,
      emojis: ['🔊'],
      baileys: BAILEYS
    })
    process.stdout.write('SOUND STICKER ENVIADO\n')
    process.stdout.write('─────────────────────\n')
    process.stdout.write(`Mensaje: ${resultado.messageId}\n`)
    process.stdout.write(`Destino: ${destino.jid}\n`)
    process.stdout.write(`WebP: ${resultado.webpBytes} bytes · ${resultado.width}×${resultado.height}\n`)
    process.stdout.write(`Audio: ${resultado.audioBytes} bytes · dentro del mismo mensaje\n`)
    process.stdout.write('Formato: audioStickerMessage (campo 134), sin ZIP.\n')
    return SALIDA_OK
  } catch (e) {
    error(`WhatsApp rechazó el sound sticker: ${e.message}`)
    return SALIDA_OPERACION
  }
}

/**
 * Envía todos los pares WebP + Ogg/Opus de un directorio, en orden.
 * Cada par es un sound sticker nativo independiente; WhatsApp no permite
 * agrupar varios stickers con audio en un solo mensaje.
 */
async function enviarLote() {
  const destinoDir = parametro('--destino')
  const chat = parametro('--chat')
  const grupo = parametro('--grupo')

  if ((!chat && !grupo) || (chat && grupo)) {
    error('Indica un solo destinatario: --chat <número> o --grupo <nombre>.')
    return SALIDA_USO
  }
  if (!destinoDir) {
    error('Falta --destino <directorio> con los pares WebP + OGG.')
    return SALIDA_USO
  }
  if (!fs.existsSync(destinoDir) || !fs.statSync(destinoDir).isDirectory()) {
    error(`No existe el directorio: ${destinoDir}`)
    return SALIDA_ARCHIVO
  }

  const pares = fs
    .readdirSync(destinoDir)
    .filter((n) => n.toLowerCase().endsWith('.webp'))
    .sort()
    .map((n) => ({
      webp: path.join(destinoDir, n),
      ogg: path.join(destinoDir, n.replace(/\.webp$/i, '.ogg'))
    }))
    .filter((p) => fs.existsSync(p.ogg))

  if (pares.length === 0) {
    error('El directorio no contiene pares WebP + OGG.')
    process.stdout.write('       Genera un lote con «sticker audio lote».\n')
    return SALIDA_ARCHIVO
  }
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }

  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const destino = await resolverJid(sock, chat, grupo)
  if (!destino.jid) return destino.codigo

  let enviados = 0
  let fallidos = 0
  process.stdout.write(`LOTE DE SOUND STICKERS (${pares.length})\n`)
  process.stdout.write('──────────────────────────────\n')
  for (let i = 0; i < pares.length; i += 1) {
    const par = pares[i]
    const etiqueta = `[${i + 1}/${pares.length}] ${path.basename(par.webp)}`
    try {
      const resultado = await sendSoundSticker(sock, destino.jid, {
        webpBuffer: fs.readFileSync(par.webp),
        audioBuffer: fs.readFileSync(par.ogg),
        isAnimated: true,
        emojis: ['🔊'],
        baileys: BAILEYS
      })
      enviados += 1
      process.stdout.write(`${etiqueta} → ENVIADO (${resultado.messageId})\n`)
    } catch (e) {
      fallidos += 1
      process.stdout.write(`${etiqueta} → ERROR: ${e.message}\n`)
    }
    await new Promise((r) => setTimeout(r, 1200))
  }

  process.stdout.write('──────────────────────────────\n')
  process.stdout.write(`Enviados: ${enviados} · Fallidos: ${fallidos}\n`)
  if (fallidos > 0) {
    error('Algunos stickers del lote no se pudieron enviar.')
    return SALIDA_OPERACION
  }
  return SALIDA_OK
}

const comandos = {
  estado,
  iniciar,
  cerrar,
  grupos,
  enviar,
  'enviar-audio': enviarAudio,
  'enviar-lote': enviarLote
}

const ejecutar = comandos[comando]
if (!ejecutar) {
  error(`El comando de WhatsApp no existe: ${comando || '(vacío)'}`)
  process.stdout.write('       Comandos: estado, iniciar, cerrar, grupos, enviar, enviar-audio, enviar-lote.\n')
  process.exit(SALIDA_USO)
}

try {
  const codigo = await ejecutar()
  process.exit(codigo ?? SALIDA_OK)
} catch (e) {
  error(e && e.message ? e.message : String(e))
  process.exit(SALIDA_OPERACION)
}
