// ============================================================================
// Persistencia atómica y auditoría de las credenciales de WhatsApp.
// ----------------------------------------------------------------------------
// Baileys 7.0.0 usa `useMultiFileAuthState`, que escribe cada archivo con
// `writeFile` sin renombrar ni sincronizar. Si el proceso muere a mitad de una
// escritura, el JSON queda truncado y Baileys lo lee como `null`: la sesión
// Signal desaparece y los mensajes siguientes fallan con «Bad MAC».
//
// Este módulo conserva el mismo formato de archivos (compatible con
// `useMultiFileAuthState`) pero:
//   · escribe a un temporal, hace fsync y renombra (nunca deja un archivo a
//     medias);
//   · serializa las escrituras entre procesos con un candado con caducidad;
//   · cuando encuentra un archivo ilegible lo mueve a `corruptos/` en vez de
//     borrarlo o devolver `null` en silencio;
//   · puede auditar el almacén sin modificarlo y hacer copias de seguridad.
// ============================================================================

import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { Writable } from 'node:stream'
import pino from 'pino'
import { initAuthCreds, BufferJSON, proto } from '@whiskeysockets/baileys'

const CANDADO = '.escritura.lock'
const ESPERA_CANDADO_MS = 15000
const CADUCIDAD_CANDADO_MS = 20000

function dormirSync(ms) {
  try {
    Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms)
  } catch (_) {
    // Sin SharedArrayBuffer solo se cede el turno.
  }
}

function fixFileName(file) {
  return file?.replace(/\//g, '__')?.replace(/:/g, '-')
}

function sha256(texto) {
  return crypto.createHash('sha256').update(texto).digest('hex')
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

/**
 * Candado entre procesos para el directorio de credenciales.
 * No protege contra otro usuario del sistema (no hace falta: ambos procesos
 * son la misma app); evita que el servicio de fondo y la CLI escriban a la vez.
 */
function tomarCandado(folder) {
  fs.mkdirSync(folder, { recursive: true, mode: 0o700 })
  const ruta = path.join(folder, CANDADO)
  const inicio = Date.now()
  for (;;) {
    try {
      const fd = fs.openSync(ruta, 'wx', 0o600)
      try {
        fs.writeFileSync(fd, JSON.stringify({ pid: process.pid, tiempo: Date.now() }))
      } finally {
        fs.closeSync(fd)
      }
      return ruta
    } catch (e) {
      if (e.code !== 'EEXIST') throw e
      let dueno = null
      try {
        dueno = JSON.parse(fs.readFileSync(ruta, 'utf8'))
      } catch (_) {
        // Candado ilegible: se considera caducado.
      }
      const edad = Date.now() - Number(dueno?.tiempo || 0)
      const activo = dueno && pidVivo(dueno.pid)
      if (!activo || !Number.isFinite(edad) || edad > CADUCIDAD_CANDADO_MS) {
        try {
          fs.unlinkSync(ruta)
        } catch (_) {
          // Otro proceso lo liberó primero.
        }
        continue
      }
      if (Date.now() - inicio > ESPERA_CANDADO_MS) {
        throw new Error(
          `otra instancia (pid ${dueno?.pid || '?'}) mantiene el candado de credenciales`
        )
      }
      dormirSync(25 + Math.floor(Math.random() * 50))
    }
  }
}

function soltarCandado(ruta) {
  try {
    const datos = JSON.parse(fs.readFileSync(ruta, 'utf8'))
    if (Number(datos.pid) === process.pid) fs.unlinkSync(ruta)
  } catch (_) {
    // Ya no existe o pertenece a otro proceso.
  }
}

/**
 * Escritura duradera: temporal en el mismo directorio + fsync + rename.
 * Un lector ve el archivo anterior completo o el nuevo completo.
 */
function escribirAtomico(ruta, texto) {
  const temporal = `${ruta}.tmp-${process.pid}-${crypto.randomBytes(4).toString('hex')}`
  let fd = null
  try {
    fd = fs.openSync(temporal, 'w', 0o600)
    fs.writeFileSync(fd, texto)
    fs.fsyncSync(fd)
  } finally {
    if (fd !== null) {
      try {
        fs.closeSync(fd)
      } catch (_) {
        // Nada que cerrar.
      }
    }
  }
  try {
    fs.renameSync(temporal, ruta)
  } catch (e) {
    try {
      fs.unlinkSync(temporal)
    } catch (_) {
      // El temporal se limpia en la próxima auditoría.
    }
    throw e
  }
  // fsync del directorio: el rename debe sobrevivir a un corte de energía.
  try {
    const dirFd = fs.openSync(path.dirname(ruta), 'r')
    try {
      fs.fsyncSync(dirFd)
    } finally {
      fs.closeSync(dirFd)
    }
  } catch (_) {
    // Android puede no permitir abrir el directorio; el rename ya ocurrió.
  }
}

function apartarCorrupto(folder, archivo, motivo, registrar) {
  const destinoDir = path.join(folder, '..', 'corruptos')
  const nombre = `${fixFileName(archivo)}.${Date.now()}.corrupto`
  let movido = false
  try {
    fs.mkdirSync(destinoDir, { recursive: true, mode: 0o700 })
    fs.renameSync(path.join(folder, fixFileName(archivo)), path.join(destinoDir, nombre))
    movido = true
  } catch (_) {
    // Si no se puede mover se deja intacto; nunca se borra.
  }
  if (typeof registrar === 'function') {
    registrar({
      tipo: 'credencial_corrupta',
      archivo: fixFileName(archivo),
      detalle: motivo,
      preservado: movido
    })
  }
  return movido
}

/**
 * Reemplazo compatible de `useMultiFileAuthState` con escrituras atómicas.
 * Devuelve la misma forma `{ state: { creds, keys }, saveCreds }`.
 */
export async function crearAuthAtomica(folder, opciones = {}) {
  const registrar = opciones.registrar
  fs.mkdirSync(folder, { recursive: true, mode: 0o700 })

  const leer = (archivo) => {
    const ruta = path.join(folder, fixFileName(archivo))
    let texto
    try {
      texto = fs.readFileSync(ruta, 'utf8')
    } catch (_) {
      return null
    }
    if (texto.trim() === '') {
      apartarCorrupto(folder, archivo, 'archivo vacío', registrar)
      return null
    }
    try {
      return JSON.parse(texto, BufferJSON.reviver)
    } catch (e) {
      apartarCorrupto(folder, archivo, `JSON inválido: ${e.message}`, registrar)
      return null
    }
  }

  const escribir = (archivo, valor) => {
    const ruta = path.join(folder, fixFileName(archivo))
    escribirAtomico(ruta, JSON.stringify(valor, BufferJSON.replacer))
  }

  const borrar = (archivo) => {
    try {
      fs.unlinkSync(path.join(folder, fixFileName(archivo)))
    } catch (_) {
      // Ya no existe.
    }
  }

  // Las lecturas no necesitan candado: los archivos se reemplazan con rename.
  const creds = leer('creds.json') || initAuthCreds()
  let credsSucias = false

  const guardarCreds = () => {
    const ruta = tomarCandado(folder)
    try {
      escribir('creds.json', creds)
    } finally {
      soltarCandado(ruta)
    }
    credsSucias = false
  }

  const state = {
    creds,
    keys: {
      get: async (type, ids) => {
        const datos = {}
        for (const id of ids) {
          let valor = leer(`${type}-${id}.json`)
          if (type === 'app-state-sync-key' && valor) {
            valor = proto.Message.AppStateSyncKeyData.fromObject(valor)
          }
          datos[id] = valor
        }
        return datos
      },
      set: async (datos) => {
        const ruta = tomarCandado(folder)
        try {
          for (const categoria in datos) {
            for (const id in datos[categoria]) {
              const valor = datos[categoria][id]
              const archivo = `${categoria}-${id}.json`
              if (valor) escribir(archivo, valor)
              else borrar(archivo)
            }
          }
          // saveCreds y keys.set pueden llegar a la vez: se conserva el
          // creds.json más reciente dentro del mismo candado.
          if (credsSucias) {
            escribir('creds.json', creds)
            credsSucias = false
          }
        } finally {
          soltarCandado(ruta)
        }
      }
    }
  }

  return {
    state,
    saveCreds: async () => {
      guardarCreds()
    },
    marcarCredsSucias: () => {
      credsSucias = true
    }
  }
}

function listarArchivos(folder) {
  try {
    return fs.readdirSync(folder, { withFileTypes: true })
      .filter((e) => e.isFile())
      .map((e) => e.name)
  } catch (_) {
    return []
  }
}

const CATEGORIAS = [
  ['app-state-sync-key-', 'app-state-sync-key'],
  ['app-state-sync-version-', 'app-state-version'],
  ['sender-key-status', 'sender-key'],
  ['sender-key-memory', 'sender-key'],
  ['sender-key-', 'sender-key'],
  ['device-list', 'device'],
  ['lid-mapping', 'lid'],
  ['pre-key-', 'pre-key'],
  ['identity-key-', 'identity-key'],
  ['tctoken-', 'tctoken'],
  ['session-', 'session']
]

function categoriaDe(nombre) {
  if (nombre === 'creds.json') return 'creds'
  for (const [prefijo, categoria] of CATEGORIAS) {
    if (nombre.startsWith(prefijo)) return categoria
  }
  return 'otros'
}

function longitudClave(valor) {
  if (!valor) return 0
  if (Buffer.isBuffer(valor)) return valor.length
  if (valor.type === 'Buffer') {
    if (Array.isArray(valor.data)) return Buffer.from(valor.data).length
    if (typeof valor.data === 'string') {
      // Baileys escribe los Buffer como base64 dentro de {type,data}.
      return Buffer.from(valor.data, 'base64').length
    }
    return 0
  }
  if (typeof valor === 'string') return Buffer.from(valor, 'base64').length
  return 0
}

/**
 * Auditoría de solo lectura. No cambia credenciales, no borra nada.
 * Devuelve un informe con estados reales y evidencia, sin claves privadas.
 */
export function auditarCredenciales(folder) {
  const informe = {
    ok: true,
    carpeta: folder,
    existe: fs.existsSync(folder),
    archivos: 0,
    bytes: 0,
    categorias: {},
    credenciales: null,
    corruptos: [],
    vacios: [],
    temporales: [],
    faltantes: [],
    estado: 'CORRECTO',
    problemas: []
  }
  if (!informe.existe) {
    informe.estado = 'ERROR'
    informe.faltantes.push('directorio de credenciales')
    informe.problemas.push({
      gravedad: 'ERROR',
      codigo: 'SIN_DIRECTORIO',
      detalle: 'No hay directorio de credenciales; la sesión no puede existir.'
    })
    return informe
  }

  const archivos = listarArchivos(folder)
  informe.archivos = archivos.length
  for (const nombre of archivos) {
    const ruta = path.join(folder, nombre)
    let tamano = 0
    try {
      tamano = fs.statSync(ruta).size
    } catch (_) {
      continue
    }
    informe.bytes += tamano
    const categoria = categoriaDe(nombre)
    if (!informe.categorias[categoria]) {
      informe.categorias[categoria] = { archivos: 0, bytes: 0 }
    }
    informe.categorias[categoria].archivos += 1
    informe.categorias[categoria].bytes += tamano
    // Un temporal de escritura atómica puede quedar a medias o vacío: no es
    // una clave usada por el motor y no debe contarse como credencial vacía.
    const temporal = /\.tmp-\d+-[0-9a-f]+$/.test(nombre)
    if (tamano === 0 && !temporal) informe.vacios.push(nombre)
    if (temporal) informe.temporales.push(nombre)
  }

  // creds.json: el único archivo obligatorio para que la sesión exista.
  let creds = null
  try {
    const texto = fs.readFileSync(path.join(folder, 'creds.json'), 'utf8')
    creds = JSON.parse(texto, BufferJSON.reviver)
  } catch (e) {
    informe.faltantes.push('creds.json legible')
    informe.problemas.push({
      gravedad: 'ERROR',
      codigo: 'CREDS_ILEGIBLE',
      detalle: e.code === 'ENOENT' ? 'creds.json no existe' : `creds.json no es JSON válido: ${e.message}`
    })
  }

  if (creds) {
    const me = creds.me || {}
    const signedPreKey = creds.signedPreKey || {}
    const noise = creds.noiseKey || {}
    const identidad = creds.signedIdentityKey || {}
    informe.credenciales = {
      registrado: creds.registered === true,
      jid: me.id || null,
      nombre: me.name || me.notify || null,
      plataforma: creds.platform || null,
      registrationId: creds.registrationId ?? null,
      noiseKey: {
        privada: longitudClave(noise.private),
        publica: longitudClave(noise.public)
      },
      signedIdentityKey: {
        privada: longitudClave(identidad.private),
        publica: longitudClave(identidad.public)
      },
      signedPreKey: {
        keyId: signedPreKey.keyId ?? null,
        privada: longitudClave(signedPreKey.keyPair?.private),
        publica: longitudClave(signedPreKey.keyPair?.public),
        firma: longitudClave(signedPreKey.signature)
      },
      advSecretKey: Boolean(creds.advSecretKey),
      appStateSyncKeyId: creds.appStateSyncKeyId || null,
      nextPreKeyId: creds.nextPreKeyId ?? null,
      firstUnuploadedPreKeyId: creds.firstUnuploadedPreKeyId ?? null,
      historialProcesado: Array.isArray(creds.processedHistoryMessages)
        ? creds.processedHistoryMessages.length
        : 0
    }

    if (!informe.credenciales.registrado) {
      informe.problemas.push({
        gravedad: 'ERROR',
        codigo: 'NO_REGISTRADO',
        detalle: 'creds.registered no es true: la vinculación no está confirmada.'
      })
    }
    if (!informe.credenciales.jid) {
      informe.problemas.push({
        gravedad: 'ERROR',
        codigo: 'SIN_JID',
        detalle: 'creds.me.id está vacío: el dispositivo no tiene identidad asignada.'
      })
    }
    const claves = [
      ['noiseKey.private', informe.credenciales.noiseKey.privada, 32],
      ['signedIdentityKey.private', informe.credenciales.signedIdentityKey.privada, 32],
      ['signedPreKey.keyPair.private', informe.credenciales.signedPreKey.privada, 32],
      ['signedPreKey.signature', informe.credenciales.signedPreKey.firma, 64]
    ]
    for (const [nombre, largo, esperado] of claves) {
      if (largo !== esperado) {
        informe.problemas.push({
          gravedad: 'ERROR',
          codigo: 'CLAVE_INVALIDA',
          detalle: `${nombre} mide ${largo} bytes; se esperaban ${esperado}.`
        })
      }
    }
    if (!informe.credenciales.advSecretKey) {
      informe.problemas.push({
        gravedad: 'ADVERTENCIA',
        codigo: 'SIN_ADV_SECRET',
        detalle: 'creds.advSecretKey está vacío.'
      })
    }
  }

  // Integridad de las claves Signal: se validan todas las sesiones y claves
  // de emisor (son las que producen «Bad MAC» al corromperse).
  const categoriasCriticas = ['session', 'sender-key', 'app-state-sync-key', 'identity-key']
  for (const nombre of archivos) {
    const categoria = categoriaDe(nombre)
    if (!categoriasCriticas.includes(categoria)) continue
    if (!nombre.endsWith('.json')) continue
    if (/\.tmp-\d+-[0-9a-f]+$/.test(nombre)) continue
    const ruta = path.join(folder, nombre)
    try {
      const texto = fs.readFileSync(ruta, 'utf8')
      if (texto.trim() === '') {
        informe.vacios.push(nombre)
        continue
      }
      JSON.parse(texto)
    } catch (e) {
      informe.corruptos.push({ archivo: nombre, detalle: e.message })
    }
  }

  // Muestreo de los archivos numerosos (no se necesita parsearlos todos).
  for (const [categoria, maximo] of [['pre-key', 50], ['lid', 50], ['device', 50], ['tctoken', 20]]) {
    const muestra = archivos.filter((n) => categoriaDe(n) === categoria).slice(0, maximo)
    for (const nombre of muestra) {
      try {
        JSON.parse(fs.readFileSync(path.join(folder, nombre), 'utf8'))
      } catch (e) {
        informe.corruptos.push({ archivo: nombre, detalle: e.message })
      }
    }
  }

  const sesiones = informe.categorias.session?.archivos || 0
  const emisores = informe.categorias['sender-key']?.archivos || 0
  const appState = informe.categorias['app-state-sync-key']?.archivos || 0
  if (sesiones === 0) {
    informe.problemas.push({
      gravedad: 'ADVERTENCIA',
      codigo: 'SIN_SESIONES_SIGNAL',
      detalle: 'No hay sesiones Signal guardadas; el primer mensaje deberá negociar claves.'
    })
  }
  if (emisores === 0) {
    informe.problemas.push({
      gravedad: 'ADVERTENCIA',
      codigo: 'SIN_CLAVES_EMISOR',
      detalle: 'No hay sender-keys; los grupos se renegociarán al enviar.'
    })
  }
  if (appState === 0) {
    informe.problemas.push({
      gravedad: 'ADVERTENCIA',
      codigo: 'SIN_APP_STATE_KEYS',
      detalle: 'No hay app-state-sync-key; la sincronización de ajustes puede fallar.'
    })
  }
  if (informe.corruptos.length > 0) {
    informe.problemas.push({
      gravedad: 'ERROR',
      codigo: 'ARCHIVOS_CORRUPTOS',
      detalle: `${informe.corruptos.length} archivo(s) de claves no son JSON válido.`
    })
  }
  if (informe.vacios.length > 0) {
    informe.problemas.push({
      gravedad: 'ERROR',
      codigo: 'ARCHIVOS_VACIOS',
      detalle: `${informe.vacios.length} archivo(s) de claves están vacíos.`
    })
  }
  if (informe.temporales.length > 0) {
    informe.problemas.push({
      gravedad: 'ADVERTENCIA',
      codigo: 'TEMPORALES',
      detalle: `${informe.temporales.length} temporal(es) de una escritura interrumpida.`
    })
  }

  const errores = informe.problemas.filter((p) => p.gravedad === 'ERROR').length
  const avisos = informe.problemas.filter((p) => p.gravedad === 'ADVERTENCIA').length
  informe.estado = errores > 0 ? 'ERROR' : avisos > 0 ? 'ADVERTENCIA' : 'CORRECTO'
  informe.ok = errores === 0
  return informe
}

const CATEGORIAS_RESPALDO = [
  'creds.json',
  'session-',
  'sender-key-',
  'app-state-sync-key-',
  'app-state-sync-version-',
  'identity-key-',
  'pre-key-'
]

/**
 * Copia de seguridad verificable. Por defecto guarda lo imprescindible
 * (creds + sesiones + claves de emisor y app-state); `completo: true` copia
 * también device/lid/tctoken. Nunca mueve ni borra el original.
 */
export function respaldarAuth(folder, respaldosDir, opciones = {}) {
  const completo = opciones.completo === true
  const sello = new Date().toISOString().replace(/[:.]/g, '-')
  const destino = path.join(respaldosDir, `auth-${sello}`)
  fs.mkdirSync(destino, { recursive: true, mode: 0o700 })
  const archivos = listarArchivos(folder)
  const incluidos = []
  const manifiesto = []
  for (const nombre of archivos) {
    const incluido = completo
      ? !nombre.endsWith(CANDADO)
      : CATEGORIAS_RESPALDO.some((prefijo) => nombre === prefijo || nombre.startsWith(prefijo))
    if (!incluido) continue
    const origen = path.join(folder, nombre)
    let texto
    try {
      texto = fs.readFileSync(origen)
    } catch (_) {
      continue
    }
    fs.writeFileSync(path.join(destino, nombre), texto, { mode: 0o600 })
    incluidos.push(nombre)
    manifiesto.push({
      archivo: nombre,
      bytes: texto.length,
      sha256: sha256(texto)
    })
  }
  const informe = {
    ok: true,
    destino,
    archivos: incluidos.length,
    bytes: manifiesto.reduce((total, f) => total + f.bytes, 0),
    completo,
    manifiesto
  }
  fs.writeFileSync(
    path.join(destino, 'manifiesto.json'),
    JSON.stringify(informe, null, 2),
    { mode: 0o600 }
  )
  // Se conservan las tres copias más recientes.
  try {
    const copias = fs.readdirSync(respaldosDir)
      .filter((n) => n.startsWith('auth-'))
      .sort()
    while (copias.length > 3) {
      const vieja = copias.shift()
      fs.rmSync(path.join(respaldosDir, vieja), { recursive: true, force: true })
    }
  } catch (_) {
    // La rotación es opcional.
  }
  return informe
}

/** Registro JSONL de errores criptográficos. Rota a los 512 KB. */
export function registrarCripto(archivo, evento) {
  try {
    fs.mkdirSync(path.dirname(archivo), { recursive: true, mode: 0o700 })
    if (fs.existsSync(archivo) && fs.statSync(archivo).size > 512 * 1024) {
      try {
        fs.renameSync(archivo, `${archivo}.1`)
      } catch (_) {
        // Si no se puede rotar se sigue añadiendo.
      }
    }
    const linea = JSON.stringify({
      hora: new Date().toISOString(),
      pid: process.pid,
      ...evento
    })
    fs.appendFileSync(archivo, linea.slice(0, 1500) + '\n', { mode: 0o600 })
  } catch (_) {
    // Un fallo de registro nunca debe tumbar el envío.
  }
}

/** Lee los eventos de cripto.log de los últimos `dias` días. */
export function leerCripto(archivo, opciones = {}) {
  const dias = Number(opciones.dias ?? 7)
  const limite = Number(opciones.limite ?? 40)
  const desde = Date.now() - dias * 86400000
  const resultado = {
    existe: false,
    archivo,
    total: 0,
    porTipo: {},
    eventos: [],
    ultimo: null,
    ultimoBadMac: null,
    badMac: 0
  }
  let lineas = []
  try {
    resultado.existe = true
    lineas = fs.readFileSync(archivo, 'utf8').split('\n')
  } catch (_) {
    return resultado
  }
  for (const linea of lineas) {
    if (!linea.trim()) continue
    let evento
    try {
      evento = JSON.parse(linea)
    } catch (_) {
      continue
    }
    const hora = Date.parse(evento.hora || '')
    if (Number.isFinite(hora) && hora < desde) continue
    resultado.total += 1
    const tipo = evento.tipo || 'desconocido'
    resultado.porTipo[tipo] = (resultado.porTipo[tipo] || 0) + 1
    if (tipo === 'bad_mac') {
      resultado.badMac += 1
      if (!resultado.ultimoBadMac ||
          String(evento.hora) > String(resultado.ultimoBadMac.hora)) {
        resultado.ultimoBadMac = evento
      }
    }
    if (resultado.eventos.length < limite) resultado.eventos.push(evento)
    if (!resultado.ultimo || String(evento.hora) > String(resultado.ultimo.hora)) {
      resultado.ultimo = evento
    }
  }
  return resultado
}

/**
 * Escanea los registros del servicio de fondo buscando errores de Signal.
 * libsignal los imprime por stderr; sin esto quedan invisibles para la app.
 */
export function analizarRegistros(whatsappDir) {
  const informe = {
    archivos: [],
    badMac: 0,
    contadorRepetido: 0,
    descifradoFallido: 0,
    sesionReabierta: 0,
    ultimoArchivo: null,
    lineas: []
  }
  let nombres = []
  try {
    nombres = fs.readdirSync(whatsappDir)
      .filter((n) => n.endsWith('.log'))
      // Solo registros del motor. Los informes de auditoría también contienen
      // la frase «Bad MAC» y no deben contarse como eventos.
      .filter((n) => /^(fondo|segundo_plano|daemon|baileys)([.-]|$)/.test(n))
  } catch (_) {
    return informe
  }
  for (const nombre of nombres) {
    const ruta = path.join(whatsappDir, nombre)
    let texto
    try {
      texto = fs.readFileSync(ruta, 'utf8')
    } catch (_) {
      continue
    }
    let mtime = 0
    try {
      mtime = fs.statSync(ruta).mtimeMs
    } catch (_) {
      // Sin fecha.
    }
    let badMac = 0
    let contador = 0
    let fallos = 0
    let reabierta = 0
    for (const linea of texto.split('\n')) {
      if (/Bad MAC/.test(linea)) {
        badMac += 1
        if (informe.lineas.length < 20) informe.lineas.push({ archivo: nombre, linea: linea.slice(0, 200) })
      }
      if (/MessageCounterError/.test(linea)) contador += 1
      if (/Failed to decrypt message with any known session/.test(linea)) fallos += 1
      if (/Closing open session in favor of incoming prekey bundle/.test(linea)) reabierta += 1
    }
    informe.badMac += badMac
    informe.contadorRepetido += contador
    informe.descifradoFallido += fallos
    informe.sesionReabierta += reabierta
    informe.archivos.push({
      archivo: nombre,
      bytes: texto.length,
      modificado: mtime ? new Date(mtime).toISOString() : null,
      badMac,
      contadorRepetido: contador,
      descifradoFallido: fallos,
      sesionReabierta: reabierta
    })
    if (!informe.ultimoArchivo || mtime > (informe.ultimoArchivo.mtime || 0)) {
      informe.ultimoArchivo = {
        archivo: nombre,
        mtime,
        modificado: mtime ? new Date(mtime).toISOString() : null
      }
    }
  }
  informe.archivos.sort((a, b) => String(a.modificado).localeCompare(String(b.modificado)))
  if (informe.ultimoArchivo) delete informe.ultimoArchivo.mtime
  return informe
}

const PATRON_CRIPTO = /(bad mac|messagecounter|failed to decrypt|decrypt.*message|closing open session|prekey bundle|session error|noise handler|invalid prekey)/i

function clasificar(texto) {
  if (/bad mac/i.test(texto)) return 'bad_mac'
  if (/messagecounter|key used already/i.test(texto)) return 'contador_repetido'
  if (/failed to decrypt/i.test(texto)) return 'descifrado_fallido'
  if (/closing open session|prekey bundle/i.test(texto)) return 'sesion_renegociada'
  if (/noise|prekey/i.test(texto)) return 'negociacion'
  return 'cripto'
}

/** Logger de Baileys que guarda solo avisos relevantes, sin claves. */
export function crearLoggerBaileys(archivo, opciones = {}) {
  const nivel = opciones.nivel || process.env.STICKER_WA_LOG || 'warn'
  const destino = new Writable({
    write(fragmento, _codificacion, siguiente) {
      try {
        const datos = JSON.parse(String(fragmento))
        const mensaje = String(datos.msg || datos.message || '')
        if (!PATRON_CRIPTO.test(mensaje)) return siguiente()
        registrarCripto(archivo, {
          origen: 'baileys',
          tipo: clasificar(mensaje),
          nivel: datos.level,
          mensaje: mensaje.slice(0, 200),
          error: datos.err?.message || datos.error?.message || null,
          msgId: datos.msgId || datos.key?.id || null,
          jid: datos.fromJid || datos.jid || null
        })
      } catch (_) {
        // Una línea que no sea JSON no se guarda.
      }
      siguiente()
    }
  })
  return pino({ level: nivel }, destino)
}
