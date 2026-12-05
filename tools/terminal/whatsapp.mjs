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
  Browsers,
  useMultiFileAuthState,
  DisconnectReason,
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
import { resolve as mimeReal, OGG as MIME_OGG, WEBP as MIME_WEBP } from './mime.mjs'

const HOME = process.env.STICKER_HOME || path.resolve(process.cwd())
const BAILEYS = { proto, generateWAMessage, prepareWAMessageMedia }
const WA = path.join(HOME, 'whatsapp')
const AUTH = path.join(WA, 'auth')
const ESTADO = path.join(WA, 'estado.txt')
const BLOQUEO = path.join(WA, 'bloqueo')
const VERSION_CACHE = path.join(WA, 'version.json')
const RITMO = path.join(WA, 'ritmo.json')
const CODIGO = path.join(WA, 'codigo.json')
const DAEMON_PID = path.join(WA, 'daemon.pid')
const CONEXION = path.join(WA, 'conexion.json')
const PAUSA = path.join(WA, 'pausa.req')
const PERFIL = path.join(WA, 'perfil.json')
fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })

const SALIDA_OK = 0
const SALIDA_USO = 1
const SALIDA_ARCHIVO = 2
const SALIDA_DEPENDENCIA = 3
const SALIDA_OPERACION = 4
const SALIDA_CANCELADA = 5
// Códigos propios del servicio de fondo, distintos de los genéricos para que
// la app pueda distinguir «sin sesión» y «sesión cerrada» de un fallo temporal.
const SALIDA_SIN_SESION = 6
const SALIDA_SESION_CERRADA = 7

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

function leerJson(ruta) {
  try {
    return JSON.parse(fs.readFileSync(ruta, 'utf8'))
  } catch (_) {
    return null
  }
}

function pidVivo(pid) {
  const numero = Number(pid)
  if (!Number.isInteger(numero) || numero <= 0) return false
  try {
    process.kill(numero, 0)
    return true
  } catch (_) {
    return false
  }
}

/** Línea de comandos de un proceso, o '' si ya no existe. */
function cmdlineDe(pid) {
  try {
    return fs
      .readFileSync(`/proc/${pid}/cmdline`, 'utf8')
      .replace(/\u0000/g, ' ')
      .trim()
  } catch (_) {
    return ''
  }
}

/**
 * Comprueba que el PID sea realmente un proceso de este motor y este almacén,
 * no un PID reciclado por otro programa. Evita borrar el bloqueo equivocado.
 */
function esProcesoWhatsApp(pid) {
  const linea = cmdlineDe(pid)
  return linea.includes('whatsapp.mjs') && linea.includes(HOME)
}

function esDaemonFondo(pid) {
  const linea = cmdlineDe(pid)
  return esProcesoWhatsApp(pid) && /whatsapp\.mjs\s+fondo/.test(linea)
}

/** PID del servicio de fondo, solo si el proceso sigue vivo. */
function pidFondo() {
  try {
    const texto = fs.readFileSync(DAEMON_PID, 'utf8').trim()
    const pid = Number(texto)
    return pidVivo(pid) && esDaemonFondo(pid) ? pid : null
  } catch (_) {
    return null
  }
}

function estadoConexion() {
  const datos = leerJson(CONEXION)
  return datos && typeof datos === 'object' ? datos : null
}

/**
 * Estado de la conexión en segundo plano. Se escribe de forma atómica para
 * que la CLI y la notificación de Android nunca lean un JSON a medias.
 */
function escribirConexion(estado, extra = {}) {
  const previo = estadoConexion() || {}
  const datos = {
    ...previo,
    ...extra,
    estado,
    tiempo: Date.now(),
    pid: process.pid
  }
  if (!('mensajes' in extra)) datos.mensajes = Number(previo.mensajes || 0)
  try {
    const temporal = CONEXION + '.tmp'
    fs.writeFileSync(temporal, JSON.stringify(datos))
    fs.renameSync(temporal, CONEXION)
  } catch (_) {
    /* el estado es informativo */
  }
}

/**
 * Resultado legible por la app Android. La interfaz solo declara «enviado»
 * cuando este archivo contiene ok=true y un messageId real; nunca por haber
 * abierto WhatsApp ni por el código de salida aislado.
 */
function escribirResultado(datos) {
  const ruta = parametro('--resultado')
  if (!ruta) return
  try {
    const temporal = ruta + '.tmp'
    fs.writeFileSync(temporal, JSON.stringify(datos))
    fs.renameSync(temporal, ruta)
  } catch (_) {
    /* el resultado es informativo; el código de salida sigue siendo real */
  }
}

/** La CLI pide una pausa breve para usar una conexión propia. */
function pausaSolicitada() {
  const peticion = leerJson(PAUSA)
  if (!peticion) return false
  const edad = Date.now() - Number(peticion.tiempo || 0)
  if (!Number.isFinite(edad) || edad > 120000) {
    try {
      fs.rmSync(PAUSA, { force: true })
    } catch (_) {
      /* petición caducada */
    }
    return false
  }
  return true
}

/** Espera a que el servicio suelte la conexión antes de operar la CLI. */
async function pausarFondo() {
  if (!pidFondo()) return false
  try {
    fs.writeFileSync(PAUSA, JSON.stringify({ pid: process.pid, tiempo: Date.now() }))
  } catch (_) {
    return false
  }
  const limite = Date.now() + 8000
  while (Date.now() < limite) {
    const datos = estadoConexion()
    if (!pidFondo() || datos?.estado === 'pausado') return true
    await dormir(150)
  }
  aviso('El servicio de fondo no confirmó la pausa; se usará una conexión propia.')
  return true
}

/** Se ejecuta al salir del proceso: el fondo vuelve a conectar. */
function reanudarFondo() {
  try {
    fs.rmSync(PAUSA, { force: true })
  } catch (_) {
    /* no había pausa */
  }
}

/**
 * Número internacional: solo dígitos y sin el prefijo internacional «00».
 * No se inventa ningún dígito: si el usuario omite el país, WhatsApp
 * rechazará la vinculación y la CLI lo dirá.
 */
// ---------------------------------------------------------------------------
// Números internacionales
// ---------------------------------------------------------------------------
// La lista de países y códigos vive en node/paises.json (mismo archivo que usa
// la interfaz). No se adivina el país de un número local: si falta el prefijo
// se pide --pais, y así ningún país queda excluido por una tabla incompleta.

const PAISES_JSON = path.join(HOME, 'node', 'paises.json')
let paisesCache = null

function paises() {
  if (paisesCache) return paisesCache
  try {
    const lista = JSON.parse(fs.readFileSync(PAISES_JSON, 'utf8'))
    paisesCache = Array.isArray(lista) ? lista : []
  } catch (_) {
    paisesCache = []
  }
  return paisesCache
}

/** Acepta ISO («MX»), código («52») o nombre en español («México»). */
function buscarPais(referencia) {
  const valor = String(referencia || '').trim()
  if (!valor) return null
  const iso = valor.toUpperCase()
  const digitos = valor.replace(/\D/g, '')
  const lista = paises()
  return (
    lista.find((p) => p.iso === iso) ||
    (digitos ? lista.find((p) => p.codigo === digitos) : null) ||
    lista.find((p) => p.nombre.toLowerCase() === valor.toLowerCase()) ||
    null
  )
}

function codigosDePais() {
  return new Set(paises().map((p) => p.codigo))
}

/** Prefijo internacional más largo que coincide con el inicio del número. */
function prefijoInternacional(digitos) {
  const codigos = codigosDePais()
  for (let n = 4; n >= 1; n -= 1) {
    const parte = digitos.slice(0, n)
    if (parte.length === n && codigos.has(parte)) return parte
  }
  return null
}

/**
 * Convierte un número escrito por una persona al formato que espera WhatsApp.
 *
 * · Acepta +, 00, espacios, guiones, paréntesis y puntos.
 * · Con --pais, el número se interpreta como nacional y se le quita el 0 de
 *   troncal (el que usan Reino Unido, Alemania, Francia, etc.).
 * · Sin --pais exige +, 00 o un prefijo de país reconocido: nunca inventa uno.
 * · México se envía como 52 1 + 10 dígitos y Argentina como 54 9 + número,
 *   que es la forma con la que WhatsApp identifica sus móviles.
 *
 * Devuelve null si no se puede reconocer el país; el llamador explica el error.
 */
function normalizarTelefono(valor, referenciaPais) {
  const crudo = String(valor || '').trim()
  if (!crudo) return ''
  const explicito = /^\s*\+/.test(crudo)
  let digitos = crudo.replace(/\D/g, '')
  if (!digitos) return ''
  if (digitos.startsWith('00')) digitos = digitos.slice(2)

  const pais = buscarPais(referenciaPais)
  if (pais) {
    if (!digitos.startsWith(pais.codigo)) {
      digitos = digitos.replace(/^0+/, '')
      digitos = pais.codigo + digitos
    }
  } else if (!explicito && !prefijoInternacional(digitos)) {
    // Se devuelve el número tal cual solo para que el error explique el 0
    // inicial; cualquier otro caso sin país reconocible devuelve null.
    if (digitos.startsWith('0')) return digitos
    return null
  }

  // México: WhatsApp identifica los móviles como 52 1 + 10 dígitos.
  if (digitos.startsWith('52') && digitos.length === 12) {
    digitos = '521' + digitos.slice(2)
  }
  // Argentina: los móviles usan 54 9 + área + número.
  if (
    digitos.startsWith('54') &&
    digitos.length === 12 &&
    !digitos.startsWith('549')
  ) {
    digitos = '549' + digitos.slice(2)
  }
  return digitos
}

/** Devuelve el motivo por el que un número no sirve, o null si es válido. */
function problemaTelefono(numero) {
  if (!numero) {
    return (
      'Falta el código de país o no se reconoce. Escribe el número completo ' +
      'con + (ej. +5212821325108) o indica el país con --pais MX.'
    )
  }
  if (numero.startsWith('0')) {
    return 'El número no debe empezar por 0: usa el prefijo del país (+52…).'
  }
  if (!prefijoInternacional(numero)) {
    return (
      'El código de país no existe en la lista. Revisa el prefijo o usa ' +
      '«sticker whatsapp paises» para consultar todos los códigos.'
    )
  }
  if (numero.length < 8 || numero.length > 15) {
    return 'El número debe tener entre 8 y 15 dígitos en total (formato E.164).'
  }
  if (/^(\d)\1+$/.test(numero)) {
    return 'El número no parece real: todos los dígitos son iguales.'
  }
  return null
}

/** Muestra el nombre y el prefijo que corresponde al número ya normalizado. */
function paisDelNumero(numero) {
  const prefijo = prefijoInternacional(numero)
  if (!prefijo) return null
  const candidatos = paises().filter((p) => p.codigo === prefijo)
  return candidatos.length === 1 ? candidatos[0] : { nombre: 'Varios países', codigo: prefijo, emoji: '' }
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
    if (pid > 0 && pidVivo(pid) && esProcesoWhatsApp(pid)) return pid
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

/**
 * Envía un sound sticker y, si WhatsApp cierra el socket, reconecta y
 * reintenta UNA vez. WhatsApp suele cerrar la conexión después de un envío;
 * sin esto un lote marcaría como fallido un sticker que solo perdió el socket.
 * Devuelve el socket vigente para reutilizarlo en el siguiente sticker.
 */
async function enviarSoundStickerConReintento(sock, jid, opciones) {
  try {
    return { sock, resultado: await enviarSoundStickerSeguro(sock, jid, opciones) }
  } catch (e) {
    if (!esConexionCaida(e)) throw e
    try {
      sock.end(undefined)
    } catch (_) {
      /* el socket ya estaba cerrado */
    }
    const nuevo = await conectarConSesion()
    return { sock: nuevo, resultado: await enviarSoundStickerSeguro(nuevo, jid, opciones) }
  }
}

process.on('exit', () => {
  desbloquear()
  reanudarFondo()
})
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
 * Perfil visible en WhatsApp → Dispositivos vinculados.
 *
 * `sistema` y `nombre` se envían en el payload de registro; WhatsApp decide
 * cómo combinarlos. El valor por defecto es el mismo de siempre
 * («Chrome (Ubuntu)») para no alterar sesiones existentes.
 */
const PERFIL_POR_DEFECTO = { sistema: 'Ubuntu', nombre: 'Chrome', version: '22.04.4' }
const PERFILES = {
  'whatsapp web': { sistema: 'WhatsApp Web', nombre: 'WhatsApp Web' },
  android: { sistema: 'Android', nombre: 'Android' },
  linux: { sistema: 'Linux', nombre: 'Linux' },
  chrome: { sistema: 'Chrome', nombre: 'Chrome' },
  ubuntu: { sistema: 'Ubuntu', nombre: 'Ubuntu' }
}

function perfilActual() {
  const datos = leerJson(PERFIL)
  if (!datos) return { ...PERFIL_POR_DEFECTO }
  const sistema = String(datos.sistema || '').trim()
  const nombre = String(datos.nombre || '').trim()
  return {
    sistema: sistema || PERFIL_POR_DEFECTO.sistema,
    nombre: nombre || PERFIL_POR_DEFECTO.nombre,
    version: String(datos.version || PERFIL_POR_DEFECTO.version)
  }
}

function guardarPerfil(perfil) {
  fs.mkdirSync(WA, { recursive: true })
  fs.writeFileSync(PERFIL, JSON.stringify(perfil, null, 2) + '\n')
}

function navegadorPerfil() {
  const p = perfilActual()
  return [p.sistema, p.nombre, p.version]
}

/**
 * Navegador canónico para el flujo de código de vinculación.
 *
 * WhatsApp valida `companion_platform_display` con más rigor cuando se vincula
 * con número: un perfil como «Android (Android)» o «Mi equipo (Linux)» hace
 * que el servidor rechace el `companion_hello` con 400 bad-request, aunque
 * Baileys ya haya impreso un código. Ese código nace muerto y el teléfono
 * muestra «no se pudo vincular el dispositivo».
 *
 * El perfil elegido se sigue usando al vincular con QR. Para el código se usa
 * siempre el mismo navegador que funcionaba antes de añadir PERFIL:
 * «Chrome (Ubuntu)».
 */
function navegadorCanonico() {
  return Browsers.ubuntu('Chrome')
}

function describirNavegador(navegador) {
  return `${navegador[1]} (${navegador[0]})`
}

async function perfil() {
  const nombre = parametro('--nombre')
  const sistema = parametro('--sistema')
  const version = parametro('--version')
  if (!nombre && !sistema && !version) {
    const p = perfilActual()
    process.stdout.write('PERFIL DE DISPOSITIVO\n')
    process.stdout.write('─────────────────────\n')
    process.stdout.write(`Nombre:       ${p.nombre}\n`)
    process.stdout.write(`Sistema:      ${p.sistema}\n`)
    process.stdout.write(`Versión:      ${p.version}\n`)
    process.stdout.write('Aviso:       se aplica al vincular de nuevo. WhatsApp no\n')
    process.stdout.write('             permite renombrar un dispositivo ya vinculado.\n')
    process.stdout.write('Presets:      WhatsApp Web, Android, Linux, Chrome, Ubuntu\n')
    process.stdout.write('Cambiar:      sticker whatsapp perfil --nombre «Mi equipo»\n')
    return SALIDA_OK
  }
  const limpio = (valor) => String(valor || '').replace(/[\r\n\t]/g, ' ').trim()
  const nuevoNombre = limpio(nombre) || perfilActual().nombre
  const nuevoSistema = limpio(sistema) || nuevoNombre
  const nuevaVersion = limpio(version) || perfilActual().version
  if (!nuevoNombre || nuevoNombre.length > 40) {
    error('El nombre debe tener entre 1 y 40 caracteres.')
    return SALIDA_USO
  }
  if (!nuevoSistema || nuevoSistema.length > 40) {
    error('El sistema debe tener entre 1 y 40 caracteres.')
    return SALIDA_USO
  }
  guardarPerfil({ sistema: nuevoSistema, nombre: nuevoNombre, version: nuevaVersion })
  process.stdout.write('PERFIL GUARDADO\n')
  process.stdout.write(`Nombre:       ${nuevoNombre}\n`)
  process.stdout.write(`Sistema:      ${nuevoSistema}\n`)
  process.stdout.write('Se usará en la próxima vinculación.\n')
  return SALIDA_OK
}

/**
 * Crea el socket con el perfil elegido (por defecto «Chrome (Ubuntu)»).
 *
 * · Dispositivo secundario normal, igual que WhatsApp Web.
 * · Sin historial completo y sin marcar «en línea»: menos tráfico y menos
 *   señales anómalas.
 * · Tiempos y reintentos acotados: nunca se reconecta en bucle cerrado.
 */
function crearSocket(state, version, canonico = false) {
  const navegador = canonico ? navegadorCanonico() : navegadorPerfil()
  const opciones = {
    auth: state,
    logger: pino({ level: 'silent' }),
    browser: navegador,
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
/** WhatsApp puede cerrar el socket después de un sticker; se reconecta. */
function esConexionCaida(e) {
  const texto = String(e && e.message ? e.message : e || '')
  return /connection closed|connection terminated|socket closed|timed out|ECONNRESET|EPIPE|not open/i.test(
    texto
  )
}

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

/** Texto legible del estado que escribe el servicio de fondo. */
function describirConexion(datos) {
  if (!datos) return 'sin datos del servicio'
  switch (datos.estado) {
    case 'conectado': {
      const mensajes = Number(datos.mensajes || 0)
      const total = mensajes === 1 ? '1 mensaje recibido' : `${mensajes} mensajes recibidos`
      return `CONECTADO · ${total}`
    }
    case 'iniciando':
      return 'INICIANDO'
    case 'reconectando': {
      const espera = datos.esperaS ? ` en ${datos.esperaS} s` : ''
      return `RECONECTANDO${espera}`
    }
    case 'pausado':
      return 'EN PAUSA (una operación de la CLI está usando la sesión)'
    case 'sesion-cerrada':
      return 'SESIÓN CERRADA DESDE EL TELÉFONO'
    case 'sin-sesion':
      return 'SIN SESIÓN VINCULADA'
    case 'detenido':
      return 'DETENIDO'
    default:
      return String(datos.estado).toUpperCase()
  }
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
  const p = perfilActual()
  process.stdout.write(`Perfil:       ${p.nombre} (${p.sistema})\n`)

  const pid = pidFondo()
  const conexion = estadoConexion()
  if (pid) {
    process.stdout.write(`Fondo:        ACTIVO (pid ${pid})\n`)
    process.stdout.write(`Conexión:     ${describirConexion(conexion)}\n`)
    const latido = Number(conexion?.latido || conexion?.tiempo || 0)
    if (latido > 0) {
      const segundos = Math.max(0, Math.round((Date.now() - latido) / 1000))
      process.stdout.write(`Latido:       hace ${segundos} s\n`)
    }
  } else if (conexion && conexion.estado && conexion.estado !== 'detenido') {
    const hace = Math.max(0, Math.round((Date.now() - Number(conexion.tiempo || 0)) / 1000))
    process.stdout.write('Fondo:        DETENIDO\n')
    process.stdout.write(
      `Conexión:     ${describirConexion(conexion)} (hace ${hace} s)\n`
    )
    process.stdout.write(
      'Para mantenerlo activo: panel WHATSAPP → ACTIVAR SEGUNDO PLANO.\n'
    )
  } else {
    process.stdout.write('Fondo:        DETENIDO\n')
    process.stdout.write('Conexión:     sin servicio de fondo\n')
    process.stdout.write(
      'Para mantenerlo activo: panel WHATSAPP → ACTIVAR SEGUNDO PLANO.\n'
    )
  }

  const pendiente = codigoPendiente()
  if (pendiente) {
    const segundos = Math.max(0, Math.round(pendiente.edad / 1000))
    process.stdout.write(`Código:       ${pendiente.codigo} (hace ${segundos} s)\n`)
    process.stdout.write('              Si caducó, cancela y vuelve a ejecutar iniciar.\n')
  } else {
    process.stdout.write('Código:       ninguno pendiente\n')
  }
  process.stdout.write(`Perfil:       ${perfilActual().nombre} (${perfilActual().sistema})\n`)
  process.stdout.write('Ritmo:        intervalo mínimo entre envíos y cupo diario activos\n')
  process.stdout.write('\nEsto usa un dispositivo secundario: tu sesión principal sigue activa.\n')
  process.stdout.write('WhatsApp no autoriza clientes no oficiales; usa un número secundario.\n')
  return SALIDA_OK
}

function validarNumero() {
  const telefono = parametro('--codigo')
  const paisRef = parametro('--pais')
  if (!telefono) {
    error('Falta el número después de --codigo.')
    process.stdout.write('       Ejemplo: sticker whatsapp validar --codigo 2821325108 --pais MX\n')
    return SALIDA_USO
  }
  if (paisRef && !buscarPais(paisRef)) {
    error(`El país «${paisRef}» no existe en la lista.`)
    return SALIDA_USO
  }
  const numero = normalizarTelefono(telefono, paisRef)
  const problema = problemaTelefono(numero)
  if (problema) {
    error(problema)
    return SALIDA_USO
  }
  const pais = paisDelNumero(numero)
  process.stdout.write('NÚMERO VÁLIDO\n')
  process.stdout.write('─────────────\n')
  process.stdout.write(`E.164:        +${numero}\n`)
  process.stdout.write(`País:         ${pais ? `${pais.emoji} ${pais.nombre} (+${pais.codigo})` : 'desconocido'}\n`)
  process.stdout.write('Se usará tal cual al generar el código de vinculación.\n')
  return SALIDA_OK
}

function listarPaises() {
  const filtro = String(parametro('--buscar') || '').trim().toLowerCase()
  const lista = paises().filter((p) => {
    if (!filtro) return true
    return (
      p.nombre.toLowerCase().includes(filtro) ||
      p.iso.toLowerCase().includes(filtro) ||
      p.codigo.includes(filtro)
    )
  })
  if (lista.length === 0) {
    error(`No hay países que coincidan con «${filtro}».`)
    return SALIDA_USO
  }
  process.stdout.write(`PAÍSES Y CÓDIGOS (${lista.length})\n`)
  process.stdout.write('─────────────────────\n')
  for (const p of lista) {
    process.stdout.write(`${p.emoji} ${p.nombre} — +${p.codigo} (${p.iso})\n`)
  }
  process.stdout.write('\nUso: sticker whatsapp iniciar --codigo <número local> --pais <ISO>\n')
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

  const paisRef = parametro('--pais')
  if (paisRef && !buscarPais(paisRef)) {
    error(`El país «${paisRef}» no existe en la lista.`)
    process.stdout.write('       Consulta todos los códigos con: sticker whatsapp paises\n')
    return SALIDA_USO
  }
  const numero = telefono ? normalizarTelefono(telefono, paisRef) : null
  if (telefono) {
    const problema = problemaTelefono(numero)
    if (problema) {
      error(problema)
      process.stdout.write('       Ejemplo: sticker whatsapp iniciar --codigo 2821325108 --pais MX\n')
      process.stdout.write('       También puedes escribir el número completo: --codigo +5212821325108\n')
      process.stdout.write('       Debe ser el número de la cuenta principal de WhatsApp.\n')
      return SALIDA_USO
    }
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
  process.stdout.write('Tu sesión principal de WhatsApp NO se cierra.\n')
  if (numero) {
    const p = paisDelNumero(numero)
    process.stdout.write(`Número: +${numero}`)
    if (p) process.stdout.write(` — ${p.emoji} ${p.nombre} (+${p.codigo})`)
    process.stdout.write('\n')
    const perfil = perfilActual()
    process.stdout.write(`Perfil QR:    ${perfil.nombre} (${perfil.sistema})\n`)
    process.stdout.write(
      `Código:       ${describirNavegador(navegadorCanonico())} ` +
      '(obligatorio para que WhatsApp acepte el código)\n'
    )
  }
  process.stdout.write('\n')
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
    const sock = crearSocket(state, version, Boolean(numero))
    sock.ev.on('creds.update', saveCreds)
    depurar(
      'navegador de vinculación',
      describirNavegador(numero ? navegadorCanonico() : navegadorPerfil())
    )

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
          // WhatsApp puede devolver un código aunque el servidor ya haya
          // rechazado el dispositivo (400 bad-request); ese código nace
          // muerto y el teléfono muestra «no se pudo vincular». Se da un
          // margen mínimo para no mostrarlo si la conexión se cerró.
          await dormir(1500)
          if (resuelto) return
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
    if (resultado.tipo === 'transitoria' && resultado.codigo === 400) {
      // 400 bad-request no se arregla reintentando: el servidor rechazó el
      // identificador del dispositivo. No se muestra ni se reutiliza un
      // código muerto.
      error('WhatsApp rechazó el dispositivo (400 bad-request).')
      process.stdout.write('       Ningún código de este intento es válido: no lo introduzcas.\n')
      process.stdout.write('       Vuelve a intentarlo; si persiste, usa el QR.\n')
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
      borrarCodigo()
      return SALIDA_OPERACION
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

/**
 * Limpia los restos de vinculaciones fallidas, canceladas o interrumpidas.
 *
 * Nunca borra una sesión confirmada: si `creds.json` tiene registered=true,
 * las credenciales se conservan. Tampoco interrumpe una operación en curso.
 */
function limpiar() {
  // Limpia también la pantalla y el scrollback de la consola.
  process.stdout.write('\u001b[2J\u001b[H')
  process.stdout.write('LIMPIEZA DE RESTOS\n')
  process.stdout.write('──────────────────\n')

  const pidBloqueo = (() => {
    try {
      return Number(fs.readFileSync(BLOQUEO, 'utf8').trim())
    } catch (_) {
      return 0
    }
  })()
  if (pidBloqueo > 0 && pidVivo(pidBloqueo) && esProcesoWhatsApp(pidBloqueo)) {
    error(`Hay una operación de WhatsApp en curso (pid ${pidBloqueo}).`)
    process.stdout.write('       Cancélala con Ctrl+C y vuelve a limpiar.\n')
    return SALIDA_OPERACION
  }

  const acciones = []
  const borrar = (ruta, etiqueta) => {
    try {
      if (!fs.existsSync(ruta)) return
      fs.rmSync(ruta, { recursive: true, force: true })
      acciones.push(etiqueta)
    } catch (e) {
      acciones.push(`${etiqueta} (no se pudo borrar: ${e.message})`)
    }
  }

  // 1. Candado de una operación que ya murió.
  borrar(BLOQUEO, 'Candado de operación obsoleto')

  // 2. Código de vinculación pendiente o caducado.
  borrar(CODIGO, 'Código de vinculación pendiente')

  // 3. Petición de pausa que quedó sin dueño.
  borrar(PAUSA, 'Petición de pausa sin dueño')

  // 4. Credenciales a medio escribir, canceladas o no confirmadas.
  const c = credenciales()
  if (!c.vinculado) {
    const restos = fs.existsSync(AUTH) ? fs.readdirSync(AUTH) : []
    if (restos.length > 0) {
      borrar(AUTH, `Credenciales incompletas (${restos.length} ${restos.length === 1 ? 'archivo' : 'archivos'})`)
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
    }
  }

  // 5. Estado del segundo plano cuando ya no hay proceso que lo mantenga.
  const pidDaemon = (() => {
    try {
      return Number(fs.readFileSync(DAEMON_PID, 'utf8').trim())
    } catch (_) {
      return 0
    }
  })()
  if (pidDaemon > 0 && pidVivo(pidDaemon) && esDaemonFondo(pidDaemon)) {
    process.stdout.write('Segundo plano: ACTIVO, se conserva su estado.\n')
  } else {
    borrar(DAEMON_PID, 'PID huérfano del segundo plano')
    if (!c.vinculado) {
      borrar(CONEXION, 'Último estado de conexión de un intento fallido')
      borrar(ESTADO, 'Estado de sesión de un intento fallido')
    }
  }

  // 6. Extracciones temporales de una instalación interrumpida.
  try {
    for (const nombre of fs.readdirSync(HOME)) {
      if (/^node\.tmp-/.test(nombre)) {
        borrar(path.join(HOME, nombre), `Extracción temporal ${nombre}`)
      }
    }
  } catch (_) {
    /* HOME ilegible: el resto de la limpieza ya se hizo */
  }

  if (acciones.length === 0) {
    process.stdout.write('No había restos que borrar.\n')
  } else {
    for (const accion of acciones) process.stdout.write(`  · ${accion}\n`)
  }

  process.stdout.write('\nSe conservan:\n')
  process.stdout.write('  · La sesión vinculada y sus credenciales (si existe).\n')
  process.stdout.write('  · El perfil del dispositivo y el cupo diario.\n')
  process.stdout.write('  · Stickers, audios, tareas y registros.\n')
  if (!c.vinculado) {
    process.stdout.write('\nAhora puedes vincular de nuevo con QR o código.\n')
  }
  return SALIDA_OK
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
  await pausarFondo()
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

async function destinos() {
  if (!credenciales().vinculado) {
    const mensaje = 'No hay una sesión de WhatsApp vinculada.'
    escribirResultado({ ok: false, error: mensaje })
    error(mensaje)
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  await pausarFondo()
  if (!tomarBloqueo()) {
    escribirResultado({ ok: false, error: 'Hay otra operación de WhatsApp en curso.' })
    return SALIDA_OPERACION
  }
  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudo conectar: ${e.message}` })
    error(`No se pudo conectar: ${e.message}`)
    return SALIDA_OPERACION
  }
  let gruposLista
  try {
    const todos = await sock.groupFetchAllParticipating()
    gruposLista = Object.values(todos)
      .map((g) => ({ jid: g.id, nombre: g.subject || g.id }))
      .sort((a, b) => a.nombre.localeCompare(b.nombre))
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudieron leer los grupos: ${e.message}` })
    error(`No se pudieron leer los grupos: ${e.message}`)
    return SALIDA_OPERACION
  }
  const yo = jidPropio(sock)
  const datos = {
    ok: true,
    yo: yo ? { jid: yo, nombre: 'Mi propio chat' } : null,
    grupos: gruposLista
  }
  escribirResultado(datos)
  if (bandera('--json')) {
    process.stdout.write(JSON.stringify(datos) + '\n')
  } else {
    process.stdout.write('DESTINOS DISPONIBLES\n')
    process.stdout.write('────────────────────\n')
    if (datos.yo) process.stdout.write(`  ${datos.yo.nombre}\n`)
    for (const g of gruposLista) process.stdout.write(`  ${g.nombre}\n`)
    process.stdout.write('       La app puede usar --jid para enviar sin escribir números.\n')
  }
  return SALIDA_OK
}

async function grupos() {
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  await pausarFondo()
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
async function resolverJid(sock, chat, grupo, jid) {
  if (jid) {
    // JID elegido desde la app (grupo o contacto). No se pide ni se muestra
    // ningún número: el identificador ya viene resuelto por WhatsApp.
    const limpio = String(jid).trim()
    if (!/^[0-9A-Za-z._:-]+@(s\.whatsapp\.net|g\.us|lid|broadcast)$/.test(limpio)) {
      error('El identificador de destino no es un JID de WhatsApp válido.')
      return { jid: null, codigo: SALIDA_USO }
    }
    return { jid: limpio, codigo: SALIDA_OK }
  }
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
    if (chat.includes('@')) {
      const jidDirecto = jidDeChat(chat)
      if (!jidDirecto) {
        error('El identificador de chat no es válido.')
        return { jid: null, codigo: SALIDA_USO }
      }
      return { jid: jidDirecto, codigo: SALIDA_OK }
    }
    // Mismo normalizador que la vinculación: cualquier país, con --pais si el
    // número viene en formato local.
    const numero = normalizarTelefono(chat, parametro('--pais'))
    const problema = problemaTelefono(numero)
    if (problema) {
      error(problema)
      process.stdout.write('       Ejemplo: --chat 5215512345678 o --chat 2821325108 --pais MX\n')
      return { jid: null, codigo: SALIDA_USO }
    }
    const jid = jidDeChat(numero)
    if (!jid) {
      error('El contacto debe ser un número con prefijo de país (8–15 dígitos).')
      process.stdout.write('       Ejemplo: --chat 5215512345678 (52 país, 155… número).\n')
      return { jid: null, codigo: SALIDA_USO }
    }
    if (typeof sock.onWhatsApp === 'function') {
      try {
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
  const jidDestino = parametro('--jid')
  const archivo = parametro('--archivo')
  const texto = parametro('--texto')
  const audio = parametro('--audio')

  if ([chat, grupo, jidDestino].filter(Boolean).length !== 1) {
    error('Indica un solo destinatario: --chat <número>, --grupo <nombre> o --jid <JID>.')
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
    const mensaje = 'No hay una sesión de WhatsApp vinculada.'
    escribirResultado({ ok: false, error: mensaje })
    error(mensaje)
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  await pausarFondo()
  if (!tomarBloqueo()) {
    escribirResultado({ ok: false, error: 'Hay otra operación de WhatsApp en curso.' })
    return SALIDA_OPERACION
  }

  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudo conectar con WhatsApp: ${e.message}` })
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const destino = await resolverJid(sock, chat, grupo, jidDestino)
  if (!destino.jid) {
    escribirResultado({ ok: false, error: 'No se pudo resolver el destinatario elegido.' })
    return destino.codigo
  }
  const jid = destino.jid

  // El MIME se deduce del contenido real, no solo de la extensión. Si el
  // archivo fue renombrado, resolve() lo rechaza antes de enviarlo como BIN.
  let mime
  try {
    mime = mimeReal(archivo)
    if (audio) {
      const mimeAudio = mimeReal(audio)
      if (mimeAudio !== MIME_OGG) {
        throw new Error(`El audio del sound sticker debe ser OGG/Opus; se recibió ${mimeAudio}.`)
      }
    }
  } catch (e) {
    error(e.message)
    return SALIDA_ARCHIVO
  }
  const contenido = fs.readFileSync(archivo)
  const mensaje = {}
  if (mime === MIME_WEBP) {
    mensaje.sticker = contenido
  } else if (mime.startsWith('audio/')) {
    mensaje.audio = contenido
    mensaje.mimetype = mime === MIME_OGG ? 'audio/ogg; codecs=opus' : mime
    mensaje.ptt = mime === MIME_OGG
  } else if (mime.startsWith('image/')) {
    mensaje.image = contenido
    if (texto) mensaje.caption = texto
  } else if (mime.startsWith('video/')) {
    mensaje.video = contenido
    if (texto) mensaje.caption = texto
  } else {
    mensaje.document = contenido
    mensaje.fileName = path.basename(archivo)
    mensaje.mimetype = mime
  }

  try {
    if (audio && mime === MIME_WEBP) {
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
      escribirResultado({
        ok: true,
        messageId: resultado.messageId,
        jid,
        webpBytes: resultado.webpBytes,
        audioBytes: resultado.audioBytes,
        hasAudio: resultado.hasAudio,
        isAnimated: resultado.isAnimated
      })
      return SALIDA_OK
    }

    await enviarConRitmo(sock, jid, mensaje)
    if (texto && mime === MIME_WEBP) {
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
  const jidDestino = parametro('--jid')
  const webp = parametro('--webp')
  const ogg = parametro('--ogg')

  if ([chat, grupo, jidDestino].filter(Boolean).length !== 1) {
    error('Indica un solo destinatario: --chat <número>, --grupo <nombre> o --jid <JID>.')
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
  try {
    if (mimeReal(webp) !== MIME_WEBP) {
      throw new Error('El sticker no es un WebP real; corrige la conversión.')
    }
    if (mimeReal(ogg) !== MIME_OGG) {
      throw new Error('El audio del sound sticker debe ser OGG/Opus.')
    }
  } catch (e) {
    error(e.message)
    return SALIDA_ARCHIVO
  }
  if (!credenciales().vinculado) {
    const mensaje = 'No hay una sesión de WhatsApp vinculada.'
    escribirResultado({ ok: false, error: mensaje })
    error(mensaje)
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  await pausarFondo()
  if (!tomarBloqueo()) {
    escribirResultado({ ok: false, error: 'Hay otra operación de WhatsApp en curso.' })
    return SALIDA_OPERACION
  }

  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudo conectar con WhatsApp: ${e.message}` })
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const destino = await resolverJid(sock, chat, grupo, jidDestino)
  if (!destino.jid) {
    escribirResultado({ ok: false, error: 'No se pudo resolver el destinatario elegido.' })
    return destino.codigo
  }

  try {
    const enviado = await enviarSoundStickerConReintento(sock, destino.jid, {
      webpBuffer: fs.readFileSync(webp),
      audioBuffer: fs.readFileSync(ogg),
      isAnimated: true,
      emojis: ['🔊'],
      baileys: BAILEYS
    })
    sock = enviado.sock
    const resultado = enviado.resultado
    process.stdout.write('SOUND STICKER ENVIADO\n')
    process.stdout.write('─────────────────────\n')
    process.stdout.write(`Mensaje: ${resultado.messageId}\n`)
    process.stdout.write(`Destino: ${destino.jid}\n`)
    process.stdout.write(`WebP: ${resultado.webpBytes} bytes · ${resultado.width}×${resultado.height}\n`)
    process.stdout.write(`Audio: ${resultado.audioBytes} bytes · dentro del mismo mensaje\n`)
    process.stdout.write('Formato: audioStickerMessage (campo 134), sin ZIP.\n')
    escribirResultado({
      ok: true,
      messageId: resultado.messageId,
      jid: destino.jid,
      webpBytes: resultado.webpBytes,
      audioBytes: resultado.audioBytes,
      hasAudio: resultado.hasAudio,
      isAnimated: resultado.isAnimated
    })
    return SALIDA_OK
  } catch (e) {
    escribirResultado({ ok: false, error: e.message, jid: destino.jid })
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
  const jidDestino = parametro('--jid')

  if ([chat, grupo, jidDestino].filter(Boolean).length !== 1) {
    error('Indica un solo destinatario: --chat <número>, --grupo <nombre> o --jid <JID>.')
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
    const mensaje = 'No hay una sesión de WhatsApp vinculada.'
    escribirResultado({ ok: false, error: mensaje })
    error(mensaje)
    process.stdout.write('       Ejecuta «sticker whatsapp iniciar».\n')
    return SALIDA_DEPENDENCIA
  }
  await pausarFondo()
  if (!tomarBloqueo()) {
    escribirResultado({ ok: false, error: 'Hay otra operación de WhatsApp en curso.' })
    return SALIDA_OPERACION
  }

  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudo conectar con WhatsApp: ${e.message}` })
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const destino = await resolverJid(sock, chat, grupo, jidDestino)
  if (!destino.jid) {
    escribirResultado({ ok: false, error: 'No se pudo resolver el destinatario elegido.' })
    return destino.codigo
  }

  let enviados = 0
  let fallidos = 0
  const mensajes = []
  process.stdout.write(`LOTE DE SOUND STICKERS (${pares.length})\n`)
  process.stdout.write('──────────────────────────────\n')
  for (let i = 0; i < pares.length; i += 1) {
    const par = pares[i]
    const etiqueta = `[${i + 1}/${pares.length}] ${path.basename(par.webp)}`
    try {
      const enviado = await enviarSoundStickerConReintento(sock, destino.jid, {
        webpBuffer: fs.readFileSync(par.webp),
        audioBuffer: fs.readFileSync(par.ogg),
        isAnimated: true,
        emojis: ['🔊'],
        baileys: BAILEYS
      })
      sock = enviado.sock
      const resultado = enviado.resultado
      enviados += 1
      mensajes.push({ archivo: path.basename(par.webp), messageId: resultado.messageId })
      process.stdout.write(`${etiqueta} → ENVIADO (${resultado.messageId})\n`)
    } catch (e) {
      fallidos += 1
      mensajes.push({ archivo: path.basename(par.webp), error: e.message })
      process.stdout.write(`${etiqueta} → ERROR: ${e.message}\n`)
    }
  }

  process.stdout.write('──────────────────────────────\n')
  process.stdout.write(`Enviados: ${enviados} · Fallidos: ${fallidos}\n`)
  escribirResultado({
    ok: fallidos === 0,
    jid: destino.jid,
    enviados,
    fallidos,
    mensajes
  })
  if (fallidos > 0) {
    error('Algunos stickers del lote no se pudieron enviar.')
    return SALIDA_OPERACION
  }
  return SALIDA_OK
}

/**
 * Servicio de fondo: mantiene UNA conexión abierta con la sesión vinculada.
 *
 * Lo arranca el servicio en primer plano de Android. Reconecta con espera
 * creciente, guarda el estado en whatsapp/conexion.json y se detiene si el
 * teléfono cierra la sesión. La CLI puede pedir una pausa breve mediante
 * whatsapp/pausa.req para operar con su propia conexión.
 */
async function fondo() {
  const c = credenciales()
  if (!c.vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
    escribirConexion('sin-sesion')
    guardarEstado('sin-sesion')
    return SALIDA_DEPENDENCIA
  }
  const existente = pidFondo()
  if (existente && existente !== process.pid) {
    process.stdout.write(`El servicio de WhatsApp ya está activo (pid ${existente}).\n`)
    return SALIDA_OK
  }

  try {
    fs.writeFileSync(DAEMON_PID, String(process.pid))
  } catch (_) {
    error('No se pudo registrar el servicio de fondo.')
    return SALIDA_ARCHIVO
  }

  let detenido = false
  let sock = null
  let resolver = null
  let intento = 0
  escribirConexion('iniciando', { usuario: c.id, mensajes: 0 })

  const cerrarSocket = () => {
    const actual = sock
    sock = null
    try {
      actual?.end(undefined)
    } catch (_) {
      /* ya estaba cerrado */
    }
    const espera = resolver
    resolver = null
    try {
      espera?.({ motivo: 'pausa' })
    } catch (_) {
      /* la espera ya había terminado */
    }
  }

  const limpiarCredenciales = () => {
    try {
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
    } catch (_) {
      /* el almacén se recreará al volver a vincular */
    }
    borrarCodigo()
    guardarEstado('sin-sesion')
  }

  const terminar = () => {
    if (detenido) return
    detenido = true
    cerrarSocket()
    try {
      fs.rmSync(DAEMON_PID, { force: true })
    } catch (_) {
      /* el PID es informativo */
    }
    escribirConexion('detenido')
    process.exit(SALIDA_OK)
  }
  process.on('SIGTERM', terminar)
  process.on('SIGINT', terminar)

  // Vigila la petición de pausa de la CLI cada 400 ms.
  const reloj = setInterval(() => {
    if (detenido) return
    if (pausaSolicitada() && sock) {
      escribirConexion('pausado')
      cerrarSocket()
    }
  }, 400)

  // Latido real del proceso: permite a «estado» distinguir una conexión
  // viva de un archivo viejo sin inventar un estado.
  const latido = setInterval(() => {
    if (detenido) return
    escribirConexion(estadoConexion()?.estado || 'iniciando', { latido: Date.now() })
  }, 15000)

  while (!detenido) {
    if (!credenciales().vinculado) {
      // La CLI pudo cerrar la sesión mientras el servicio estaba en pausa.
      limpiarCredenciales()
      escribirConexion('sin-sesion')
      clearInterval(reloj)
      clearInterval(latido)
      try {
        fs.rmSync(DAEMON_PID, { force: true })
      } catch (_) {
        /* el PID es informativo */
      }
      return SALIDA_SIN_SESION
    }
    if (pausaSolicitada()) {
      escribirConexion('pausado')
      await dormir(500)
      continue
    }

    try {
      const version = await versionCliente()
      const { state, saveCreds } = await useMultiFileAuthState(AUTH)
      const actual = crearSocket(state, version)
      sock = actual
      actual.ev.on('creds.update', saveCreds)
      actual.ev.on('messages.upsert', (evento) => {
        if (evento?.type !== 'notify' || !Array.isArray(evento.messages)) return
        const previo = estadoConexion() || {}
        escribirConexion('conectado', {
          usuario: actual.user?.id || previo.usuario || c.id,
          mensajes: Number(previo.mensajes || 0) + evento.messages.length,
          ultimoMensaje: Date.now()
        })
      })

      const motivo = await new Promise((resolve) => {
        let resuelto = false
        let limite = null
        const terminarEspera = (valor) => {
          if (resuelto) return
          resuelto = true
          if (limite) clearTimeout(limite)
          if (resolver === terminarEspera) resolver = null
          resolve(valor)
        }
        resolver = terminarEspera
        limite = setTimeout(() => {
          terminarEspera({ motivo: 'tiempo-agotado' })
        }, 90000)
        actual.ev.on('connection.update', (u) => {
          if (u.connection === 'open') {
            intento = 0
            // La conexión ya está abierta: el límite solo cubría el saludo.
            if (limite) clearTimeout(limite)
            limite = null
            const previo = estadoConexion() || {}
            escribirConexion('conectado', {
              usuario: actual.user?.id || c.id,
              mensajes: Number(previo.mensajes || 0)
            })
          } else if (u.connection === 'close') {
            terminarEspera({
              motivo: 'cierre',
              codigo: u.lastDisconnect?.error?.output?.statusCode
            })
          }
        })
      })

      cerrarSocket()

      if (motivo.motivo === 'pausa') {
        escribirConexion('pausado')
        continue
      }

      if (motivo.codigo === DisconnectReason.loggedOut) {
        limpiarCredenciales()
        escribirConexion('sesion-cerrada')
        return SALIDA_SESION_CERRADA
      }

      if (motivo.codigo === DisconnectReason.restartRequired) {
        await dormir(500)
        continue
      }

      intento += 1
      const espera = Math.min(60000, 1000 * 2 ** Math.min(intento, 6))
      escribirConexion('reconectando', {
        reintento: intento,
        esperaS: Math.round(espera / 1000)
      })
      await dormir(espera)
    } catch (e) {
      cerrarSocket()
      intento += 1
      const espera = Math.min(60000, 1000 * 2 ** Math.min(intento, 6))
      escribirConexion('reconectando', {
        error: e.message,
        reintento: intento,
        esperaS: Math.round(espera / 1000)
      })
      await dormir(espera)
    }
  }

  clearInterval(reloj)
  clearInterval(latido)
  return SALIDA_OK
}

const comandos = {
  estado,
  perfil,
  validar: validarNumero,
  paises: listarPaises,
  limpiar,
  fondo,
  iniciar,
  cerrar,
  grupos,
  destinos,
  enviar,
  'enviar-audio': enviarAudio,
  'enviar-lote': enviarLote
}

const ejecutar = comandos[comando]
if (!ejecutar) {
  error(`El comando de WhatsApp no existe: ${comando || '(vacío)'}`)
  process.stdout.write('       Comandos: estado, perfil, validar, paises, limpiar, iniciar, cerrar, grupos, destinos, enviar, enviar-audio, enviar-lote.\n')
  process.exit(SALIDA_USO)
}

try {
  const codigo = await ejecutar()
  process.exit(codigo ?? SALIDA_OK)
} catch (e) {
  error(e && e.message ? e.message : String(e))
  process.exit(SALIDA_OPERACION)
}
