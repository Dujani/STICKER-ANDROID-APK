/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Direcciones que un enlace externo nunca puede alcanzar: privadas,
 * de bucle, enlace-local, CGNAT, reservadas y de documentación.
 * Se comprueban TODAS las direcciones resueltas: si una sola es
 * privada, el enlace se bloquea entero.
 */
object DireccionesPublicas {

    fun esPublica(direccion: InetAddress): Boolean {
        if (direccion.isLoopbackAddress || direccion.isSiteLocalAddress ||
            direccion.isLinkLocalAddress || direccion.isMulticastAddress ||
            direccion.isAnyLocalAddress
        ) {
            return false
        }
        val b = direccion.address
        return when (b.size) {
            4 -> esPublicaIpv4(b)
            16 -> esPublicaIpv6(b)
            else -> false
        }
    }

    private fun u(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF

    private fun esPublicaIpv4(b: ByteArray): Boolean {
        val a = u(b, 0)
        val c = u(b, 1)
        val d = u(b, 2)
        return when {
            a == 0 -> false // 0.0.0.0/8 «esta red»
            a == 10 -> false // privada
            a == 100 && c in 64..127 -> false // 100.64.0.0/10 CGNAT
            a == 127 -> false // bucle
            a == 169 && c == 254 -> false // enlace-local
            a == 172 && c in 16..31 -> false // privada
            a == 192 && c == 0 && d == 0 -> false // 192.0.0.0/24
            a == 192 && c == 0 && d == 2 -> false // TEST-NET-1
            a == 192 && c == 88 && d == 99 -> false // 6to4 relay (obsoleto)
            a == 192 && c == 168 -> false // privada
            a == 198 && c in 18..19 -> false // 198.18.0.0/15 benchmarking
            a == 198 && c == 51 && d == 100 -> false // TEST-NET-2
            a == 203 && c == 0 && d == 113 -> false // TEST-NET-3
            a >= 240 -> false // reservado / difusión
            else -> true
        }
    }

    private fun esPublicaIpv6(b: ByteArray): Boolean {
        val a = u(b, 0)
        val c = u(b, 1)
        return when {
            b.all { it.toInt() == 0 } -> false // ::
            b.dropLast(1).all { it.toInt() == 0 } &&
                u(b, 15) == 1 -> false // ::1
            a == 0xFE && (c and 0xC0) == 0x80 -> false // fe80::/10
            (a and 0xFE) == 0xFC -> false // fc00::/7 única local
            a == 0xFF -> false // multidifusión
            a == 0x20 && c == 0x01 && u(b, 2) == 0x0D &&
                u(b, 3) == 0xB8 -> false // 2001:db8::/32 documentación
            a == 0x00 && c == 0x64 && u(b, 2) == 0xFF &&
                u(b, 3) == 0x9B -> false // 64:ff9b::/96 NAT64 (incrusta IPv4)
            a == 0x20 && c == 0x02 -> false // 2002::/16 6to4 (incrusta IPv4)
            // IPv4 incrustada (::ffff:a.b.c.d): manda la IPv4 interna.
            b.take(10).all { it.toInt() == 0 } &&
                u(b, 10) == 0xFF && u(b, 11) == 0xFF ->
                esPublicaIpv4(b.copyOfRange(12, 16))
            a == 0x01 && b.drop(1).take(7).all { it.toInt() == 0 } ->
                false // 100::/64 descarte
            a == 0x20 && c == 0x01 && u(b, 2) == 0x00 &&
                u(b, 3) == 0x02 -> false // 2001:2::/48 benchmarking
            a == 0x20 && c == 0x01 && u(b, 2) == 0x00 &&
                (u(b, 3) and 0xF0) == 0x10 ->
                false // 2001:10::/28 ORCHID (obsoleto)
            a == 0x20 && c == 0x01 && u(b, 2) == 0x00 &&
                (u(b, 3) and 0xF0) == 0x20 ->
                false // 2001:20::/28 ORCHIDv2
            a == 0x3F && (c and 0xF0) == 0xF0 ->
                false // 3fff::/20 documentación
            a == 0x5F && c == 0x00 -> false // 5f00::/16 SRv6
            a == 0xFE && (c and 0xC0) == 0xC0 ->
                false // fec0::/10 local de sitio (obsoleto)
            a == 0x00 && c == 0x64 && u(b, 2) == 0xFF &&
                u(b, 3) == 0x9B && u(b, 4) == 0x00 && u(b, 5) == 0x01 ->
                false // 64:ff9b:1::/48 NAT64 local
            else -> true
        }
    }
}

/**
 * Conexión HTTPS con la IP fijada (anti DNS-rebinding, residual 33).
 *
 * Antes se resolvía el host para comprobar que era público y después
 * `HttpURLConnection` volvía a resolverlo al conectar: entre ambas
 * resoluciones el DNS podía cambiar a una IP privada (TOCTOU). Ahora:
 *
 * 1. se resuelve UNA vez y se exige que todas las direcciones sean
 *    públicas ([DireccionesPublicas]);
 * 2. se conecta el socket TCP directamente a una de esas IP fijadas,
 *    sin una segunda resolución;
 * 3. el TLS se negocia sobre ese socket con SNI = host original y
 *    verificación de nombre de host HTTPS contra el certificado
 *    (`endpointIdentificationAlgorithm` + verificador por defecto),
 *    así el certificado debe ser válido para el host del enlace, no
 *    para la IP;
 * 4. la petición HTTP/1.1 lleva `Host:` con el host original;
 * 5. cada redirección repite todo el proceso (resolver, bloquear
 *    privadas, fijar IP, SNI y verificación) en el nuevo destino.
 *
 * Se expone como [HttpURLConnection] para no cambiar a los llamantes
 * (importación de packs y de medios desde enlace).
 */
class ConexionHttpsFijada(
    url: URL,
    private val seguirRedirecciones: Boolean = true
) : HttpURLConnection(url) {

    private var socket: SSLSocket? = null
    private var entrada: BufferedInputStream? = null
    private var cuerpo: InputStream? = null
    private val cabeceras = LinkedHashMap<String, MutableList<String>>()
    // Plazo absoluto de toda la operación (conexión + cabeceras +
    // cuerpo): un servidor que gotea bytes no retiene para siempre.
    private var plazoAbsolutoMs: Long = 0

    private fun restanteMs(): Int {
        val restante = plazoAbsolutoMs - System.currentTimeMillis()
        if (restante <= 0) {
            throw IOException("El enlace superó el plazo total de descarga")
        }
        return restante.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    init {
        connectTimeout = 20_000
        readTimeout = 60_000
        instanceFollowRedirects = false
    }

    override fun connect() {
        if (connected) return
        plazoAbsolutoMs = System.currentTimeMillis() + 180_000L
        var actual = url
        for (salto in 0..3) {
            val destino = abrirUnaVez(actual)
            if (seguirRedirecciones && destino.codigo in REDIRECCIONES) {
                val location = destino.cabeceras["location"]
                    ?.firstOrNull()
                destino.cerrar()
                if (location.isNullOrEmpty() || salto == 3) {
                    throw IOException("El enlace redirige demasiadas veces")
                }
                // Cada salto se valida y se fija de nuevo, sin excepción.
                actual = PackImporter.validarUrlPublica(
                    URL(actual, location).toString()
                )
                continue
            }
            socket = destino.socket
            entrada = destino.entrada
            responseCode = destino.codigo
            responseMessage = destino.mensaje
            cabeceras.clear()
            cabeceras.putAll(destino.cabeceras)
            cuerpo = EntradaConPlazo(cuerpoDe(destino))
            connected = true
            return
        }
        throw IOException("El enlace redirige demasiadas veces")
    }

    private class Respuesta(
        val socket: SSLSocket,
        val entrada: BufferedInputStream,
        val codigo: Int,
        val mensaje: String,
        val cabeceras: Map<String, MutableList<String>>
    ) {
        fun cerrar() {
            runCatchingSeguro { entrada.close() }
            runCatchingSeguro { socket.close() }
        }
    }

    private fun abrirUnaVez(destino: URL): Respuesta {
        val host = destino.host.lowercase()
        val puerto = if (destino.port > 0) destino.port else 443
        val direcciones = try {
            InetAddress.getAllByName(host)
        } catch (e: Exception) {
            throw IOException("No se pudo resolver el host del enlace: $host")
        }
        if (direcciones.isEmpty() ||
            direcciones.any { !DireccionesPublicas.esPublica(it) }
        ) {
            throw IOException(
                "El enlace apunta a una dirección privada y se bloqueó"
            )
        }
        var ultimoError: IOException? = null
        for (direccion in direcciones) {
            try {
                return abrirEnIp(destino, host, puerto, direccion)
            } catch (e: IOException) {
                ultimoError = e
            }
        }
        throw ultimoError
            ?: IOException("No se pudo conectar con el host del enlace: $host")
    }

    private fun abrirEnIp(
        destino: URL,
        host: String,
        puerto: Int,
        direccion: InetAddress
    ): Respuesta {
        // TCP directo a la IP fijada: aquí no hay segunda resolución DNS.
        val plano = Socket()
        try {
            plano.connect(
                InetSocketAddress(direccion, puerto),
                minOf(connectTimeout, restanteMs()).coerceAtLeast(1_000)
            )
            plano.soTimeout =
                minOf(readTimeout, restanteMs()).coerceAtLeast(1_000)
            val fabrica = SSLSocketFactory.getDefault() as SSLSocketFactory
            val tls = fabrica.createSocket(
                plano, host, puerto, true
            ) as SSLSocket
            try {
                tls.soTimeout =
                    minOf(readTimeout, restanteMs()).coerceAtLeast(1_000)
                tls.enabledProtocols = tls.supportedProtocols.filter {
                    it == "TLSv1.2" || it == "TLSv1.3"
                }.toTypedArray().ifEmpty { tls.enabledProtocols }
                val parametros = SSLParameters().apply {
                    // SNI con el host original (no con la IP fijada).
                    if (!esIpLiteral(host)) {
                        serverNames = listOf(SNIHostName(host))
                    }
                    endpointIdentificationAlgorithm = "HTTPS"
                }
                tls.sslParameters = parametros
                tls.startHandshake()
                // Verificación explícita del certificado contra el host
                // original, además de la del handshake.
                val verificador =
                    HttpsURLConnection.getDefaultHostnameVerifier()
                if (!verificador.verify(host, tls.session)) {
                    throw IOException(
                        "El certificado no es válido para el host $host"
                    )
                }
                val ruta = buildString {
                    append(destino.path.ifEmpty { "/" })
                    if (!destino.query.isNullOrEmpty()) {
                        append('?').append(destino.query)
                    }
                }
                val hostCabecera = if (puerto == 443) {
                    host
                } else {
                    "$host:$puerto"
                }
                // Método y cabeceras del llamante (Accept, Range,
                // If-None-Match, User-Agent propio…): sin esto la
                // conexión fijada solo servía para GET pelados y las
                // demás descargas seguían resolviendo DNS dos veces.
                val metodo = if (requestMethod == "HEAD") "HEAD" else "GET"
                val peticion = buildString {
                    append(metodo).append(' ').append(ruta)
                    append(" HTTP/1.1\r\n")
                    append("Host: ").append(hostCabecera).append("\r\n")
                    var agentePropio = false
                    for ((nombre, valores) in requestProperties) {
                        if (nombre.equals("Host", true) ||
                            nombre.equals("Connection", true) ||
                            nombre.equals("Accept-Encoding", true)
                        ) continue
                        if (nombre.equals("User-Agent", true)) {
                            agentePropio = true
                        }
                        for (valor in valores) {
                            append(nombre).append(": ").append(valor)
                            append("\r\n")
                        }
                    }
                    if (!agentePropio) {
                        append("User-Agent: Mozilla/5.0 (Linux; ")
                        append("Android 16) AppleWebKit/537.36\r\n")
                    }
                    append("Accept-Encoding: identity\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }
                tls.outputStream.write(
                    peticion.toByteArray(Charsets.US_ASCII)
                )
                tls.outputStream.flush()
                val entrada = BufferedInputStream(tls.inputStream)
                val lineaEstado = leerLinea(entrada)
                    ?: throw IOException("El servidor no respondió")
                val partes = lineaEstado.split(' ', limit = 3)
                val codigo = partes.getOrNull(1)?.toIntOrNull()
                    ?: throw IOException(
                        "Respuesta no válida del servidor: $lineaEstado"
                    )
                val mensaje = partes.getOrNull(2) ?: ""
                val cabeceras = LinkedHashMap<String, MutableList<String>>()
                var totalCabeceras = 0
                var bytesCabeceras = 0
                while (true) {
                    // Límites totales de cabeceras, no solo por línea.
                    if (++totalCabeceras > 100) {
                        throw IOException("Demasiadas cabeceras de respuesta")
                    }
                    restanteMs()
                    val linea = leerLinea(entrada) ?: break
                    bytesCabeceras += linea.length
                    if (bytesCabeceras > 65_536) {
                        throw IOException("Cabeceras de respuesta demasiado grandes")
                    }
                    if (linea.isEmpty()) break
                    val separador = linea.indexOf(':')
                    if (separador <= 0) continue
                    val nombre = linea.substring(0, separador)
                        .trim().lowercase()
                    val valor = linea.substring(separador + 1).trim()
                    cabeceras.getOrPut(nombre) { mutableListOf() }
                        .add(valor)
                }
                return Respuesta(tls, entrada, codigo, mensaje, cabeceras)
            } catch (e: IOException) {
                runCatchingSeguro { tls.close() }
                throw e
            }
        } catch (e: IOException) {
            runCatchingSeguro { plano.close() }
            throw e
        }
    }

    private fun cuerpoDe(respuesta: Respuesta): InputStream {
        val codificacion = respuesta.cabeceras["transfer-encoding"]
            ?.joinToString(",")?.lowercase() ?: ""
        if (codificacion.contains("chunked")) {
            return EntradaPorTrozos(respuesta.entrada)
        }
        val longitud = respuesta.cabeceras["content-length"]
            ?.firstOrNull()?.toLongOrNull()
        return if (longitud != null && longitud >= 0) {
            EntradaLimitada(respuesta.entrada, longitud)
        } else {
            respuesta.entrada
        }
    }

    private fun leerLinea(entrada: InputStream): String? {
        val salida = ByteArrayOutputStream()
        var anterior = -1
        while (true) {
            val b = entrada.read()
            if (b < 0) {
                return if (salida.size() == 0) {
                    null
                } else {
                    salida.toString(Charsets.ISO_8859_1.name())
                }
            }
            if (b == '\n'.code) {
                val bytes = salida.toByteArray()
                val fin = if (anterior == '\r'.code) {
                    bytes.size - 1
                } else {
                    bytes.size
                }
                return String(bytes, 0, fin, Charsets.ISO_8859_1)
            }
            salida.write(b)
            anterior = b
            if (salida.size() > 16_384) {
                throw IOException("Cabecera de respuesta demasiado larga")
            }
        }
    }

    private fun esIpLiteral(host: String): Boolean =
        host.contains(':') || host.all { it.isDigit() || it == '.' }

    /**
     * El getResponseCode() heredado traga la IOException de connect() y
     * luego busca la línea de estado en getHeaderField(0), que aquí no
     * existe: un fallo de red (DNS, TLS, sin conexión) volvía como
     * «respondió -1» y el llamante no podía distinguir red caída de un
     * 404 real. Aquí el fallo de conexión se propaga tal cual y el
     * código devuelto es siempre el de la respuesta recibida.
     */
    override fun getResponseCode(): Int {
        connect()
        return super.getResponseCode()
    }

    override fun getInputStream(): InputStream {
        connect()
        return cuerpo ?: throw IOException("Sin respuesta del servidor")
    }

    override fun getHeaderField(nombre: String?): String? {
        if (!connected) runCatchingSeguro { connect() }
        return nombre?.let { cabeceras[it.lowercase()]?.firstOrNull() }
    }

    override fun getContentLengthLong(): Long =
        getHeaderField("content-length")?.toLongOrNull() ?: -1L

    override fun getHeaderFields(): Map<String, List<String>> {
        if (!connected) runCatchingSeguro { connect() }
        return cabeceras
    }

    override fun disconnect() {
        runCatchingSeguro { cuerpo?.close() }
        runCatchingSeguro { entrada?.close() }
        runCatchingSeguro { socket?.close() }
        cuerpo = null
        entrada = null
        socket = null
        connected = false
    }

    override fun usingProxy(): Boolean = false

    /** Cuerpo con plazo absoluto: el goteo no retiene la descarga. */
    private inner class EntradaConPlazo(
        entrada: InputStream
    ) : FilterInputStream(entrada) {
        override fun read(): Int {
            restanteMs()
            return super.read()
        }

        override fun read(
            buffer: ByteArray, offset: Int, length: Int
        ): Int {
            restanteMs()
            return super.read(buffer, offset, length)
        }
    }

    /** Cuerpo con Content-Length: nunca lee más de lo declarado. */
    private class EntradaLimitada(
        entrada: InputStream,
        private var restante: Long
    ) : FilterInputStream(entrada) {
        override fun read(): Int {
            if (restante <= 0) return -1
            val b = super.read()
            if (b >= 0) restante--
            return b
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (restante <= 0) return -1
            val leidos = super.read(
                buffer, offset, minOf(length.toLong(), restante).toInt()
            )
            if (leidos > 0) restante -= leidos
            return leidos
        }
    }

    /** Cuerpo «chunked» HTTP/1.1, con tráileres descartados. */
    private class EntradaPorTrozos(
        private val entrada: BufferedInputStream
    ) : InputStream() {
        private var restanteTrozo = 0L
        private var terminado = false

        private fun siguienteTrozo(): Boolean {
            if (terminado) return false
            val linea = leerLineaCruda() ?: run {
                terminado = true
                return false
            }
            val tamano = linea.substringBefore(';').trim()
                .toLongOrNull(16)
            if (tamano == null || tamano < 0) {
                throw IOException("Respuesta por trozos no válida")
            }
            if (tamano == 0L) {
                // Tráileres hasta la línea vacía.
                while (true) {
                    val trailer = leerLineaCruda() ?: break
                    if (trailer.isEmpty()) break
                }
                terminado = true
                return false
            }
            restanteTrozo = tamano
            return true
        }

        private fun leerLineaCruda(): String? {
            val salida = ByteArrayOutputStream()
            while (true) {
                val b = entrada.read()
                if (b < 0) {
                    return if (salida.size() == 0) {
                        null
                    } else {
                        salida.toString(Charsets.ISO_8859_1.name())
                            .trimEnd('\r')
                    }
                }
                if (b == '\n'.code) {
                    return salida.toString(Charsets.ISO_8859_1.name())
                        .trimEnd('\r')
                }
                salida.write(b)
                if (salida.size() > 16_384) {
                    throw IOException("Línea de respuesta demasiado larga")
                }
            }
        }

        override fun read(): Int {
            val buffer = ByteArray(1)
            val leidos = read(buffer, 0, 1)
            return if (leidos < 0) -1 else buffer[0].toInt() and 0xFF
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (restanteTrozo == 0L && !siguienteTrozo()) return -1
            val leidos = entrada.read(
                buffer, offset,
                minOf(length.toLong(), restanteTrozo).toInt()
            )
            if (leidos < 0) {
                terminado = true
                return -1
            }
            restanteTrozo -= leidos
            if (restanteTrozo == 0L) {
                // CRLF que cierra el trozo.
                leerLineaCruda()
            }
            return leidos
        }

        override fun close() {
            entrada.close()
        }
    }

    private companion object {
        val REDIRECCIONES = setOf(301, 302, 303, 307, 308)
    }
}
