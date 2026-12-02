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
  fetchLatestWaWebVersion,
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
const VERSION_CACHE = path.join(WA, 'version.json')
const RITMO = path.join(WA, 'ritmo.json')
const CODIGO = path.join(WA, 'codigo.json')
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
function depurar(...partes) {
  if (process.env.STICKER_WA_DEBUG) {
    process.stderr.write(`[debug] ${partes.map((p) => (p instanceof Error ? p.stack : String(p))).join(' ')}\n`)
  }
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

/**
 * Número internacional: solo dígitos y sin el prefijo internacional «00».
 * No se inventa ningún dígito: si el usuario omite el país, WhatsApp
 * rechazará la vinculación y la CLI lo dirá.
 */
function normalizarTelefono(valor) {
  let numero = String(valor || '').replace(/[^0-9]/g, '')
  if (numero.startsWith('00')) numero = numero.slice(2)
  return numero
}

/** Código de 8 caracteres en el formato que muestra WhatsApp: ABCD-EFGH. */
function formatearCodigo(codigo) {
  const limpio = String(codigo || '').toUpperCase().replace(/[^A-Z0-9]/g, '')
  return limpio.length === 8 ? `${limpio.slice(0, 4)}-${limpio.slice(4)}` : limpio
}

function guardarCodigo(codigo, numero, estado = 'pendiente') {
  try {
    fs.writeFileSync(
      CODIGO,
      JSON.stringify({
        codigo,
        numero,
        estado,
        tiempo: Date.now()
      })
    )
  } catch (_) {
    /* el archivo es informativo: el código ya se imprimió */
  }
}

function borrarCodigo() {
  try {
    fs.rmSync(CODIGO, { force: true })
  } catch (_) {
    /* nada que borrar */
  }
}

function marcarCodigoCancelado() {
  try {
    const actual = JSON.parse(fs.readFileSync(CODIGO, 'utf8'))
    actual.estado = 'cancelado'
    actual.cancelado = Date.now()
    fs.writeFileSync(CODIGO, JSON.stringify(actual))
  } catch (_) {
    /* no había código pendiente */
  }
}

function codigoPendiente() {
  try {
    const actual = JSON.parse(fs.readFileSync(CODIGO, 'utf8'))
    if (actual && actual.codigo && actual.estado === 'pendiente') {
      const edad = Date.now() - Number(actual.tiempo || 0)
      return { ...actual, edad }
    }
  } catch (_) {
    /* sin código */
  }
  return null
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

/** Evita dos sockets simultáneos con las mismas credenciales. */
function tomarBloqueo() {
  const otro = bloquear()
  if (otro) {
    error(`Ya hay una operación de WhatsApp en curso (pid ${otro}).`)
    return false
  }
  return true
}

function leerRitmo() {
  try {
    return JSON.parse(fs.readFileSync(RITMO, 'utf8'))
  } catch (_) {
    return {}
  }
}

function fechaHoy() {
  return new Date().toISOString().slice(0, 10)
}

/**
 * Cupo diario conservador. No es una regla de WhatsApp: es un límite propio
 * para no convertir una cuenta nueva en una fuente de mensajes masivos.
 * Se puede ajustar con STICKER_WA_MAX_DIARIO (0 desactiva el límite).
 */
function comprobarCupo() {
  const maximo = Number(process.env.STICKER_WA_MAX_DIARIO || 200)
  const ritmo = leerRitmo()
  const cuenta = ritmo.fecha === fechaHoy() ? Number(ritmo.cuenta || 0) : 0
  if (Number.isFinite(maximo) && maximo > 0 && cuenta >= maximo) {
    throw new Error(`límite diario de ${maximo} envíos alcanzado; inténtalo mañana`)
  }
  return cuenta
}

/**
 * Intervalo mínimo entre envíos con variación aleatoria. WhatsApp puede
 * limitar cuentas que envían en ráfaga; el valor por defecto es 3 s y se
 * puede ajustar con STICKER_WA_ESPERA_MS (nunca por debajo de 1 s).
 */
async function esperarTurno() {
  const minimo = Math.max(1000, Number(process.env.STICKER_WA_ESPERA_MS || 3000))
  const ritmo = leerRitmo()
  const ultimo = Number(ritmo.ultimo || 0)
  const espera = Math.max(0, ultimo + minimo - Date.now())
  if (espera > 0) await dormir(espera + Math.floor(Math.random() * 800))
}

function registrarEnvio() {
  const ritmo = leerRitmo()
  const hoy = fechaHoy()
  const cuenta = ritmo.fecha === hoy ? Number(ritmo.cuenta || 0) : 0
  try {
    fs.writeFileSync(
      RITMO,
      JSON.stringify({ fecha: hoy, cuenta: cuenta + 1, ultimo: Date.now() })
    )
  } catch (_) {
    /* el ritmo es informativo: no bloquea el envío */
  }
}

async function enviarConRitmo(sock, jid, contenido, opciones) {
  comprobarCupo()
  await esperarTurno()
  const resultado = await sock.sendMessage(jid, contenido, opciones)
  registrarEnvio()
  return resultado
}

async function enviarSoundStickerSeguro(sock, jid, opciones) {
  comprobarCupo()
  await esperarTurno()
  const resultado = await sendSoundSticker(sock, jid, opciones)
  registrarEnvio()
  return resultado
}

process.on('exit', desbloquear)
process.on('SIGINT', () => {
  marcarCodigoCancelado()
  process.stdout.write('\nOperación cancelada.\n')
  process.exit(SALIDA_CANCELADA)
})

function dormir(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/** Espera con límite sin dejar un temporizador vivo cuando la promesa gana. */
function conLimite(promesa, ms) {
  return new Promise((resolve, reject) => {
    let hecho = false
    const temporizador = setTimeout(() => {
      if (hecho) return
      hecho = true
      resolve(null)
    }, ms)
    promesa.then(
      (valor) => {
        if (hecho) return
        hecho = true
        clearTimeout(temporizador)
        resolve(valor)
      },
      (fallo) => {
        if (hecho) return
        hecho = true
        clearTimeout(temporizador)
        reject(fallo)
      }
    )
  })
}

/**
 * Versión del cliente web que usa WhatsApp Web.
 *
 * Se consulta la misma fuente que el navegador (`web.whatsapp.com/sw.js`) y
 * se guarda 24 h. Así la primera conexión del día usa la revisión real y las
 * siguientes arrancan sin esperas. Si la consulta falla se usa la última
 * conocida o la que trae Baileys, nunca una versión inventada.
 */
async function versionCliente() {
  try {
    const cache = JSON.parse(fs.readFileSync(VERSION_CACHE, 'utf8'))
    if (
      Array.isArray(cache.version) &&
      Date.now() - Number(cache.tiempo || 0) < 24 * 60 * 60 * 1000
    ) {
      return cache.version
    }
  } catch (_) {
    /* sin caché */
  }

  let version = null
  try {
    const resultado = await conLimite(fetchLatestWaWebVersion(), 4000)
    if (resultado && resultado.isLatest && Array.isArray(resultado.version)) {
      version = resultado.version
    }
  } catch (_) {
    /* sin red o respuesta inesperada */
  }

  if (!version) {
    try {
      const cache = JSON.parse(fs.readFileSync(VERSION_CACHE, 'utf8'))
      if (Array.isArray(cache.version)) version = cache.version
    } catch (_) {
      /* sin caché anterior */
    }
  }

  if (version) {
    try {
      fs.writeFileSync(
        VERSION_CACHE,
        JSON.stringify({ version, tiempo: Date.now() })
      )
    } catch (_) {
      /* la caché es opcional */
    }
  }
  return version || undefined
}

/**
 * Crea el socket con el mismo perfil que WhatsApp Web.
 *
 * · Navegador «Chrome (Ubuntu)»: el teléfono lo muestra como un dispositivo
 *   secundario normal, igual que WhatsApp Web.
 * · Sin historial completo y sin marcar «en línea»: menos tráfico y menos
 *   señales anómalas.
 * · Tiempos y reintentos acotados: nunca se reconecta en bucle cerrado.
 */
function crearSocket(state, version) {
  const opciones = {
    auth: state,
    logger: pino({ level: 'silent' }),
    browser: Browsers.ubuntu('Chrome'),
    syncFullHistory: false,
    markOnlineOnConnect: false,
    generateHighQualityLinkPreview: false,
    connectTimeoutMs: 30000,
    keepAliveIntervalMs: 25000,
    defaultQueryTimeoutMs: 30000,
    retryRequestDelayMs: 2000,
    maxMsgRetryCount: 3,
    emitOwnEvents: false,
    getMessage: async () => undefined
  }
  if (version) opciones.version = version
  return makeWASocket(opciones)
}

class ErrorConexion extends Error {
  constructor(mensaje, tipo, codigo) {
    super(mensaje)
    this.tipo = tipo
    this.codigo = codigo
  }
}

/** Espera a que la conexión quede abierta; devuelve el socket listo. */
function esperarConexion(sock, limiteMs) {
  return new Promise((resolve, reject) => {
    let terminado = false
    const limite = setTimeout(() => {
      if (terminado) return
      terminado = true
      reject(new ErrorConexion('tiempo de espera agotado', 'timeout'))
    }, limiteMs)

    sock.ev.on('connection.update', (u) => {
      if (terminado) return
      if (u.connection === 'open') {
        terminado = true
        clearTimeout(limite)
        resolve(sock)
      } else if (u.connection === 'close') {
        const codigo = u.lastDisconnect?.error?.output?.statusCode
        depurar('conexión cerrada', codigo, u.lastDisconnect?.error)
        terminado = true
        clearTimeout(limite)
        if (codigo === DisconnectReason.loggedOut) {
          reject(new ErrorConexion('la sesión fue cerrada desde el teléfono', 'sesion-cerrada', codigo))
        } else if (codigo === DisconnectReason.restartRequired) {
          reject(new ErrorConexion('el servidor pidió reiniciar la conexión', 'reiniciar', codigo))
        } else {
          reject(
            new ErrorConexion(
              u.lastDisconnect?.error?.message || 'la conexión se cerró',
              'transitoria',
              codigo
            )
          )
        }
      }
    })
  })
}

/** Conecta con la sesión guardada, con reintentos acotados (nunca en bucle). */
async function conectarConSesion(limiteMs = 60000) {
  const version = await versionCliente()
  let ultimo = null
  for (let intento = 1; intento <= 3; intento += 1) {
    const { state, saveCreds } = await useMultiFileAuthState(AUTH)
    const sock = crearSocket(state, version)
    sock.ev.on('creds.update', saveCreds)
    try {
      return await esperarConexion(sock, limiteMs)
    } catch (e) {
      ultimo = e
      try {
        sock.end(undefined)
      } catch (_) {
        /* ya estaba cerrado */
      }
      const recuperable = e.tipo === 'reiniciar' || e.tipo === 'transitoria'
      if (!recuperable || intento === 3) break
      await dormir(1500 * intento)
    }
  }
  throw ultimo || new Error('no se pudo conectar')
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
  const pendiente = codigoPendiente()
  if (pendiente) {
    const segundos = Math.max(0, Math.round(pendiente.edad / 1000))
    process.stdout.write(`Código:       ${pendiente.codigo} (hace ${segundos} s)\n`)
    process.stdout.write('              Si caducó, cancela y vuelve a ejecutar iniciar.\n')
  } else {
    process.stdout.write('Código:       ninguno pendiente\n')
  }
  process.stdout.write('Perfil:       Chrome (Ubuntu), el mismo que WhatsApp Web\n')
  process.stdout.write('Ritmo:        intervalo mínimo entre envíos y cupo diario activos\n')
  process.stdout.write('\nEsto usa un dispositivo secundario: tu sesión principal sigue activa.\n')
  process.stdout.write('WhatsApp no autoriza clientes no oficiales; usa un número secundario.\n')
  return SALIDA_OK
}

async function iniciar() {
  const telefono = parametro('--codigo')
  if (bandera('--codigo') && !telefono) {
    error('Falta el número después de --codigo.')
    process.stdout.write('       Ejemplo: sticker whatsapp iniciar --codigo 5215512345678\n')
    return SALIDA_USO
  }
  const c = credenciales()
  if (c.vinculado) {
    process.stdout.write('La sesión ya está vinculada.\n')
    process.stdout.write(`Dispositivo: ${c.nombre || 'sin nombre'} (${c.id})\n`)
    process.stdout.write('Usa «sticker whatsapp cerrar» para desvincularla.\n')
    return SALIDA_OK
  }

  const numero = telefono ? normalizarTelefono(telefono) : null
  if (
    numero &&
    (numero.length < 8 || numero.length > 15 || numero.startsWith('0'))
  ) {
    error('El número debe ser internacional: prefijo del país y solo dígitos.')
    process.stdout.write('       No empieces con 0 ni con 00. Ejemplo: 5215512345678\n')
    process.stdout.write('       Debe ser el número de la cuenta principal de WhatsApp.\n')
    return SALIDA_USO
  }

  const otro = bloquear()
  if (otro) {
    error(`Ya hay una operación de WhatsApp en curso (pid ${otro}).`)
    return SALIDA_OPERACION
  }

  borrarCodigo()
  if (c.incompleta) {
    // Restos de un QR cancelado: se empieza de cero para no reutilizar
    // claves de una vinculación que WhatsApp nunca confirmó.
    fs.rmSync(AUTH, { recursive: true, force: true })
    fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
    process.stdout.write('Se descartó una vinculación incompleta anterior.\n\n')
  }

  process.stdout.write('VINCULACIÓN DE WHATSAPP\n')
  process.stdout.write('───────────────────────\n')
  process.stdout.write('Se vinculará este dispositivo como secundario.\n')
  process.stdout.write('Tu sesión principal de WhatsApp NO se cierra.\n\n')
  process.stdout.write('AVISO: WhatsApp no autoriza clientes no oficiales.\n')
  process.stdout.write('       Usa un número secundario y evita mensajes masivos.\n')
  process.stdout.write('       La vinculación imita a WhatsApp Web; ningún método\n')
  process.stdout.write('       elimina por completo el riesgo de limitación.\n\n')

  const version = await versionCliente()
  depurar('versión WhatsApp', version ? version.join('.') : '(la de Baileys)')
  let qrImpreso = false
  let codigoMostrado = false
  const MAX_INTENTOS = 4

  for (let intento = 1; intento <= MAX_INTENTOS; intento += 1) {
    if (intento > 1) {
      const espera = Math.min(8000, 1000 * 2 ** (intento - 2))
      process.stdout.write(
        `\nReconectando (intento ${intento}/${MAX_INTENTOS}) en ${Math.round(espera / 1000)} s…\n`
      )
      await dormir(espera)
    }

    const { state, saveCreds } = await useMultiFileAuthState(AUTH)
    const sock = crearSocket(state, version)
    sock.ev.on('creds.update', saveCreds)

    const resultado = await new Promise((resolve) => {
      let resuelto = false
      let pidiendoCodigo = false
      let codigoActivo = false
      let intentosCodigo = 0
      let temporizadorCodigo = null

      const terminar = (valor) => {
        if (resuelto) return
        resuelto = true
        if (temporizadorCodigo) clearTimeout(temporizadorCodigo)
        resolve({ ...valor, sock })
      }

      const pedirCodigo = async () => {
        if (!numero || pidiendoCodigo || codigoActivo || resuelto) return
        pidiendoCodigo = true
        process.stdout.write('\nSolicitando el código de vinculación a WhatsApp…\n')
        try {
          const codigo = await sock.requestPairingCode(numero)
          const visible = formatearCodigo(codigo)
          guardarCodigo(visible, numero, 'pendiente')
          process.stdout.write('\nCÓDIGO DE VINCULACIÓN\n')
          process.stdout.write('─────────────────────\n')
          process.stdout.write(`  ${visible}\n\n`)
          // Línea estable para pruebas y para que la app pueda mostrarla.
          process.stdout.write(`CODIGO=${visible}\n\n`)
          process.stdout.write('En el teléfono: WhatsApp → Dispositivos vinculados →\n')
          process.stdout.write('Vincular un dispositivo → «Vincular con número de teléfono».\n')
          process.stdout.write('Introduce el código. Si caduca, aquí aparecerá otro.\n')
          process.stdout.write('Esperando confirmación… (Ctrl+C para cancelar)\n')
          codigoMostrado = true
          pidiendoCodigo = false
          codigoActivo = true
          if (temporizadorCodigo) clearTimeout(temporizadorCodigo)
          temporizadorCodigo = setTimeout(() => {
            if (resuelto) return
            process.stdout.write(
              '\nEl código anterior pudo caducar; se solicita uno nuevo…\n'
            )
            pidiendoCodigo = false
            codigoActivo = false
            pedirCodigo()
          }, 90000)
          if (temporizadorCodigo.unref) temporizadorCodigo.unref()
        } catch (e) {
          pidiendoCodigo = false
          codigoActivo = false
          intentosCodigo += 1
          error(
            `No se pudo generar el código (intento ${intentosCodigo}/3): ${e.message}`
          )
          if (/invalid|bad-request|not-authorized|forbidden/i.test(String(e.message))) {
            terminar({ tipo: 'error-codigo' })
          } else if (intentosCodigo >= 3) {
            terminar({ tipo: 'error-codigo' })
          } else {
            process.stdout.write(
              '       Se reintentará en unos segundos sin cerrar la sesión.\n'
            )
            if (temporizadorCodigo) clearTimeout(temporizadorCodigo)
            temporizadorCodigo = setTimeout(() => {
              if (resuelto) return
              pidiendoCodigo = false
              codigoActivo = false
              pedirCodigo()
            }, 3000 * intentosCodigo)
            if (temporizadorCodigo.unref) temporizadorCodigo.unref()
          }
        }
      }

      sock.ev.on('connection.update', async (u) => {
        if (resuelto) return
        if (u.connection === 'connecting' && !qrImpreso && !codigoMostrado) {
          process.stdout.write('Conectando con WhatsApp…\n')
        }
        if (u.qr) {
          if (numero) {
            // No se pide un código nuevo en cada QR: eso invalidaría el que
            // el usuario está escribiendo. El refresco lo hace el temporizador.
            if (!codigoActivo) await pedirCodigo()
          } else {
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
        }
        if (u.connection === 'open') {
          terminar({ tipo: 'abierta' })
        }
        if (u.connection === 'close') {
          const codigo = u.lastDisconnect?.error?.output?.statusCode
          depurar('vinculación cerrada', codigo, u.lastDisconnect?.error)
          if (codigo === DisconnectReason.loggedOut) {
            terminar({ tipo: 'sesion-cerrada' })
          } else if (codigo === DisconnectReason.restartRequired) {
            terminar({ tipo: 'reiniciar' })
          } else {
            terminar({ tipo: 'transitoria', codigo })
          }
        }
      })
    })

    if (resultado.tipo === 'abierta') {
      try {
        await saveCreds()
      } catch (_) {
        /* se comprueba el estado igualmente */
      }
      const me = resultado.sock.authState?.creds?.me
      const registrado = Boolean(resultado.sock.authState?.creds?.registered)
      try {
        resultado.sock.end(undefined)
      } catch (_) {
        /* ya estaba cerrado */
      }

      if (registrado && me?.id) {
        process.stdout.write('\nSESIÓN VINCULADA CORRECTAMENTE\n')
        process.stdout.write('─────────────────────────────\n')
        process.stdout.write(`Dispositivo: ${me.name || 'sin nombre'} (${me.id})\n`)
        process.stdout.write('La sesión principal del teléfono sigue activa.\n')
        process.stdout.write('Las credenciales ya están guardadas en el almacén privado.\n')
        guardarEstado('vinculado')
        borrarCodigo()
        return SALIDA_OK
      }

      // Conexión abierta pero aún sin confirmación: se reintenta.
      process.stdout.write('\nWhatsApp abrió la conexión pero no confirmó el dispositivo.\n')
      continue
    }

    if (resultado.tipo === 'sesion-cerrada') {
      error('WhatsApp rechazó la vinculación (sesión cerrada desde el teléfono).')
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
      guardarEstado('sin-sesion')
      borrarCodigo()
      return SALIDA_OPERACION
    }

    if (resultado.tipo === 'error' || resultado.tipo === 'error-codigo') {
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
      borrarCodigo()
      return SALIDA_OPERACION
    }

    try {
      resultado.sock.end(undefined)
    } catch (_) {
      /* ya estaba cerrado */
    }
    if (resultado.tipo === 'transitoria') {
      process.stdout.write(
        `\nLa conexión se cerró (código ${resultado.codigo ?? 'desconocido'}).\n`
      )
    }
  }

  error('No se completó la vinculación tras varios intentos.')
  process.stdout.write('       Comprueba tu conexión y vuelve a intentarlo.\n')
  borrarCodigo()
  return SALIDA_OPERACION
}

async function cerrar() {
  const c = credenciales()
  if (!c.vinculado) {
    if (c.incompleta) {
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
      guardarEstado('sin-sesion')
      process.stdout.write('Se eliminaron los restos de una vinculación incompleta.\n')
      return SALIDA_OK
    }
    process.stdout.write('No hay ninguna sesión vinculada.\n')
    return SALIDA_OK
  }
  if (!tomarBloqueo()) return SALIDA_OPERACION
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
  borrarCodigo()
  process.stdout.write('Sesión local eliminada. La sesión principal no se ha tocado.\n')
  return SALIDA_OK
}

async function grupos() {
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  if (!tomarBloqueo()) return SALIDA_OPERACION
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
  if (!tomarBloqueo()) return SALIDA_OPERACION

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
      const resultado = await enviarSoundStickerSeguro(sock, jid, {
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

    await enviarConRitmo(sock, jid, mensaje)
    if (texto && extension === '.webp') {
      await enviarConRitmo(sock, jid, { text: texto })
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
  if (!tomarBloqueo()) return SALIDA_OPERACION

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
    const resultado = await enviarSoundStickerSeguro(sock, destino.jid, {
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
  if (!tomarBloqueo()) return SALIDA_OPERACION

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
      const resultado = await enviarSoundStickerSeguro(sock, destino.jid, {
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
