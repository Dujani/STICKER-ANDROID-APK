#!/usr/bin/env node
// ============================================================================
// Extracción de textos y metadatos de packs de stickers.
// ----------------------------------------------------------------------------
// Lee, sin dependencias externas:
//   · packs .zip de WhatsApp (contents.json y el EXIF de cada WebP);
//   · stickers .webp (chunks RIFF/VP8X/ANMF/EXIF);
//   · packs .stk (protobuf: se extraen las cadenas legibles, sin inventar).
//
// No modifica ningún archivo de entrada. La salida puede ser texto o JSON.
// ============================================================================

import fs from 'node:fs'
import path from 'node:path'
import zlib from 'node:zlib'

const SALIDA_OK = 0
const SALIDA_USO = 1
const SALIDA_ARCHIVO = 2
const SALIDA_OPERACION = 4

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

// ---------------------------------------------------------------------------
// Límites defensivos: un pack real no llega a estos tamaños.
// ---------------------------------------------------------------------------

const MAX_ARCHIVO = 64 * 1024 * 1024
const MAX_ENTRADA = 20 * 1024 * 1024
const MAX_TEXTO = 500

function limpiarTexto(texto) {
  if (typeof texto !== 'string') return ''
  return texto
    .replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, MAX_TEXTO)
}

// ---------------------------------------------------------------------------
// ZIP: lectura de directorio central + inflado con zlib (sin dependencias).
// ---------------------------------------------------------------------------

function leerDirectorioZip(buf) {
  if (buf.length < 22) throw new Error('El ZIP está vacío o truncado')
  let eocd = -1
  const minimo = Math.max(0, buf.length - 65557)
  for (let i = buf.length - 22; i >= minimo; i -= 1) {
    if (buf.readUInt32LE(i) === 0x06054b50) {
      eocd = i
      break
    }
  }
  if (eocd < 0) throw new Error('No se encontró el directorio central del ZIP')

  const total = buf.readUInt16LE(eocd + 10)
  const inicio = buf.readUInt32LE(eocd + 16)
  if (inicio >= buf.length) throw new Error('Directorio central del ZIP inválido')

  const entradas = []
  let p = inicio
  for (let n = 0; n < total; n += 1) {
    if (p + 46 > buf.length || buf.readUInt32LE(p) !== 0x02014b50) {
      throw new Error('Entrada del directorio central del ZIP inválida')
    }
    const metodo = buf.readUInt16LE(p + 10)
    const comprimido = buf.readUInt32LE(p + 20)
    const sinComprimir = buf.readUInt32LE(p + 24)
    const nombreLen = buf.readUInt16LE(p + 28)
    const extraLen = buf.readUInt16LE(p + 30)
    const comentarioLen = buf.readUInt16LE(p + 32)
    const local = buf.readUInt32LE(p + 42)
    const nombre = buf.toString('utf8', p + 46, p + 46 + nombreLen)
    entradas.push({ nombre, metodo, comprimido, sinComprimir, local })
    p += 46 + nombreLen + extraLen + comentarioLen
  }
  return entradas
}

function leerEntradaZip(buf, entrada) {
  if (entrada.comprimido === 0xffffffff || entrada.local === 0xffffffff) {
    throw new Error('ZIP64 no admitido')
  }
  const p = entrada.local
  if (p + 30 > buf.length || buf.readUInt32LE(p) !== 0x04034b50) {
    throw new Error(`Cabecera local inválida en ${entrada.nombre}`)
  }
  const nombreLen = buf.readUInt16LE(p + 26)
  const extraLen = buf.readUInt16LE(p + 28)
  const inicio = p + 30 + nombreLen + extraLen
  const crudo = buf.subarray(inicio, inicio + entrada.comprimido)
  if (entrada.metodo === 0) return crudo
  if (entrada.metodo === 8) return zlib.inflateRawSync(crudo)
  throw new Error(`Compresión ZIP no admitida (${entrada.metodo})`)
}

// ---------------------------------------------------------------------------
// WebP: RIFF + VP8X/ANMF/EXIF.
// ---------------------------------------------------------------------------

function leerWebp(buf) {
  if (
    buf.length < 12 ||
    buf.toString('ascii', 0, 4) !== 'RIFF' ||
    buf.toString('ascii', 8, 12) !== 'WEBP'
  ) {
    throw new Error('El archivo no es un WebP válido')
  }
  const info = {
    animado: false,
    ancho: null,
    alto: null,
    fotogramas: 0,
    duracionMs: 0,
    exif: null,
    xmp: null
  }
  let p = 12
  while (p + 8 <= buf.length) {
    const id = buf.toString('ascii', p, p + 4)
    const tam = buf.readUInt32LE(p + 4)
    if (p + 8 + tam > buf.length) break
    const datos = buf.subarray(p + 8, p + 8 + tam)
    if (id === 'VP8X' && datos.length >= 10) {
      info.animado = (datos[0] & 0x02) !== 0
      info.ancho = 1 + (datos[4] | (datos[5] << 8) | (datos[6] << 16))
      info.alto = 1 + (datos[7] | (datos[8] << 8) | (datos[9] << 16))
    } else if (id === 'ANMF' && datos.length >= 15) {
      info.animado = true
      info.fotogramas += 1
      info.duracionMs += datos[12] | (datos[13] << 8) | (datos[14] << 16)
    } else if (id === 'VP8 ' && datos.length >= 10 && info.ancho === null) {
      // WebP con pérdida: cabecera de fotograma + código de sincronización.
      if (datos[3] === 0x9d && datos[4] === 0x01 && datos[5] === 0x2a) {
        info.ancho = (datos[6] | (datos[7] << 8)) & 0x3fff
        info.alto = (datos[8] | (datos[9] << 8)) & 0x3fff
      }
    } else if (id === 'VP8L' && datos.length >= 5 && info.ancho === null) {
      // WebP sin pérdida.
      if (datos[0] === 0x2f) {
        const bits =
          datos[1] | (datos[2] << 8) | (datos[3] << 16) | (datos[4] << 24)
        info.ancho = 1 + (bits & 0x3fff)
        info.alto = 1 + ((bits >>> 14) & 0x3fff)
      }
    } else if (id === 'EXIF') {
      info.exif = datos
    } else if (id === 'XMP ') {
      info.xmp = datos
    }
    p += 8 + tam + (tam % 2)
  }
  return info
}

/**
 * El EXIF de WhatsApp/Sticker.ly guarda un JSON ASCII con los textos del pack.
 * Se buscan las llaves exteriores en vez de interpretar todo el TIFF, porque
 * el JSON es lo único que necesita esta herramienta y el resto es binario.
 */
function jsonExif(datos) {
  if (!datos || datos.length === 0) return null
  const candidatos = []
  for (const codificacion of ['utf8', 'latin1', 'utf16le']) {
    try {
      const texto = datos.toString(codificacion)
      const i = texto.indexOf('{')
      const j = texto.lastIndexOf('}')
      if (i >= 0 && j > i) candidatos.push(texto.slice(i, j + 1))
    } catch (_) {
      /* se prueba la siguiente codificación */
    }
  }
  for (const texto of candidatos) {
    try {
      const json = JSON.parse(texto)
      if (json && typeof json === 'object') return json
    } catch (_) {
      /* se prueba el siguiente candidato */
    }
  }
  return null
}

function packDesdeExif(exif) {
  if (!exif) return null
  const pack = {
    id: limpiarTexto(exif['sticker-pack-id']),
    nombre: limpiarTexto(exif['sticker-pack-name']),
    editor: limpiarTexto(exif['sticker-pack-publisher']),
    enlaces: {}
  }
  for (const clave of ['android-app-store-link', 'ios-app-store-link']) {
    const valor = limpiarTexto(exif[clave])
    if (valor) pack.enlaces[clave] = valor
  }
  const audio = limpiarTexto(exif['sound-sha256'])
  return { pack, audio }
}

// ---------------------------------------------------------------------------
// .stk: protobuf sin esquema. Se extraen solo cadenas imprimibles.
// ---------------------------------------------------------------------------

function leerVarint(buf, inicio) {
  let valor = 0
  let escala = 1
  let i = inicio
  while (i < buf.length && i - inicio < 10) {
    const byte = buf[i]
    i += 1
    valor += (byte & 0x7f) * escala
    if ((byte & 0x80) === 0) return [valor, i]
    escala *= 128
  }
  throw new Error('Protobuf truncado')
}

function esTextoLegible(texto) {
  if (texto.length < 2 || texto.length > 4096) return false
  let imprimibles = 0
  for (const caracter of texto) {
    const codigo = caracter.codePointAt(0)
    if (codigo === 9 || codigo === 10 || codigo === 13) {
      imprimibles += 1
    } else if (codigo >= 32 && codigo !== 127) {
      imprimibles += 1
    }
  }
  return imprimibles / [...texto].length >= 0.92
}

function textosProtobuf(buf, ruta = '', salida = [], profundidad = 0) {
  let i = 0
  while (i < buf.length) {
    let clave
    ;[clave, i] = leerVarint(buf, i)
    const campo = Math.floor(clave / 8)
    const cable = clave & 7
    const etiqueta = ruta ? `${ruta}.${campo}` : String(campo)
    if (cable === 0) {
      let ignorado
      ;[ignorado, i] = leerVarint(buf, i)
    } else if (cable === 2) {
      let largo
      ;[largo, i] = leerVarint(buf, i)
      if (largo < 0 || i + largo > buf.length) throw new Error('Protobuf truncado')
      const trozo = buf.subarray(i, i + largo)
      i += largo
      const texto = limpiarTexto(trozo.toString('utf8'))
      if (esTextoLegible(texto)) {
        salida.push({ campo: etiqueta, texto })
      } else if (profundidad < 6) {
        textosProtobuf(trozo, etiqueta, salida, profundidad + 1)
      }
    } else if (cable === 5) {
      i += 4
    } else if (cable === 1) {
      i += 8
    } else {
      break
    }
  }
  return salida
}

// ---------------------------------------------------------------------------
// Extracción por formato.
// ---------------------------------------------------------------------------

function tipoDeArchivo(buf, ruta) {
  if (
    buf.length >= 12 &&
    buf.toString('ascii', 0, 4) === 'RIFF' &&
    buf.toString('ascii', 8, 12) === 'WEBP'
  ) {
    return 'webp'
  }
  if (buf.length >= 4 && buf.readUInt32LE(0) === 0x04034b50) return 'zip'
  const ext = path.extname(ruta).toLowerCase()
  if (ext === '.zip') return 'zip'
  if (ext === '.webp') return 'webp'
  if (ext === '.stk') return 'stk'
  return 'stk'
}

function stickerDesdeWebp(nombre, buf) {
  const info = leerWebp(buf)
  const exif = jsonExif(info.exif)
  const delPack = packDesdeExif(exif)
  const emojis = []
  const suelto = limpiarTexto(exif?.emojis || exif?.emoji)
  if (suelto) emojis.push(suelto)
  return {
    archivo: nombre,
    tipo: info.animado ? 'animado' : 'estático',
    ancho: info.ancho,
    alto: info.alto,
    fotogramas: info.fotogramas,
    duracion_ms: info.duracionMs,
    emojis,
    texto: '',
    audio_sha256: delPack?.audio || '',
    pack: delPack?.pack || null
  }
}

function extraerZip(ruta, buf) {
  const entradas = leerDirectorioZip(buf)
  const resultado = {
    archivo: ruta,
    formato: 'zip',
    pack: null,
    stickers: [],
    textos: [],
    advertencias: []
  }

  let contents = null
  const entradaContents = entradas.find(
    (e) => e.nombre.toLowerCase() === 'contents.json'
  )
  if (entradaContents) {
    try {
      const datos = leerEntradaZip(buf, entradaContents)
      contents = JSON.parse(datos.toString('utf8'))
    } catch (e) {
      resultado.advertencias.push(`contents.json ilegible: ${e.message}`)
    }
  }

  if (contents && typeof contents === 'object') {
    resultado.pack = {
      id: limpiarTexto(contents.identifier || ''),
      nombre: limpiarTexto(contents.name || ''),
      editor: limpiarTexto(contents.publisher || ''),
      enlaces: {},
      tipo: contents.animated_sticker_pack ? 'animado' : 'estático'
    }
    const items = Array.isArray(contents.stickers) ? contents.stickers : []
    for (const item of items) {
      if (!item || typeof item !== 'object') continue
      const emojis = Array.isArray(item.emojis)
        ? item.emojis.map(limpiarTexto).filter(Boolean)
        : []
      resultado.stickers.push({
        archivo: limpiarTexto(item.image_file || ''),
        tipo: resultado.pack.tipo,
        ancho: null,
        alto: null,
        fotogramas: 0,
        duracion_ms: 0,
        emojis,
        texto: limpiarTexto(item.accessibility_text || ''),
        audio_sha256: '',
        pack: null
      })
    }
  }

  // Metadatos reales de cada WebP (dimensiones, animación, EXIF y audio).
  for (const entrada of entradas) {
    if (!/\.webp$/i.test(entrada.nombre)) continue
    if (entrada.sinComprimir > MAX_ENTRADA) {
      resultado.advertencias.push(
        `${entrada.nombre}: demasiado grande (${entrada.sinComprimir} bytes)`
      )
      continue
    }
    try {
      const datos = leerEntradaZip(buf, entrada)
      const sticker = stickerDesdeWebp(entrada.nombre, datos)
      const existente = resultado.stickers.find(
        (s) => s.archivo === entrada.nombre
      )
      if (existente) {
        existente.tipo = sticker.tipo
        existente.ancho = sticker.ancho
        existente.alto = sticker.alto
        existente.fotogramas = sticker.fotogramas
        existente.duracion_ms = sticker.duracion_ms
        existente.audio_sha256 = sticker.audio_sha256
        if (existente.emojis.length === 0) existente.emojis = sticker.emojis
        if (!existente.texto) existente.texto = sticker.texto
      } else {
        resultado.stickers.push(sticker)
      }
      if (!resultado.pack && sticker.pack) resultado.pack = sticker.pack
      sticker.pack = null
    } catch (e) {
      resultado.advertencias.push(`${entrada.nombre}: ${e.message}`)
    }
  }

  // Otros archivos de texto del pack (README, notas del autor).
  for (const entrada of entradas) {
    if (!/\.(txt|md|json)$/i.test(entrada.nombre)) continue
    if (entrada.nombre.toLowerCase() === 'contents.json') continue
    if (entrada.sinComprimir > 512 * 1024) continue
    try {
      const datos = leerEntradaZip(buf, entrada)
      const texto = limpiarTexto(datos.toString('utf8'))
      if (texto) resultado.textos.push({ archivo: entrada.nombre, texto })
    } catch (_) {
      /* se ignora un archivo de texto ilegible */
    }
  }

  resultado.stickers.sort((a, b) => a.archivo.localeCompare(b.archivo))
  return resultado
}

function extraerWebp(ruta, buf) {
  const sticker = stickerDesdeWebp(path.basename(ruta), buf)
  return {
    archivo: ruta,
    formato: 'webp',
    pack: sticker.pack,
    stickers: [{ ...sticker, pack: null }],
    textos: [],
    advertencias: []
  }
}

function extraerStk(ruta, buf) {
  const encontrados = textosProtobuf(buf)
  return {
    archivo: ruta,
    formato: 'stk',
    pack: null,
    stickers: [],
    textos: encontrados.map((t) => ({ archivo: `campo ${t.campo}`, texto: t.texto })),
    advertencias: [
      'El formato .stk es un protobuf sin esquema público: se muestran solo ' +
        'las cadenas legibles, sin asignarlas a un campo concreto.'
    ]
  }
}

function extraer(ruta) {
  const stat = fs.statSync(ruta)
  if (!stat.isFile()) throw new Error('La ruta no es un archivo')
  if (stat.size > MAX_ARCHIVO) throw new Error('El archivo supera el límite de 64 MB')
  const buf = fs.readFileSync(ruta)
  const tipo = tipoDeArchivo(buf, ruta)
  if (tipo === 'zip') return extraerZip(ruta, buf)
  if (tipo === 'webp') return extraerWebp(ruta, buf)
  return extraerStk(ruta, buf)
}

// ---------------------------------------------------------------------------
// Presentación.
// ---------------------------------------------------------------------------

function recortar(texto, maximo) {
  if (!texto) return ''
  return texto.length <= maximo ? texto : `${texto.slice(0, maximo - 1)}…`
}

function kb(bytes) {
  return `${(bytes / 1024).toFixed(1)} KB`
}

function imprimirTexto(resultado) {
  process.stdout.write('TEXTOS EXTRAÍDOS\n')
  process.stdout.write('────────────────\n')
  process.stdout.write(`Archivo:  ${resultado.archivo}\n`)
  const formato = {
    zip: 'ZIP de stickers',
    webp: 'sticker WebP',
    stk: 'pack .stk (protobuf)'
  }[resultado.formato]
  process.stdout.write(`Formato:  ${formato}\n`)

  if (resultado.pack) {
    const p = resultado.pack
    if (p.nombre) process.stdout.write(`Pack:     ${p.nombre}\n`)
    if (p.editor) process.stdout.write(`Editor:   ${p.editor}\n`)
    if (p.id) process.stdout.write(`ID:       ${p.id}\n`)
    const enlaces = Object.values(p.enlaces || {})
    for (const enlace of enlaces) process.stdout.write(`Enlace:   ${enlace}\n`)
  }

  if (resultado.stickers.length > 0) {
    process.stdout.write(`Stickers: ${resultado.stickers.length}\n\n`)
    for (let i = 0; i < resultado.stickers.length; i += 1) {
      const s = resultado.stickers[i]
      const numero = String(i + 1).padStart(2, '0')
      process.stdout.write(`[${numero}] ${recortar(s.archivo, 46)}\n`)
      const detalles = []
      if (s.tipo) detalles.push(s.tipo)
      if (s.ancho && s.alto) detalles.push(`${s.ancho}×${s.alto}`)
      if (s.fotogramas > 0) {
        detalles.push(`${s.fotogramas} fotogramas`)
        detalles.push(`${(s.duracion_ms / 1000).toFixed(2)} s`)
      }
      if (s.emojis.length > 0) detalles.push(`emojis: ${s.emojis.join(' ')}`)
      if (detalles.length > 0) process.stdout.write(`     ${detalles.join(' · ')}\n`)
      process.stdout.write(
        `     texto: ${s.texto || '(sin texto accesible)'}\n`
      )
      if (s.audio_sha256) {
        process.stdout.write(`     audio: sha256 ${s.audio_sha256}\n`)
      }
    }
  }

  if (resultado.textos.length > 0) {
    process.stdout.write('\nTEXTOS ENCONTRADOS\n')
    for (const t of resultado.textos) {
      process.stdout.write(`  · [${t.archivo}] ${t.texto}\n`)
    }
  }

  for (const aviso of resultado.advertencias) {
    process.stdout.write(`\nAVISO: ${aviso}\n`)
  }

  if (
    resultado.stickers.length === 0 &&
    resultado.textos.length === 0 &&
    !resultado.pack
  ) {
    process.stdout.write('\nNo se encontraron textos en el archivo.\n')
  }
}

function ejecutarExtraer() {
  const formato = parametro('--formato') || 'texto'
  const destino = parametro('--destino')
  const posicional = args.find((a) => !a.startsWith('--'))
  if (!posicional) {
    error('Falta el archivo: sticker texto extraer <archivo>')
    return SALIDA_USO
  }
  if (!['texto', 'json'].includes(formato)) {
    error(`Formato no válido: ${formato} (usa texto o json)`)
    return SALIDA_USO
  }
  if (!fs.existsSync(posicional)) {
    error(`No existe el archivo: ${posicional}`)
    return SALIDA_ARCHIVO
  }

  let resultado
  try {
    resultado = extraer(posicional)
  } catch (e) {
    error(`No se pudo leer el archivo: ${e.message}`)
    return SALIDA_OPERACION
  }

  const usarJson = formato === 'json' || (destino || '').toLowerCase().endsWith('.json')
  const salida = usarJson
    ? JSON.stringify(resultado, null, 2) + '\n'
    : null

  if (destino) {
    try {
      fs.mkdirSync(path.dirname(path.resolve(destino)), { recursive: true })
      if (usarJson) {
        fs.writeFileSync(destino, salida)
      } else {
        const partes = []
        const original = process.stdout.write.bind(process.stdout)
        process.stdout.write = (texto) => {
          partes.push(String(texto))
          return true
        }
        try {
          imprimirTexto(resultado)
        } finally {
          process.stdout.write = original
        }
        fs.writeFileSync(destino, partes.join(''))
      }
      process.stdout.write(`Guardado: ${destino}\n`)
    } catch (e) {
      error(`No se pudo escribir el destino: ${e.message}`)
      return SALIDA_ARCHIVO
    }
  }

  if (usarJson) process.stdout.write(salida)
  else imprimirTexto(resultado)
  return SALIDA_OK
}

function ejecutarLote() {
  const carpeta = args.find((a) => !a.startsWith('--'))
  const formato = parametro('--formato') || 'texto'
  const destino = parametro('--destino')
  if (!carpeta) {
    error('Falta la carpeta: sticker texto lote <carpeta>')
    return SALIDA_USO
  }
  if (!fs.existsSync(carpeta) || !fs.statSync(carpeta).isDirectory()) {
    error(`No existe la carpeta: ${carpeta}`)
    return SALIDA_ARCHIVO
  }
  if (!['texto', 'json'].includes(formato)) {
    error(`Formato no válido: ${formato} (usa texto o json)`)
    return SALIDA_USO
  }

  const archivos = fs
    .readdirSync(carpeta)
    .filter((n) => /\.(zip|stk|webp)$/i.test(n))
    .sort()
  if (archivos.length === 0) {
    error('La carpeta no contiene archivos .zip, .stk ni .webp.')
    return SALIDA_ARCHIVO
  }

  const resultados = []
  let fallidos = 0
  for (const nombre of archivos) {
    try {
      resultados.push(extraer(path.join(carpeta, nombre)))
    } catch (e) {
      fallidos += 1
      error(`${nombre}: ${e.message}`)
    }
  }

  if (formato === 'json' || (destino || '').toLowerCase().endsWith('.json')) {
    const salida = JSON.stringify(resultados, null, 2) + '\n'
    if (destino) {
      fs.mkdirSync(path.dirname(path.resolve(destino)), { recursive: true })
      fs.writeFileSync(destino, salida)
      process.stdout.write(`Guardado: ${destino}\n`)
    } else {
      process.stdout.write(salida)
    }
  } else {
    const partes = []
    for (const r of resultados) {
      const original = process.stdout.write.bind(process.stdout)
      process.stdout.write = (texto) => {
        partes.push(String(texto))
        return true
      }
      try {
        imprimirTexto(r)
      } finally {
        process.stdout.write = original
      }
      partes.push('\n')
    }
    if (destino) {
      fs.mkdirSync(path.dirname(path.resolve(destino)), { recursive: true })
      fs.writeFileSync(destino, partes.join(''))
      process.stdout.write(`Guardado: ${destino}\n`)
    } else {
      process.stdout.write(partes.join(''))
    }
  }

  process.stdout.write(
    `\nArchivos: ${resultados.length} · con error: ${fallidos}\n`
  )
  return fallidos > 0 ? SALIDA_OPERACION : SALIDA_OK
}

const comandos = {
  extraer: ejecutarExtraer,
  lote: ejecutarLote
}

const ejecutar = comandos[comando]
if (!ejecutar) {
  error(`El comando de textos no existe: ${comando || '(vacío)'}`)
  process.stdout.write('       Comandos: extraer, lote.\n')
  process.exit(SALIDA_USO)
}

process.exit(ejecutar())
