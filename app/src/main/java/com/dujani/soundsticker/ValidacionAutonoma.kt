/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import java.io.File

/**
 * Validación autónoma de stickers (fase 3).
 *
 * Se ejecuta tras cada generación (vía [PackValidator.validate], que es la
 * puerta previa a terminar/enviar) y puede invocarse directamente sobre un
 * par WebP+Ogg. Cada comprobación devuelve estado real: CORRECTO, RECHAZADO
 * con motivo, o NO VERIFICABLE cuando la evidencia no existe en este nivel
 * (p. ej. centrado del contenido sin decodificar píxeles). Nunca inventa:
 * las etapas de WhatsApp solo avanzan con evidencia, y RECIBIDO /
 * REPRODUCCIÓN VERIFICADA exigen confirmación externa (destinatario real).
 */

enum class EstadoComprobacion { CORRECTO, RECHAZADO, NO_VERIFICABLE }

data class Comprobacion(
    val nombre: String,
    val estado: EstadoComprobacion,
    val detalle: String
)

data class ResultadoValidacionSticker(
    val archivo: String,
    val comprobaciones: List<Comprobacion>,
    val duracionWebpMs: Long,
    val duracionAudioMs: Long,
    val fechaMs: Long = System.currentTimeMillis()
) {
    val valido: Boolean
        get() = comprobaciones.none { it.estado == EstadoComprobacion.RECHAZADO }
    val motivosRechazo: List<String>
        get() = comprobaciones
            .filter { it.estado == EstadoComprobacion.RECHAZADO }
            .map { "${it.nombre}: ${it.detalle}" }
    fun resumen(): String =
        (if (valido) "VÁLIDO" else "RECHAZADO") + " $archivo · WebP " +
            "$duracionWebpMs ms · audio $duracionAudioMs ms" +
            if (motivosRechazo.isEmpty()) "" else " · " + motivosRechazo.joinToString("; ")
}

/** Etapas WhatsApp separadas; ninguna se da por hecha sin evidencia. */
enum class EtapaWhatsApp(val etiqueta: String) {
    GENERADO("GENERADO"),
    VALIDO("VÁLIDO"),
    TRANSMITIDO("TRANSMITIDO"),
    RECIBIDO("RECIBIDO"),
    REPRODUCCION_VERIFICADA("REPRODUCCIÓN VERIFICADA")
}

data class RegistroEtapas(
    val sticker: String,
    val etapa: EtapaWhatsApp = EtapaWhatsApp.GENERADO,
    val evidencias: Map<EtapaWhatsApp, String> = emptyMap()
) {
    /**
     * Avanza una etapa. Devuelve el registro nuevo o null si el avance no
     * está justificado: sin evidencia, saltando etapas, o marcando
     * RECIBIDO/REPRODUCCIÓN sin confirmación externa real.
     */
    fun avanzar(
        destino: EtapaWhatsApp,
        evidencia: String,
        confirmacionExterna: Boolean = false
    ): RegistroEtapas? {
        if (evidencia.isBlank()) return null
        if (destino.ordinal != etapa.ordinal + 1) return null
        if ((destino == EtapaWhatsApp.RECIBIDO ||
                destino == EtapaWhatsApp.REPRODUCCION_VERIFICADA) &&
            !confirmacionExterna
        ) return null
        return copy(
            etapa = destino,
            evidencias = evidencias + (destino to evidencia)
        )
    }
}

object ValidacionAutonoma {

    const val MAX_WEBP_ANIMADO_BYTES = 510_976L
    val DURACIONES_EXACTAS_MS = setOf(5_000L, 10_000L, 20_000L, 30_000L)

    data class InfoWebp(
        val ancho: Int, val alto: Int, val animado: Boolean,
        val fotogramas: Int, val duracionMs: Long,
        val primerMarco: IntArray? // x, y, ancho, alto del primer ANMF
    )

    /** Analiza la estructura RIFF/WebP sin decodificar píxeles. */
    fun analizarWebp(datos: ByteArray): InfoWebp? {
        if (datos.size < 21) return null
        if (!fourcc(datos, 0, "RIFF") || !fourcc(datos, 8, "WEBP")) return null
        var ancho = 0; var alto = 0; var animado = false
        var fotogramas = 0; var duracion = 0L; var primerMarco: IntArray? = null
        var pos = 12
        while (pos + 8 <= datos.size) {
            val id = String(datos, pos, 4, Charsets.US_ASCII)
            val tam = u32le(datos, pos + 4)
            if (tam < 0 || pos + 8 + tam > datos.size + 1) return null
            val cuerpo = pos + 8
            when (id) {
                "VP8X" -> if (tam >= 10) {
                    animado = (datos[cuerpo].toInt() and 0x02) != 0
                    ancho = u24le(datos, cuerpo + 4) + 1
                    alto = u24le(datos, cuerpo + 7) + 1
                }
                "ANIM" -> animado = true
                "ANMF" -> if (tam >= 16) {
                    fotogramas++
                    duracion += u24le(datos, cuerpo + 12).toLong()
                    if (primerMarco == null) {
                        primerMarco = intArrayOf(
                            u24le(datos, cuerpo) * 2, u24le(datos, cuerpo + 3) * 2,
                            u24le(datos, cuerpo + 6) + 1, u24le(datos, cuerpo + 9) + 1
                        )
                    }
                }
                "VP8 " -> if (tam >= 10) {
                    ancho = u16le(datos, cuerpo + 6) and 0x3FFF
                    alto = u16le(datos, cuerpo + 8) and 0x3FFF
                }
                "VP8L" -> if (tam >= 5) {
                    val b = u32le(datos, cuerpo + 1)
                    ancho = (b and 0x3FFF).toInt() + 1
                    alto = ((b shr 14) and 0x3FFF).toInt() + 1
                }
            }
            pos += 8 + tam.toInt() + (tam.toInt() and 1)
        }
        return InfoWebp(ancho, alto, animado, fotogramas, duracion, primerMarco)
    }

    data class InfoOggOpus(
        val duracionMs: Long, val paginas: Int, val crcCorrectos: Boolean,
        val preSkip: Int, val canales: Int
    )

    /** Analiza Ogg/Opus: páginas, CRC Ogg real y duración por granule. */
    fun analizarOggOpus(datos: ByteArray): InfoOggOpus? {
        var pos = 0; var paginas = 0; var crcOk = true
        var ultimoGranule = -1L; var preSkip = 0; var canales = 0
        var cabeceraOpus = false
        while (pos + 27 <= datos.size) {
            if (!fourcc(datos, pos, "OggS")) return null
            val granule = u64le(datos, pos + 6)
            val segmentos = datos[pos + 26].toInt() and 0xFF
            if (pos + 27 + segmentos > datos.size) return null
            var cuerpoTam = 0
            for (i in 0 until segmentos) {
                cuerpoTam += datos[pos + 27 + i].toInt() and 0xFF
            }
            val total = 27 + segmentos + cuerpoTam
            if (pos + total > datos.size) return null
            val crcGuardado = u32le(datos, pos + 22)
            val copia = datos.copyOfRange(pos, pos + total)
            for (i in 22..25) copia[i] = 0
            if (crcOgg(copia) != crcGuardado) crcOk = false
            val cuerpo = pos + 27 + segmentos
            if (cuerpoTam >= 19 && String(datos, cuerpo, 8, Charsets.US_ASCII) == "OpusHead") {
                cabeceraOpus = true
                canales = datos[cuerpo + 9].toInt() and 0xFF
                preSkip = u16le(datos, cuerpo + 10)
            }
            if (granule >= 0) ultimoGranule = granule
            paginas++
            pos += total
        }
        if (!cabeceraOpus || paginas == 0 || ultimoGranule < 0) return null
        val muestras = (ultimoGranule - preSkip).coerceAtLeast(0)
        return InfoOggOpus(muestras * 1000L / 48_000L, paginas, crcOk, preSkip, canales)
    }

    /** CRC-32 Ogg (polinomio 0x04C11DB7, sin reflejar). */
    fun crcOgg(datos: ByteArray): Long {
        var crc = 0L
        for (b in datos) {
            crc = crc xor ((b.toLong() and 0xFF) shl 24)
            repeat(8) {
                crc = if (crc and 0x8000_0000L != 0L) {
                    (crc shl 1) xor 0x04C1_1DB7L
                } else crc shl 1
                crc = crc and 0xFFFF_FFFFL
            }
        }
        return crc
    }

    /** Nivel RMS de PCM 16-bit: detecta silencio inventado si hay PCM. */
    fun nivelPcm(muestras: ShortArray): Double {
        if (muestras.isEmpty()) return 0.0
        var suma = 0.0
        for (m in muestras) suma += m.toDouble() * m.toDouble()
        return kotlin.math.sqrt(suma / muestras.size)
    }

    /**
     * Centrado del contenido a partir de la caja envolvente no transparente.
     * Función pura: quien decodifica píxeles le pasa la caja real.
     */
    fun centradoContenido(
        caja: IntArray?, lienzo: Int = 512, toleranciaPx: Int = 16
    ): Comprobacion {
        if (caja == null) return Comprobacion(
            "Centrado del contenido", EstadoComprobacion.NO_VERIFICABLE,
            "Sin caja de contenido decodificada en este nivel; no se afirma."
        )
        val cx = caja[0] + caja[2] / 2
        val cy = caja[1] + caja[3] / 2
        val dx = kotlin.math.abs(cx - lienzo / 2)
        val dy = kotlin.math.abs(cy - lienzo / 2)
        return if (dx <= toleranciaPx && dy <= toleranciaPx) Comprobacion(
            "Centrado del contenido", EstadoComprobacion.CORRECTO,
            "Centro del contenido a ($dx, $dy) px del centro del lienzo."
        ) else Comprobacion(
            "Centrado del contenido", EstadoComprobacion.RECHAZADO,
            "Contenido desplazado ($dx, $dy) px del centro (tolerancia $toleranciaPx)."
        )
    }

    /**
     * Validación completa de un par. [duracionEsperadaMs] null = sin exigencia
     * exacta (packs ya existentes); con valor 5/10/20/30 s exige igualdad
     * exacta de WebP y audio, sin excepción.
     */
    fun validar(
        nombre: String,
        webp: ByteArray,
        ogg: ByteArray?,
        duracionEsperadaMs: Long? = null,
        cajaContenido: IntArray? = null
    ): ResultadoValidacionSticker {
        val lista = mutableListOf<Comprobacion>()
        val info = analizarWebp(webp)
        if (info == null) {
            lista += Comprobacion(
                "Estructura WebP", EstadoComprobacion.RECHAZADO,
                "No es un WebP RIFF válido o está truncado."
            )
            return ResultadoValidacionSticker(nombre, lista, 0, 0)
        }
        lista += Comprobacion(
            "Estructura WebP", EstadoComprobacion.CORRECTO,
            if (info.animado) "Animado, ${info.fotogramas} fotograma(s)."
            else "Estático."
        )
        lista += if (info.ancho == 512 && info.alto == 512) Comprobacion(
            "Dimensiones", EstadoComprobacion.CORRECTO, "512×512."
        ) else Comprobacion(
            "Dimensiones", EstadoComprobacion.RECHAZADO,
            "${info.ancho}×${info.alto}, se exige 512×512."
        )
        if (info.animado) {
            lista += if (webp.size <= MAX_WEBP_ANIMADO_BYTES) Comprobacion(
                "Tamaño", EstadoComprobacion.CORRECTO,
                "${webp.size} bytes ≤ $MAX_WEBP_ANIMADO_BYTES."
            ) else Comprobacion(
                "Tamaño", EstadoComprobacion.RECHAZADO,
                "${webp.size} bytes supera $MAX_WEBP_ANIMADO_BYTES."
            )
            lista += if (info.fotogramas >= 2) Comprobacion(
                "Animación", EstadoComprobacion.CORRECTO,
                "${info.fotogramas} fotogramas, ${info.duracionMs} ms."
            ) else Comprobacion(
                "Animación", EstadoComprobacion.RECHAZADO,
                "Marcado animado con ${info.fotogramas} fotograma(s)."
            )
            val marco = info.primerMarco
            lista += when {
                marco == null -> Comprobacion(
                    "Centrado del marco", EstadoComprobacion.NO_VERIFICABLE,
                    "Sin marco ANMF legible."
                )
                marco[0] + marco[2] > 512 || marco[1] + marco[3] > 512 ->
                    Comprobacion(
                        "Centrado del marco", EstadoComprobacion.RECHAZADO,
                        "El marco se sale del lienzo 512×512."
                    )
                else -> {
                    val dx = kotlin.math.abs(marco[0] - (512 - marco[0] - marco[2]))
                    val dy = kotlin.math.abs(marco[1] - (512 - marco[1] - marco[3]))
                    if (dx <= 32 && dy <= 32) Comprobacion(
                        "Centrado del marco", EstadoComprobacion.CORRECTO,
                        "Márgenes simétricos (Δx $dx, Δy $dy px)."
                    ) else Comprobacion(
                        "Centrado del marco", EstadoComprobacion.RECHAZADO,
                        "Márgenes asimétricos (Δx $dx, Δy $dy px)."
                    )
                }
            }
        }
        lista += centradoContenido(cajaContenido)

        var duracionAudio = 0L
        if (ogg != null) {
            val audio = analizarOggOpus(ogg)
            if (audio == null) {
                lista += Comprobacion(
                    "Audio Ogg/Opus", EstadoComprobacion.RECHAZADO,
                    "No es Ogg/Opus válido o está truncado."
                )
            } else {
                duracionAudio = audio.duracionMs
                lista += Comprobacion(
                    "Audio Ogg/Opus",
                    if (audio.crcCorrectos) EstadoComprobacion.CORRECTO
                    else EstadoComprobacion.RECHAZADO,
                    "${audio.paginas} páginas, ${audio.canales} canal(es), " +
                        "${audio.duracionMs} ms, CRC " +
                        if (audio.crcCorrectos) "correctos." else "INCORRECTOS."
                )
            }
        }
        if (duracionEsperadaMs != null) {
            lista += if (info.duracionMs == duracionEsperadaMs) Comprobacion(
                "Duración exacta WebP", EstadoComprobacion.CORRECTO,
                "${info.duracionMs} ms = $duracionEsperadaMs ms."
            ) else Comprobacion(
                "Duración exacta WebP", EstadoComprobacion.RECHAZADO,
                "${info.duracionMs} ms ≠ $duracionEsperadaMs ms exigidos."
            )
            if (ogg != null) {
                lista += if (duracionAudio == duracionEsperadaMs) Comprobacion(
                    "Duración exacta audio", EstadoComprobacion.CORRECTO,
                    "$duracionAudio ms = $duracionEsperadaMs ms, sincronizado."
                ) else Comprobacion(
                    "Duración exacta audio", EstadoComprobacion.RECHAZADO,
                    "$duracionAudio ms ≠ $duracionEsperadaMs ms; audio no íntegro " +
                        "o desincronizado."
                )
            }
        } else if (ogg != null && info.animado) {
            lista += if (duracionAudio == info.duracionMs) Comprobacion(
                "Sincronía imagen/audio", EstadoComprobacion.CORRECTO,
                "Ambos ${info.duracionMs} ms."
            ) else Comprobacion(
                "Sincronía imagen/audio", EstadoComprobacion.RECHAZADO,
                "WebP ${info.duracionMs} ms ≠ audio $duracionAudio ms."
            )
        }
        return ResultadoValidacionSticker(nombre, lista, info.duracionMs, duracionAudio)
    }

    fun validarArchivos(
        webp: File,
        ogg: File?,
        duracionEsperadaMs: Long? = null,
        cajaContenido: IntArray? = null
    ): ResultadoValidacionSticker = validar(
        webp.name,
        // B2: topes antes de cargar en memoria (WebP válido ≤ 510976 B;
        // un archivo mayor se valida como rechazado, no como OOM).
        webp.leerBytesConTope(2_097_152) ?: ByteArray(0),
        ogg?.leerBytesConTope(4_194_304),
        duracionEsperadaMs,
        cajaContenido
    )

    /**
     * Caja envolvente del contenido no transparente desde píxeles ya
     * decodificados (ARGB). Muestrea cada 2 px: precisión suficiente para
     * la tolerancia de centrado. Null si todo es transparente.
     */
    fun cajaContenidoDesdePixeles(
        pixeles: IntArray, ancho: Int, alto: Int, umbralAlfa: Int = 16
    ): IntArray? {
        if (ancho <= 0 || alto <= 0 || pixeles.size < ancho * alto) return null
        var minX = ancho; var minY = alto; var maxX = -1; var maxY = -1
        var y = 0
        while (y < alto) {
            var x = 0
            val fila = y * ancho
            while (x < ancho) {
                val alfa = (pixeles[fila + x] ushr 24) and 0xFF
                if (alfa > umbralAlfa) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += 2
            }
            y += 2
        }
        if (maxX < 0) return null
        return intArrayOf(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    /** Registro persistente acotado de validaciones (para el diagnóstico). */
    fun registrar(context: Context, resultado: ResultadoValidacionSticker) {
        // Sección de validación autónoma: un sticker rechazado es un
        // error detectado y se informa automáticamente al bot, con
        // anti-duplicados por clave (un lote no inunda: se agrupa).
        if (!resultado.valido) {
            runCatchingSeguro {
                AlmacenDiagnostico.registrarEvento(
                    context,
                    MotorDiagnostico.evento(
                        context = context,
                        apartadoId = "webp",
                        codigo = "VALIDACION_STICKER_RECHAZADO",
                        tipo = TipoHallazgo.ERROR_OPERATIVO,
                        gravedad = GravedadDiagnostico.ALTO,
                        problema = "Validación autónoma: sticker rechazado",
                        descripcion = resultado.motivosRechazo
                            .joinToString("; "),
                        causaProbable = "La generación no cumplió alguna " +
                            "comprobación de estructura, duración, audio " +
                            "o centrado; el detalle indica cuál.",
                        consecuencias = "Ese sticker no se entrega ni se " +
                            "envía como válido.",
                        componente = "validación autónoma",
                        recomendacion = "Revisa el motivo en Diagnóstico " +
                            "del sistema y repite la creación.",
                        evidencia = "WebP ${resultado.duracionWebpMs} ms · " +
                            "audio ${resultado.duracionAudioMs} ms",
                        verificaciones = "Validación tras generar y antes " +
                            "de terminar/enviar."
                    )
                )
            }
        }
        runCatchingSeguro {
            val carpeta = File(context.filesDir, "diagnostico").apply { mkdirs() }
            val archivo = File(carpeta, "validaciones.log")
            synchronized(this) {
                archivo.appendText(
                    "${resultado.fechaMs}\t${resultado.resumen()}\n"
                )
                val lineas = archivo.readLines()
                if (lineas.size > 500) {
                    FileGuard.reemplazarAtomico(
                        archivo,
                        lineas.takeLast(500).joinToString("\n", postfix = "\n")
                            .toByteArray()
                    )
                }
            }
        }
    }

    fun ultimasValidaciones(context: Context, maximo: Int = 20): List<String> =
        runCatchingSeguro {
            File(context.filesDir, "diagnostico/validaciones.log")
                .takeIf { it.isFile }?.readLines()?.takeLast(maximo)
                ?.reversed() ?: emptyList()
        }.getOrDefault(emptyList())

    private fun fourcc(d: ByteArray, o: Int, v: String): Boolean =
        o + 4 <= d.size && String(d, o, 4, Charsets.US_ASCII) == v

    private fun u16le(d: ByteArray, o: Int): Int =
        (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8)

    private fun u24le(d: ByteArray, o: Int): Int =
        (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8) or
            ((d[o + 2].toInt() and 0xFF) shl 16)

    private fun u32le(d: ByteArray, o: Int): Long =
        (d[o].toLong() and 0xFF) or ((d[o + 1].toLong() and 0xFF) shl 8) or
            ((d[o + 2].toLong() and 0xFF) shl 16) or
            ((d[o + 3].toLong() and 0xFF) shl 24)

    private fun u64le(d: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (d[o + i].toLong() and 0xFF)
        return v
    }
}

/**
 * Matriz de pruebas por lotes: 1,2,5,10,15,20,25,30 stickers ×
 * 5/10/20/30 s. Es una función con resultados reales: quien la ejecuta
 * aporta el generador; sin generador ejecutable cada caso queda
 * NO EJECUTADO con su motivo, nunca aprobado por defecto.
 */
object MatrizLotes {

    val TAMANOS = listOf(1, 2, 5, 10, 15, 20, 25, 30)
    val DURACIONES_S = listOf(5, 10, 20, 30)

    data class Caso(val cantidad: Int, val duracionS: Int)
    data class ResultadoCaso(
        val caso: Caso,
        val estado: String, // CORRECTO / RECHAZADO / NO EJECUTADO
        val detalle: String,
        val validos: Int = 0
    )

    fun plan(): List<Caso> =
        TAMANOS.flatMap { n -> DURACIONES_S.map { d -> Caso(n, d) } }

    /**
     * [generador] produce el par (webp, ogg) del sticker [indice] del caso.
     * Si es null, todo queda NO EJECUTADO con [motivoNoEjecutado].
     */
    fun ejecutar(
        generador: ((Caso, Int) -> Pair<ByteArray, ByteArray?>)?,
        motivoNoEjecutado: String =
            "Sin generador ejecutable en este entorno; requiere el dispositivo."
    ): List<ResultadoCaso> = plan().map { caso ->
        if (generador == null) {
            ResultadoCaso(caso, "NO EJECUTADO", motivoNoEjecutado)
        } else {
            var validos = 0
            val fallos = mutableListOf<String>()
            for (i in 1..caso.cantidad) {
                val (webp, ogg) = generador(caso, i)
                val r = ValidacionAutonoma.validar(
                    "lote${caso.cantidad}-${caso.duracionS}s-$i",
                    webp, ogg, caso.duracionS * 1000L
                )
                if (r.valido) validos++ else fallos += "#$i ${r.motivosRechazo}"
            }
            ResultadoCaso(
                caso,
                if (validos == caso.cantidad) "CORRECTO" else "RECHAZADO",
                if (fallos.isEmpty()) {
                    "$validos/${caso.cantidad} válidos a ${caso.duracionS} s exactos."
                } else fallos.joinToString("; "),
                validos
            )
        }
    }
}


/**
 * Registro persistente de etapas WhatsApp por sticker, conectado al flujo
 * real: PackValidator registra VÁLIDO tras validar y el flujo de envío
 * registra TRANSMITIDO solo con messageId aceptado por el servidor, y
 * RECIBIDO/REPRODUCCIÓN solo con recibo/confirmación externa real. Sin
 * evidencia ninguna etapa avanza.
 */
object AlmacenEtapas {

    private val candado = Any()
    private const val MAX_REGISTROS = 300

    private fun archivo(context: Context): File =
        File(context.filesDir, "diagnostico/etapas_whatsapp.txt")

    private fun codificar(texto: String): String =
        java.util.Base64.getEncoder()
            .encodeToString(texto.toByteArray(Charsets.UTF_8))

    private fun decodificar(texto: String): String =
        runCatchingSeguro {
            String(java.util.Base64.getDecoder().decode(texto), Charsets.UTF_8)
        }.getOrDefault("")

    fun leer(context: Context): List<RegistroEtapas> = synchronized(candado) {
        leerSinCandado(context)
    }

    private fun leerSinCandado(context: Context): List<RegistroEtapas> {
        val f = archivo(context)
        if (!f.isFile) return emptyList()
        return runCatchingSeguro {
            f.readLines().mapNotNull { linea ->
                val p = linea.split('\t')
                if (p.size < 3) return@mapNotNull null
                val evidencias = p.drop(2).mapNotNull { parte ->
                    val corte = parte.indexOf(':')
                    if (corte <= 0) null else {
                        val etapa = runCatchingSeguro {
                            EtapaWhatsApp.valueOf(parte.substring(0, corte))
                        }.getOrNull() ?: return@mapNotNull null
                        etapa to decodificar(parte.substring(corte + 1))
                    }
                }.toMap()
                RegistroEtapas(
                    sticker = decodificar(p[0]),
                    etapa = runCatchingSeguro { EtapaWhatsApp.valueOf(p[1]) }
                        .getOrDefault(EtapaWhatsApp.GENERADO),
                    evidencias = evidencias
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun guardarSinCandado(
        context: Context, registros: List<RegistroEtapas>
    ) {
        archivo(context).parentFile?.mkdirs()
        val texto = registros.takeLast(MAX_REGISTROS).joinToString("\n") { r ->
            val partes = mutableListOf(codificar(r.sticker), r.etapa.name)
            r.evidencias.forEach { (etapa, evidencia) ->
                partes += etapa.name + ":" + codificar(
                    TelegramBot.filtrarSecretos(evidencia)
                )
            }
            partes.joinToString("\t")
        }
        FileGuard.reemplazarAtomico(
            archivo(context),
            (if (texto.isEmpty()) "" else texto + "\n").toByteArray()
        )
    }

    /**
     * Avanza el sticker hasta [destino] paso a paso. Las etapas
     * intermedias usan [evidenciaIntermedia] (p. ej. la validación previa
     * al envío que el flujo ya hizo); sin ella no se salta ninguna etapa.
     * Idempotente: registrar la etapa actual o una anterior no retrocede.
     */
    fun registrar(
        context: Context,
        sticker: String,
        destino: EtapaWhatsApp,
        evidencia: String,
        evidenciaIntermedia: String? = null,
        confirmacionExterna: Boolean = false
    ): RegistroEtapas? {
        if (sticker.isBlank() || evidencia.isBlank()) return null
        return synchronized(candado) {
            val registros = leerSinCandado(context).toMutableList()
            val indice = registros.indexOfFirst { it.sticker == sticker }
            var actual = if (indice >= 0) registros[indice] else RegistroEtapas(
                sticker = sticker,
                etapa = EtapaWhatsApp.GENERADO,
                evidencias = mapOf(
                    EtapaWhatsApp.GENERADO to "Archivo generado en el dispositivo."
                )
            )
            if (destino.ordinal <= actual.etapa.ordinal) {
                return@synchronized actual
            }
            while (actual.etapa.ordinal < destino.ordinal) {
                val siguiente = EtapaWhatsApp.entries[actual.etapa.ordinal + 1]
                val evidenciaPaso = if (siguiente == destino) {
                    evidencia
                } else {
                    evidenciaIntermedia ?: return@synchronized null
                }
                actual = actual.avanzar(
                    siguiente, evidenciaPaso,
                    confirmacionExterna = confirmacionExterna &&
                        siguiente == destino
                ) ?: return@synchronized null
            }
            if (indice >= 0) registros[indice] = actual else registros += actual
            guardarSinCandado(context, registros)
            actual
        }
    }

    fun textoResumen(context: Context): String {
        val registros = leer(context)
        if (registros.isEmpty()) {
            return "Etapas WhatsApp: sin registros aún (se crean al " +
                "validar y enviar stickers reales)."
        }
        val conteo = EtapaWhatsApp.entries.mapNotNull { etapa ->
            val n = registros.count { it.etapa == etapa }
            if (n > 0) "${etapa.etiqueta}: $n" else null
        }
        return "Etapas WhatsApp (${registros.size} sticker(s)): " +
            conteo.joinToString(" · ") +
            ". RECIBIDO/REPRODUCCIÓN solo con confirmación externa real."
    }
}
