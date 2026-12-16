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
// Comandos: estado | iniciar | cerrar | grupos | destinos | enviar |
//            enviar-audio | enviar-lote (con --modo separado|nativo)
// ============================================================================

import makeWASocket, {
  Browsers,
  DisconnectReason,
  fetchLatestWaWebVersion,
  proto,
  generateWAMessage,
  prepareWAMessageMedia
} from '@whiskeysockets/baileys'
import qrcode from 'qrcode-terminal'
import pino from 'pino'
import {
  crearAuthAtomica,
  auditarCredenciales,
  respaldarAuth,
  registrarCripto,
  leerCripto,
  analizarRegistros,
  crearLoggerBaileys
} from './wa-auth.mjs'
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import {
  sendSoundSticker,
  stripSoundMetadata,
  withDisplayName,
  buildWaveform,
  oggDurationSeconds,
  validateOggOpus,
  validarParBuffers
} from './sound-sticker.mjs'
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
const DESTINOS_CACHE = path.join(WA, 'destinos-cache.json')
const OPERACIONES = path.join(WA, 'operaciones.jsonl')
const PROPIETARIO = path.join(WA, 'socket.owner')
const CRIPTO = path.join(WA, 'cripto.log')
const RESPALDOS = path.join(WA, 'respaldos')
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
const SALIDA_RED = 8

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

// libsignal imprime objetos de sesión completos (incluidas claves) con
// console.info/warn. Esos datos nunca deben acabar en la terminal ni en los
// registros de la app: se silencian solo los objetos que parecen sesiones.
const esSesionSignal = (valor) =>
  valor && typeof valor === 'object' &&
  ('currentRatchet' in valor || 'indexInfo' in valor || '_chains' in valor)
const PATRON_CRIPTO_CONSOLA =
  /(bad mac|messagecounter|key used already|failed to decrypt|closing open session|prekey bundle)/i
for (const metodo of ['log', 'info', 'warn', 'error', 'debug']) {
  const original = console[metodo].bind(console)
  console[metodo] = (...partes) => {
    if (partes.some(esSesionSignal)) return
    const texto = partes.map((p) => (p instanceof Error ? p.message : String(p))).join(' ')
    if (PATRON_CRIPTO_CONSOLA.test(texto)) {
      // libsignal escribe «Session error:...» por stderr. Se conserva una
      // copia estructurada para que el panel y la auditoría puedan leerla.
      registrarCripto(CRIPTO, {
        origen: 'libsignal',
        tipo: /bad mac/i.test(texto)
          ? 'bad_mac'
          : /messagecounter|key used already/i.test(texto)
            ? 'contador_repetido'
            : /failed to decrypt/i.test(texto)
              ? 'descifrado_fallido'
              : 'sesion_renegociada',
        mensaje: texto.slice(0, 300)
      })
    }
    original(...partes)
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
  } catch (e) {
    // En Android, comprobar otro proceso del mismo UID puede devolver EACCES
    // aunque el proceso exista. /proc lo confirma sin enviar señales.
    if (e && (e.code === 'EPERM' || e.code === 'EACCES')) {
      try {
        return fs.existsSync(`/proc/${numero}`)
      } catch (_) {
        return false
      }
    }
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
/**
 * Rutas equivalentes del almacén: Android expone el mismo directorio como
 * /data/data/... y como /data/user/0/.... Si se comparan literalmente, el
 * proceso de fondo parece ajeno y se llegaría a retirar su propiedad.
 */
const HOME_EQUIVALENTES = (() => {
  const base = [HOME, (() => {
    try {
      return fs.realpathSync(HOME)
    } catch (_) {
      return HOME
    }
  })()]
  const todos = new Set()
  for (const valor of base) {
    todos.add(valor)
    todos.add(valor.replace('/data/data/', '/data/user/0/'))
    todos.add(valor.replace('/data/user/0/', '/data/data/'))
  }
  return [...todos]
})()

function esProcesoWhatsApp(pid) {
  const linea = cmdlineDe(pid)
  // Sin permiso para leer /proc se falla cerrado: se asume que sigue siendo
  // el proceso de WhatsApp y no se retira su propiedad.
  if (!linea) return true
  if (!linea.includes('whatsapp.mjs')) return false
  return HOME_EQUIVALENTES.some((ruta) => linea.includes(ruta))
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

// ---------------------------------------------------------------------------
// Propiedad exclusiva de la sesión y cierre ordenado de sockets
// ---------------------------------------------------------------------------
// Dos procesos con el mismo directorio de credenciales avanzan el ratchet
// Signal por separado y el otro lado ya no puede descifrar: «Bad MAC» y
// «Key used already». El archivo `socket.owner` garantiza que solo un proceso
// abre socket a la vez; el servicio de fondo lo suelta antes de confirmar la
// pausa y la CLI no continúa si el propietario sigue vivo.

const SOCKETS = new Set()
let cerrarEnCurso = null

function leerPropietario(opciones = {}) {
  const limpiar = opciones.limpiar !== false
  const datos = leerJson(PROPIETARIO)
  if (!datos || !Number.isInteger(Number(datos.pid))) return null
  const pid = Number(datos.pid)
  if (pid === process.pid) return { ...datos, pid, propio: true }
  if (!pidVivo(pid) || !esProcesoWhatsApp(pid)) {
    // Propietario caducado: se retira para no bloquear la sesión para siempre.
    // La auditoría es de solo lectura y no borra nada.
    if (limpiar) {
      try {
        fs.unlinkSync(PROPIETARIO)
      } catch (_) {
        // Otro proceso lo retiró primero.
      }
    }
    return null
  }
  return { ...datos, pid, propio: false }
}

function propietario() {
  return leerPropietario()
}

/** Toma la propiedad. Devuelve el propietario que la impide, o null si la obtuvo. */
function tomarPropiedad(rol) {
  const actual = leerPropietario()
  if (actual && !actual.propio) return actual
  if (actual && actual.propio) return null
  const contenido = JSON.stringify({ pid: process.pid, rol, tiempo: Date.now() })
  const crear = () => {
    // open('wx') crea el archivo en una sola operación atómica y falla con
    // EEXIST si otro proceso lo creó antes. Se usa en lugar de link(), que en
    // el almacén privado de esta app devuelve EACCES.
    const descriptor = fs.openSync(PROPIETARIO, 'wx', 0o600)
    try {
      fs.writeSync(descriptor, contenido)
      fs.fsyncSync(descriptor)
    } finally {
      fs.closeSync(descriptor)
    }
  }
  try {
    crear()
    return null
  } catch (e) {
    if (e.code !== 'EEXIST') throw e
    const otro = leerPropietario()
    if (!otro || otro.propio) {
      // El propietario caducó entre la lectura y la creación: se retira una
      // sola vez y se reintenta.
      try {
        fs.unlinkSync(PROPIETARIO)
        crear()
        return null
      } catch (_) {
        return leerPropietario()
      }
    }
    return otro
  }
}

function soltarPropiedad() {
  try {
    const datos = leerJson(PROPIETARIO)
    if (datos && Number(datos.pid) === process.pid) fs.unlinkSync(PROPIETARIO)
  } catch (_) {
    // Sin propiedad que soltar.
  }
}

/** Cierra todos los sockets abiertos y espera a que Baileys termine de escribir. */
async function cerrarSockets() {
  if (cerrarEnCurso) return cerrarEnCurso
  cerrarEnCurso = (async () => {
    const abiertos = [...SOCKETS]
    SOCKETS.clear()
    for (const actual of abiertos) {
      try {
        await actual.end(undefined)
      } catch (_) {
        // El socket ya estaba cerrado.
      }
    }
    // Margen para que los `creds.update` pendientes lleguen al disco.
    await dormir(120)
    soltarPropiedad()
  })()
  try {
    await cerrarEnCurso
  } finally {
    cerrarEnCurso = null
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
let ultimaEscrituraConexion = 0
let conexionPendiente = null
let temporizadorConexion = null

function escribirConexion(estado, extra = {}) {
  // Escritura agrupada: ráfagas de mensajes/acuses no reescriben el
  // archivo cada vez; los cambios de estado se escriben al momento
  // y el resto como mucho cada 2 s (con el último dato guardado).
  const previo = estadoConexion() || {}
  const ahora = Date.now()
  if (previo.estado === estado && ahora - ultimaEscrituraConexion < 2000) {
    conexionPendiente = [estado, extra]
    if (!temporizadorConexion) {
      temporizadorConexion = setTimeout(() => {
        temporizadorConexion = null
        const pendiente = conexionPendiente
        conexionPendiente = null
        if (pendiente) escribirConexion(pendiente[0], pendiente[1])
      }, 2000 - (ahora - ultimaEscrituraConexion))
      temporizadorConexion.unref?.()
    }
    return
  }
  conexionPendiente = null
  ultimaEscrituraConexion = ahora
  const datos = {
    ...previo,
    ...extra,
    estado,
    tiempo: Date.now(),
    pid: extra.pid ?? process.pid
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
 * Reconcilia un `conexion.json` obsoleto.
 *
 * Si el proceso de fondo murió sin poder escribir (SIGKILL, OOM, Android lo
 * retiró), el archivo quedaba en «conectado» para siempre y el diagnóstico
 * mostraba una ADVERTENCIA eterna con un latido cada vez más viejo. Aquí el
 * estado se contrasta con la realidad observable: sin proceso de fondo vivo
 * (ni por daemon.pid ni en /proc) y con el latido caducado, el estado real
 * es «detenido» y se escribe así, conservando el último latido y los
 * mensajes descifrados como evidencia histórica. No se toca ninguna
 * credencial ni se declara conectado nada que no lo esté.
 */
function reconciliarConexion() {
  const conexion = estadoConexion()
  if (!conexion) return { conexion, reconciliado: false, edadLatido: null }
  const latido = Number(conexion.latido || conexion.tiempo || 0)
  const edadLatido = latido > 0
    ? Math.max(0, Math.round((Date.now() - latido) / 1000))
    : null
  const activos = ['conectado', 'iniciando', 'reconectando', 'esperando-sesion']
  if (!activos.includes(conexion.estado)) {
    return { conexion, reconciliado: false, edadLatido }
  }
  if (pidFondo()) return { conexion, reconciliado: false, edadLatido }
  // Un fondo recién arrancado puede aún no haber escrito daemon.pid: solo
  // se reconcilia cuando el latido ya caducó (el latido es cada 15 s).
  if (edadLatido !== null && edadLatido < 45) {
    return { conexion, reconciliado: false, edadLatido }
  }
  let fondoVivo = false
  try {
    fondoVivo = procesosWhatsApp().procesos.some((proc) => proc.rol === 'fondo')
  } catch (_) {
    fondoVivo = false
  }
  if (fondoVivo) return { conexion, reconciliado: false, edadLatido }
  escribirConexion('detenido', {
    pid: 0,
    latido: latido || 0,
    reconciliado: true,
    motivo: 'proceso_fondo_ausente',
    estadoAnterior: conexion.estado
  })
  return { conexion: estadoConexion(), reconciliado: true, edadLatido }
}

/** ¿El usuario dejó el segundo plano deseado? (segundo_plano.txt de la app) */
function fondoDeseado() {
  try {
    const texto = fs.readFileSync(path.join(WA, 'segundo_plano.txt'), 'utf8')
    const linea = texto.split('\n').find((l) => l.startsWith('deseado='))
    if (!linea) return null
    return linea.slice('deseado='.length).trim() === 'sí'
  } catch (_) {
    return null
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

/** Pausa pedida por ESTE proceso: solo quien pausó puede reanudar. */
let pausaPropia = null

function leerPausa() {
  const peticion = leerJson(PAUSA)
  if (!peticion || !Number.isInteger(Number(peticion.pid))) return null
  return { ...peticion, pid: Number(peticion.pid) }
}

/**
 * La CLI pide una pausa breve para usar una conexión propia.
 *
 * La petición lleva propietario (pid) y token: mientras el propietario siga
 * vivo la pausa no caduca por tiempo (una operación larga no debe ver cómo
 * el fondo reconecta a mitad y abre un segundo socket con la misma sesión)
 * y ningún otro comando puede levantarla al terminar.
 */
function pausaSolicitada() {
  const peticion = leerPausa()
  if (!peticion) return false
  if (peticion.pid === process.pid) return true
  if (!pidVivo(peticion.pid) || !esProcesoWhatsApp(peticion.pid)) {
    try {
      const actual = leerPausa()
      if (actual && actual.pid === peticion.pid &&
          actual.token === peticion.token) {
        fs.rmSync(PAUSA, { force: true })
      }
    } catch (_) {
      /* petición sin dueño ya retirada */
    }
    return false
  }
  return true
}

/**
 * Espera a que el servicio suelte la conexión antes de operar la CLI.
 *
 * No basta con leer `conexion.json`: el fondo escribe «pausado» y después
 * cierra el socket. Se espera a que además libere `socket.owner`, porque dos
 * sockets simultáneos con el mismo almacén Signal producen «Bad MAC».
 * Si no suelta la sesión, la operación falla en vez de arriesgar las claves.
 */
async function pausarFondo() {
  if (pausaPropia) return true
  // Otra operación ya pausó el fondo: no se sobrescribe su petición ni se
  // comparte la sesión; se falla como ocupada.
  const pausaAjena = leerPausa()
  if (pausaAjena && pausaAjena.pid !== process.pid && pausaSolicitada()) {
    throw new ErrorConexion(
      `Otra operación (pid ${pausaAjena.pid}) está usando la sesión de WhatsApp.`,
      'ocupada'
    )
  }
  if (!pidFondo()) {
    const dueno = leerPropietario()
    if (dueno && !dueno.propio) {
      throw new ErrorConexion(
        `Otra operación (pid ${dueno.pid}) está usando la sesión de WhatsApp.`,
        'ocupada'
      )
    }
    return false
  }
  const token = crypto.randomBytes(8).toString('hex')
  try {
    // Creación exclusiva: si otro proceso ganó la carrera, no se pisa.
    const descriptor = fs.openSync(PAUSA, 'wx', 0o600)
    try {
      fs.writeSync(descriptor,
        JSON.stringify({ pid: process.pid, token, tiempo: Date.now() }))
      fs.fsyncSync(descriptor)
    } finally {
      fs.closeSync(descriptor)
    }
    pausaPropia = { pid: process.pid, token }
  } catch (e) {
    if (e.code === 'EEXIST') {
      const ajena = leerPausa()
      throw new ErrorConexion(
        `Otra operación${ajena ? ` (pid ${ajena.pid})` : ''} está usando la sesión de WhatsApp.`,
        'ocupada'
      )
    }
    return false
  }
  const limite = Date.now() + 12000
  while (Date.now() < limite) {
    const datos = estadoConexion()
    const dueno = leerPropietario()
    if (!pidFondo()) return true
    if (datos?.estado === 'pausado' && !dueno) return true
    await dormir(150)
  }
  throw new ErrorConexion(
    'El servicio de fondo no soltó la sesión de WhatsApp; no se abrirá una segunda conexión.',
    'ocupada'
  )
}

/** Se ejecuta al salir del proceso: el fondo vuelve a conectar. Solo
 *  levanta la pausa quien la pidió (mismo pid y token); un comando que no
 *  pausó nunca reanuda el fondo durante el envío de otro. */
function reanudarFondo() {
  if (!pausaPropia) return
  try {
    const actual = leerPausa()
    if (actual && actual.pid === pausaPropia.pid &&
        actual.token === pausaPropia.token) {
      fs.rmSync(PAUSA, { force: true })
    }
  } catch (_) {
    /* no había pausa propia */
  }
  pausaPropia = null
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
      'con + (ej. +5215500000000) o indica el país con --pais MX.'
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
  // Creación exclusiva atómica (wx): dos procesos no pueden pasar a la vez
  // comprobando el PID y escribiendo después. Si existe, solo se retira
  // cuando su dueño ya no vive o no es este motor, y se reintenta una vez.
  for (let intento = 0; intento < 2; intento += 1) {
    try {
      const descriptor = fs.openSync(BLOQUEO, 'wx', 0o600)
      try {
        fs.writeSync(descriptor, String(process.pid))
        fs.fsyncSync(descriptor)
      } finally {
        fs.closeSync(descriptor)
      }
      return 0
    } catch (e) {
      if (e.code !== 'EEXIST') throw e
      let pid = 0
      try {
        pid = Number(fs.readFileSync(BLOQUEO, 'utf8').trim())
      } catch (_) {
        /* bloqueo ilegible: se trata como ocupado */
      }
      if (pid === process.pid) return 0
      if (pid > 0 && pidVivo(pid) && esProcesoWhatsApp(pid)) return pid
      if (pid > 0 && pidVivo(pid) && !cmdlineDe(pid)) return pid
      // Dueño caducado o ajeno: retirar solo si sigue siendo el mismo.
      try {
        if (Number(fs.readFileSync(BLOQUEO, 'utf8').trim()) === pid) {
          fs.unlinkSync(BLOQUEO)
        }
      } catch (_) {
        return pid > 0 ? pid : process.pid
      }
    }
  }
  try {
    return Number(fs.readFileSync(BLOQUEO, 'utf8').trim()) || process.pid
  } catch (_) {
    return process.pid
  }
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
  // Fecha LOCAL del teléfono, no UTC: el cupo diario se reinicia a
  // medianoche local, no a las 18:00/19:00 de México.
  const ahora = new Date()
  const mes = String(ahora.getMonth() + 1).padStart(2, '0')
  const dia = String(ahora.getDate()).padStart(2, '0')
  return `${ahora.getFullYear()}-${mes}-${dia}`
}

function cupoDiario() {
  const maximo = Number(process.env.STICKER_WA_MAX_DIARIO || 200)
  const ritmo = leerRitmo()
  const cuenta = ritmo.fecha === fechaHoy() ? Number(ritmo.cuenta || 0) : 0
  return { maximo, cuenta }
}

/** Ritmo mínimo entre mensajes (ms), para estimar el tiempo total. */
function esperaMinimaMs() {
  return Math.max(1000, Number(process.env.STICKER_WA_ESPERA_MS || 3000))
}

/**
 * Cupo diario conservador. No es una regla de WhatsApp: es un límite propio
 * para no convertir una cuenta nueva en una fuente de mensajes masivos.
 * Se puede ajustar con STICKER_WA_MAX_DIARIO (0 desactiva el límite).
 */
function comprobarCupo(cantidad = 1) {
  // Con `cantidad` se comprueba el TOTAL antes de enviar el primero: una
  // selección que no cabe en el cupo de hoy no se envía a medias. En modo
  // separado cada par consume dos mensajes y así se cuenta.
  const { maximo, cuenta } = cupoDiario()
  const necesarios = Math.max(1, Number(cantidad) || 1)
  if (Number.isFinite(maximo) && maximo > 0 && cuenta + necesarios > maximo) {
    throw new Error(
      `límite diario de ${maximo} envíos: hoy van ${cuenta} y esta ` +
      `operación necesita ${necesarios}; no se envió nada, inténtalo mañana ` +
      'o reduce destinatarios/stickers')
  }
  return cuenta
}

/**
 * Intervalo mínimo entre envíos con variación aleatoria. WhatsApp puede
 * limitar cuentas que envían en ráfaga; el valor por defecto es 3 s y se
 * puede ajustar con STICKER_WA_ESPERA_MS (nunca por debajo de 1 s).
 */
async function esperarTurno() {
  const minimo = esperaMinimaMs()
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

/** Aceptación desconocida: pudo enviarse; jamás se reintenta solo. */
function esIncierto(e) {
  return !!(e && (e.incierto || e.posibleEnvio))
}

function textoIncierto(e, que = 'el mensaje') {
  return `Estado incierto: ${que} pudo haber sido aceptado por WhatsApp ` +
    `(${e.message}). No se reintentó para no duplicarlo; comprueba el chat ` +
    'antes de volver a enviar.'
}

/** Fallo que debe detener toda la selección/lote, no seguir con el resto. */
function esFatalEnvio(e) {
  if (esIncierto(e)) return true
  if (e && (e.tipo === 'sesion-cerrada' || e.tipo === 'ocupada')) return true
  const texto = String(e && e.message ? e.message : e || '')
  if (/límite diario|sesión fue cerrada|sin sesión vinculada|logged ?out/i.test(texto)) {
    return true
  }
  return esConexionCaida(e)
}

// Plazo por operación: un envío colgado no bloquea el lote para
// siempre; al vencer se marca incierto (pudo aceptarse) y no se
// reintenta, igual que cualquier fallo de sendMessage.
async function conPlazoEnvio(promesa, ms = 90000) {
  let temporizador
  try {
    return await Promise.race([
      promesa,
      new Promise((_, reject) => {
        temporizador = setTimeout(
          () => reject(new Error('plazo de envío agotado')), ms)
      })
    ])
  } finally {
    clearTimeout(temporizador)
  }
}

async function enviarConRitmo(sock, jid, contenido, opciones) {
  comprobarCupo()
  await esperarTurno()
  // B5: idempotencia. Se fija un messageId propio antes de tocar la red
  // y se guarda en el mismo objeto de opciones: si el llamante reintenta
  // con esas opciones tras una caída, WhatsApp recibe el MISMO id y no
  // duplica el mensaje. Sin reintento automático tras aceptación
  // incierta (ver esIncierto): esto solo hace seguro el reintento que
  // ya existía para caídas previas a la aceptación.
  opciones = opciones || {}
  if (!opciones.messageId) {
    opciones.messageId =
      '3EB0' + crypto.randomBytes(9).toString('hex').toUpperCase()
  }
  try {
    const resultado = await conPlazoEnvio(
      sock.sendMessage(jid, contenido, opciones))
    registrarEnvio()
    return resultado
  } catch (e) {
    // sendMessage sube y transmite: si falla, la aceptación es desconocida.
    registrarEnvio()
    e.incierto = true
    e.posibleEnvio = true
    throw e
  }
}

async function enviarSoundStickerSeguro(sock, jid, opciones) {
  comprobarCupo()
  await esperarTurno()
  const operacionId = nuevaOperacionId()
  const versiones = versionesMotor()
  const base = {
    operacionId,
    modo: 'nativo',
    jid,
    tipo: tipoConversacion(jid),
    fecha: new Date().toISOString(),
    orden: ['sticker_audio'],
    tipoMensaje: 'audioStickerMessage',
    audioIntegrado: true,
    webpBytes: opciones.webpBuffer?.length || 0,
    audioBytes: opciones.audioBuffer?.length || 0,
    baileys: versiones.baileys,
    whatsappWeb: versiones.whatsappWeb
  }
  try {
    // Se persiste antes de tocar la red: si el proceso muere a mitad, el
    // seguimiento queda como PREPARANDO y «recibos» puede retomarlo.
    registrarOperacion({
      ...base,
      estadoOperacion: 'preparando',
      estados: ['preparando'],
      mensajesEnviados: 0,
      entrega: 'pendiente',
      lectura: 'pendiente',
      reproduccion: 'pendiente_verificacion',
      ok: true
    })
    const resultado = await conPlazoEnvio(sendSoundSticker(sock, jid, opciones))
    // Si el receptor pide un reenvío, Baileys puede responder con el mensaje
    // original mientras siga en memoria; sin esto el reenvío sería ilegible.
    recordarMensaje(resultado.messageId, resultado.message?.message || resultado.message)
    registrarEnvio()
    registrarOperacion({
      ...base,
      stickerMessageId: resultado.messageId,
      duracionAudio: resultado.audioSeconds,
    duracionExactaMs: resultado.duracionExactaMs ?? null,
      duracionExactaMs: resultado.duracionExactaMs ?? null,
      estadoOperacion: 'aceptado',
      estados: ['validado', 'enviando', 'aceptado'],
      mensajesEnviados: 1,
      entrega: 'pendiente',
      lectura: 'pendiente',
      reproduccion: 'pendiente_verificacion',
      ok: true
    })
    resultado.operacionId = operacionId
    resultado.operacionBase = base
    return resultado
  } catch (e) {
    const incierto = esIncierto(e)
    registrarOperacion({
      ...base,
      estadoOperacion: incierto ? 'incierto' : 'error',
      estados: ['validado', 'enviando', incierto ? 'incierto' : 'error'],
      mensajesEnviados: 0,
      entrega: 'no_confirmada',
      lectura: 'no_disponible',
      reproduccion: 'pendiente_verificacion',
      ok: false,
      incierto,
      error: incierto ? textoIncierto(e, 'el sticker con audio') : e.message
    })
    e.operacionId = operacionId
    throw e
  }
}

/** Cierra el registro de un envío nativo con el recibo real de WhatsApp. */
function cerrarOperacionNativa(resultado, recibo) {
  if (!resultado?.operacionBase) return null
  const estadoOperacion = estadoOperacionFinal({ ok: true, estados: [recibo.estado] })
  registrarOperacion({
    ...resultado.operacionBase,
    stickerMessageId: resultado.messageId,
    duracionAudio: resultado.audioSeconds,
    duracionExactaMs: resultado.duracionExactaMs ?? null,
    estado: recibo.estado,
    estadoCodigo: recibo.codigo,
    estadoOperacion,
    estados: ['validado', 'enviando', 'aceptado', recibo.estado],
    mensajesEnviados: 1,
    entrega: recibo.codigo >= 3 ? 'confirmada' : 'pendiente',
    lectura: recibo.codigo >= 4 ? 'confirmada' : 'pendiente',
    reproduccion: 'pendiente_verificacion',
    terminado: Date.now(),
    ok: true
  })
  return estadoOperacion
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
    // Si la aceptación es incierta, reintentar duplicaría el sticker.
    if (esIncierto(e)) throw e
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

function sha256Hex(buffer) {
  return crypto.createHash('sha256').update(buffer).digest('hex')
}

function nuevaOperacionId() {
  return 'ss_' + Date.now().toString(36) + '_' + crypto.randomBytes(4).toString('hex')
}

function tipoConversacion(jid) {
  return String(jid || '').endsWith('@g.us') ? 'grupo' : 'individual'
}

/** Versiones reales del motor y del cliente web, sin inventar valores. */
function versionesMotor() {
  let whatsappWeb = null
  try {
    const cache = JSON.parse(fs.readFileSync(VERSION_CACHE, 'utf8'))
    if (Array.isArray(cache.version)) whatsappWeb = cache.version.join('.')
  } catch (_) {
    /* sin caché de versión */
  }
  return { baileys: '7.0.0', whatsappWeb }
}

/**
 * Máquina de estados de una operación, derivada solo de los acuses reales.
 * `PREPARANDO` y `ENVIANDO` se registran durante el envío; el estado final
 * nunca asciende a ENTREGADO/LEIDO sin el recibo correspondiente.
 */
function estadoOperacionFinal({ ok, estados }) {
  if (!ok) return 'error'
  const lista = estados.filter(Boolean)
  if (lista.length === 0) return 'pendiente'
  if (lista.every((e) => e === 'leido')) return 'leido'
  if (lista.every((e) => e === 'leido' || e === 'entregado')) return 'entregado'
  if (lista.every((e) => e !== 'sin_confirmacion' && e !== 'no_enviado' && e !== 'error')) {
    return 'aceptado'
  }
  return 'pendiente'
}

/**
 * Fases visibles obligatorias del envío. El estado interno sigue siendo el
 * que producen los recibos; esta tabla solo lo nombra sin inventar ascensos.
 */
const FASES_ENVIO = {
  creado: 'CREADO',
  preparando: 'PROCESANDO',
  validado: 'VALIDADO',
  enviando: 'ENVIANDO',
  aceptado: 'ACEPTADO_POR_SERVIDOR',
  entregado: 'ENTREGADO',
  leido: 'LEIDO',
  pendiente: 'PENDIENTE_DE_RECIBO',
  no_confirmada: 'ENTREGA_NO_CONFIRMADA',
  sesion_no_autorizada: 'SESIÓN_NO_AUTORIZADA',
  tiempo_agotado: 'TIEMPO_DE_ESPERA_AGOTADO',
  reproduccion_no_verificada: 'REPRODUCCIÓN_NO_VERIFICADA',
  reproduccion_verificada: 'REPRODUCCIÓN_VERIFICADA',
  incierto: 'ENVIO_INCIERTO_NO_REINTENTAR',
  error: 'ERROR'
}

function faseOperacion(estado) {
  return FASES_ENVIO[estado] || 'PENDIENTE_DE_RECIBO'
}

/**
 * Registro interno de la operación. No se muestra al destinatario: sirve para
 * auditar el orden sticker → audio y volver a localizar ambos mensajes.
 */
function registrarOperacion(datos) {
  try {
    if (fs.existsSync(OPERACIONES) && fs.statSync(OPERACIONES).size > 2 * 1024 * 1024) {
      fs.renameSync(OPERACIONES, OPERACIONES + '.1')
    }
  } catch (_) {
    /* la rotación es informativa */
  }
  try {
    const registro = datos && datos.estadoOperacion
      ? { ...datos, fase: faseOperacion(datos.estadoOperacion) }
      : datos
    fs.appendFileSync(OPERACIONES, JSON.stringify(registro) + '\n')
  } catch (_) {
    /* el registro no bloquea el envío */
  }
}

/**
 * Entrega garantizada sin formato nativo:
 *   1. sticker animado (sin "sound-sha256" para no simular un sound sticker);
 *   2. nota de voz Ogg/Opus que cita al sticker (contextInfo.quotedMessage).
 * Son DOS mensajes de WhatsApp, no uno integrado. Ambos se reproducen con
 * los controles normales de la app y quedan unidos por la cita y por el
 * identificador interno de operación.
 */
async function enviarParSeparado(sock, jid, opciones = {}) {
  const webpOriginal = opciones.webpBuffer
  const audioBuffer = opciones.audioBuffer
  if (!webpOriginal?.length) throw new Error('Falta el WebP del sticker')
  if (!audioBuffer?.length) throw new Error('Falta el audio Ogg/Opus')
  // Par completo válido o nada: nunca un sticker mudo/desparejado.
  const par = validarParBuffers(webpOriginal, audioBuffer)
  if (!par.ok) {
    throw new Error(`Par WebP+Ogg inválido, no se envía: ${par.motivo}`)
  }
  // El nombre visible se escribe antes de quitar el sonido: así el modo
  // separado también conserva el nombre propio de cada sticker.
  const conNombre = opciones.packName
    ? withDisplayName(webpOriginal, opciones.packName, opciones.publisher)
    : webpOriginal
  const webp = opciones.stripSound === false
    ? conNombre
    : stripSoundMetadata(conNombre)
  const operacionId = nuevaOperacionId()
  const comenzado = Date.now()
  let socket = sock
  let stickerId = null
  let audioId = null
  let estadoSticker = 'sin_confirmacion'
  let estadoAudio = 'no_enviado'
  let codigoSticker = 0
  let codigoAudio = 0
  const esperarMs = Number(opciones.esperarMs || 3000)
  const reconectar = typeof opciones.reconectar === 'function'
    ? opciones.reconectar
    : null
  const versiones = versionesMotor()
  const duracionAudio = oggDurationSeconds(audioBuffer)
  const baseOperacion = {
    operacionId,
    modo: 'separado',
    jid,
    tipo: tipoConversacion(jid),
    fecha: new Date(comenzado).toISOString(),
    orden: ['sticker', 'audio'],
    tipoMensaje: 'sticker+audio_separado',
    audioIntegrado: false,
    webpBytes: webp.length,
    audioBytes: audioBuffer.length,
    duracionAudio,
    stickerSha256: sha256Hex(webp),
    audioSha256: sha256Hex(audioBuffer),
    baileys: versiones.baileys,
    whatsappWeb: versiones.whatsappWeb
  }

  registrarOperacion({
    ...baseOperacion,
    estadoOperacion: 'enviando',
    estados: ['preparando', 'validado', 'enviando'],
    mensajesEnviados: 0,
    iniciado: comenzado
  })

  // WhatsApp suele cerrar el socket justo después de aceptar un mensaje. Si
  // eso ocurre, se reconecta y se reintenta UNA vez el mensaje que faltaba:
  // nunca se reenvía el sticker que ya tiene messageId.
  const enviarConReintento = async (contenido, opcionesEnvio) => {
    try {
      return await enviarConRitmo(socket, jid, contenido, opcionesEnvio)
    } catch (e) {
      // Aceptación incierta: no se reenvía el mismo mensaje.
      if (esIncierto(e)) throw e
      if (!reconectar || !esConexionCaida(e)) throw e
      try {
        socket.end(undefined)
      } catch (_) {
        /* el socket ya estaba cerrado */
      }
      socket = await reconectar()
      return await enviarConRitmo(socket, jid, contenido, opcionesEnvio)
    }
  }

  try {
    const sticker = await enviarConReintento({
      sticker: webp,
      isAnimated: esWebpAnimado(webp),
      mimetype: 'image/webp'
    })
    stickerId = sticker?.key?.id || null
    const jidSticker = sticker?.key?.remoteJid || jid
    if (!stickerId) throw new Error('WhatsApp no devolvió messageId del sticker')
    if (!jidEquivalente(jid, jidSticker)) {
      // Ya se envió (hay messageId): un JID/LID distinto no convierte el
      // envío en error ni justifica reenviar; se avisa y se sigue.
      aviso(`WhatsApp registró el sticker con JID ${jidSticker} ` +
        `(destino elegido ${jid}); se conserva como enviado.`)
    }

    const audio = await enviarConReintento({
      audio: audioBuffer,
      mimetype: 'audio/ogg; codecs=opus',
      ptt: true,
      // `seconds` es entero en el protocolo: entero más cercano a la
      // duración exacta del Ogg (ver sound-sticker.mjs, residual 95).
      seconds: Math.max(1, Math.round(oggDurationSeconds(audioBuffer) || 1)),
      waveform: buildWaveform(audioBuffer)
    }, { quoted: sticker })
    audioId = audio?.key?.id || null
    const jidAudio = audio?.key?.remoteJid || jid
    if (!audioId) throw new Error('WhatsApp no devolvió messageId del audio')
    if (!jidEquivalente(jid, jidAudio)) {
      aviso(`WhatsApp registró el audio con JID ${jidAudio} ` +
        `(destino elegido ${jid}); se conserva como enviado.`)
    }

    const recibos = await esperarRecibos(socket, [stickerId, audioId], esperarMs)
    const reciboSticker = recibos[stickerId] || { codigo: 0, estado: 'aceptado_por_servidor' }
    const reciboAudio = recibos[audioId] || { codigo: 0, estado: 'aceptado_por_servidor' }
    estadoSticker = reciboSticker.estado
    estadoAudio = reciboAudio.estado
    codigoSticker = reciboSticker.codigo
    codigoAudio = reciboAudio.codigo
    const estados = [estadoSticker, estadoAudio]
    const estadoOperacion = estadoOperacionFinal({ ok: true, estados })
    const estadoResumen = estadoOperacion === 'leido'
      ? 'leido'
      : estadoOperacion === 'entregado'
        ? 'entregado'
        : 'aceptado_por_servidor'

    registrarOperacion({
      ...baseOperacion,
      stickerMessageId: stickerId,
      audioMessageId: audioId,
      estadoSticker,
      estadoAudio,
      codigoSticker,
      codigoAudio,
      estadoOperacion,
      estados: ['validado', 'enviando', 'aceptado', ...estados.filter((e, i, a) => a.indexOf(e) === i)],
      mensajesEnviados: 2,
      entrega: codigoSticker >= 3 && codigoAudio >= 3 ? 'confirmada' : 'pendiente',
      lectura: estadoOperacion === 'leido' ? 'confirmada' : 'pendiente',
      reproduccion: 'pendiente_verificacion',
      iniciado: comenzado,
      terminado: Date.now(),
      ok: true
    })

    return {
      ok: true,
      separado: true,
      operacionId,
      stickerMessageId: stickerId,
      audioMessageId: audioId,
      jidUsado: jidSticker,
      webpBytes: webp.length,
      audioBytes: audioBuffer.length,
      estado: estadoResumen,
      estadoCodigo: Math.min(codigoSticker, codigoAudio),
      estadoSticker,
      estadoAudio,
      estadoOperacion,
      entrega: codigoSticker >= 3 && codigoAudio >= 3 ? 'confirmada' : 'pendiente',
      lectura: estadoOperacion === 'leido' ? 'confirmada' : 'pendiente',
      reproduccion: 'pendiente_verificacion',
      sock: socket
    }
  } catch (e) {
    const incierto = esIncierto(e) || Boolean(stickerId)
    registrarOperacion({
      ...baseOperacion,
      stickerMessageId: stickerId,
      audioMessageId: audioId,
      estadoSticker,
      estadoAudio,
      estadoOperacion: incierto ? 'incierto' : 'error',
      estados: ['validado', 'enviando', incierto ? 'incierto' : 'error'],
      mensajesEnviados: stickerId ? 1 : 0,
      entrega: 'no_confirmada',
      lectura: 'no_disponible',
      reproduccion: 'pendiente_verificacion',
      iniciado: comenzado,
      terminado: Date.now(),
      ok: false,
      incierto,
      error: incierto
        ? textoIncierto(e, stickerId ? 'el audio' : 'el sticker')
        : e.message
    })
    e.operacionId = operacionId
    if (stickerId) e.stickerMessageId = stickerId
    if (incierto) e.incierto = true
    e.sock = socket
    throw e
  }
}

process.on('exit', () => {
  desbloquear()
  reanudarFondo()
})
process.on('SIGINT', async () => {
  marcarCodigoCancelado()
  process.stdout.write('\nOperación cancelada.\n')
  try {
    await cerrarSockets()
  } catch (_) {
    // El cierre es best-effort al cancelar.
  }
  process.exit(SALIDA_CANCELADA)
})
process.on('uncaughtException', (e) => {
  registrarCripto(CRIPTO, {
    origen: 'proceso',
    tipo: 'excepcion_no_controlada',
    detalle: e && e.message ? e.message : String(e)
  })
  error(e && e.message ? e.message : String(e))
  process.exit(SALIDA_OPERACION)
})
process.on('unhandledRejection', (e) => {
  registrarCripto(CRIPTO, {
    origen: 'proceso',
    tipo: 'promesa_rechazada',
    detalle: e && e.message ? e.message : String(e)
  })
  // 96: no seguir vivo con el bloqueo colgado; salir con error para
  // que el llamador vea el fallo (el handler de 'exit' desbloquea).
  error(e && e.message ? e.message : String(e))
  process.exit(SALIDA_OPERACION)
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
const PERFIL_POR_DEFECTO = {
  tipo: 'ubuntu',
  sistema: 'Ubuntu',
  nombre: 'Chrome',
  version: '22.04.4'
}
const TIPOS_IDENTIDAD = ['ubuntu', 'windows', 'macOS', 'android', 'baileys']
const IDENTIDAD = path.join(WA, 'identidad.json')

/**
 * Determina qué tipo de identidad se anunciará. El perfil de la app escribe
 * `tipo`/`plataforma`; los perfil.json antiguos solo tenían nombre y sistema y
 * se interpretan por sus palabras para no romper sesiones existentes.
 */
function tipoIdentidad(datos, nombre, sistema) {
  const declarado = String(datos.tipo || datos.plataforma || '').trim()
  if (TIPOS_IDENTIDAD.includes(declarado)) return declarado
  const pista = `${nombre} ${sistema}`.toLowerCase()
  if (pista.includes('android')) return 'android'
  if (pista.includes('mac')) return 'macOS'
  if (pista.includes('windows')) return 'windows'
  if (pista.includes('baileys')) return 'baileys'
  return 'ubuntu'
}

// Todos los iconos que WhatsApp admite: enum DeviceProps.PlatformType.
const ICONOS_IDENTIDAD = [
  'UNKNOWN', 'CHROME', 'FIREFOX', 'IE', 'OPERA', 'SAFARI', 'EDGE',
  'DESKTOP', 'IPAD', 'ANDROID_TABLET', 'OHANA', 'ALOHA', 'CATALINA',
  'TCL_TV', 'IOS_PHONE', 'IOS_CATALYST', 'ANDROID_PHONE',
  'ANDROID_AMBIGUOUS', 'WEAR_OS', 'AR_WRIST', 'AR_DEVICE', 'UWP',
  'VR', 'CLOUD_API', 'SMARTGLASSES'
]
const ICONOS_NAVEGADOR = new Set([
  'CHROME', 'FIREFOX', 'EDGE', 'SAFARI', 'OPERA', 'IE'
])
function iconoValido(icono) {
  const valor = String(icono || '').trim().toUpperCase()
  return ICONOS_IDENTIDAD.includes(valor) ? valor : ''
}

function perfilActual() {
  const datos = leerJson(PERFIL)
  if (!datos) return { ...PERFIL_POR_DEFECTO, icono: '' }
  // El campo navegador/agente viaja como nombre/navegador/aplicacion.
  const nombre = String(datos.nombre || datos.navegador || datos.aplicacion || '').trim()
  // Sistema y versión: con texto se aplican tal cual; vacíos no se
  // envía nada, sin valor aleatorio ni predeterminado inventado.
  // Solo un perfil.json antiguo sin la clave conserva el defecto.
  const sistema = String(datos.sistema ?? '').trim()
  const tipo = tipoIdentidad(datos, nombre, sistema)
  const icono = iconoValido(datos.icono)
  const version = String(datos.version ?? '')
  if (tipo === 'android') {
    const dispositivo = String(datos.dispositivo || '').trim() || sistema || nombre
    return {
      tipo, sistema: dispositivo || 'Android', nombre: 'Android',
      version, icono
    }
  }
  return {
    tipo,
    sistema,
    nombre: nombre || PERFIL_POR_DEFECTO.nombre,
    version,
    icono
  }
}

function guardarPerfil(perfil) {
  fs.mkdirSync(WA, { recursive: true })
  // Se conservan las claves extendidas (tipo, dispositivo…) que no se pasan.
  const previo = leerJson(PERFIL) || {}
  fs.writeFileSync(
    PERFIL,
    JSON.stringify({ ...previo, ...perfil }, null, 2) + '\n'
  )
}

const SISTEMAS_GENERICOS = new Set([
  'ubuntu', 'linux', 'windows', 'mac os', 'macos', 'baileys', 'android'
])

/**
 * Sistema libre que se envía de verdad al registrar (espejo de
 * WhatsAppIdentidad.sistemaAnunciado): con nombre personalizado, la
 * etiqueta completa tal como se escribió («Sistema (Oficial)»); si
 * el sistema quedó genérico sin tocar (Ubuntu…), solo el nombre
 * personalizado, sin Ubuntu/Linux en Dispositivos vinculados.
 */
function etiquetaPersonalizada(perfil) {
  const sistema = String(perfil.sistema || '').trim()
  if (!sistema) return perfil.nombre
  if (!iconoValido(perfil.icono) &&
      SISTEMAS_GENERICOS.has(sistema.toLowerCase())) {
    return perfil.nombre
  }
  return `${perfil.nombre} (${sistema})`
}

function sistemaAnunciado(perfil) {
  const icono = iconoValido(perfil.icono)
  if (perfil.tipo === 'android' && !icono) return perfil.sistema
  if (perfil.tipo === 'android') return perfil.sistema
  if (aplicacionConocida(perfil.nombre)) {
    const sistema = String(perfil.sistema || '').trim()
    if (!sistema && icono && !ICONOS_NAVEGADOR.has(icono)) {
      return perfil.nombre
    }
    return sistema
  }
  return etiquetaPersonalizada(perfil)
}

function aplicacionAnunciada(perfil) {
  const icono = iconoValido(perfil.icono)
  if (icono) {
    const canonica = {
      CHROME: 'Chrome', FIREFOX: 'Firefox', EDGE: 'Edge',
      SAFARI: 'Safari', OPERA: 'Opera', IE: 'IE',
      DESKTOP: 'Desktop', ANDROID_PHONE: 'Android'
    }[icono]
    // El resto del enum viaja tal cual: Baileys lo busca en
    // mayúsculas en DeviceProps.PlatformType.
    return canonica || icono
  }
  if (perfil.tipo === 'android') return 'Android'
  return aplicacionConocida(perfil.nombre) || 'Desktop'
}

function navegadorPerfil() {
  const p = perfilActual()
  // Solo las tuplas que Baileys entiende. Para Android, el nombre del equipo
  // va en la posición del sistema y la aplicación debe ser «Android» para que
  // el servidor reciba PlatformType.ANDROID_PHONE, que muestra solo ese
  // nombre. Con nombre personalizado se usa «Desktop»
  // (PlatformType.DESKTOP): WhatsApp muestra solo el texto de `os` —la
  // etiqueta tal como se escribió— sin «Chrome» ni otro nombre delante.
  // syncFullHistory va en false al vincular, así que Desktop no deriva a
  // DARWIN/WIN_HYBRID: webSubPlatform queda WEB_BROWSER.
  return [sistemaAnunciado(p), aplicacionAnunciada(p), p.version]
}

/**
 * Registra qué identidad se intentó anunciar en la vinculación. No es una
 * confirmación de WhatsApp: lo que el teléfono muestra solo se comprueba en
 * «Dispositivos vinculados».
 */
function registrarIdentidadEnviada(navegador, vinculacion) {
  try {
    fs.mkdirSync(WA, { recursive: true })
    const datos = {
      configurada: perfilActual(),
      enviada: {
        sistema: navegador[0],
        nombre: navegador[1],
        version: navegador[2]
      },
      vinculacion,
      fecha: new Date().toISOString()
    }
    fs.writeFileSync(IDENTIDAD, JSON.stringify(datos, null, 2) + '\n')
  } catch (_) {
    /* el registro es informativo */
  }
}

/**
 * Qué identidad decide el nombre en Dispositivos vinculados
 * (verificado en el Baileys 7.0.0 empaquetado y en el protocolo):
 *
 * · Registro (QR y código): deviceProps { os: browser[0],
 *   platformType: getPlatformType(browser[1]), version: browser[2] }.
 *   El sistema es texto libre: con navegador se refleja entre
 *   paréntesis («Chrome (Mi equipo)», «Firefox (Mi equipo)»); con
 *   DESKTOP o ANDROID_PHONE WhatsApp muestra solo ese texto, sin
 *   nombre delante. La aplicación es un enum (CHROME, FIREFOX,
 *   EDGE, SAFARI, OPERA, DESKTOP, ANDROID_PHONE…): un nombre
 *   personalizado se anuncia DESKTOP con la etiqueta escrita en
 *   `os`. La versión viaja de
 *   verdad gracias al parche de tools/package-whatsapp-runtime.sh.
 * · companion_hello (solo código): companion_platform_display NO
 *   es el nombre del dispositivo, es un campo de validación con
 *   lista blanca estricta «Navegador (Sistema)» y
 *   companion_platform_id debe ser el enum web que corresponde a
 *   ese navegador. Un sistema inventado («Chrome (Mi equipo)»),
 *   una aplicación inventada o «Android (…)» ahí producen
 *   <iq type="error"><error code="400" text="bad-request"/> y el
 *   código nace muerto, aunque la misma tupla complete el QR.
 * · La aceptación no es un «200»: este flujo es XMPP binario, no
 *   HTTP. Aceptado = <iq type="result"> con link_code_pairing_ref;
 *   rechazado = <iq type="error"> con código 400. Después llegan
 *   primary_hello, companion_finish y pair-success, y la conexión
 *   se reinicia con 515 (restartRequired) ya registrada.
 *
 * Por eso el código separa los dos planos: el registro conserva la
 * tupla elegida tal cual (máxima personalización en Dispositivos
 * vinculados) y companion_hello lleva desde el primer intento la
 * combinación canónica que el servidor acepta —navegador conocido
 * con su id exacto y sistema de la lista blanca más cercano al
 * elegido—, sin esperar a un 400 para degradar. El Baileys
 * empaquetado espera la respuesta IQ (query, no sendNode): el
 * código solo se muestra si el servidor respondió type="result".
 * Solo si aun así hubiera un 400 (la lista blanca puede cambiar)
 * se reintenta una vez con la tupla canónica completa, avisado.
 */
const APLICACIONES_CONOCIDAS = {
  chrome: 'Chrome',
  edge: 'Edge',
  firefox: 'Firefox',
  ie: 'IE',
  opera: 'Opera',
  safari: 'Safari',
  desktop: 'Desktop'
}
// Navegadores que la lista blanca de companion_hello acepta con su
// companion_platform_id exacto (CompanionWebClientType).
const APLICACIONES_CODIGO = {
  chrome: ['Chrome', '1'],
  edge: ['Edge', '2'],
  firefox: ['Firefox', '3'],
  opera: ['Opera', '5'],
  safari: ['Safari', '6']
}
// Sistemas que la lista blanca acepta tal cual entre paréntesis.
const SISTEMAS_CODIGO = {
  'mac os': 'Mac OS',
  macos: 'macOS',
  windows: 'Windows',
  linux: 'Linux',
  ubuntu: 'Ubuntu',
  debian: 'Debian',
  fedora: 'Fedora',
  centos: 'CentOS',
  gentoo: 'Gentoo',
  manjaro: 'Manjaro',
  'chromium os': 'Chromium OS',
  android: 'Android',
  ios: 'iOS'
}

function aplicacionConocida(nombre) {
  return APLICACIONES_CONOCIDAS[String(nombre || '').trim().toLowerCase()]
    || null
}

/** Sistema canónico para companion_hello, el más cercano al elegido. */
function sistemaParaCodigo(perfil) {
  const sistema = String(perfil.sistema || '').trim()
  const exacto = SISTEMAS_CODIGO[sistema.toLowerCase()]
  if (exacto) return exacto
  const pista = sistema.toLowerCase()
  if (pista.includes('mac') || pista.includes('darwin')) return 'Mac OS'
  if (pista.includes('win')) return 'Windows'
  if (pista.includes('android')) return 'Android'
  if (pista.includes('ios') || pista.includes('iphone')
      || pista.includes('ipad')) return 'iOS'
  if (pista.includes('ubuntu')) return 'Ubuntu'
  if (pista.includes('debian')) return 'Debian'
  if (pista.includes('fedora')) return 'Fedora'
  if (pista.includes('centos')) return 'CentOS'
  if (pista.includes('gentoo')) return 'Gentoo'
  if (pista.includes('manjaro')) return 'Manjaro'
  if (pista.includes('chromium')) return 'Chromium OS'
  if (pista.includes('linux') || pista.includes('unix')
      || pista.includes('bsd') || pista.includes('arch')
      || pista.includes('kali') || pista.includes('nixos')
      || pista.includes('suse') || pista.includes('mint')
      || pista.includes('pop')) return 'Linux'
  // Sistema inventado: el canónico del tipo elegido.
  if (perfil.tipo === 'windows') return 'Windows'
  if (perfil.tipo === 'macOS') return 'Mac OS'
  if (perfil.tipo === 'android') return 'Android'
  if (perfil.tipo === 'baileys') return 'Linux'
  return 'Ubuntu'
}

// Icono con el que WhatsApp sustituye el nombre por el suyo en
// Dispositivos vinculados aunque el registro lleve tu etiqueta en
// todos los campos de texto: Desconocido se muestra como otro
// dispositivo sin el texto. Reloj Wear OS se vio como «Wear OS»
// cuando el registro era incoherente (platformType WEAR_OS con
// userAgent.platform WEB y device «Desktop»); ahora viajan todas
// las variables coherentes con el icono (platform WEAROS,
// deviceType WEARABLE y tu etiqueta en os, device, manufacturer,
// deviceModelType y deviceBoard), así que ya no se da por
// sustituido: se comprueba en Dispositivos vinculados al vincular.
const NOMBRES_SUSTITUIDOS = {
  UNKNOWN: 'Otro dispositivo'
}
const ICONOS_CONSERVAN = new Set([
  'DESKTOP', 'ANDROID_PHONE', 'ANDROID_TABLET'
])

/** Identidad que WhatsApp anunciará de verdad para esta tupla. */
function identidadAnunciada(navegador) {
  const sistema = navegador[0]
  const aplicacion = navegador[1]
  const sustituido = NOMBRES_SUSTITUIDOS[
    String(aplicacion || '').trim().toUpperCase()]
  if (sustituido) return sustituido
  // Icono de navegador: WhatsApp antepone su nombre y tu
  // etiqueta se conserva entre paréntesis. Computadora,
  // Teléfono/Tableta Android y nombre personalizado: solo el
  // texto de `os`, tal cual. El resto de tipos de dispositivo
  // lleva tu etiqueta en `os`, sin confirmar que la muestre.
  const conocida = aplicacionConocida(aplicacion)
  if (!conocida || conocida === 'Desktop') return sistema
  const visible = conocida === 'Chrome' ? 'Google Chrome' : conocida
  return sistema ? `${visible} (${sistema})` : visible
}

function navegadorCanonico() {
  return Browsers.ubuntu('Chrome')
}

/**
 * Último recurso si aun con la combinación canónica hubiera un 400:
 * tupla canónica completa Chrome (Ubuntu), conservando la versión.
 */
function identidadAjustada() {
  const canonico = navegadorCanonico()
  const navegador = navegadorPerfil()
  return [canonico[0], canonico[1], navegador[2] || canonico[2]]
}

/**
 * Vinculación con código sin 400: el registro conserva la tupla
 * elegida tal cual y companion_hello lleva desde el primer intento
 * el display canónico aceptado con su platform_id exacto. Solo se
 * normaliza la capitalización de las aplicaciones conocidas en la
 * tupla de registro, porque el mapa de Baileys distingue «Chrome»
 * de «chrome».
 */
function identidadParaCodigo() {
  const perfil = perfilActual()
  const navegador = navegadorPerfil()
  const conocida = aplicacionConocida(perfil.nombre)
  // El icono elegido manda en el registro; sin icono solo se
  // normaliza la capitalización del navegador conocido.
  const registro = conocida && perfil.tipo !== 'android' &&
      !iconoValido(perfil.icono)
    ? [navegador[0], conocida, navegador[2]]
    : navegador
  const iconoCodigo = iconoValido(perfil.icono).toLowerCase()
  const [aplicacion, platformId] =
    APLICACIONES_CODIGO[iconoCodigo] ||
    APLICACIONES_CODIGO[String(perfil.nombre || '').trim().toLowerCase()]
    || APLICACIONES_CODIGO.chrome
  const display = `${aplicacion} (${sistemaParaCodigo(perfil)})`
  let aviso = ''
  if (display !== describirNavegador(registro)) {
    aviso = `la solicitud del código se valida como «${display}» ` +
      '(lista blanca del servidor; así no la rechaza con 400) y ' +
      'el registro conserva tu identidad «' +
      `${identidadAnunciada(registro)}»` +
      `${registro[2] ? ' · versión ' + registro[2] : ''} ` +
      'para Dispositivos vinculados'
  }
  return { navegador: registro, display, platformId, aviso }
}

function describirNavegador(navegador) {
  return identidadAnunciada(navegador)
}

async function perfil() {
  const nombre = parametro('--navegador') || parametro('--nombre')
  const sistema = parametro('--sistema')
  const version = parametro('--version')
  const iconoPedido = parametro('--icono')
  const tipoPedido = parametro('--tipo')
  const actual = perfilActual()
  if (!nombre && sistema === null && version === null &&
      iconoPedido === null && !tipoPedido) {
    process.stdout.write('PERFIL DE DISPOSITIVO\n')
    process.stdout.write('─────────────────────\n')
    process.stdout.write(`Tipo:         ${actual.tipo}\n`)
    process.stdout.write(`Navegador:    ${actual.nombre}\n`)
    process.stdout.write(`Sistema:      ${actual.sistema}\n`)
    process.stdout.write(`Icono:        ${actual.icono || '(automático)'} ` +
      '(platformType que viaja al vincular)\n')
    process.stdout.write(`Versión:      ${actual.version || '(sin versión)'} ` +
      '(viaja en deviceProps al vincular; mostrarla lo decide WhatsApp)\n')
    process.stdout.write(
      `Anunciada:    ${identidadAnunciada(navegadorPerfil())}\n`
    )
    process.stdout.write(`Aviso:        se aplica al vincular de nuevo. WhatsApp no\n`)
    process.stdout.write('              permite renombrar un dispositivo ya vinculado.\n')
    process.stdout.write('Tipos:        ubuntu, windows, macOS, android, baileys\n')
    process.stdout.write('Presets:      WhatsApp Web, Android, Linux, Chrome, Ubuntu\n')
    process.stdout.write('Cambiar:      sticker whatsapp perfil --navegador «Mi agente» --sistema «Mi sistema»\n')
    process.stdout.write('Avanzado:     sticker whatsapp perfil --tipo windows --navegador Edge\n')
    return SALIDA_OK
  }
  const limpio = (valor) => String(valor || '').replace(/[\r\n\t]/g, ' ').trim()
  const nuevoNombre = limpio(nombre) || actual.nombre
  // Con la clave presente y vacía se limpia de verdad: no se envía
  // nada. Sin la clave se conserva lo guardado.
  const nuevoSistema = sistema === null ? actual.sistema : limpio(sistema)
  const nuevaVersion = version === null ? actual.version : limpio(version)
  const nuevoIcono = iconoPedido === null
    ? (actual.icono || '')
    : iconoValido(iconoPedido)
  if (iconoPedido !== null && iconoPedido.trim() &&
      !nuevoIcono) {
    error(`Icono desconocido: ${iconoPedido}. Usa uno de: ` +
      `${ICONOS_IDENTIDAD.join(', ')} (o vacío = automático).`)
    return SALIDA_USO
  }
  if (tipoPedido && !TIPOS_IDENTIDAD.includes(tipoPedido)) {
    error(`Tipo desconocido: ${tipoPedido}. Usa ${TIPOS_IDENTIDAD.join(', ')}.`)
    return SALIDA_USO
  }
  const tipo = tipoPedido || tipoIdentidad({}, nuevoNombre, nuevoSistema)
  if (!nuevoNombre || nuevoNombre.length > 40) {
    error('El nombre debe tener entre 1 y 40 caracteres.')
    return SALIDA_USO
  }
  if (nuevoSistema.length > 40 ||
      (tipo === 'android' && !nuevoSistema)) {
    error(tipo === 'android'
      ? 'El nombre del teléfono debe tener entre 1 y 40 caracteres.'
      : 'El sistema admite hasta 40 caracteres.')
    return SALIDA_USO
  }
  if (nuevaVersion.length > 20) {
    error('La versión admite hasta 20 caracteres.')
    return SALIDA_USO
  }
  const perfil = {
    tipo,
    nombre: tipo === 'android' ? 'Android' : nuevoNombre,
    navegador: tipo === 'android' ? 'Android' : nuevoNombre,
    aplicacion: tipo === 'android' ? 'Android' : nuevoNombre,
    sistema: nuevoSistema,
    version: nuevaVersion,
    icono: nuevoIcono,
    dispositivo: tipo === 'android' ? nuevoSistema : ''
  }
  guardarPerfil(perfil)
  process.stdout.write('PERFIL GUARDADO\n')
  process.stdout.write(`Tipo:         ${tipo}\n`)
  process.stdout.write(`Navegador:    ${perfil.nombre}\n`)
  process.stdout.write(`Sistema:      ${perfil.sistema || '(sin sistema)'}\n`)
  process.stdout.write(`Icono:        ${perfil.icono || '(automático)'}\n`)
  process.stdout.write(`Versión:      ${perfil.version || '(sin versión)'}\n`)
  process.stdout.write(
    `Anunciada:    ${identidadAnunciada(navegadorPerfil())}\n`)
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
const MENSAJES_RECIENTES = new Map()

function recordarMensaje(id, mensaje) {
  if (!id || !mensaje) return
  MENSAJES_RECIENTES.set(id, mensaje)
  // Baileys puede pedir un reenvío durante varios minutos; se conservan los
  // últimos 128 mensajes y se descartan los más antiguos.
  while (MENSAJES_RECIENTES.size > 128) {
    const primero = MENSAJES_RECIENTES.keys().next().value
    MENSAJES_RECIENTES.delete(primero)
  }
}

function crearSocket(state, version, navegadorElegido = null, extra = {}) {
  const navegador = navegadorElegido || navegadorPerfil()
  const opciones = {
    auth: state,
    // Los avisos de Signal se guardan clasificados en cripto.log; el detalle
    // con claves o nodos completos nunca se escribe.
    logger: crearLoggerBaileys(CRIPTO),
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
    // Sin el mensaje original, una solicitud de reenvío del receptor termina
    // en «no se pudo descifrar». Se responde con el mensaje que acabamos de
    // enviar mientras siga en memoria.
    getMessage: async (clave) => MENSAJES_RECIENTES.get(clave?.id),
    ...extra
  }
  if (version) opciones.version = version
  const socket = makeWASocket(opciones)
  SOCKETS.add(socket)
  return socket
}

/**
 * Clasificación del cierre durante la vinculación.
 *
 * 515 (restartRequired) es el reinicio normal tras pair-success.
 * 516 es un stream:error sin motivo que WhatsApp envía a veces
 * justo después de pair-success/pair-device-sign en lugar del 515:
 * el dispositivo ya quedó confirmado y lo correcto es guardar las
 * credenciales nuevas y reconectar con ellas, no declarar un
 * rechazo ni borrar la sesión. Solo un 401 posterior significa que
 * el servidor invalidó esas credenciales.
 */
function clasificarCierreVinculacion(codigo) {
  if (codigo === DisconnectReason.loggedOut) return 'sesion-cerrada'
  if (codigo === DisconnectReason.restartRequired || codigo === 516) {
    return 'reiniciar'
  }
  return 'transitoria'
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
        } else if (clasificarCierreVinculacion(codigo) === 'reiniciar') {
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

async function conectarConSesion(limiteMs = 60000, alCrear = null, opcionesExtra = {}) {
  // Un solo dueño del almacén Signal. Si el fondo aún no lo soltó, se falla
  // en vez de abrir una segunda conexión que corrompería el ratchet.
  const ocupado = tomarPropiedad('cli')
  if (ocupado) {
    throw new ErrorConexion(
      `La sesión está en uso por ${ocupado.rol || 'otro proceso'} (pid ${ocupado.pid}).`,
      'ocupada'
    )
  }
  const version = await versionCliente()
  let ultimo = null
  let auth = null
  // limiteMs es el presupuesto TOTAL de conexión, no por intento: tres
  // intentos de 90 s superarían cualquier timeout del llamador y dejarían
  // el proceso huérfano reteniendo la sesión.
  const finConexion = Date.now() + Math.max(1000, limiteMs)
  try {
    for (let intento = 1; intento <= 3; intento += 1) {
      auth = await crearAuthAtomica(AUTH, {
        registrar: (evento) =>
          registrarCripto(CRIPTO, { origen: 'auth', ...evento })
      })
      const sock = crearSocket(auth.state, version, null, opcionesExtra)
      sock.ev.on('creds.update', async () => {
        auth.marcarCredsSucias()
        try {
          await auth.saveCreds()
        } catch (e) {
          registrarCripto(CRIPTO, {
            origen: 'auth',
            tipo: 'credenciales_no_guardadas',
            detalle: e.message
          })
        }
      })
      try {
        if (typeof alCrear === 'function') alCrear(sock)
        return await esperarConexion(
          sock, Math.max(1000, finConexion - Date.now()))
      } catch (e) {
        ultimo = e
        SOCKETS.delete(sock)
        try {
          await sock.end(undefined)
        } catch (_) {
          /* ya estaba cerrado */
        }
        const recuperable = e.tipo === 'reiniciar' || e.tipo === 'transitoria'
        if (!recuperable || intento === 3) break
        await dormir(1500 * intento)
      }
    }
  } catch (e) {
    soltarPropiedad()
    throw e
  }
  soltarPropiedad()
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
  const navegadorConfigurado = navegadorPerfil()
  process.stdout.write(
    `Identidad:    ${describirNavegador(navegadorConfigurado)} · tipo ${p.tipo}\n`
  )
  process.stdout.write(
    `Anunciada:    ${identidadAnunciada(navegadorConfigurado)} ` +
    '(lo que el protocolo permite mostrar)\n'
  )
  process.stdout.write('              (se aplica en la PRÓXIMA vinculación)\n')
  const enviada = leerJson(IDENTIDAD)
  if (enviada?.enviada) {
    const e = enviada.enviada
    const fecha = String(enviada.fecha || '').replace('T', ' ').replace(/\..*$/, '')
    process.stdout.write(
      `Enviada:      ${e.nombre} (${e.sistema}) · ` +
      `${enviada.vinculacion === 'codigo' ? 'código' : 'QR'} ${fecha}\n`
    )
  }
  process.stdout.write('Confirmada:   solo visible en el teléfono → Dispositivos vinculados\n')

  const pid = pidFondo()
  const { conexion, reconciliado } = reconciliarConexion()
  if (pid) {
    process.stdout.write(`Fondo:        ACTIVO (pid ${pid})\n`)
    process.stdout.write(`Conexión:     ${describirConexion(conexion)}\n`)
    const latido = Number(conexion?.latido || conexion?.tiempo || 0)
    if (latido > 0) {
      const segundos = Math.max(0, Math.round((Date.now() - latido) / 1000))
      process.stdout.write(`Latido:       hace ${segundos} s\n`)
    }
  } else if (reconciliado) {
    process.stdout.write('Fondo:        DETENIDO\n')
    process.stdout.write(
      'Conexión:     DETENIDO (el estado anterior era obsoleto: el proceso ' +
      'de fondo ya no existía y se ha reconciliado)\n'
    )
    process.stdout.write(
      'Para mantenerlo activo: panel WHATSAPP → ACTIVAR SEGUNDO PLANO.\n'
    )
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
  process.stdout.write(`Ritmo:        intervalo mínimo entre envíos y cupo diario activos\n`)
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
      process.stdout.write('       También puedes escribir el número completo: --codigo +5215500000000\n')
      process.stdout.write('       Debe ser el número de la cuenta principal de WhatsApp.\n')
      return SALIDA_USO
    }
  }

  await pausarFondo()
  const otro = bloquear()
  if (otro) {
    error(`Ya hay una operación de WhatsApp en curso (pid ${otro}).`)
    return SALIDA_OPERACION
  }
  const dueno = tomarPropiedad('vinculacion')
  if (dueno) {
    error(`La sesión está en uso por ${dueno.rol || 'otro proceso'} (pid ${dueno.pid}).`)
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
  let paraCodigo = numero ? identidadParaCodigo() : null
  let navegadorAnunciado = numero
    ? paraCodigo.navegador
    : navegadorPerfil()
  let reintentoAjustado = false
  process.stdout.write(
    `Identidad:    ${describirNavegador(navegadorAnunciado)}` +
    `${navegadorAnunciado[2] ? ' · versión ' + navegadorAnunciado[2] : ''} ` +
    `(${numero ? 'código' : 'QR'})\n`
  )
  if (String(navegadorAnunciado[1]).toLowerCase() === 'desktop') {
    process.stdout.write(
      '              Nombre personalizado: se anuncia solo, tal ' +
      'como se escribió, sin navegador delante.\n'
    )
  }
  if (paraCodigo && paraCodigo.aviso) {
    process.stdout.write(`              Aviso: ${paraCodigo.aviso}.\n`)
  }
  if (numero) {
    const p = paisDelNumero(numero)
    process.stdout.write(`Número: +${numero}`)
    if (p) process.stdout.write(` — ${p.emoji} ${p.nombre} (+${p.codigo})`)
    process.stdout.write('\n')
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
  let authActual = null
  // pair-success recibido: el dispositivo ya está confirmado y un
  // cierre 515/516 es el reinicio para completar, no un rechazo.
  let confirmado = false
  let ultimoTipo = null
  const MAX_INTENTOS = 8

  for (let intento = 1; intento <= MAX_INTENTOS; intento += 1) {
    if (intento > 1) {
      if (ultimoTipo === 'reiniciar') {
        process.stdout.write(
          '\nReiniciando la conexión con las credenciales nuevas ' +
          'para completar la vinculación…\n'
        )
        await dormir(1000)
      } else {
        const espera = Math.min(8000, 1000 * 2 ** (intento - 2))
        process.stdout.write(
          `\nReconectando (intento ${intento}/${MAX_INTENTOS}) en ${Math.round(espera / 1000)} s…\n`
        )
        await dormir(espera)
      }
    }

    authActual = await crearAuthAtomica(AUTH, {
      registrar: (evento) => registrarCripto(CRIPTO, { origen: 'auth', ...evento })
    })
    const sock = crearSocket(authActual.state, version, navegadorAnunciado,
      numero && paraCodigo ? {
        companionPlatformDisplay: paraCodigo.display,
        companionPlatformId: paraCodigo.platformId
      } : {})
    sock.ev.on('creds.update', async () => {
      authActual.marcarCredsSucias()
      try {
        await authActual.saveCreds()
      } catch (e) {
        registrarCripto(CRIPTO, {
          origen: 'auth',
          tipo: 'credenciales_no_guardadas',
          detalle: e.message
        })
      }
    })
    depurar(
      'navegador de vinculación',
      describirNavegador(navegadorAnunciado)
    )
    registrarIdentidadEnviada(
      navegadorAnunciado,
      numero ? 'codigo' : 'qr'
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
          // requestPairingCode espera la respuesta del companion_hello:
          // solo resuelve si el servidor respondió <iq type="result">
          // (no hay «200» en este flujo); un 400 llega como error y el
          // código nunca se muestra.
          const codigo = await sock.requestPairingCode(numero)
          if (resuelto) return
          process.stdout.write(
            'WhatsApp aceptó la solicitud del código ' +
            '(respuesta IQ result).\n'
          )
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
          const codigoError = Number(e.data || e.output?.statusCode || 0)
          if (codigoError === 400
              || /bad-request/i.test(String(e.message))) {
            terminar({ tipo: 'transitoria', codigo: 400 })
          } else if (/invalid|not-authorized|forbidden/i.test(String(e.message))) {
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
        if (u.isNewLogin) {
          confirmado = true
          process.stdout.write(
            '\nWhatsApp confirmó el dispositivo. Completando la ' +
            'vinculación…\n'
          )
        }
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
          if (sock.authState?.creds?.registered
              && sock.authState?.creds?.me?.id) {
            confirmado = true
          }
          terminar({
            tipo: clasificarCierreVinculacion(codigo),
            codigo
          })
        }
      })
    })

    ultimoTipo = resultado.tipo
    if (resultado.tipo === 'abierta') {
      try {
        await authActual.saveCreds()
      } catch (_) {
        /* se comprueba el estado igualmente */
      }
      const me = resultado.sock.authState?.creds?.me
      const registrado = Boolean(resultado.sock.authState?.creds?.registered)
      SOCKETS.delete(resultado.sock)
      try {
        await resultado.sock.end(undefined)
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
      if (confirmado) {
        // 516/515 tras pair-success y luego 401: el servidor
        // invalidó las credenciales recién creadas. No fue un
        // cierre desde el teléfono y no se finge otra cosa.
        error(
          'WhatsApp confirmó el dispositivo pero después invalidó ' +
          'las credenciales nuevas (401). La vinculación no quedó ' +
          'completada en el servidor.'
        )
        process.stdout.write(
          '       Se guarda un respaldo privado de lo recibido y se ' +
          'limpia el intento para poder vincular de nuevo.\n' +
          '       Espera unos minutos y reintenta; si se repite, ' +
          'prueba con QR o con una identidad estándar ' +
          '(Chrome/Firefox).\n'
        )
        try {
          respaldarAuth(AUTH, RESPALDOS, { completo: true })
        } catch (_) {
          /* el respaldo es de cortesía; el error ya se dijo */
        }
      } else {
        error('WhatsApp rechazó la vinculación (sesión cerrada desde el teléfono).')
      }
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
      // 400 bad-request aun con la combinación canónica (la lista
      // blanca del servidor pudo cambiar): último recurso, una vez
      // con la tupla canónica completa, diciéndolo.
      error('WhatsApp rechazó la identidad anunciada (400 bad-request).')
      process.stdout.write('       Ningún código de este intento es válido: no lo introduzcas.\n')
      const ajustada = identidadAjustada()
      if (numero && !reintentoAjustado
          && describirNavegador(ajustada)
            !== describirNavegador(navegadorAnunciado)
          && intento < MAX_INTENTOS) {
        reintentoAjustado = true
        navegadorAnunciado = ajustada
        paraCodigo = {
          navegador: ajustada,
          display: describirNavegador(ajustada),
          platformId: '1',
          aviso: ''
        }
        process.stdout.write(
          `       Reintentando con la identidad ajustada: ` +
          `${describirNavegador(ajustada)}` +
          `${ajustada[2] ? ' · versión ' + ajustada[2] : ''}.\n`
        )
        fs.rmSync(AUTH, { recursive: true, force: true })
        fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
        borrarCodigo()
        continue
      }
      process.stdout.write('       Prueba un sistema estándar (Ubuntu/Windows/Mac OS) con\n')
      process.stdout.write('       Chrome/Firefox/Edge/Safari, o vincula con QR.\n')
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
      borrarCodigo()
      return SALIDA_OPERACION
    }
    if (resultado.tipo === 'reiniciar') {
      try {
        await authActual.saveCreds()
      } catch (_) {
        /* creds.update ya las fue guardando */
      }
      process.stdout.write(
        `\nWhatsApp pidió reiniciar la conexión (código ` +
        `${resultado.codigo ?? 515}) tras confirmar el dispositivo. ` +
        'Es el paso normal para completar la vinculación: no se ' +
        'cancela ni se borra la sesión.\n'
      )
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

/** Cuenta archivos bajo un directorio sin leer su contenido. */
function contarArchivos(ruta) {
  try {
    const st = fs.statSync(ruta)
    if (st.isFile()) return 1
    if (!st.isDirectory()) return 0
    let total = 0
    for (const nombre of fs.readdirSync(ruta)) {
      total += contarArchivos(path.join(ruta, nombre))
    }
    return total
  } catch (_) {
    return 0
  }
}

function existe(ruta) {
  try { return fs.existsSync(ruta) } catch (_) { return false }
}

/**
 * Lista completa de lo conservado tras limpiar/desvincular: cada
 * categoría conocida presente y cualquier otra entrada real de
 * whatsapp/ y del almacén, por nombre y conteo. Nunca se imprimen
 * nombres de archivos de credenciales ni su contenido.
 */
function listaConservados() {
  const lineas = []
  const c = credenciales()
  const anadir = (ruta, etiqueta) => {
    if (!existe(ruta)) return
    const n = contarArchivos(ruta)
    lineas.push(`${etiqueta}${n > 1 ? ` (${n} archivos)` : ''}`)
  }
  if (c.vinculado) {
    lineas.push(
      `La sesión vinculada y sus credenciales (${contarArchivos(AUTH)} archivos)`
    )
  } else if (existe(AUTH)) {
    lineas.push('La carpeta de credenciales vacía, lista para vincular')
  }
  anadir(PERFIL, 'El perfil/identidad del dispositivo elegido')
  anadir(IDENTIDAD, 'El registro de identidad enviada al vincular')
  anadir(RITMO, 'El cupo diario y el ritmo de envíos')
  anadir(DESTINOS_CACHE, 'La caché de contactos y grupos')
  anadir(OPERACIONES, 'El registro de operaciones y recibos')
  anadir(CRIPTO, 'El registro criptográfico')
  anadir(RESPALDOS, 'Los respaldos de credenciales')
  anadir(VERSION_CACHE, 'La caché de versión del cliente')
  anadir(path.join(WA, 'segundo_plano.txt'), 'El estado publicado del segundo plano')
  anadir(path.join(WA, 'segundo_plano.log'), 'El registro del segundo plano')
  anadir(path.join(WA, 'segundo_plano_diagnostico.txt'), 'El diagnóstico del segundo plano')
  anadir(CONEXION, 'El último estado de conexión')
  anadir(ESTADO, 'El estado de sesión guardado')
  anadir(DAEMON_PID, 'El PID del segundo plano activo')
  anadir(PAUSA, 'La petición de pausa con propietario vivo')
  anadir(PROPIETARIO, 'La propiedad activa del socket')
  anadir(BLOQUEO, 'El candado de la operación en curso')
  anadir(CODIGO, 'El código de vinculación pendiente')
  const conocidas = new Set([
    'auth', 'perfil.json', 'identidad.json', 'ritmo.json',
    'destinos-cache.json', 'operaciones.jsonl', 'cripto.log',
    'respaldos', 'version.json', 'segundo_plano.txt',
    'segundo_plano.log', 'segundo_plano_diagnostico.txt',
    'conexion.json', 'estado.txt', 'daemon.pid', 'pausa.req',
    'socket.owner', 'bloqueo', 'codigo.json'
  ])
  // Ocultos de la vista por petición de Dujani (la limpieza real no
  // cambia; solo no se listan).
  const ocultosWa = new Set([
    'arranque_recibido.txt', 'aud.json', 'aud.log', 'control.token',
    'corruptos', 'cripto.log.1', 'fondo_anterior.log', 'fondo.log',
    'mensajes-recientes.json'
  ])
  try {
    for (const nombre of fs.readdirSync(WA).sort()) {
      if (!conocidas.has(nombre) && !ocultosWa.has(nombre)) {
        anadir(path.join(WA, nombre), `whatsapp/${nombre}`)
      }
    }
  } catch (_) { /* almacén ilegible */ }
  const categorias = [
    ['stickers', 'Los stickers creados'],
    ['audios', 'Los audios creados'],
    ['packs', 'Los packs creados'],
    ['temas', 'Los temas'],
    ['ajustes', 'Los ajustes']
  ]
  // Ocultas de la vista: tareas, registros y motor extraído.
  const vistas = new Set(['whatsapp', 'tareas', 'registros', 'node'])
  for (const [nombre, etiqueta] of categorias) {
    vistas.add(nombre)
    anadir(path.join(HOME, nombre), etiqueta)
  }
  const ocultosHome = new Set([
    '_node.lock', 'bin', 'cache', 'e2e.sh', 'e2e2.sh', 'home',
    'informes', 'media', 'mediciones', 'profile.sh', 'salida',
    'tls', 'tmp', 'ultimo'
  ])
  try {
    for (const nombre of fs.readdirSync(HOME).sort()) {
      if (!vistas.has(nombre) && !ocultosHome.has(nombre) &&
          !/^node\.tmp-/.test(nombre) &&
          !/^debug-.*\.json$/.test(nombre) &&
          !/^res-.*\.json$/.test(nombre)) {
        anadir(path.join(HOME, nombre), nombre)
      }
    }
  } catch (_) { /* almacén ilegible */ }
  lineas.push('Temas, tipografía, contornos y ajustes de la app')
  lineas.push('La sesión principal de WhatsApp del teléfono')
  return lineas
}

function imprimirLimpieza(acciones) {
  process.stdout.write('Limpiado:\n')
  if (acciones.length === 0) {
    process.stdout.write('  · Nada: no había restos que borrar.\n')
  } else {
    for (const accion of acciones) process.stdout.write(`  · ${accion}\n`)
  }
  process.stdout.write('\nSe conservan:\n')
  for (const linea of listaConservados()) {
    process.stdout.write(`  · ${linea}.\n`)
  }
}

/**
 * Limpia los restos de vinculaciones fallidas, canceladas o interrumpidas.
 *
 * Nunca borra una sesión confirmada: si `creds.json` tiene registered=true,
 * las credenciales se conservan. Tampoco interrumpe una operación en curso.
 * Lista todo lo limpiado y todo lo conservado, sin excepción.
 */
function limpiar() {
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

  borrar(BLOQUEO, 'Candado de operación obsoleto')
  borrar(CODIGO, 'Código de vinculación pendiente')

  const dueno = leerPropietario({ limpiar: false })
  if (dueno && !dueno.propio && pidVivo(dueno.pid) &&
      esProcesoWhatsApp(dueno.pid)) {
    process.stdout.write('Propiedad del socket: con propietario vivo, se conserva.\n')
  } else {
    borrar(PROPIETARIO, 'Propiedad del socket obsoleta')
  }

  if (pausaSolicitada()) {
    process.stdout.write('Pausa del fondo: con propietario vivo, se conserva.\n')
  } else {
    borrar(PAUSA, 'Petición de pausa sin dueño')
  }

  const c = credenciales()
  if (!c.vinculado) {
    const restos = fs.existsSync(AUTH) ? fs.readdirSync(AUTH) : []
    if (restos.length > 0) {
      borrar(AUTH, `Credenciales incompletas (${restos.length} ${restos.length === 1 ? 'archivo' : 'archivos'})`)
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
    }
  }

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

  try {
    for (const nombre of fs.readdirSync(HOME)) {
      if (/^node\.tmp-/.test(nombre)) {
        borrar(path.join(HOME, nombre), `Extracción temporal ${nombre}`)
      }
    }
  } catch (_) {
    /* HOME ilegible: el resto de la limpieza ya se hizo */
  }

  imprimirLimpieza(acciones)
  if (!c.vinculado) {
    process.stdout.write('\nAhora puedes vincular de nuevo con QR o código.\n')
  }
  return SALIDA_OK
}

/**
 * Desvincula este dispositivo de verdad: envía
 * remove-companion-device y ESPERA la respuesta IQ del servidor
 * (query, no sendNode). El logout de serie de Baileys usa sendNode
 * y cierra el socket sin esperar acuse; borrar las credenciales
 * locales acto seguido dejaba el dispositivo en Dispositivos
 * vinculados con el cierre pendiente. Aquí solo se borra lo local
 * tras el IQ result; si el servidor no confirma, las credenciales
 * se conservan para poder reintentar.
 */
async function cerrar() {
  const c = credenciales()
  if (!c.vinculado) {
    if (c.incompleta) {
      const acciones = []
      const n = contarArchivos(AUTH)
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
      acciones.push(`Credenciales incompletas (${n} archivos)`)
      if (existe(CODIGO)) {
        borrarCodigo()
        acciones.push('Código de vinculación pendiente')
      }
      for (const [ruta, etiqueta] of [
        [CONEXION, 'Último estado de conexión'],
        [ESTADO, 'Estado de sesión anterior']
      ]) {
        if (existe(ruta)) {
          fs.rmSync(ruta, { force: true })
          acciones.push(etiqueta)
        }
      }
      guardarEstado('sin-sesion')
      process.stdout.write('LIMPIEZA DE RESTOS\n')
      process.stdout.write('──────────────────\n')
      imprimirLimpieza(acciones)
      process.stdout.write('\nSe eliminaron los restos de una vinculación incompleta.\n')
      return SALIDA_OK
    }
    process.stdout.write('No hay ninguna sesión vinculada.\n')
    return SALIDA_OK
  }
  await pausarFondo()
  if (!tomarBloqueo()) return SALIDA_OPERACION
  process.stdout.write('Cerrando la sesión de este dispositivo…\n')
  let confirmado = false
  try {
    const sock = await conectarConSesion(45000)
    const respuesta = await Promise.race([
      sock.query({
        tag: 'iq',
        attrs: {
          to: 's.whatsapp.net',
          type: 'set',
          id: sock.generateMessageTag(),
          xmlns: 'md'
        },
        content: [
          {
            tag: 'remove-companion-device',
            attrs: { jid: c.id, reason: 'user_initiated' }
          }
        ]
      }),
      dormir(30000).then(() => {
        throw new Error('WhatsApp no respondió al cierre en 30 s')
      })
    ])
    if (respuesta && respuesta.attrs && respuesta.attrs.type &&
        respuesta.attrs.type !== 'result') {
      throw new Error(
        `WhatsApp respondió ${respuesta.attrs.type} al cierre`)
    }
    confirmado = true
    process.stdout.write(
      'WhatsApp confirmó la desvinculación: el dispositivo se ' +
      'retira de Dispositivos vinculados.\n')
    try { await sock.end(undefined) } catch (_) { /* ya cerrado */ }
    await dormir(300)
  } catch (e) {
    aviso(`No se pudo confirmar la desvinculación con el servidor: ${e.message}`)
    process.stdout.write(
      'Las credenciales locales se conservan para reintentar; ' +
      'el dispositivo sigue vinculado hasta que WhatsApp confirme.\n')
    return SALIDA_OPERACION
  }
  if (!confirmado) return SALIDA_OPERACION

  const acciones = []
  const n = contarArchivos(AUTH)
  fs.rmSync(AUTH, { recursive: true, force: true })
  fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
  acciones.push(`Sesión y credenciales de este dispositivo (${n} archivos)`)
  if (existe(CODIGO)) {
    borrarCodigo()
    acciones.push('Código de vinculación pendiente')
  }
  for (const [ruta, etiqueta] of [
    [CONEXION, 'Último estado de conexión'],
    [ESTADO, 'Estado de sesión anterior'],
    [DAEMON_PID, 'PID del segundo plano de la sesión cerrada']
  ]) {
    if (existe(ruta)) {
      fs.rmSync(ruta, { force: true })
      acciones.push(etiqueta)
    }
  }
  guardarEstado('sin-sesion')
  acciones.push('Estado guardado como sin sesión')
  process.stdout.write('\nLIMPIEZA DE RESTOS\n')
  process.stdout.write('──────────────────\n')
  imprimirLimpieza(acciones)
  process.stdout.write(
    '\nSesión desvinculada. La sesión principal del teléfono no se ha tocado.\n')
  return SALIDA_OK
}

/** Lee la caché de contactos y conversaciones ya sincronizados. */
function cacheDestinos() {
  const datos = leerJson(DESTINOS_CACHE) || {}
  return {
    contactos: Array.isArray(datos.contactos) ? datos.contactos : [],
    chats: Array.isArray(datos.chats) ? datos.chats : [],
    actualizado: Number(datos.actualizado || 0)
  }
}

/** Guarda la caché de forma atómica: nunca deja un JSON a medio escribir. */
function guardarCacheDestinos(contactos, chats) {
  const datos = {
    actualizado: Date.now(),
    contactos: [...contactos.values()],
    chats: [...chats.values()]
  }
  try {
    const temporal = DESTINOS_CACHE + '.tmp'
    fs.writeFileSync(temporal, JSON.stringify(datos), { mode: 0o600 })
    fs.renameSync(temporal, DESTINOS_CACHE)
    try { fs.chmodSync(DESTINOS_CACHE, 0o600) } catch (_) { /* informativo */ }
  } catch (_) {
    /* la caché acelera el selector; si falla, se sigue con la sesión viva */
  }
  return datos
}

function nombreContacto(c) {
  return (
    c.name ||
    c.notify ||
    c.verifiedName ||
    c.username ||
    (c.phoneNumber ? '+' + String(c.phoneNumber).split('@')[0] : '') ||
    (c.id ? '+' + String(c.id).split('@')[0] : '')
  )
}

/** JID con el que se puede enviar: prefiere el número (PN) al LID. */
async function jidEnviable(sock, c) {
  const pn = c.phoneNumber || (c.id && c.id.endsWith('@s.whatsapp.net') ? c.id : null)
  if (pn && String(pn).includes('@s.whatsapp.net')) return String(pn)
  const lid = c.lid || (c.id && c.id.endsWith('@lid') ? c.id : null)
  if (lid) {
    try {
      const mapeado = sock?.signalRepository?.lidMapping?.getPNForLID?.(lid)
      const numero = mapeado && typeof mapeado.then === 'function' ? await mapeado : mapeado
      if (numero && String(numero).includes('@s.whatsapp.net')) return String(numero)
    } catch (_) {
      /* sin mapeo LID→PN */
    }
    return String(lid)
  }
  return null
}

function esJidIndividual(jid) {
  return /^[0-9A-Za-z._:-]+@(s\.whatsapp\.net|lid)$/.test(jid || '')
}

function esJidGrupo(jid) {
  return /^[0-9A-Za-z._:-]+@g\.us$/.test(jid || '')
}

/**
 * Lista blanca de destinos: solo chats individuales, LID y grupos.
 * Broadcast, status, newsletter y cualquier otro sufijo se rechazan antes
 * de conectar; nunca se envía a una lista de difusión por accidente.
 */
function esJidPermitido(jid) {
  const valor = String(jid || '').trim()
  if (!/^[0-9A-Za-z._:-]+@(s\.whatsapp\.net|lid|g\.us)$/.test(valor)) return false
  const local = valor.split('@')[0].split(':')[0]
  return !!local && !/^(0|status|broadcast)$/i.test(local)
}

/**
 * Lista TODOS los destinos posibles: contactos individuales, conversaciones
 * existentes, el chat propio y los grupos. Nunca se limita al número propio.
 *
 * Los contactos llegan por la sincronización de estado de WhatsApp y por el
 * historial; se guardan en una caché privada para que las siguientes
 * aperturas del selector sean inmediatas. La sesión se abre solo el tiempo
 * necesario y no se marca en línea.
 */
async function destinos() {
  const numerosRuta = parametro('--numeros')
  // Presupuesto total coherente con el timeout de la app (115 s): conectar,
  // sincronizar, validar contactos y leer grupos comparten 100 s; antes la
  // suma (90+15+60+grupos) lo superaba y Node quedaba huérfano.
  const limiteTotal = Date.now() + 100000
  const restanteMs = () => Math.max(0, limiteTotal - Date.now())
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

  const cache = cacheDestinos()
  const contactos = new Map()
  const chats = new Map()
  const agregarContacto = (c) => {
    if (!c || !c.id) return
    contactos.set(String(c.id), {
      id: String(c.id),
      phoneNumber: c.phoneNumber || null,
      lid: c.lid || null,
      name: c.name || null,
      notify: c.notify || null,
      verifiedName: c.verifiedName || null,
      username: c.username || null
    })
  }
  const agregarChat = (c) => {
    if (!c || !c.id) return
    chats.set(String(c.id), {
      id: String(c.id),
      name: c.name || c.subject || null,
      notify: c.notify || null
    })
  }
  for (const c of cache.contactos) agregarContacto(c)
  for (const c of cache.chats) agregarChat(c)

  let ultimoDato = Date.now()
  const alRecibir = () => { ultimoDato = Date.now() }
  let sock
  try {
    sock = await conectarConSesion(
      Math.min(45000, Math.max(5000, restanteMs() - 20000)),
      (s) => {
        s.ev.on('contacts.upsert', (lista) => {
          for (const c of lista || []) agregarContacto(c)
          alRecibir()
        })
        s.ev.on('contacts.update', (lista) => {
          for (const c of lista || []) agregarContacto(c)
          alRecibir()
        })
        s.ev.on('chats.upsert', (lista) => {
          for (const c of lista || []) agregarChat(c)
          alRecibir()
        })
        s.ev.on('chats.update', (lista) => {
          for (const c of lista || []) agregarChat(c)
          alRecibir()
        })
        s.ev.on('messaging-history.set', (datos) => {
          for (const c of datos?.contacts || []) agregarContacto(c)
          for (const c of datos?.chats || []) agregarChat(c)
          alRecibir()
        })
      },
      // El historial completo trae contactos y conversaciones; solo se usa
      // para esta consulta y la caché evita repetirlo en cada apertura.
      { syncFullHistory: true }
    )
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudo conectar: ${e.message}` })
    error(`No se pudo conectar: ${e.message}`)
    return SALIDA_OPERACION
  }

  // Se espera a que la sincronización deje de aportar datos nuevos. Con caché
  // previa basta una ventana corta; sin caché se espera algo más.
  try {
    // La lista de contactos del teléfono llega por sincronización de estado.
    // Se fuerza una resincronización inicial para no depender de que el
    // historial se haya descargado antes.
    if (typeof sock.resyncAppState === 'function') {
      await conLimite(sock.resyncAppState(
        ['critical_unblock_low', 'regular_high', 'regular_low', 'critical_block', 'regular'],
        true
      ), Math.min(15000, Math.max(1000, restanteMs() - 30000)))
      alRecibir()
    }
  } catch (e) {
    depurar('resyncAppState', e)
  }
  const inicio = Date.now()
  const minimo = cache.contactos.length > 0 ? 2000 : 4000
  const maximo = Math.min(15000, Math.max(minimo, restanteMs() - 30000))
  while (Date.now() - inicio < maximo) {
    await dormir(400)
    const transcurrido = Date.now() - inicio
    if (transcurrido >= minimo && Date.now() - ultimoDato >= 2500) break
  }

  // Contactos del teléfono (agenda) validados contra WhatsApp. La app los
  // lee con permiso de contactos y aquí solo se usan los que existen.
  const validados = []
  let contactosIncompletos = null
  if (numerosRuta) {
    try {
      const crudo = JSON.parse(fs.readFileSync(numerosRuta, 'utf8'))
      const contactosTelefono = (Array.isArray(crudo) ? crudo : [])
        .map((c) => ({
          nombre: String(c?.nombre || '').trim(),
          numero: String(c?.numero || '').replace(/[^0-9]/g, '')
        }))
        .filter((c) => c.numero.length >= 8 && c.numero.length <= 15)
      const porNumero = new Map()
      for (const c of contactosTelefono) {
        // Coincidencia EXACTA con código de país: comparar por los últimos
        // 10 dígitos asignaba el nombre de un contacto a otro número de
        // otro país con la misma cola. La única equivalencia admitida es
        // la documentada de móvil: México 52↔521 y Argentina 54↔549, que
        // conservan el país completo.
        if (!porNumero.has(c.numero)) porNumero.set(c.numero, c.nombre)
        if (/^52\d{10}$/.test(c.numero)) {
          const conUno = '521' + c.numero.slice(2)
          if (!porNumero.has(conUno)) porNumero.set(conUno, c.nombre)
        }
        if (/^54\d{10}$/.test(c.numero) && !c.numero.startsWith('549')) {
          const conNueve = '549' + c.numero.slice(2)
          if (!porNumero.has(conNueve)) porNumero.set(conNueve, c.nombre)
        }
      }
      const todosLosNumeros = [...new Set(contactosTelefono.map((c) => c.numero))]
      const numeros = todosLosNumeros.slice(0, 2000)
      if (todosLosNumeros.length > numeros.length) {
        contactosIncompletos = `La agenda tiene ${todosLosNumeros.length} ` +
          `números y solo se validaron los primeros ${numeros.length}; ` +
          'el resto no aparece en el selector.'
      }
      const limite = Math.min(Date.now() + 60000, limiteTotal - 10000)
      for (let i = 0; i < numeros.length && Date.now() < limite; i += 80) {
        const lote = numeros.slice(i, i + 80)
        try {
          const respuesta = await sock.onWhatsApp(...lote)
          for (const item of respuesta || []) {
            if (!item?.exists || !item.jid) continue
            const digitos = String(item.jid).split('@')[0].split(':')[0]
            validados.push({
              jid: item.jid,
              nombre: porNumero.get(digitos) || '+' + digitos,
              telefono: digitos
            })
          }
        } catch (e) {
          depurar('onWhatsApp', e)
        }
      }
      // No todo número de la agenda tiene WhatsApp: eso no es incompletitud.
      // Sí lo es quedarse sin tiempo a mitad de la validación.
      if (contactosIncompletos) aviso(contactosIncompletos)
    } catch (e) {
      aviso(`No se pudieron validar los contactos del teléfono: ${e.message}`)
    }
  }

  let gruposLista
  try {
    const todos = await conLimite(
      sock.groupFetchAllParticipating(), Math.max(1000, restanteMs()))
    if (!todos) throw new Error('tiempo agotado leyendo los grupos')
    gruposLista = Object.values(todos)
      .filter((g) => g && esJidGrupo(g.id))
      .map((g) => ({ jid: g.id, nombre: g.subject || g.id, tipo: 'grupo' }))
      .sort((a, b) => a.nombre.localeCompare(b.nombre))
  } catch (e) {
    escribirResultado({ ok: false, error: `No se pudieron leer los grupos: ${e.message}` })
    error(`No se pudieron leer los grupos: ${e.message}`)
    return SALIDA_OPERACION
  }

  const yo = jidPropio(sock)
  const individuales = []
  const vistos = new Set()
  const agregarIndividual = async (jid, nombre, telefono) => {
    if (!esJidIndividual(jid) || vistos.has(jid)) return
    if (yo && jid === yo) return
    if (!jid.split('@')[0] || /^(0|status|broadcast)$/i.test(jid.split('@')[0])) return
    vistos.add(jid)
    individuales.push({
      jid,
      nombre: nombre || '+' + jid.split('@')[0],
      telefono: telefono || jid.split('@')[0],
      tipo: 'individual'
    })
  }

  for (const v of validados) {
    await agregarIndividual(v.jid, v.nombre, v.telefono)
  }
  for (const c of contactos.values()) {
    const jid = await jidEnviable(sock, c)
    if (jid) await agregarIndividual(jid, nombreContacto(c), c.phoneNumber ? c.phoneNumber.split('@')[0] : null)
  }
  for (const c of chats.values()) {
    if (!esJidIndividual(c.id)) continue
    const nombreChat = c.name || c.notify || null
    await agregarIndividual(c.id, nombreChat, c.id.split('@')[0])
  }
  individuales.sort((a, b) => a.nombre.localeCompare(b.nombre))

  const datos = {
    ok: true,
    yo: yo ? { jid: yo, nombre: 'Mi propio chat', tipo: 'individual' } : null,
    individuales,
    grupos: gruposLista,
    total: individuales.length + gruposLista.length,
    cache: { actualizado: Date.now(), contactos: contactos.size, chats: chats.size },
    // Incompletitud visible para la app, no solo en el registro.
    contactosIncompletos
  }
  guardarCacheDestinos(contactos, chats)
  escribirResultado(datos)
  if (bandera('--json')) {
    process.stdout.write(JSON.stringify(datos) + '\n')
  } else {
    process.stdout.write('DESTINOS DISPONIBLES\n')
    process.stdout.write('────────────────────\n')
    if (datos.yo) process.stdout.write(`  ${datos.yo.nombre} (${datos.yo.jid})\n`)
    for (const c of individuales) process.stdout.write(`  CHAT · ${c.nombre} (${c.jid})\n`)
    for (const g of gruposLista) process.stdout.write(`  GRUPO · ${g.nombre} (${g.jid})\n`)
    process.stdout.write(`       ${individuales.length} chat(s) y ${gruposLista.length} grupo(s).\n`)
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
  if (destino.includes('@')) return esJidPermitido(destino.trim()) ? destino.trim() : null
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
 * Espera el acuse real de WhatsApp para un mensaje ya aceptado por el
 * servidor. No se inventa la entrega: si no llega el recibo, el estado se
 * queda en «aceptado por el servidor».
 */
/** Texto visible del recibo: el mensaje ya fue aceptado y enviado. */
function textoRecibo(estado) {
  if (estado === 'sin_confirmacion' || estado === 'aceptado_por_servidor') {
    return 'aceptado por el servidor y enviado'
  }
  return estado
}

function estadoDeRecibo(codigo) {
  if (codigo >= 4) return 'leido'
  if (codigo >= 3) return 'entregado'
  // 2 = SERVER_ACK. Un 0/1 no confirma que el servidor haya aceptado.
  if (codigo >= 2) return 'aceptado_por_servidor'
  return 'sin_confirmacion'
}

/**
 * Espera los acuses REALES de WhatsApp para un mensaje ya aceptado.
 *
 * Se usan dos eventos de Baileys, sin inventar estados:
 *   - `messages.update`: status 3 = entregado, 4 = leído.
 *   - `message-receipt.update`: receiptTimestamp = entrega;
 *     readTimestamp/playedTimestamp = leído.
 *
 * La aceptación del servidor (messageId) nunca se convierte en entrega.
 */
async function esperarRecibo(sock, messageId, limiteMs = 3000) {
  if (!messageId || limiteMs <= 0) {
    return { codigo: 0, estado: 'aceptado_por_servidor', entregado: false, leido: false }
  }
  return new Promise((resolve) => {
    let codigo = 0
    let terminado = false
    const terminar = () => {
      if (terminado) return
      terminado = true
      clearTimeout(temporizador)
      try { sock.ev.off('messages.update', escucha) } catch (_) { /* ya cerrado */ }
      try { sock.ev.off('message-receipt.update', escuchaRecibo) } catch (_) { /* ya cerrado */ }
      resolve({
        codigo,
        estado: estadoDeRecibo(codigo),
        entregado: codigo >= 3,
        leido: codigo >= 4
      })
    }
    const escucha = (actualizaciones) => {
      for (const u of (Array.isArray(actualizaciones) ? actualizaciones : [actualizaciones])) {
        if (u?.key?.id !== messageId) continue
        const estado = Number(u?.update?.status)
        if (Number.isFinite(estado) && estado > codigo) codigo = estado
      }
      if (codigo >= 4) terminar()
    }
    const escuchaRecibo = (recibos) => {
      for (const r of (Array.isArray(recibos) ? recibos : [recibos])) {
        if (r?.key?.id !== messageId) continue
        const recibo = r?.receipt || {}
        if (recibo.readTimestamp || recibo.playedTimestamp) {
          if (codigo < 4) codigo = 4
        } else if (recibo.receiptTimestamp) {
          if (codigo < 3) codigo = 3
        }
      }
      if (codigo >= 4) terminar()
    }
    const temporizador = setTimeout(terminar, limiteMs)
    sock.ev.on('messages.update', escucha)
    try {
      sock.ev.on('message-receipt.update', escuchaRecibo)
    } catch (_) {
      /* la versión de Baileys puede no emitir este evento */
    }
  })
}

/**
 * Versión para varios mensajes de la misma operación. Es imprescindible en el
 * modo separado: si se esperara primero el sticker y luego el audio, los
 * acuses del audio que llegan durante la primera espera se perderían.
 */
async function esperarRecibos(sock, messageIds, limiteMs = 3000) {
  const ids = [...new Set((messageIds || []).filter(Boolean))]
  if (ids.length === 0 || limiteMs <= 0) return {}
  return new Promise((resolve) => {
    const codigos = new Map(ids.map((id) => [id, 0]))
    let terminado = false
    const instantanea = () => {
      const salida = {}
      for (const [id, codigo] of codigos) {
        salida[id] = {
          codigo,
          estado: estadoDeRecibo(codigo),
          entregado: codigo >= 3,
          leido: codigo >= 4
        }
      }
      return salida
    }
    const terminar = () => {
      if (terminado) return
      terminado = true
      clearTimeout(temporizador)
      try { sock.ev.off('messages.update', escucha) } catch (_) { /* ya cerrado */ }
      try { sock.ev.off('message-receipt.update', escuchaRecibo) } catch (_) { /* ya cerrado */ }
      resolve(instantanea())
    }
    const mejorar = (id, codigo) => {
      if (!codigos.has(id) || !Number.isFinite(codigo) || codigo <= 0) return
      if (codigo > codigos.get(id)) codigos.set(id, codigo)
    }
    const escucha = (actualizaciones) => {
      for (const u of (Array.isArray(actualizaciones) ? actualizaciones : [actualizaciones])) {
        mejorar(u?.key?.id, Number(u?.update?.status))
      }
      if ([...codigos.values()].every((c) => c >= 4)) terminar()
    }
    const escuchaRecibo = (recibos) => {
      for (const r of (Array.isArray(recibos) ? recibos : [recibos])) {
        const recibo = r?.receipt || {}
        if (recibo.readTimestamp || recibo.playedTimestamp) {
          mejorar(r?.key?.id, 4)
        } else if (recibo.receiptTimestamp) {
          mejorar(r?.key?.id, 3)
        }
      }
      if ([...codigos.values()].every((c) => c >= 4)) terminar()
    }
    const temporizador = setTimeout(terminar, limiteMs)
    sock.ev.on('messages.update', escucha)
    try {
      sock.ev.on('message-receipt.update', escuchaRecibo)
    } catch (_) {
      /* evento no disponible en esta versión */
    }
  })
}

/** Compara JIDs ignorando el sufijo de dispositivo (:12) que añade WhatsApp. */
function mismoJid(a, b) {
  if (!a || !b) return false
  const limpio = (v) => String(v).split('@')[0].split(':')[0] + '@' + String(v).split('@')[1]
  return limpio(a) === limpio(b)
}

/**
 * Equivalencia JID ↔ LID según la caché de destinos (id/phoneNumber/lid del
 * mismo contacto). Un LID equivalente ya entregado no debe marcarse error.
 */
function jidEquivalente(a, b) {
  if (mismoJid(a, b)) return true
  if (!a || !b) return false
  try {
    const cache = cacheDestinos()
    for (const c of [...cache.contactos, ...cache.chats]) {
      const ids = [c.id, c.phoneNumber, c.lid].filter(Boolean)
      if (ids.some((id) => mismoJid(id, a)) &&
          ids.some((id) => mismoJid(id, b))) return true
    }
  } catch (_) {
    /* sin caché: solo igualdad directa */
  }
  return false
}

/** Nombre y tipo del destinatario, desde la app o desde la caché local. */
function describirDestino(jid, nombre, tipo) {
  const cache = cacheDestinos()
  const buscado = [...cache.contactos, ...cache.chats].find(
    (c) => c.phoneNumber === jid || c.lid === jid || c.id === jid
  )
  const nombreFinal = nombre || buscado?.name || buscado?.notify ||
    (jid ? '+' + jid.split('@')[0] : '')
  return {
    jid,
    nombre: nombreFinal,
    tipo: tipo || (jid && jid.endsWith('@g.us') ? 'grupo' : 'individual')
  }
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
    if (!esJidPermitido(limpio)) {
      error('El identificador de destino no es un JID de WhatsApp válido.')
      return { jid: null, codigo: SALIDA_USO }
    }
    const propio = jidPropio(sock)
    if (propio && mismoJid(limpio, propio)) {
      aviso('El destinatario elegido es tu propio chat; se enviará solo a ti.')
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
  const nombreDestino = parametro('--destino-nombre')
  const tipoDestino = parametro('--destino-tipo')
  const archivo = parametro('--archivo')
  const texto = parametro('--texto')
  const audio = parametro('--audio')
  const modo = (parametro('--modo') || 'nativo').toLowerCase()

  if (audio && modo !== 'separado' && modo !== 'nativo') {
    error('--modo debe ser "nativo" (audio integrado vía Baileys) o "separado" (sticker + nota de voz, vía Baileys).')
    return SALIDA_USO
  }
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
  // MIME y par completo se validan ANTES de pausar el fondo y conectar:
  // un par inválido no debe tocar la red ni acabar mudo, y el informe usa
  // la validación real de este audio (antes se referenciaba una variable
  // de otro comando y el envío «fallaba» después de haberse enviado).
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
  const audioBuffer = audio ? fs.readFileSync(audio) : null
  let validacionAudio = null
  if (audio && mime === MIME_WEBP) {
    const par = validarParBuffers(contenido, audioBuffer)
    if (!par.ok) {
      const mensaje = `Par WebP+Ogg inválido, no se envía: ${par.motivo}`
      escribirResultado({ ok: false, error: mensaje, audioIntegrado: false })
      error(mensaje)
      return SALIDA_ARCHIVO
    }
    validacionAudio = {
      ...validateOggOpus(audioBuffer), webpMs: par.webpMs, audioMs: par.audioMs
    }
  } else if (audio) {
    error('El audio integrado solo acompaña a un sticker WebP.')
    return SALIDA_USO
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
    if (audio && mime === MIME_WEBP && modo === 'nativo') {
      // Un solo mensaje nativo: WebP animado + Ogg/Opus (campo 134).
      const resultado = await enviarSoundStickerSeguro(sock, jid, {
        webpBuffer: contenido,
        audioBuffer,
        isAnimated: esWebpAnimado(contenido),
        emojis: ['🔊'],
        baileys: BAILEYS,
        debugDump: process.env.STICKER_DEBUG_MSG || null
      })
      if (!jidEquivalente(jid, resultado.jidUsado)) {
        aviso(`WhatsApp registró el mensaje con JID ${resultado.jidUsado} ` +
          `(destino elegido ${jid}); ya está enviado y no se repite.`)
      }
      const recibo = await esperarRecibo(sock, resultado.messageId, 8000)
      const estadoOperacion = cerrarOperacionNativa(resultado, recibo)
      const destinatario = describirDestino(jid, nombreDestino, tipoDestino)
      const etapas = {
        generado: true,
        audioValidado: true,
        integrado: true,
        enviado: true,
        recibido: recibo.codigo >= 2,
        reproducido: 'pendiente_verificacion'
      }
      process.stdout.write('ETAPAS DEL STICKER\n')
      process.stdout.write(`  1. GENERADO: WebP animado de ${resultado.webpBytes} bytes + ` +
        `Ogg/Opus de ${validacionAudio.packets} paquetes / ` +
        `${validacionAudio.durationSeconds.toFixed(2)} s\n`)
      process.stdout.write('  2. AUDIO VÁLIDO: OpusHead/OpusTags, CRC, granule y EOS comprobados\n')
      process.stdout.write('  3. INTEGRADO: audioMessage dentro de audioStickerMessage (campo 134)\n')
      process.stdout.write('  4. ENVIADO: WhatsApp aceptó el mensaje\n')
      process.stdout.write(`  5. RECIBIDO: ${textoRecibo(recibo.estado)}\n`)
      process.stdout.write('  6. REPRODUCIDO: pendiente de verificación en el dispositivo receptor\n')
      process.stdout.write('SOUND STICKER CON AUDIO INTEGRADO (BAILEYS) ENVIADO\n')
      process.stdout.write(`Mensaje: ${resultado.messageId}\n`)
      process.stdout.write(`Destino: ${destinatario.nombre} (${destinatario.jid})\n`)
      process.stdout.write(`WebP: ${resultado.webpBytes} bytes · ${resultado.width}×${resultado.height}\n`)
      process.stdout.write(`Audio: ${resultado.audioBytes} bytes · integrado en el mensaje\n`)
      process.stdout.write(`Estado: ${textoRecibo(recibo.estado)}\n`)
      escribirResultado({
        ok: true,
        modo: 'nativo',
        separado: false,
        operacionId: resultado.operacionId,
        messageId: resultado.messageId,
        jid: destinatario.jid,
        jidUsado: resultado.jidUsado,
        destinoNombre: destinatario.nombre,
        destinoTipo: destinatario.tipo,
        estado: recibo.estado,
        estadoCodigo: recibo.codigo,
        estadoOperacion,
        fase: faseOperacion(estadoOperacion),
        entrega: recibo.codigo >= 3 ? 'confirmada' : 'pendiente',
        lectura: recibo.codigo >= 4 ? 'confirmada' : 'pendiente',
        reproduccion: 'pendiente_verificacion',
        contenido: 'audioStickerMessage',
        audioIntegrado: true,
        validacionAudio,
        etapas,
        webpBytes: resultado.webpBytes,
        audioBytes: resultado.audioBytes,
        hasAudio: resultado.hasAudio,
        isAnimated: resultado.isAnimated
      })
      return SALIDA_OK
    }

    if (audio && mime === MIME_WEBP) {
      const separado = await enviarParSeparado(sock, jid, {
        webpBuffer: contenido,
        audioBuffer,
        esperarMs: 8000,
        reconectar: () => conectarConSesion()
      })
      sock = separado.sock || sock
      const destinatario = describirDestino(jid, nombreDestino, tipoDestino)
      process.stdout.write('STICKER + AUDIO SEPARADO ENVIADO\n')
      process.stdout.write(`Sticker: ${separado.stickerMessageId}\n`)
      process.stdout.write(`Audio:   ${separado.audioMessageId} (nota de voz citando al sticker)\n`)
      process.stdout.write(`Destino: ${destinatario.nombre} (${destinatario.jid})\n`)
      process.stdout.write(`Estado sticker: ${separado.estadoSticker} · audio: ${separado.estadoAudio}\n`)
      process.stdout.write(`Operación: ${separado.operacionId}\n`)
      process.stdout.write('Modo: DOS mensajes, no integrado.\n')
      escribirResultado({
        ok: true,
        modo: 'separado',
        separado: true,
        operacionId: separado.operacionId,
        messageId: separado.stickerMessageId,
        stickerMessageId: separado.stickerMessageId,
        audioMessageId: separado.audioMessageId,
        jid: destinatario.jid,
        jidUsado: separado.jidUsado,
        destinoNombre: destinatario.nombre,
        destinoTipo: destinatario.tipo,
        estado: separado.estado,
        estadoCodigo: separado.estadoCodigo,
        estadoSticker: separado.estadoSticker,
        estadoAudio: separado.estadoAudio,
        estadoOperacion: separado.estadoOperacion,
        fase: faseOperacion(separado.estadoOperacion),
        entrega: separado.entrega,
        lectura: separado.lectura,
        reproduccion: separado.reproduccion,
        contenido: 'sticker+audio_separado',
        webpBytes: separado.webpBytes,
        audioBytes: separado.audioBytes,
        audioIntegrado: false,
        separadoOrden: ['sticker', 'audio']
      })
      return SALIDA_OK
    }

    const enviado = await enviarConRitmo(sock, jid, mensaje)
    const messageId = enviado?.key?.id || null
    const jidUsado = enviado?.key?.remoteJid || jid
    if (messageId && !jidEquivalente(jid, jidUsado)) {
      aviso(`WhatsApp registró el mensaje con JID ${jidUsado} ` +
        `(destino elegido ${jid}); ya está enviado y no se repite.`)
    }
    const recibo = messageId
      ? await esperarRecibo(sock, messageId, 3000)
      : { estado: 'generado', codigo: 0 }
    if (texto && mime === MIME_WEBP) {
      await enviarConRitmo(sock, jid, { text: texto })
    }
    const destinatario = describirDestino(jid, nombreDestino, tipoDestino)
    process.stdout.write('ENVIADO\n')
    process.stdout.write(`Archivo: ${archivo}\n`)
    process.stdout.write(`Destino: ${destinatario.nombre} (${destinatario.jid})\n`)
    process.stdout.write(`Mensaje: ${messageId || 'sin messageId'}\n`)
    process.stdout.write(`Estado: ${textoRecibo(recibo.estado)}\n`)
    process.stdout.write('Un archivo por operación, como exige WhatsApp.\n')
    escribirResultado({
      ok: Boolean(messageId),
      messageId,
      jid: destinatario.jid,
      jidUsado,
      destinoNombre: destinatario.nombre,
      destinoTipo: destinatario.tipo,
      estado: recibo.estado,
      estadoCodigo: recibo.codigo,
      contenido: mime,
      archivo: path.basename(archivo)
    })
    return messageId ? SALIDA_OK : SALIDA_OPERACION
  } catch (e) {
    if (esIncierto(e)) {
      const mensaje = textoIncierto(e)
      escribirResultado({
        ok: false, incierto: true, error: mensaje,
        operacionId: e.operacionId || null,
        stickerMessageId: e.stickerMessageId || null
      })
      error(mensaje)
      return SALIDA_OPERACION
    }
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
  const nombreDestino = parametro('--destino-nombre')
  const tipoDestino = parametro('--destino-tipo')
  const esperarMs = Number(parametro('--esperar-entrega') || 8000)
  const webp = parametro('--webp')
  const ogg = parametro('--ogg')
  const modo = (parametro('--modo') || 'nativo').toLowerCase()

  if (modo !== 'separado' && modo !== 'nativo') {
    error('--modo debe ser "nativo" (audio integrado vía Baileys) o "separado" (sticker + nota de voz, vía Baileys).')
    return SALIDA_USO
  }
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

  // Validación individual antes de tocar la red: contenedor Ogg conforme,
  // OpusHead/OpusTags, CRC, granule y EOS. Un fallo aquí se reporta como
  // sticker sin audio válido; nunca se declara integrado por crearlo.
  const audioBuffer = fs.readFileSync(ogg)
  const webpBuffer = fs.readFileSync(webp)
  const parCompleto = validarParBuffers(webpBuffer, audioBuffer)
  if (!parCompleto.ok) {
    const mensaje = `Par WebP+Ogg inválido, no se envía: ${parCompleto.motivo}`
    escribirResultado({
      ok: false, error: mensaje, jid: jidDestino || null, audioIntegrado: false
    })
    error(mensaje)
    return SALIDA_ARCHIVO
  }
  const validacionAudio = {
    ...validateOggOpus(audioBuffer),
    webpMs: parCompleto.webpMs, audioMs: parCompleto.audioMs
  }
  if (!validacionAudio.ok) {
    const mensaje = `Audio Ogg/Opus no válido (${validacionAudio.motivo}); el sticker no se envía.`
    escribirResultado({
      ok: false,
      error: mensaje,
      jid: jidDestino || null,
      audioIntegrado: false,
      validacionAudio
    })
    error(mensaje)
    process.stdout.write('       Regenera el par: el Ogg debe incluir EOS y granule real.\n')
    return SALIDA_ARCHIVO
  }
  process.stdout.write(
    `Validación de audio: OK · ${validacionAudio.durationSeconds.toFixed(2)} s · ` +
    `${validacionAudio.packets} paquetes · ${validacionAudio.pages} páginas · EOS presente\n`
  )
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
    if (modo === 'nativo') {
      const enviado = await enviarSoundStickerConReintento(sock, destino.jid, {
        webpBuffer,
        audioBuffer,
        isAnimated: esWebpAnimado(contenido),
        emojis: ['🔊'],
        baileys: BAILEYS,
        debugDump: process.env.STICKER_DEBUG_MSG || null
      })
      sock = enviado.sock
      const resultado = enviado.resultado
      const recibo = await esperarRecibo(sock, resultado.messageId, esperarMs)
      const estadoOperacion = cerrarOperacionNativa(resultado, recibo)
      const destinatario = describirDestino(destino.jid, nombreDestino, tipoDestino)
      if (!jidEquivalente(destino.jid, resultado.jidUsado)) {
        aviso(`WhatsApp registró el mensaje con JID ${resultado.jidUsado} ` +
          `(destino elegido ${destino.jid}); ya está enviado y no se repite.`)
      }
      const etapas = {
        generado: true,
        audioValidado: true,
        integrado: true,
        enviado: true,
        recibido: recibo.codigo >= 2,
        reproducido: 'pendiente_verificacion'
      }
      process.stdout.write('ETAPAS DEL STICKER\n')
      process.stdout.write(`  1. GENERADO: WebP animado de ${resultado.webpBytes} bytes + ` +
        `Ogg/Opus de ${validacionAudio.packets} paquetes / ` +
        `${validacionAudio.durationSeconds.toFixed(2)} s\n`)
      process.stdout.write('  2. AUDIO VÁLIDO: OpusHead/OpusTags, CRC, granule y EOS comprobados\n')
      process.stdout.write('  3. INTEGRADO: audioMessage dentro de audioStickerMessage (campo 134)\n')
      process.stdout.write('  4. ENVIADO: WhatsApp aceptó el mensaje\n')
      process.stdout.write(`  5. RECIBIDO: ${textoRecibo(recibo.estado)}\n`)
      process.stdout.write('  6. REPRODUCIDO: pendiente de verificación en el dispositivo receptor\n')
      process.stdout.write('SOUND STICKER CON AUDIO INTEGRADO (BAILEYS) ENVIADO\n')
      process.stdout.write('─────────────────────────────────────────\n')
      process.stdout.write(`Mensaje: ${resultado.messageId}\n`)
      process.stdout.write(`Destino: ${destinatario.nombre} (${destinatario.jid})\n`)
      process.stdout.write(`Tipo: ${destinatario.tipo}\n`)
      process.stdout.write(`WebP: ${resultado.webpBytes} bytes · ${resultado.width}×${resultado.height}\n`)
      process.stdout.write(`Audio: ${resultado.audioBytes} bytes · dentro del mismo mensaje\n`)
      process.stdout.write(`AudioMessage: ${resultado.audioSeconds}s declarados (seconds entero de WhatsApp) · duración exacta ${((resultado.duracionExactaMs ?? resultado.audioSeconds * 1000) / 1000).toFixed(3)}s en el Ogg · waveform ${resultado.waveformBytes} barras\n`)
      process.stdout.write(`Estado: ${textoRecibo(recibo.estado)}\n`)
      process.stdout.write('Formato: audioStickerMessage (campo 134), sin ZIP.\n')
      process.stdout.write('Aviso: la reproducción depende del despliegue de Meta en el receptor.\n')
      escribirResultado({
        ok: true,
        modo: 'nativo',
        separado: false,
        operacionId: resultado.operacionId,
        messageId: resultado.messageId,
        jid: destinatario.jid,
        jidUsado: resultado.jidUsado,
        destinoNombre: destinatario.nombre,
        destinoTipo: destinatario.tipo,
        estado: recibo.estado,
        estadoCodigo: recibo.codigo,
        estadoOperacion,
        fase: faseOperacion(estadoOperacion),
        entrega: recibo.codigo >= 3 ? 'confirmada' : 'pendiente',
        lectura: recibo.codigo >= 4 ? 'confirmada' : 'pendiente',
        reproduccion: 'pendiente_verificacion',
        contenido: 'audioStickerMessage',
        validacionAudio,
        etapas,
        webpBytes: resultado.webpBytes,
        audioBytes: resultado.audioBytes,
        audioIntegrado: true,
        audioSeconds: resultado.audioSeconds,
        waveformBytes: resultado.waveformBytes,
        hasAudio: resultado.hasAudio,
        isAnimated: resultado.isAnimated
      })
      return SALIDA_OK
    }

    const separado = await enviarParSeparado(sock, destino.jid, {
      webpBuffer,
      audioBuffer,
      esperarMs,
      reconectar: () => conectarConSesion()
    })
    sock = separado.sock || sock
    const destinatario = describirDestino(destino.jid, nombreDestino, tipoDestino)
    process.stdout.write('STICKER + AUDIO SEPARADO ENVIADO\n')
    process.stdout.write('─────────────────────────────────\n')
    process.stdout.write(`Sticker: ${separado.stickerMessageId}\n`)
    process.stdout.write(`Audio:   ${separado.audioMessageId} (nota de voz citando al sticker)\n`)
    process.stdout.write(`Destino: ${destinatario.nombre} (${destinatario.jid})\n`)
    process.stdout.write(`Tipo: ${destinatario.tipo}\n`)
    process.stdout.write(`WebP: ${separado.webpBytes} bytes · audio: ${separado.audioBytes} bytes\n`)
    process.stdout.write(`Estado sticker: ${separado.estadoSticker} · audio: ${separado.estadoAudio}\n`)
    process.stdout.write(`Operación: ${separado.operacionId}\n`)
    process.stdout.write('Modo: DOS mensajes (sticker + nota de voz), no integrado.\n')
    escribirResultado({
      ok: true,
      modo: 'separado',
      separado: true,
      operacionId: separado.operacionId,
      messageId: separado.stickerMessageId,
      stickerMessageId: separado.stickerMessageId,
      audioMessageId: separado.audioMessageId,
      jid: destinatario.jid,
      jidUsado: separado.jidUsado,
      destinoNombre: destinatario.nombre,
      destinoTipo: destinatario.tipo,
      estado: separado.estado,
      estadoCodigo: separado.estadoCodigo,
      estadoSticker: separado.estadoSticker,
      estadoAudio: separado.estadoAudio,
      estadoOperacion: separado.estadoOperacion,
      fase: faseOperacion(separado.estadoOperacion),
      entrega: separado.entrega,
      lectura: separado.lectura,
      reproduccion: separado.reproduccion,
      contenido: 'sticker+audio_separado',
      webpBytes: separado.webpBytes,
      audioBytes: separado.audioBytes,
      audioIntegrado: false,
      separadoOrden: ['sticker', 'audio']
    })
    return SALIDA_OK
  } catch (e) {
    const destinatario = describirDestino(destino.jid, nombreDestino, tipoDestino)
    const incierto = esIncierto(e)
    const mensaje = incierto
      ? textoIncierto(e, 'el sticker con audio')
      : e.message
    escribirResultado({
      ok: false,
      incierto,
      modo,
      separado: modo === 'separado',
      operacionId: e.operacionId || null,
      stickerMessageId: e.stickerMessageId || null,
      error: mensaje,
      jid: destinatario.jid
    })
    error(incierto ? mensaje : (modo === 'nativo'
      ? `WhatsApp rechazó el sound sticker: ${e.message}`
      : `WhatsApp rechazó el sticker o el audio: ${e.message}`))
    return SALIDA_OPERACION
  }
}

/**
 * Envía todos los pares WebP + Ogg/Opus de un directorio, en orden.
 * Cada par es un sound sticker nativo independiente; WhatsApp no permite
 * agrupar varios stickers con audio en un solo mensaje.
 */

/** Devuelve true si el WebP es animado (VP8X animation / ANIM / ANMF). */
function esWebpAnimado(buffer) {
  const data = Buffer.isBuffer(buffer) ? buffer : Buffer.from(buffer)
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

/**
 * Lee y valida TODOS los pares WebP+Ogg de una carpeta antes de conectar.
 *
 * Antes se ordenaba lexicográficamente (1, 10, 11, 12, 2…: los nombres se
 * aplicaban al sticker equivocado), se saltaban los WebP sin Ogg y un Ogg
 * inválido se enviaba como sticker mudo. Ahora: orden numérico, serie
 * sound_sticker_1..N completa sin huecos y cada par íntegro (hash EXIF y
 * duración audio = duración sticker); si algo falla, no se envía nada.
 */
function leerParesValidados(dir) {
  const archivos = fs.readdirSync(dir)
  const numero = (n) => {
    const m = n.match(/(\d+)\.webp$/i)
    return m ? Number(m[1]) : Number.MAX_SAFE_INTEGER
  }
  let webps = archivos.filter((n) => /^sound_sticker_\d+\.webp$/i.test(n))
  const esSerieSound = webps.length > 0
  if (!esSerieSound) {
    webps = archivos.filter((n) => n.toLowerCase().endsWith('.webp'))
  }
  webps.sort((a, b) => numero(a) - numero(b) || a.localeCompare(b))
  if (webps.length === 0) throw new Error('La carpeta no contiene pares WebP + OGG.')
  if (esSerieSound) {
    for (let i = 0; i < webps.length; i += 1) {
      if (numero(webps[i]) !== i + 1) {
        throw new Error(
          `Falta el par sound_sticker_${i + 1} (hay ${webps.length} pares ` +
          'con huecos); vuelve a crear el pack con audio.')
      }
    }
  }
  const items = []
  for (const n of webps) {
    const oggRuta = path.join(dir, n.replace(/\.webp$/i, '.ogg'))
    if (!fs.existsSync(oggRuta)) {
      throw new Error(`El sticker ${n} no tiene su audio ${path.basename(oggRuta)}; ` +
        'no se enviará ningún sticker sin audio.')
    }
    const webpBuffer = fs.readFileSync(path.join(dir, n))
    const audioBuffer = fs.readFileSync(oggRuta)
    const par = validarParBuffers(webpBuffer, audioBuffer)
    if (!par.ok) {
      throw new Error(`El sticker ${n} no tiene audio íntegro: ${par.motivo}; ` +
        'no se enviará ningún sticker sin audio.')
    }
    items.push({
      nombre: path.basename(n, '.webp'),
      webp: path.join(dir, n),
      ogg: oggRuta,
      webpBuffer,
      audioBuffer,
      validacion: { ...validateOggOpus(audioBuffer), webpMs: par.webpMs, audioMs: par.audioMs }
    })
  }
  return items
}

/** Orden numérico natural: sticker_2 antes que sticker_10. */
function ordenNumerico(a, b) {
  const numero = (n) => {
    const m = String(n).match(/(\d+)(?!.*\d)/)
    return m ? Number(m[1]) : Number.MAX_SAFE_INTEGER
  }
  return numero(a) - numero(b) || String(a).localeCompare(String(b))
}

function esWebpReal(buffer) {
  return buffer.length >= 12 &&
    buffer.toString('ascii', 0, 4) === 'RIFF' &&
    buffer.toString('ascii', 8, 12) === 'WEBP'
}

/**
 * Lista explícita de pares [{webp, ogg}] en el orden dado: es la vía de la
 * app, que sabe exactamente qué stickers eligió. Nada se descubre escaneando
 * la carpeta (eso duplicaba sound_sticker_* junto a sticker_*).
 */
function leerParesLista(ruta) {
  const lista = JSON.parse(fs.readFileSync(ruta, 'utf8'))
  if (!Array.isArray(lista) || lista.length === 0) {
    throw new Error('La lista de pares está vacía.')
  }
  const vistos = new Set()
  const items = []
  for (const entrada of lista) {
    const webp = String(entrada?.webp || '')
    const ogg = String(entrada?.ogg || '')
    if (!webp || !ogg) throw new Error('La lista de pares tiene una entrada incompleta.')
    if (vistos.has(webp)) throw new Error(`Par repetido en la lista: ${path.basename(webp)}`)
    vistos.add(webp)
    if (!fs.existsSync(webp) || !fs.existsSync(ogg)) {
      throw new Error(`Falta un archivo del par ${path.basename(webp)}; no se envía nada.`)
    }
    const webpBuffer = fs.readFileSync(webp)
    const audioBuffer = fs.readFileSync(ogg)
    const par = validarParBuffers(webpBuffer, audioBuffer)
    if (!par.ok) {
      throw new Error(`El sticker ${path.basename(webp)} no tiene audio íntegro: ` +
        `${par.motivo}; no se enviará ningún sticker sin audio.`)
    }
    items.push({
      nombre: path.basename(webp, '.webp'),
      webp, ogg, webpBuffer, audioBuffer,
      validacion: { ...validateOggOpus(audioBuffer), webpMs: par.webpMs, audioMs: par.audioMs }
    })
  }
  return items
}

/** Lista explícita de WebP sin audio, en el orden dado y sin duplicados. */
function leerWebpsLista(ruta) {
  const lista = JSON.parse(fs.readFileSync(ruta, 'utf8'))
  if (!Array.isArray(lista) || lista.length === 0) {
    throw new Error('La lista de WebP está vacía.')
  }
  const vistos = new Set()
  const items = []
  for (const entrada of lista) {
    const archivo = String(entrada?.webp || entrada || '')
    if (!archivo) throw new Error('La lista de WebP tiene una entrada vacía.')
    if (vistos.has(archivo)) {
      throw new Error(`WebP repetido en la lista: ${path.basename(archivo)}`)
    }
    vistos.add(archivo)
    if (!fs.existsSync(archivo) || !fs.statSync(archivo).isFile()) {
      throw new Error(`No existe el WebP ${path.basename(archivo)}; no se envía nada.`)
    }
    const webpBuffer = fs.readFileSync(archivo)
    if (!esWebpReal(webpBuffer)) {
      throw new Error(`${path.basename(archivo)} no es un WebP real; no se envía nada.`)
    }
    items.push({
      nombre: path.basename(archivo, '.webp'),
      webpBuffer, audioBuffer: null, validacion: null
    })
  }
  return items
}

/**
 * Envía la MISMA selección de stickers a varios contactos y grupos en una
 * sola operación: conecta una vez, lee los archivos una vez y recorre los
 * destinatarios en serie respetando el ritmo anti-límite de WhatsApp.
 * Cada destinatario tiene su propio resultado; un fallo no aborta el resto.
 *
 * Acepta pares WebP+Ogg (`--pares <dir>`), un WebP suelto o una carpeta de
 * WebP sin audio (`--webp <archivo|carpeta>`). El nombre visible ya viene en
 * el EXIF; si se pasa `--nombres "A|B|..."` se aplica por posición.
 */
async function enviarSeleccion() {
  const destinosRuta = parametro('--destinos')
  const paresDir = parametro('--pares')
  const paresLista = parametro('--pares-lista')
  const webpRuta = parametro('--webp')
  const webpLista = parametro('--webp-lista')
  const oggRuta = parametro('--ogg')
  const modo = (parametro('--modo') || 'nativo').toLowerCase()
  const esperarMs = Number(parametro('--esperar-entrega') || 8000)
  let nombres = (parametro('--nombres') || '')
    .split('|')
    .map((n) => n.trim())
  const nombresRuta = parametro('--nombres-archivo')
  if (nombresRuta) {
    try {
      const leidos = JSON.parse(fs.readFileSync(nombresRuta, 'utf8'))
      if (Array.isArray(leidos)) nombres = leidos.map((n) => String(n || '').trim())
    } catch (e) {
      error(`No se pudo leer la lista de nombres: ${e.message}`)
      return SALIDA_ARCHIVO
    }
  }

  if (!destinosRuta) {
    error('Falta --destinos <archivo JSON con los destinatarios>.')
    return SALIDA_USO
  }
  if (modo !== 'separado' && modo !== 'nativo') {
    error('--modo debe ser "nativo" (audio integrado vía Baileys) o "separado" (sticker + nota de voz, vía Baileys).')
    return SALIDA_USO
  }
  const fuentes = [paresDir, paresLista, webpRuta, webpLista].filter(Boolean)
  if (fuentes.length !== 1) {
    error('Indica una sola fuente: --pares-lista, --pares, --webp-lista o --webp.')
    return SALIDA_USO
  }
  let lista
  try {
    lista = JSON.parse(fs.readFileSync(destinosRuta, 'utf8'))
  } catch (e) {
    error(`No se pudo leer la lista de destinatarios: ${e.message}`)
    return SALIDA_ARCHIVO
  }
  if (!Array.isArray(lista)) {
    error('--destinos debe contener un arreglo JSON.')
    return SALIDA_ARCHIVO
  }
  const vistos = new Set()
  const destinos = []
  for (const d of lista) {
    const jid = String(d?.jid || '').trim()
    if (!jid || vistos.has(jid)) continue
    if (!esJidPermitido(jid)) {
      error(`Destinatario no permitido (solo chats, LID y grupos): ${jid}. ` +
        'No se envió nada.')
      return SALIDA_USO
    }
    vistos.add(jid)
    destinos.push({
      jid,
      nombre: String(d?.nombre || jid),
      tipo: d?.tipo || (jid.endsWith('@g.us') ? 'grupo' : 'individual')
    })
  }
  if (destinos.length === 0) {
    error('No hay destinatarios válidos en la selección.')
    return SALIDA_USO
  }

  // Un solo paquete de archivos para todos los destinatarios: se leen una vez
  // y se reutilizan los mismos buffers, sin recodificar ni cambiar el audio.
  const items = []
  if (paresLista || webpLista) {
    try {
      items.push(...(paresLista
        ? leerParesLista(paresLista)
        : leerWebpsLista(webpLista)))
    } catch (e) {
      error(e.message)
      return SALIDA_ARCHIVO
    }
    if (nombresRuta && nombres.length !== items.length) {
      error(`Hay ${nombres.length} nombres para ${items.length} stickers; ` +
        'no se enviará con nombres cruzados.')
      return SALIDA_ARCHIVO
    }
  } else if (paresDir) {
    if (!fs.existsSync(paresDir) || !fs.statSync(paresDir).isDirectory()) {
      error(`No existe la carpeta de pares: ${paresDir}`)
      return SALIDA_ARCHIVO
    }
    try {
      items.push(...leerParesValidados(paresDir))
    } catch (e) {
      error(e.message)
      return SALIDA_ARCHIVO
    }
    if (nombresRuta && nombres.length !== items.length) {
      error(`Hay ${nombres.length} nombres para ${items.length} stickers; ` +
        'no se enviará con nombres cruzados.')
      return SALIDA_ARCHIVO
    }
  } else {
    const esDir = fs.existsSync(webpRuta) && fs.statSync(webpRuta).isDirectory()
    // Carpeta sin audio: orden numérico (1, 2, …, 10), sin la portada y
    // nunca mezclando pares con audio (sound_sticker_* con su .ogg), que
    // antes se duplicaban y salían mudos junto a los sticker_*.
    const archivos = esDir
      ? fs.readdirSync(webpRuta)
        .filter((n) => n.toLowerCase().endsWith('.webp') &&
          n.toLowerCase() !== 'tray.webp')
        .sort(ordenNumerico).map((n) => path.join(webpRuta, n))
      : [webpRuta]
    for (const archivo of archivos) {
      if (!fs.existsSync(archivo) || !fs.statSync(archivo).isFile()) {
        error(`No existe el WebP indicado: ${archivo}`)
        return SALIDA_ARCHIVO
      }
      if (esDir && fs.existsSync(archivo.replace(/\.webp$/i, '.ogg'))) {
        error(`${path.basename(archivo)} tiene audio asociado; usa --pares ` +
          'para enviarlo con sonido, no se enviará mudo.')
        return SALIDA_ARCHIVO
      }
      const webpBuffer = fs.readFileSync(archivo)
      if (!esWebpReal(webpBuffer)) {
        error(`${path.basename(archivo)} no es un WebP real; no se envía nada.`)
        return SALIDA_ARCHIVO
      }
      let audioBuffer = null
      let validacion = null
      if (!esDir && oggRuta) {
        if (!fs.existsSync(oggRuta)) {
          error(`No existe el audio indicado: ${oggRuta}`)
          return SALIDA_ARCHIVO
        }
        audioBuffer = fs.readFileSync(oggRuta)
        const par = validarParBuffers(webpBuffer, audioBuffer)
        if (!par.ok) {
          error(`Par WebP+Ogg inválido, no se envía mudo: ${par.motivo}`)
          return SALIDA_ARCHIVO
        }
        validacion = {
          ...validateOggOpus(audioBuffer), webpMs: par.webpMs, audioMs: par.audioMs
        }
      }
      items.push({
        nombre: path.basename(archivo, '.webp'),
        webpBuffer,
        audioBuffer,
        validacion
      })
    }
    if (items.length === 0) {
      error('No hay WebP para enviar en la ruta indicada.')
      return SALIDA_ARCHIVO
    }
    if (nombresRuta && nombres.length !== items.length) {
      error(`Hay ${nombres.length} nombres para ${items.length} stickers; ` +
        'no se enviará con nombres cruzados.')
      return SALIDA_ARCHIVO
    }
  }

  // En vivo en la terminal: cada sticker con su movimiento y su audio
  // integrado ya validado, antes de conectar y enviar.
  process.stdout.write(`CREACIÓN VERIFICADA · ${items.length} sticker(s)\n`)
  items.forEach((item, i) => {
    const movimiento = esWebpAnimado(item.webpBuffer) ? 'animado' : 'estático'
    const webpMs = item.validacion?.webpMs
    const audioMs = item.validacion?.audioMs
    const detalle = item.audioBuffer
      ? `audio integrado correcto${audioMs != null ? ` · audio ${audioMs} ms` : ''}` +
        `${webpMs != null ? ` · sticker ${webpMs} ms` : ''}`
      : 'sin audio'
    process.stdout.write(`  [${i + 1}/${items.length}] ${item.nombre} · ` +
      `movimiento ${movimiento} · ${detalle}\n`)
  })

  // Cupo y tiempo totales ANTES de conectar: si la selección completa no
  // cabe hoy, no se envía a medias. Separado = 2 mensajes por par con audio.
  const mensajesPorDestino = items.reduce(
    (a, item) => a + (modo === 'separado' && item.audioBuffer ? 2 : 1), 0)
  const totalMensajes = mensajesPorDestino * destinos.length
  try {
    comprobarCupo(totalMensajes)
  } catch (e) {
    escribirResultado({ ok: false, error: e.message })
    error(e.message)
    return SALIDA_OPERACION
  }
  process.stdout.write(`Total: ${totalMensajes} mensaje(s) a ` +
    `${destinos.length} destinatario(s); ritmo mínimo ` +
    `${Math.round(esperaMinimaMs() / 1000)} s entre mensajes ` +
    `(≈${Math.ceil(totalMensajes * esperaMinimaMs() / 60000)} min).\n`)
  if (!credenciales().vinculado) {
    const mensaje = 'No hay una sesión de WhatsApp vinculada.'
    escribirResultado({ ok: false, error: mensaje })
    error(mensaje)
    return SALIDA_DEPENDENCIA
  }
  await pausarFondo()
  if (!tomarBloqueo()) {
    error('Hay otra operación de WhatsApp en curso.')
    return SALIDA_OPERACION
  }
  let sock
  try {
    sock = await conectarConSesion()
  } catch (e) {
    error(`No se pudo conectar con WhatsApp: ${e.message}`)
    return SALIDA_OPERACION
  }

  const resultados = []
  let totalOk = 0
  let totalFallos = 0
  // Fallo fatal (sesión caída/cerrada, cupo, aceptación incierta): se detiene
  // toda la selección; seguir con el resto solo multiplica errores/duplicados.
  let abortar = null
  process.stdout.write(`SELECCIÓN MÚLTIPLE · ${destinos.length} destinatario(s) · ` +
    `${items.length} sticker(s) por destinatario · modo ${modo === 'nativo' ? 'BAILEYS (audio integrado)' : 'BAILEYS (separado)'}\n`)
  process.stdout.write('──────────────────────────────────────────────\n')

  for (let d = 0; d < destinos.length; d += 1) {
    const destino = destinos[d]
    const detalle = {
      jid: destino.jid,
      nombre: destino.nombre,
      tipo: destino.tipo,
      ok: false,
      enviados: 0,
      fallidos: 0,
      mensajes: []
    }
    process.stdout.write(`DESTINATARIO ${d + 1}/${destinos.length} · ` +
      `${destino.nombre} (${destino.jid})\n`)
    for (let i = 0; i < items.length; i += 1) {
      if (abortar) {
        detalle.fallidos += 1
        detalle.mensajes.push({
          archivo: items[i].nombre,
          nombre: nombres[i] || null,
          error: `No intentado: la selección se detuvo (${abortar})`,
          audioIntegrado: !!items[i].audioBuffer
        })
        continue
      }
      const item = items[i]
      const etiqueta = `  [${i + 1}/${items.length}] ${item.nombre}`
      const nombreVisible = nombres[i] || null
      try {
        if (item.audioBuffer) {
          if (modo === 'nativo') {
            const enviado = await enviarSoundStickerConReintento(sock, destino.jid, {
              webpBuffer: item.webpBuffer,
              audioBuffer: item.audioBuffer,
              isAnimated: esWebpAnimado(item.webpBuffer),
              emojis: ['🔊'],
              packName: nombreVisible || undefined,
              publisher: 'Laboratorio de stickers',
              baileys: BAILEYS,
              debugDump: process.env.STICKER_DEBUG_MSG || null
            })
            sock = enviado.sock
            const r = enviado.resultado
            const recibo = await esperarRecibo(sock, r.messageId, esperarMs)
            detalle.enviados += 1
            detalle.mensajes.push({
              archivo: item.nombre,
              nombre: nombreVisible,
              messageId: r.messageId,
              estado: recibo.estado,
              estadoCodigo: recibo.codigo,
              audioIntegrado: true,
              validacionAudio: item.validacion,
              etapas: {
                generado: true, audioValidado: true, integrado: true,
                enviado: true, recibido: recibo.codigo >= 2,
                reproducido: 'pendiente_verificacion'
              }
            })
            process.stdout.write(`${etiqueta} → INTEGRADO + ENVIADO ${r.messageId} · ` +
              `RECIBIDO: ${textoRecibo(recibo.estado)}\n`)
          } else {
            const separado = await enviarParSeparado(sock, destino.jid, {
              webpBuffer: item.webpBuffer,
              audioBuffer: item.audioBuffer,
              packName: nombreVisible || undefined,
              publisher: 'Laboratorio de stickers',
              esperarMs,
              reconectar: () => conectarConSesion()
            })
            sock = separado.sock || sock
            detalle.enviados += 1
            detalle.mensajes.push({
              archivo: item.nombre,
              nombre: nombreVisible,
              messageId: separado.stickerMessageId,
              stickerMessageId: separado.stickerMessageId,
              audioMessageId: separado.audioMessageId,
              estado: separado.estado,
              estadoSticker: separado.estadoSticker,
              estadoAudio: separado.estadoAudio,
              audioIntegrado: false
            })
            process.stdout.write(`${etiqueta} → STICKER ${separado.stickerMessageId} + ` +
              `AUDIO ${separado.audioMessageId} · ${separado.estado}\n`)
          }
        } else {
          let webp = item.webpBuffer
          if (nombreVisible) {
            webp = withDisplayName(webp, nombreVisible, 'Laboratorio de stickers')
          }
          const enviado = await enviarConRitmo(sock, destino.jid, {
            sticker: webp,
            isAnimated: esWebpAnimado(webp),
            mimetype: 'image/webp'
          })
          const messageId = enviado?.key?.id || null
          if (!messageId) throw new Error('WhatsApp no devolvió messageId del sticker')
          detalle.enviados += 1
          detalle.mensajes.push({
            archivo: item.nombre,
            nombre: nombreVisible,
            messageId,
            estado: 'aceptado_por_servidor',
            audioIntegrado: false,
            etapas: {
              generado: true, audioValidado: null, integrado: false,
              enviado: true, recibido: false, reproducido: 'no_aplica'
            }
          })
          process.stdout.write(`${etiqueta} → STICKER ENVIADO ${messageId}\n`)
        }
      } catch (e) {
        // El socket vigente viaja en el error (reconexión del modo
        // separado): sin esto se seguía con el socket muerto.
        if (e.sock) sock = e.sock
        const incierto = esIncierto(e)
        const mensaje = incierto
          ? textoIncierto(e, 'el sticker')
          : e.message
        detalle.fallidos += 1
        detalle.mensajes.push({
          archivo: item.nombre,
          nombre: nombreVisible,
          error: mensaje,
          incierto,
          stickerMessageId: e.stickerMessageId || null,
          audioIntegrado: !!item.audioBuffer,
          etapas: {
            generado: true,
            audioValidado: !!item.audioBuffer && !!item.validacion?.ok,
            integrado: false, enviado: incierto, recibido: false,
            reproducido: 'no'
          }
        })
        process.stdout.write(`${etiqueta} → ${incierto ? 'INCIERTO' : 'ERROR'}: ${mensaje}\n`)
        if (esFatalEnvio(e)) {
          abortar = mensaje
          process.stdout.write('  Selección detenida por fallo fatal; ' +
            'el resto no se intenta.\n')
        }
      }
    }
    // Éxito solo con ID completo por mensaje (y ambos IDs en separado).
    detalle.ok = detalle.fallidos === 0 && detalle.enviados > 0 &&
      detalle.mensajes.length === detalle.enviados &&
      detalle.mensajes.every((m) => !m.error && m.messageId &&
        (modo !== 'separado' || !m.stickerMessageId || m.audioMessageId))
    if (detalle.ok) totalOk += 1
    else totalFallos += 1
    resultados.push(detalle)
    process.stdout.write(`RESULTADO ${destino.nombre}: ${detalle.enviados} enviado(s), ` +
      `${detalle.fallidos} fallido(s)\n\n`)
  }

  process.stdout.write('──────────────────────────────────────────────\n')
  process.stdout.write(`DESTINATARIOS: ${destinos.length} · correctos: ${totalOk} · ` +
    `con fallos: ${totalFallos}\n`)
  escribirResultado({
    ok: totalFallos === 0 && resultados.every((d) => d.ok),
    destinos: resultados,
    totalDestinos: destinos.length,
    correctos: totalOk,
    conFallos: totalFallos,
    totalMensajes: resultados.reduce((a, d) => a + d.enviados, 0),
    fallidos: resultados.reduce((a, d) => a + d.fallidos, 0),
    modo,
    modoMensaje: modo === 'nativo' ? 'audioStickerMessage' : 'sticker+audio separado',
    audioIntegrado: modo === 'nativo' && items.some((i) => !!i.audioBuffer),
    reproduccion: 'pendiente_verificacion'
  })
  return totalFallos === 0 && resultados.every((d) => d.ok)
    ? SALIDA_OK : SALIDA_OPERACION
}

async function enviarLote() {
  const destinoDir = parametro('--destino')
  const chat = parametro('--chat')
  const grupo = parametro('--grupo')
  const jidDestino = parametro('--jid')
  const nombreDestino = parametro('--destino-nombre')
  const tipoDestino = parametro('--destino-tipo')
  const esperarMs = Number(parametro('--esperar-entrega') || 8000)
  const modo = (parametro('--modo') || 'nativo').toLowerCase()
  const nombres = (parametro('--nombres') || '')
    .split('|')
    .map((n) => n.trim())

  if (modo !== 'separado' && modo !== 'nativo') {
    error('--modo debe ser "nativo" (audio integrado vía Baileys) o "separado" (sticker + nota de voz, vía Baileys).')
    return SALIDA_USO
  }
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

  let pares
  try {
    pares = leerParesValidados(destinoDir)
  } catch (e) {
    error(e.message)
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
  let abortarLote = null
  const mensajes = []
  process.stdout.write(`LOTE DE SONIDO (${pares.length}) · MODO ${modo.toUpperCase()}\n`)
  process.stdout.write('──────────────────────────────\n')
  for (let i = 0; i < pares.length; i += 1) {
    const par = pares[i]
    if (abortarLote) {
      fallidos += 1
      mensajes.push({
        archivo: path.basename(par.webp),
        modo,
        error: `No intentado: el lote se detuvo (${abortarLote})`,
        audioIntegrado: false
      })
      continue
    }
    const etiqueta = `[${i + 1}/${pares.length}] ${path.basename(par.webp)}`
    const audioBuffer = fs.readFileSync(par.ogg)
    const validacionAudio = validateOggOpus(audioBuffer)
    if (!validacionAudio.ok) {
      // Un sticker sin Ogg conforme no se envía: se informa cuál y por qué.
      fallidos += 1
      mensajes.push({
        archivo: path.basename(par.webp),
        modo,
        error: `audio no válido: ${validacionAudio.motivo}`,
        audioIntegrado: false,
        validacionAudio,
        etapas: { generado: true, audioValidado: false, integrado: false,
          enviado: false, recibido: false, reproducido: 'no' }
      })
      process.stdout.write(`${etiqueta} → SIN AUDIO VÁLIDO: ${validacionAudio.motivo}\n`)
      continue
    }
    process.stdout.write(`${etiqueta} · GENERADO y validado: ` +
      `${validacionAudio.packets} paquetes, ${validacionAudio.durationSeconds.toFixed(2)} s, ` +
      `EOS presente\n`)
    try {
      const nombreVisible = nombres[i] || ''
      if (modo === 'nativo') {
        const enviado = await enviarSoundStickerConReintento(sock, destino.jid, {
          webpBuffer: fs.readFileSync(par.webp),
          audioBuffer,
          isAnimated: esWebpAnimado(fs.readFileSync(par.webp)),
          emojis: ['🔊'],
          packName: nombreVisible || undefined,
          publisher: 'Laboratorio de stickers',
          baileys: BAILEYS,
          debugDump: process.env.STICKER_DEBUG_MSG || null
        })
        sock = enviado.sock
        const resultado = enviado.resultado
        if (!jidEquivalente(destino.jid, resultado.jidUsado)) {
          aviso(`WhatsApp registró el mensaje con JID ${resultado.jidUsado} ` +
            `(destino elegido ${destino.jid}); ya está enviado y no se repite.`)
        }
        const recibo = await esperarRecibo(sock, resultado.messageId, esperarMs)
        const estadoOperacion = cerrarOperacionNativa(resultado, recibo)
        enviados += 1
        const etapas = {
          generado: true,
          audioValidado: true,
          integrado: true,
          enviado: true,
          recibido: recibo.codigo >= 2,
          reproducido: 'pendiente_verificacion'
        }
        mensajes.push({
          archivo: path.basename(par.webp),
          nombre: nombreVisible || null,
          modo,
          messageId: resultado.messageId,
          jidUsado: resultado.jidUsado,
          estado: recibo.estado,
          estadoCodigo: recibo.codigo,
          estadoOperacion,
          fase: faseOperacion(estadoOperacion),
          operacionId: resultado.operacionId,
          audioIntegrado: true,
          validacionAudio,
          etapas
        })
        process.stdout.write(`${etiqueta} → INTEGRADO + ENVIADO ${resultado.messageId}\n`)
        process.stdout.write(`${etiqueta} → RECIBIDO: ${textoRecibo(recibo.estado)} · ` +
          `REPRODUCIDO: pendiente de verificación\n`)
      } else {
        const separado = await enviarParSeparado(sock, destino.jid, {
          webpBuffer: fs.readFileSync(par.webp),
          audioBuffer: fs.readFileSync(par.ogg),
          packName: nombreVisible || undefined,
          publisher: 'Laboratorio de stickers',
          esperarMs,
          reconectar: () => conectarConSesion()
        })
        sock = separado.sock || sock
        enviados += 1
        mensajes.push({
          archivo: path.basename(par.webp),
          nombre: nombreVisible || null,
          modo,
          messageId: separado.stickerMessageId,
          stickerMessageId: separado.stickerMessageId,
          audioMessageId: separado.audioMessageId,
          operacionId: separado.operacionId,
          jidUsado: separado.jidUsado,
          estado: separado.estado,
          estadoSticker: separado.estadoSticker,
          estadoAudio: separado.estadoAudio
        })
        process.stdout.write(
          `${etiqueta} → STICKER ${separado.stickerMessageId} + AUDIO ` +
          `${separado.audioMessageId} · ${separado.estado}\n`
        )
      }
    } catch (e) {
      if (e.sock) sock = e.sock
      const incierto = esIncierto(e)
      const mensaje = incierto ? textoIncierto(e, 'el sticker') : e.message
      fallidos += 1
      mensajes.push({
        archivo: path.basename(par.webp),
        modo,
        error: mensaje,
        incierto,
        operacionId: e.operacionId || null,
        stickerMessageId: e.stickerMessageId || null
      })
      process.stdout.write(`${etiqueta} → ${incierto ? 'INCIERTO' : 'ERROR'}: ${mensaje}\n`)
      if (esFatalEnvio(e)) {
        abortarLote = mensaje
        process.stdout.write('Lote detenido por fallo fatal; el resto no se intenta.\n')
      }
    }
  }

  process.stdout.write('──────────────────────────────\n')
  process.stdout.write(`Enviados: ${enviados} · Fallidos: ${fallidos}\n`)
  const destinatario = describirDestino(destino.jid, nombreDestino, tipoDestino)
  const idsCompletos = mensajes.length === enviados + fallidos &&
    mensajes.every((m) => m.error || (m.messageId &&
      (modo !== 'separado' || (m.stickerMessageId && m.audioMessageId))))
  escribirResultado({
    ok: fallidos === 0 && idsCompletos,
    jid: destinatario.jid,
    jidUsado: destinatario.jid,
    destinoNombre: destinatario.nombre,
    destinoTipo: destinatario.tipo,
    estado: fallidos === 0 && idsCompletos
      ? (mensajes.every((m) => m.estado === 'leido')
        ? 'leido'
        : mensajes.every((m) => m.estado === 'entregado' || m.estado === 'leido')
          ? 'entregado'
          : 'aceptado_por_servidor')
      : 'parcial',
    modo,
    separado: modo === 'separado',
    contenido: modo === 'nativo' ? 'audioStickerMessage' : 'sticker+audio_separado',
    audioIntegrado: modo === 'nativo',
    enviados,
    fallidos,
    mensajes
  })
  if (fallidos > 0 || !idsCompletos) {
    error(fallidos > 0
      ? 'Algunos stickers del lote no se pudieron enviar.'
      : 'WhatsApp no devolvió el ID de todos los mensajes; no se declara éxito.')
    return SALIDA_OPERACION
  }
  return SALIDA_OK
}

/** Última versión registrada de cada operación (el archivo es append-only). */
function leerOperaciones() {
  const mapa = new Map()
  const fusionar = (previo, dato) => {
    if (!previo) return dato
    // Los acuses son monótonos: un código 3 conocido no puede volver a 0 solo
    // porque una consulta posterior no volvió a recibir el evento.
    const antes = Number(previo.estadoCodigo || 0)
    const ahora = Number(dato.estadoCodigo || 0)
    if (dato.estadoOperacion === 'error') return { ...previo, ...dato }
    if (ahora >= antes) {
      return {
        ...previo,
        ...dato,
        estadoCodigo: ahora,
        codigoSticker: Math.max(
          Number(previo.codigoSticker || 0), Number(dato.codigoSticker || 0)
        ) || undefined,
        codigoAudio: Math.max(
          Number(previo.codigoAudio || 0), Number(dato.codigoAudio || 0)
        ) || undefined,
        codigoMensaje: Math.max(
          Number(previo.codigoMensaje || 0), Number(dato.codigoMensaje || 0)
        ) || undefined
      }
    }
    return {
      ...dato,
      ...previo,
      actualizado: dato.actualizado || previo.actualizado
    }
  }
  try {
    const lineas = fs.readFileSync(OPERACIONES, 'utf8').split('\n')
    for (const linea of lineas) {
      if (!linea.trim()) continue
      try {
        const dato = JSON.parse(linea)
        if (!dato?.operacionId) continue
        mapa.set(dato.operacionId, fusionar(mapa.get(dato.operacionId), dato))
      } catch (_) {
        /* una línea corrupta no invalida el historial */
      }
    }
  } catch (_) {
    /* todavía no hay operaciones */
  }
  return [...mapa.values()]
}

/**
 * Actualiza los acuses de operaciones ya enviadas.
 *
 * No reenvía nada y no inventa estados: solo escucha `messages.update` y
 * `message-receipt.update` durante la ventana indicada. Si el acuse ya pasó
 * antes de abrir esta consulta, la operación queda como pendiente.
 */
async function recibos() {
  const esperarS = Math.max(1, Math.min(300, Number(parametro('--esperar') || 30)))
  const solo = parametro('--operacion')
  const pendientes = leerOperaciones().filter((op) => {
    if (solo && op.operacionId !== solo) return false
    const estado = op.estadoOperacion
    if (estado === 'entregado' || estado === 'leido' || estado === 'error') return false
    return Boolean(op.stickerMessageId || op.audioMessageId || op.messageId)
  })
  if (pendientes.length === 0) {
    process.stdout.write('No hay operaciones pendientes de acuse.\n')
    const datos = { ok: true, operaciones: [], pendientes: 0 }
    escribirResultado(datos)
    if (bandera('--json')) process.stdout.write(JSON.stringify(datos) + '\n')
    return SALIDA_OK
  }
  if (!credenciales().vinculado) {
    error('No hay una sesión de WhatsApp vinculada.')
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

  const refs = new Map()
  const codigos = new Map()
  for (const op of pendientes) {
    // Conserva los acuses ya conocidos: una consulta posterior no debe
    // degradar «entregado» a «aceptado» por empezar a escuchar de cero.
    const base = Number(op.estadoCodigo || 0)
    const actual = {
      sticker: Number(op.codigoSticker ?? (op.audioMessageId ? base : 0)) || 0,
      audio: Number(op.codigoAudio ?? (op.audioMessageId ? base : 0)) || 0,
      mensaje: Number(op.codigoMensaje ?? (op.audioMessageId ? 0 : base)) || 0
    }
    codigos.set(op.operacionId, actual)
    if (op.stickerMessageId) {
      refs.set(op.stickerMessageId, {
        operacionId: op.operacionId,
        rol: op.audioMessageId ? 'sticker' : 'mensaje'
      })
    }
    if (op.audioMessageId) {
      refs.set(op.audioMessageId, { operacionId: op.operacionId, rol: 'audio' })
    }
  }

  const actualizados = new Map()
  const calcular = (op) => {
    const c = codigos.get(op.operacionId) || {}
    const estados = op.audioMessageId
      ? [estadoDeRecibo(c.sticker || 0), estadoDeRecibo(c.audio || 0)]
      : [estadoDeRecibo(c.mensaje || 0)]
    const estadoOperacion = estadoOperacionFinal({ ok: true, estados })
    return {
      ...op,
      estadoSticker: op.audioMessageId ? estados[0] : undefined,
      estadoAudio: op.audioMessageId ? estados[1] : undefined,
      estado: op.audioMessageId
        ? (estadoOperacion === 'leido'
          ? 'leido'
          : estadoOperacion === 'entregado'
            ? 'entregado'
            : estadoOperacion === 'aceptado'
              ? 'aceptado_por_servidor'
              : 'pendiente')
        : estados[0],
      estadoCodigo: Math.min(...(op.audioMessageId
        ? [c.sticker || 0, c.audio || 0]
        : [c.mensaje || 0])),
      estadoOperacion,
      estados: ['validado', 'enviando', 'aceptado', ...estados.filter((e, i, a) => a.indexOf(e) === i)],
      entrega: estados.every((e) => e === 'entregado' || e === 'leido') ? 'confirmada' : 'pendiente',
      lectura: estados.every((e) => e === 'leido') ? 'confirmada' : 'pendiente',
      reproduccion: op.reproduccion || 'pendiente_verificacion',
      actualizado: Date.now()
    }
  }

  const aplicar = (messageId, codigo) => {
    const ref = refs.get(messageId)
    if (!ref || !Number.isFinite(codigo) || codigo <= 0) return
    const actual = codigos.get(ref.operacionId)
    if (!actual) return
    if (codigo <= (actual[ref.rol] || 0)) return
    actual[ref.rol] = codigo
    const op = pendientes.find((o) => o.operacionId === ref.operacionId)
    const fusion = calcular(op)
    actualizados.set(op.operacionId, fusion)
    registrarOperacion(fusion)
    process.stdout.write(
      `${op.operacionId} · ${ref.rol} · ${fusion.estadoOperacion}` +
      `${fusion.estadoCodigo >= 4 ? ' · leído' : fusion.estadoCodigo >= 3 ? ' · entregado' : ''}\n`
    )
  }

  const alActualizar = (lista) => {
    for (const u of (Array.isArray(lista) ? lista : [lista])) {
      aplicar(u?.key?.id, Number(u?.update?.status))
    }
  }
  const alRecibir = (lista) => {
    for (const r of (Array.isArray(lista) ? lista : [lista])) {
      const recibo = r?.receipt || {}
      if (recibo.readTimestamp || recibo.playedTimestamp) {
        aplicar(r?.key?.id, 4)
      } else if (recibo.receiptTimestamp) {
        aplicar(r?.key?.id, 3)
      }
    }
  }
  sock.ev.on('messages.update', alActualizar)
  try {
    sock.ev.on('message-receipt.update', alRecibir)
  } catch (_) {
    /* evento no disponible en esta versión */
  }

  const limite = Date.now() + esperarS * 1000
  while (Date.now() < limite) {
    const todosLeidos = pendientes.every((op) => {
      const c = codigos.get(op.operacionId)
      return op.audioMessageId
        ? c.sticker >= 4 && c.audio >= 4
        : c.mensaje >= 4
    })
    if (todosLeidos) break
    await dormir(500)
  }
  try { sock.ev.off('messages.update', alActualizar) } catch (_) { /* cerrado */ }
  try { sock.ev.off('message-receipt.update', alRecibir) } catch (_) { /* cerrado */ }

  const motivo = (op) => {
    const codigo = Number(op.estadoCodigo || 0)
    if (op.estadoOperacion === 'error') {
      return `ERROR_DE_ENVÍO: ${op.error || 'el servidor rechazó el mensaje'}`
    }
    if (codigo >= 4) return 'LEÍDO: el receptor abrió el mensaje; la reproducción sigue sin verificarse.'
    if (codigo >= 3) return 'ENTREGADO: llegó al dispositivo del receptor; la reproducción no se verifica desde el emisor.'
    return 'ACEPTADO_POR_SERVIDOR: hay identificador real, pero ningún acuse de entrega. 0/N no es entrega.'
  }
  // Validación por etapas: cada una con su propia evidencia. E y F dependen
  // del dispositivo receptor y no se pueden declarar desde el emisor.
  const etapasDe = (op) => {
    const codigo = Number(op.estadoCodigo || 0)
    const ids = Boolean(op.stickerMessageId || op.audioMessageId || op.messageId)
    const archivo = Number(op.webpBytes || 0) > 0
    const aceptado = codigo >= 2
    const entregado = codigo >= 3
    return [
      {
        etapa: 'A',
        nombre: 'ARCHIVO',
        estado: archivo ? 'CORRECTO' : 'NO_VERIFICABLE',
        evidencia: archivo
          ? `${op.webpBytes} B WebP · ${op.audioBytes || 0} B audio`
          : 'el registro no guardó el tamaño del WebP'
      },
      {
        etapa: 'B',
        nombre: 'MENSAJE_SERIALIZADO',
        estado: ids ? 'CORRECTO' : 'ERROR',
        evidencia: ids
          ? [op.stickerMessageId, op.audioMessageId, op.messageId].filter(Boolean).join(' / ')
          : 'sin identificador de mensaje'
      },
      {
        etapa: 'C',
        nombre: 'ACEPTADO_POR_SERVIDOR',
        estado: aceptado ? 'CORRECTO' : 'PENDIENTE',
        evidencia: `código de estado ${codigo}`
      },
      {
        etapa: 'D',
        nombre: 'RECEPCIÓN',
        estado: entregado ? 'CORRECTO' : 'PENDIENTE',
        evidencia: entregado ? 'acuse de entrega ≥ 3' : 'sin acuse de entrega'
      },
      {
        etapa: 'E',
        nombre: 'REPRESENTACIÓN',
        estado: 'NO_VERIFICABLE',
        evidencia: 'se comprueba en el dispositivo receptor'
      },
      {
        etapa: 'F',
        nombre: 'AUDIO_REPRODUCIDO',
        estado: op.reproduccion === 'verificada' ? 'CORRECTO' : 'NO_VERIFICABLE',
        evidencia: op.reproduccion === 'verificada'
          ? 'confirmado por el receptor'
          : 'el emisor no puede confirmar la reproducción'
      }
    ]
  }
  const resultado = pendientes.map((op) => actualizados.get(op.operacionId) || calcular(op))
  const datos = {
    ok: true,
    esperadoSegundos: esperarS,
    pendientes: pendientes.length,
    actualizados: actualizados.size,
    explicacion: 'Un recibo 0 significa «aceptado por el servidor», no «entregado». ' +
      'El código 3 confirma entrega al dispositivo y el 4 lectura; ninguno confirma reproducción.',
    operaciones: resultado.map((op) => ({
      operacionId: op.operacionId,
      jid: op.jid,
      tipo: op.tipo,
      fecha: op.fecha,
      tipoMensaje: op.tipoMensaje,
      messageIds: {
        sticker: op.stickerMessageId || null,
        audio: op.audioMessageId || null,
        mensaje: op.messageId || null
      },
      estado: op.estado,
      estadoCodigo: Number(op.estadoCodigo || 0),
      estadoOperacion: op.estadoOperacion,
      fase: op.fase || faseOperacion(op.estadoOperacion),
      estadoSticker: op.estadoSticker,
      estadoAudio: op.estadoAudio,
      entrega: op.entrega,
      lectura: op.lectura,
      reproduccion: op.reproduccion,
      motivo: motivo(op),
      etapas: etapasDe(op)
    }))
  }
  escribirResultado(datos)
  process.stdout.write(
    `Acuses actualizados: ${actualizados.size} de ${pendientes.length} · ` +
    `${esperarS} s de escucha.\n`
  )
  if (bandera('--diagnostico')) {
    process.stdout.write('\nDIAGNÓSTICO DE RECIBOS\n')
    process.stdout.write('──────────────────────\n')
    for (const op of resultado) {
      const ids = [op.stickerMessageId, op.audioMessageId, op.messageId]
        .filter(Boolean).join(' / ') || 'sin identificador'
      process.stdout.write(
        `${op.operacionId} · ${ids}\n` +
        `  destino ${op.jid || '?'} · código ${Number(op.estadoCodigo || 0)} · ` +
        `${op.fase || faseOperacion(op.estadoOperacion)}\n` +
        `  ${motivo(op)}\n`
      )
      for (const etapa of etapasDe(op)) {
        process.stdout.write(
          `    ${etapa.etapa} ${etapa.nombre}: ${etapa.estado} · ${etapa.evidencia}\n`
        )
      }
    }
    process.stdout.write(
      '\nSolo el receptor puede confirmar la reproducción. Sin un segundo\n' +
      'dispositivo autorizado, ese estado queda NO_VERIFICABLE.\n'
    )
  }
  // Solo se listan las operaciones que cambiaron: el historial completo queda
  // en operaciones.jsonl y se puede consultar con --json.
  if (!bandera('--json')) {
    for (const op of resultado) {
      if (!actualizados.has(op.operacionId)) continue
      const mensaje = op.stickerMessageId || op.audioMessageId || op.mensajeId || 'sin mensaje'
      process.stdout.write(
        `  ${op.operacionId} · ${mensaje} · ${op.fase || faseOperacion(op.estadoOperacion)}` +
        ` · entrega ${op.entrega || 'pendiente'} · lectura ${op.lectura || 'pendiente'}\n`
      )
    }
  }
  if (bandera('--json')) process.stdout.write(JSON.stringify(datos) + '\n')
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
  let pausando = false
  escribirConexion('iniciando', { usuario: c.id, mensajes: 0 })

  const cerrarSocket = async () => {
    const actual = sock
    sock = null
    if (actual) SOCKETS.delete(actual)
    try {
      await actual?.end(undefined)
    } catch (_) {
      /* ya estaba cerrado */
    }
    // La CLI solo puede abrir su socket cuando el fondo ya soltó el almacén.
    soltarPropiedad()
    const espera = resolver
    resolver = null
    try {
      espera?.({ motivo: 'pausa' })
    } catch (_) {
      /* la espera ya había terminado */
    }
  }

  const limpiarCredenciales = () => {
    // Respaldo COMPLETO y verificado antes de borrar nada. Si el
    // respaldo falla, NO se borra la auth: se deja constancia y la
    // limpieza se reintentará; perder la sesión sin copia es peor.
    try {
      respaldarAuth(AUTH, RESPALDOS, { completo: true })
    } catch (e) {
      escribirConexion('error-respaldo', {
        detalle: 'No se borró la sesión: el respaldo completo falló (' +
          e.message + ')'
      })
      return false
    }
    try {
      fs.rmSync(AUTH, { recursive: true, force: true })
      fs.mkdirSync(AUTH, { recursive: true, mode: 0o700 })
    } catch (_) {
      /* el almacén se recreará al volver a vincular */
    }
    borrarCodigo()
    guardarEstado('sin-sesion')
    return true
  }

  const terminar = async () => {
    if (detenido) return
    detenido = true
    await cerrarSocket()
    try {
      fs.rmSync(DAEMON_PID, { force: true })
    } catch (_) {
      /* el PID es informativo */
    }
    escribirConexion('detenido')
    process.exit(SALIDA_OK)
  }
  process.on('SIGTERM', () => {
    terminar()
  })
  process.on('SIGINT', () => {
    terminar()
  })

  // Vigila la petición de pausa de la CLI cada 400 ms. El estado «pausado»
  // se escribe DESPUÉS de cerrar el socket y soltar la propiedad.
  const reloj = setInterval(async () => {
    if (detenido || pausando) return
    if (pausaSolicitada() && sock) {
      pausando = true
      try {
        await cerrarSocket()
        escribirConexion('pausado')
      } finally {
        pausando = false
      }
    }
  }, 1000)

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
      // Sin socket no hay nada que cerrar, pero se confirma la pausa solo
      // cuando la propiedad está libre.
      soltarPropiedad()
      escribirConexion('pausado')
      await dormir(1500)
      continue
    }

    const ocupado = tomarPropiedad('fondo')
    if (ocupado) {
      escribirConexion('esperando-sesion', { propietario: ocupado.pid })
      await dormir(1500)
      continue
    }

    try {
      const version = await versionCliente()
      const auth = await crearAuthAtomica(AUTH, {
        registrar: (evento) => registrarCripto(CRIPTO, { origen: 'auth', ...evento })
      })
      const actual = crearSocket(auth.state, version)
      sock = actual
      actual.ev.on('creds.update', async () => {
        auth.marcarCredsSucias()
        try {
          await auth.saveCreds()
        } catch (e) {
          registrarCripto(CRIPTO, {
            origen: 'auth',
            tipo: 'credenciales_no_guardadas',
            detalle: e.message
          })
        }
      })
      actual.ev.on('messages.upsert', (evento) => {
        if (evento?.type !== 'notify' || !Array.isArray(evento.messages)) return
        const previo = estadoConexion() || {}
        escribirConexion('conectado', {
          usuario: actual.user?.id || previo.usuario || c.id,
          mensajes: Number(previo.mensajes || 0) + evento.messages.length,
          ultimoMensaje: Date.now(),
          ultimoDescifrado: Date.now()
        })
      })
      actual.ev.on('messages.update', (actualizaciones) => {
        if (!Array.isArray(actualizaciones)) return
        const previo = estadoConexion() || {}
        escribirConexion(previo.estado || 'conectado', {
          ultimoAcuse: Date.now()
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

      await cerrarSocket()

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
      if (intento > 30) {
        // Tope: 30 reconexiones seguidas sin abrir; se sale con
        // error y el servicio de Android decide (backoff/ERROR).
        escribirConexion('reconectando', {
          error: 'demasiadas reconexiones seguidas',
          reintento: intento
        })
        clearInterval(reloj)
        clearInterval(latido)
        return SALIDA_RED
      }
      // Backoff exponencial con jitter (±25 %) y tope de 60 s.
      const base = Math.min(60000, 1000 * 2 ** Math.min(intento, 6))
      const espera = Math.round(base * (0.75 + Math.random() * 0.5))
      escribirConexion('reconectando', {
        reintento: intento,
        esperaS: Math.round(espera / 1000)
      })
      await dormir(espera)
    } catch (e) {
      await cerrarSocket()
      intento += 1
      if (intento > 30) {
        // Tope: 30 reconexiones seguidas sin abrir; se sale con
        // error y el servicio de Android decide (backoff/ERROR).
        escribirConexion('reconectando', {
          error: 'demasiadas reconexiones seguidas',
          reintento: intento
        })
        clearInterval(reloj)
        clearInterval(latido)
        return SALIDA_RED
      }
      // Backoff exponencial con jitter (±25 %) y tope de 60 s.
      const base = Math.min(60000, 1000 * 2 ** Math.min(intento, 6))
      const espera = Math.round(base * (0.75 + Math.random() * 0.5))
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

// ---------------------------------------------------------------------------
// Auditoría de estados y respaldo de credenciales
// ---------------------------------------------------------------------------

function indicador(estado, detalle, evidencia) {
  return { estado, detalle, evidencia: evidencia || null, hora: new Date().toISOString() }
}

function mb(bytes) {
  return `${(Number(bytes || 0) / 1048576).toFixed(1)} MB`
}

/** Lista procesos vivos del motor (no inventa: si /proc no se puede leer, lo dice). */
function procesosWhatsApp() {
  const encontrados = []
  let inaccesible = false
  let entradas = []
  try {
    entradas = fs.readdirSync('/proc')
  } catch (_) {
    inaccesible = true
  }
  for (const nombre of entradas) {
    if (!/^\d+$/.test(nombre)) continue
    const linea = cmdlineDe(nombre)
    if (!linea.includes('whatsapp.mjs')) continue
    if (!HOME_EQUIVALENTES.some((ruta) => linea.includes(ruta))) continue
    encontrados.push({
      pid: Number(nombre),
      rol: /whatsapp\.mjs\s+fondo/.test(linea) ? 'fondo' : 'cli',
      cmdline: linea
    })
  }
  return { procesos: encontrados, inaccesible }
}

function construirAuditoria() {
  const c = credenciales()
  const auth = auditarCredenciales(AUTH)
  const reconciliacion = reconciliarConexion()
  const conexion = reconciliacion.conexion
  const pid = pidFondo()
  const deseado = fondoDeseado()
  let dueno = null
  try {
    // Solo lectura: la auditoría nunca retira la propiedad de otro proceso.
    dueno = leerPropietario({ limpiar: false })
  } catch (_) {
    dueno = null
  }
  const cripto = leerCripto(CRIPTO, { dias: 30 })
  // Un Bad MAC es «activo» solo si ocurrió en los últimos 10 minutos; los
  // históricos no deben ocultar que el descifrado actual funciona, ni
  // presentarse como resueltos: se informan aparte con su hora exacta.
  const horaBadMac = Date.parse(cripto.ultimoBadMac?.hora || '')
  const badMacReciente = cripto.badMac > 0 && Number.isFinite(horaBadMac) &&
    (Date.now() - horaBadMac) <= 10 * 60 * 1000
  const arranqueFondo = Number(conexion?.actualizado || 0)
  const badMacDesdeArranque = cripto.badMac > 0 && Number.isFinite(horaBadMac) &&
    arranqueFondo > 0 && horaBadMac >= arranqueFondo
  const horaBadMacTexto = cripto.ultimoBadMac?.hora || 'sin hora'
  const registros = analizarRegistros(WA)
  const operaciones = leerOperaciones()
  const versiones = versionesMotor()
  const procesos = procesosWhatsApp()

  const latido = Number(conexion?.latido || conexion?.tiempo || 0)
  const edadLatido = latido > 0 ? Math.max(0, Math.round((Date.now() - latido) / 1000)) : null
  const mensajesRecibidos = Number(conexion?.mensajes || 0)
  const socketConectado =
    Boolean(pid) && conexion?.estado === 'conectado' &&
    edadLatido !== null && edadLatido < 60

  const badMacTotal = registros.badMac + cripto.badMac
  const contadorTotal = registros.contadorRepetido + (cripto.porTipo.contador_repetido || 0)
  const fallosTotal = registros.descifradoFallido + (cripto.porTipo.descifrado_fallido || 0)

  const conIdentificador = operaciones.filter(
    (op) => op.stickerMessageId || op.audioMessageId || op.messageId
  )
  const entregadas = conIdentificador.filter(
    (op) => Number(op.estadoCodigo || 0) >= 3
  )
  const entregadasSinCodigo = conIdentificador.filter(
    (op) => !Number(op.estadoCodigo || 0) && op.estadoOperacion === 'entregado'
  )
  const leidas = conIdentificador.filter(
    (op) => Number(op.estadoCodigo || 0) >= 4 || op.lectura === 'confirmada'
  )
  // Estricto: solo un acuse ≥ 2 confirma que el servidor aceptó el mensaje.
  // Tener un identificador local no cuenta como aceptación.
  const aceptadas = conIdentificador.filter(
    (op) => Number(op.estadoCodigo || 0) >= 2 && Number(op.estadoCodigo || 0) < 3
  )
  const sinAcuse = conIdentificador.filter((op) => Number(op.estadoCodigo || 0) < 2)
  const errores = conIdentificador.filter((op) => op.estadoOperacion === 'error')
  const pendientesAcuse = conIdentificador.filter(
    (op) => !['entregado', 'leido', 'error'].includes(op.estadoOperacion)
  )
  // Reconciliación de pendientes (amarillos eternos): una operación sin
  // acuse de hace días ya no es una advertencia actual — el acuse, si
  // llega, se registrará igual, pero mientras tanto es historia, no un
  // fallo vigente. Solo los pendientes recientes (72 h) cuentan como
  // advertencia; los antiguos se informan como caducados sin acuse, sin
  // declararlos entregados. Sin fecha legible se trata como reciente:
  // ante la duda no se esconde nada.
  const LIMITE_PENDIENTE_MS = 72 * 60 * 60 * 1000
  const edadOperacion = (op) => {
    const fecha = Date.parse(op.fecha || '')
    return Number.isFinite(fecha) ? Date.now() - fecha : null
  }
  const pendientesRecientes = pendientesAcuse.filter((op) => {
    const edad = edadOperacion(op)
    return edad === null || edad <= LIMITE_PENDIENTE_MS
  })
  const pendientesCaducadas = pendientesAcuse.filter((op) => {
    const edad = edadOperacion(op)
    return edad !== null && edad > LIMITE_PENDIENTE_MS
  })

  const indicadores = {}

  if (pid && conexion?.estado === 'conectado' && edadLatido !== null && edadLatido < 60) {
    indicadores.SOCKET_CONECTADO = indicador(
      'CORRECTO',
      `Servicio de fondo activo (pid ${pid}) con conexión abierta.`,
      `conexion.json: estado=${conexion.estado}, latido hace ${edadLatido} s, mensajes=${mensajesRecibidos}`
    )
  } else if (pid) {
    indicadores.SOCKET_CONECTADO = indicador(
      'ADVERTENCIA',
      `El proceso de fondo sigue vivo (pid ${pid}) pero el estado es «${conexion?.estado || 'desconocido'}».`,
      edadLatido === null ? 'sin latido registrado' : `último latido hace ${edadLatido} s`
    )
  } else if (deseado === true) {
    // El usuario lo dejó activado y el proceso no existe: eso sí es un
    // fallo actual (la recuperación debe relanzarlo), no historia.
    indicadores.SOCKET_CONECTADO = indicador(
      'ADVERTENCIA',
      'El segundo plano está activado por el usuario pero el proceso de ' +
      'fondo no existe ahora. La app debe recuperarlo; si no lo hace, ' +
      'reactívalo desde el panel WHATSAPP.',
      reconciliacion.reconciliado
        ? `estado obsoleto reconciliado a «detenido» · último latido hace ${reconciliacion.edadLatido} s`
        : `conexion.json: estado=${conexion?.estado || 'desconocido'}`
    )
  } else {
    indicadores.SOCKET_CONECTADO = indicador(
      'PENDIENTE',
      'El servicio de fondo está detenido; no hay socket que verificar.',
      reconciliacion.reconciliado
        ? 'conexion.json decía «conectado» sin proceso: reconciliado a ' +
          `«detenido» (último latido hace ${reconciliacion.edadLatido} s)`
        : 'conexion.json sin conexión activa'
    )
  }

  indicadores.SESIÓN_VINCULADA = c.vinculado
    ? indicador('CORRECTO', `Sesión registrada como ${c.nombre || 'sin nombre'}.`, c.id)
    : indicador(
      c.incompleta ? 'ADVERTENCIA' : 'ERROR',
      c.incompleta
        ? 'Hay claves de una vinculación incompleta, sin confirmación de WhatsApp.'
        : 'No hay una sesión de WhatsApp vinculada.',
      'creds.json'
    )

  indicadores.CREDENCIALES_PERSISTIDAS = indicador(
    auth.estado,
    auth.estado === 'CORRECTO'
      ? 'Todas las credenciales y claves Signal revisadas son legibles.'
      : `La auditoría encontró ${auth.problemas.length} problema(s).`,
    `${auth.archivos} archivos · ${mb(auth.bytes)} · ` +
    `${auth.categorias.session?.archivos || 0} sesiones · ` +
    `${auth.categorias['sender-key']?.archivos || 0} claves de emisor · ` +
    `${auth.categorias['app-state-sync-key']?.archivos || 0} app-state · ` +
    `${auth.corruptos.length} corruptos · ${auth.vacios.length} vacíos`
  )

  const detalleBadMac = registros.archivos
    .filter((a) => a.badMac > 0)
    .map((a) => `${a.archivo}: ${a.badMac}`)
    .join(' · ') || 'sin eventos en registros del motor'

  if (badMacReciente) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'ERROR',
      `Hay ${cripto.badMac} evento(s) «Bad MAC» con hora registrados en cripto.log y el ` +
      'último ocurrió en los últimos 10 minutos. El origen es el verificador MAC de ' +
      'libsignal al descifrar con una sesión desincronizada.',
      `último evento: ${horaBadMacTexto} · origen ${cripto.ultimoBadMac?.origen || '?'} · ` +
      `${cripto.porTipo.contador_repetido || 0} contadores repetidos con hora`
    )
  } else if (badMacDesdeArranque) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'ADVERTENCIA',
      `Hay ${cripto.badMac} evento(s) «Bad MAC» con hora; el último (${horaBadMacTexto}) ` +
      'es posterior al arranque del fondo actual pero no de los últimos 10 minutos. ' +
      'No se declara resuelto: hay que seguir recibiendo mensajes y volver a auditar.',
      `arranque del fondo: ${new Date(arranqueFondo).toISOString()} · ` +
      `${cripto.porTipo.contador_repetido || 0} contadores repetidos con hora`
    )
  } else if (mensajesRecibidos > 0 && socketConectado) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'CORRECTO',
      `El fondo descifró ${mensajesRecibidos} mensaje(s) desde el último arranque sin ` +
      'generar ningún Bad MAC nuevo. Los eventos anteriores son históricos.',
      cripto.badMac > 0
        ? `${cripto.badMac} con hora, anteriores al arranque (último ${horaBadMacTexto}); ` +
          `0 en los últimos 10 min · ${detalleBadMac}`
        : `${detalleBadMac} son históricos (sin hora); cripto.log: 0 eventos desde que se activó`
    )
  } else if (mensajesRecibidos > 0 && deseado === true && !pid) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'ADVERTENCIA',
      `El último arranque del fondo descifró ${mensajesRecibidos} mensaje(s) sin Bad MAC ` +
      'con hora, pero el fondo debería estar activo y no lo está: el ' +
      'descifrado actual no puede confirmarse hasta que se recupere.',
      `${detalleBadMac} · cripto.log: 0 con hora · conexion.json: estado=` +
      `${conexion?.estado || 'desconocido'}`
    )
  } else if (mensajesRecibidos > 0) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'PENDIENTE',
      `El último arranque del fondo descifró ${mensajesRecibidos} mensaje(s) sin Bad MAC ` +
      'con hora. El fondo está detenido, así que no hay descifrado actual ' +
      'que verificar; al activarlo se comprobará con mensajes nuevos.',
      `${detalleBadMac} · cripto.log: 0 con hora · conexion.json: estado=` +
      `${conexion?.estado || 'desconocido'}`
    )
  } else if (cripto.badMac > 0) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'ADVERTENCIA',
      `${cripto.badMac} evento(s) «Bad MAC» con hora son anteriores al arranque actual ` +
      '(último ' + horaBadMacTexto + ') y no hay mensajes nuevos que demuestren el ' +
      'descifrado. No se declaran resueltos.',
      `0 en los últimos 10 min · ${detalleBadMac} · ` +
      `${cripto.porTipo.contador_repetido || 0} contadores repetidos con hora`
    )
  } else if (badMacTotal > 0) {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'ADVERTENCIA',
      `Los registros heredados conservan ${badMacTotal} «Bad MAC», pero cripto.log (con hora) ` +
      'no registró ninguno desde que se activó. Son históricos; no se declaran resueltos.',
      `${detalleBadMac} · ${cripto.badMac} con hora · ${contadorTotal} contadores repetidos`
    )
  } else {
    indicadores.DESCIFRADO_FUNCIONAL = indicador(
      'PENDIENTE',
      'No hay mensajes recibidos ni errores registrados: no se puede demostrar el descifrado.',
      'conexion.json: mensajes=0'
    )
  }

  if (entregadas.length > 0 && pendientesRecientes.length === 0) {
    indicadores.RECIBOS_FUNCIONALES = indicador(
      'CORRECTO',
      `${entregadas.length} operación(es) tienen código de entrega ≥ 3 y no quedan ` +
      'envíos recientes sin acuse.' +
      (pendientesCaducadas.length > 0
        ? ` ${pendientesCaducadas.length} operación(es) antiguas (>72 h) quedaron sin ` +
          'acuse: se conservan como historia, no se declaran entregadas.'
        : ''),
      `${leidas.length} con lectura · ${conIdentificador.length} con identificador · ` +
      `${pendientesCaducadas.length} caducadas sin acuse`
    )
  } else if (entregadas.length > 0) {
    indicadores.RECIBOS_FUNCIONALES = indicador(
      'ADVERTENCIA',
      `Los recibos funcionaron en ${entregadas.length} envío(s) anteriores, pero ` +
      `${pendientesRecientes.length} operación(es) recientes siguen sin acuse. 0/N no es entrega.`,
      `${leidas.length} con lectura · ${conIdentificador.length} con identificador · ` +
      `${entregadasSinCodigo.length} entregadas solo por registro anterior · ` +
      `${pendientesCaducadas.length} caducadas sin acuse`
    )
  } else if (aceptadas.length > 0) {
    indicadores.RECIBOS_FUNCIONALES = indicador(
      'ADVERTENCIA',
      `${aceptadas.length} operación(es) fueron aceptadas por el servidor, pero ninguna tiene acuse de entrega.`,
      'Los códigos 0 no cuentan como entrega; se necesita un receptor que confirme.'
    )
  } else {
    indicadores.RECIBOS_FUNCIONALES = indicador(
      'PENDIENTE',
      'No hay operaciones con identificador para comprobar acuses.',
      'operaciones.jsonl'
    )
  }

  const conAcuse = aceptadas.length + entregadas.length
  indicadores.ENVÍO_CONFIRMADO = conAcuse > 0
    ? indicador(
      'CORRECTO',
      `${conAcuse} envío(s) tienen acuse del servidor (código ≥ 2).`,
      `${conIdentificador.length} con identificador · ${sinAcuse.length} solo con ` +
      'identificador local, sin acuse. Un identificador no equivale a aceptación.'
    )
    : errores.length > 0
      ? indicador(
        'ERROR',
        `${errores.length} operación(es) terminaron en error de envío.`,
        errores[0]?.error || 'operaciones.jsonl'
      )
      : sinAcuse.length > 0
        ? indicador(
          'ADVERTENCIA',
          `${sinAcuse.length} envío(s) tienen identificador local, pero ninguno ` +
          'tiene acuse del servidor. No se declaran confirmados.',
          'Los códigos 0/1 no confirman aceptación; se necesita un acuse ≥ 2.'
        )
        : indicador('PENDIENTE', 'No hay envíos registrados para verificar.', 'operaciones.jsonl')

  if (entregadas.length > 0 && pendientesRecientes.length === 0) {
    indicadores.RECEPCIÓN_CONFIRMADA = indicador(
      'CORRECTO',
      `${entregadas.length} mensaje(s) de envíos anteriores llegaron al dispositivo del receptor (acuse ≥ 3).` +
      (pendientesCaducadas.length > 0
        ? ` ${pendientesCaducadas.length} operación(es) antiguas no tuvieron acuse y ` +
          'no se declaran recibidas.'
        : ''),
      'La entrega no demuestra que el audio se haya reproducido.'
    )
  } else if (entregadas.length > 0) {
    indicadores.RECEPCIÓN_CONFIRMADA = indicador(
      'ADVERTENCIA',
      `Hubo ${entregadas.length} entrega(s) en envíos anteriores, pero ` +
      `${pendientesRecientes.length} operación(es) recientes no tienen acuse de recepción.`,
      'La entrega no demuestra que el audio se haya reproducido; ' +
      'las operaciones recientes sin acuse siguen PENDIENTE_DE_RECIBO.'
    )
  } else {
    indicadores.RECEPCIÓN_CONFIRMADA = indicador(
      'BLOQUEADO_EXTERNAMENTE',
      'Ningún acuse de entrega: hace falta un segundo dispositivo con WhatsApp autorizado.',
      `${pendientesAcuse.length} operación(es) esperando acuse. 0/N no es éxito.`
    )
  }

  indicadores.REPRODUCCION_VERIFICADA = indicador(
    'NO_VERIFICABLE',
    'La reproducción del audio solo puede confirmarla el dispositivo receptor.',
    'No existe evidencia de reproducción en un segundo equipo; no se declara.'
  )

  const problemas = [...auth.problemas]
  if (badMacTotal > 0) {
    const badMacActivo = badMacReciente || badMacDesdeArranque
    problemas.push({
      gravedad: badMacActivo ? 'ERROR' : 'ADVERTENCIA',
      codigo: badMacActivo ? 'BAD_MAC_ACTIVO' : 'BAD_MAC_HISTORICO',
      detalle: badMacActivo
        ? `${cripto.badMac} eventos con hora en cripto.log; último ${horaBadMacTexto}.`
        : `${badMacTotal} eventos; ${cripto.badMac} con hora, último ${horaBadMacTexto}, ` +
          'anteriores al arranque actual; 0 en los últimos 10 min.'
    })
  }
  if (dueno && !dueno.propio && dueno.rol !== 'fondo') {
    problemas.push({
      gravedad: 'ADVERTENCIA',
      codigo: 'SESION_EN_USO',
      detalle: `${dueno.rol || 'proceso'} pid ${dueno.pid} mantiene el socket.`
    })
  }
  if (procesos.procesos.filter((p) => p.rol === 'fondo').length > 1) {
    problemas.push({
      gravedad: 'ERROR',
      codigo: 'DOS_FONDOS',
      detalle: 'Hay más de un servicio de fondo vivo con el mismo almacén.'
    })
  }

  const recomendaciones = []
  if (auth.corruptos.length > 0 || auth.vacios.length > 0) {
    recomendaciones.push(
      'Ejecuta «sticker whatsapp respaldo» antes de tocar nada. Los archivos ilegibles ' +
      'se conservan en whatsapp/corruptos; no borres credenciales.'
    )
  }
  if (badMacTotal > 0) {
    recomendaciones.push(
      badMacReciente || badMacDesdeArranque
        ? 'Hay Bad MAC activo: deja un solo socket (fondo o CLI), ejecuta «respaldo» y ' +
          'vuelve a auditar tras recibir un mensaje. No borres credenciales como primer paso.'
        : 'Los Bad MAC son históricos (anteriores al arranque actual). Para confirmar que no ' +
          'se reproducen, deja el fondo conectado sin abrir otra CLI, recibe un mensaje y ' +
          'vuelve a auditar: debe seguir en 0 durante los últimos 10 minutos.'
    )
  }
  if (entregadas.length === 0) {
    recomendaciones.push(
      'La recepción y la reproducción requieren un segundo dispositivo autorizado; ' +
      'mientras no exista, quedan NO_VERIFICABLE / BLOQUEADO_EXTERNAMENTE.'
    )
  }
  if (auth.categorias['app-state-sync-key']?.archivos === 0) {
    recomendaciones.push(
      'No hay app-state-sync-key: acepta la sincronización desde el teléfono o vuelve a vincular ' +
      'con autorización si los recibos de sincronización fallan.'
    )
  }

  return {
    ok: true,
    ahora: new Date().toISOString(),
    versiones: {
      baileys: versiones.baileys,
      whatsappWeb: versiones.whatsappWeb,
      node: process.version
    },
    indicadores,
    credenciales: auth,
    cripto: {
      registro: cripto,
      registros: registros,
      badMac: badMacTotal,
      contadorRepetido: contadorTotal,
      descifradoFallido: fallosTotal
    },
    sesion: {
      vinculada: c.vinculado,
      jid: c.id || null,
      incompleta: Boolean(c.incompleta),
      conexion,
      pidFondo: pid,
      latidoHaceSegundos: edadLatido,
      conexionReconciliada: reconciliacion.reconciliado,
      fondoDeseado: deseado,
      propietarioSocket: dueno,
      procesos: procesos
    },
    operaciones: {
      total: operaciones.length,
      conIdentificador: conIdentificador.length,
      aceptadas: aceptadas.length,
      sinAcuse: sinAcuse.length,
      entregadas: entregadas.length,
      entregadasSinCodigo: entregadasSinCodigo.length,
      leidas: leidas.length,
      errores: errores.length,
      pendientesDeAcuse: pendientesRecientes.length,
      pendientesCaducadasSinAcuse: pendientesCaducadas.length,
      detallePendientes: pendientesAcuse.slice(-20).map((op) => ({
        operacionId: op.operacionId,
        jid: op.jid,
        messageIds: [op.stickerMessageId, op.audioMessageId, op.messageId].filter(Boolean),
        fase: op.fase || faseOperacion(op.estadoOperacion),
        estadoCodigo: Number(op.estadoCodigo || 0),
        entrega: op.entrega || 'pendiente',
        lectura: op.lectura || 'pendiente',
        reproduccion: op.reproduccion || 'pendiente_verificacion'
      }))
    },
    problemas,
    recomendaciones
  }
}

function formatearAuditoria(informe) {
  const lineas = []
  lineas.push('AUDITORÍA DE WHATSAPP')
  lineas.push('──────────────────────')
  for (const [nombre, valor] of Object.entries(informe.indicadores)) {
    lineas.push(`${nombre}: ${valor.estado}`)
    lineas.push(`  ${valor.detalle}`)
    if (valor.evidencia) lineas.push(`  Evidencia: ${valor.evidencia}`)
  }
  lineas.push('')
  lineas.push('CREDENCIALES')
  lineas.push(
    `  ${informe.credenciales.archivos} archivos · ${mb(informe.credenciales.bytes)} · ` +
    `estado ${informe.credenciales.estado}`
  )
  if (informe.credenciales.credenciales) {
    const d = informe.credenciales.credenciales
    lineas.push(
      `  registrado=${d.registrado} · jid=${d.jid || '—'} · ` +
      `noiseKey=${d.noiseKey.privada}B · signedPreKey=${d.signedPreKey.firma}B`
    )
  }
  for (const problema of informe.problemas) {
    lineas.push(`  [${problema.gravedad}] ${problema.codigo}: ${problema.detalle}`)
  }
  lineas.push('')
  lineas.push('CRIPTO')
  lineas.push(
    `  Bad MAC: ${informe.cripto.badMac} · contadores repetidos: ` +
    `${informe.cripto.contadorRepetido} · descifrados fallidos: ${informe.cripto.descifradoFallido}`
  )
  for (const archivo of informe.cripto.registros.archivos) {
    if (archivo.badMac || archivo.contadorRepetido || archivo.descifradoFallido) {
      lineas.push(
        `  ${archivo.archivo}: ${archivo.badMac} Bad MAC, ` +
        `${archivo.contadorRepetido} contadores, ${archivo.descifradoFallido} fallos`
      )
    }
  }
  lineas.push('')
  lineas.push('OPERACIONES')
  const o = informe.operaciones
  lineas.push(
    `  ${o.total} registradas · ${o.conIdentificador} con ID · ${o.aceptadas} aceptadas · ` +
    `${o.entregadas} entregadas · ${o.leidas} leídas · ${o.errores} con error`
  )
  if (o.detallePendientes.length > 0) {
    lineas.push('  Pendientes de acuse:')
    for (const op of o.detallePendientes) {
      lineas.push(
        `    ${op.operacionId} · ${op.messageIds.join(' / ') || 'sin ID'} · ` +
        `código ${op.estadoCodigo} · ${op.fase}`
      )
    }
  }
  lineas.push('')
  lineas.push('RECOMENDACIONES')
  for (const r of informe.recomendaciones) lineas.push(`  · ${r}`)
  return lineas.join('\n') + '\n'
}

function auditar() {
  const informe = construirAuditoria()
  process.stdout.write(formatearAuditoria(informe))
  escribirResultado(informe)
  if (bandera('--json')) process.stdout.write(JSON.stringify(informe) + '\n')
  return SALIDA_OK
}

function respaldo() {
  const auth = auditarCredenciales(AUTH)
  const informe = respaldarAuth(AUTH, RESPALDOS, { completo: bandera('--completo') })
  const datos = {
    ok: true,
    ...informe,
    auditoria: auth.estado,
    problemas: auth.problemas
  }
  process.stdout.write('RESPALDO DE CREDENCIALES\n')
  process.stdout.write('────────────────────────\n')
  process.stdout.write(`Destino:  ${informe.destino}\n`)
  process.stdout.write(`Archivos: ${informe.archivos}\n`)
  process.stdout.write(`Tamaño:   ${mb(informe.bytes)}\n`)
  process.stdout.write(`Alcance:  ${informe.completo ? 'completo' : 'creds + sesiones + claves'}\n`)
  process.stdout.write(`Estado:   ${auth.estado}\n`)
  escribirResultado(datos)
  if (bandera('--json')) process.stdout.write(JSON.stringify(datos) + '\n')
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
  'enviar-lote': enviarLote,
  'enviar-seleccion': enviarSeleccion,
  recibos,
  auditar,
  respaldo
}

const ejecutar = comandos[comando]
if (!ejecutar) {
  error(`El comando de WhatsApp no existe: ${comando || '(vacío)'}`)
  process.stdout.write(
    '       Comandos: estado, perfil, validar, paises, limpiar, iniciar, cerrar,\n' +
    '       fondo, grupos, destinos, enviar, enviar-audio, enviar-lote, recibos,\n' +
    '       auditar, respaldo.\n'
  )
  process.exit(SALIDA_USO)
}

try {
  const codigo = await ejecutar()
  // Cierre ordenado: los creds.update pendientes llegan al disco antes de salir.
  await cerrarSockets()
  desbloquear()
  reanudarFondo()
  process.exit(codigo ?? SALIDA_OK)
} catch (e) {
  registrarCripto(CRIPTO, {
    origen: 'proceso',
    tipo: 'error_de_operacion',
    detalle: e && e.message ? e.message : String(e)
  })
  escribirResultado({ ok: false, error: e && e.message ? e.message : String(e) })
  error(e && e.message ? e.message : String(e))
  try {
    await cerrarSockets()
  } catch (_) {
    // Se cierra lo que haya.
  }
  desbloquear()
  reanudarFondo()
  process.exit(SALIDA_OPERACION)
}