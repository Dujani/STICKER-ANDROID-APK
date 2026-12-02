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
  Browsers
} from '@whiskeysockets/baileys'
import qrcode from 'qrcode-terminal'
import pino from 'pino'
import fs from 'node:fs'
import path from 'node:path'

const HOME = process.env.STICKER_HOME || path.resolve(process.cwd())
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
    if (creds && creds.me && creds.me.id) {
      return {
        vinculado: true,
        id: creds.me.id,
        nombre: creds.me.name || creds.me.notify || ''
      }
    }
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
  if (digitos.length < 8) return null
  return `${digitos}@s.whatsapp.net`
}

async function enviar() {
  const chat = parametro('--chat')
  const grupo = parametro('--grupo')
  const archivo = parametro('--archivo')
  const texto = parametro('--texto')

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

  let jid = null
  if (chat) {
    jid = jidDeChat(chat)
    if (!jid) {
      error('El contacto debe ser un número con prefijo de país o un JID.')
      return SALIDA_USO
    }
  } else {
    const todos = await sock.groupFetchAllParticipating()
    const buscado = grupo.trim().toLowerCase()
    const coincidencias = Object.values(todos).filter((g) =>
      (g.subject || '').toLowerCase().includes(buscado)
    )
    if (coincidencias.length === 0) {
      error(`No se encontró ningún grupo que contenga «${grupo}».`)
      process.stdout.write('       Consulta «sticker whatsapp grupos».\n')
      return SALIDA_ARCHIVO
    }
    if (coincidencias.length > 1) {
      error('El nombre coincide con varios grupos; sé más específico.')
      for (const g of coincidencias) process.stdout.write(`       ${g.subject}\n`)
      return SALIDA_USO
    }
    jid = coincidencias[0].id
  }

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

const comandos = {
  estado,
  iniciar,
  cerrar,
  grupos,
  enviar
}

const ejecutar = comandos[comando]
if (!ejecutar) {
  error(`El comando de WhatsApp no existe: ${comando || '(vacío)'}`)
  process.stdout.write('       Comandos: estado, iniciar, cerrar, grupos, enviar.\n')
  process.exit(SALIDA_USO)
}

try {
  const codigo = await ejecutar()
  process.exit(codigo ?? SALIDA_OK)
} catch (e) {
  error(e && e.message ? e.message : String(e))
  process.exit(SALIDA_OPERACION)
}
