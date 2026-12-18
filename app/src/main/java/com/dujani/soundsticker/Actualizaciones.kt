/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.core.net.toUri
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

/**
 * Actualizaciones desde GitHub Releases.
 *
 * Solo se aceptan versiones ESTABLES (sin `prerelease` ni `draft`) más nuevas
 * que la instalada. Antes de ofrecer la instalación se comprueba:
 *
 * 1. arquitectura (nombre del APK y bibliotecas `lib/` reales);
 * 2. espacio libre suficiente en caché;
 * 3. SHA-256 publicado por GitHub (si el release no lo publica, no se instala);
 * 4. paquete y versión del APK descargado;
 * 5. firma idéntica a la app instalada.
 *
 * La instalación es una actualización normal del mismo paquete: Android
 * conserva los datos del usuario. Nunca se desinstala la app.
 */
object Actualizaciones {

    /** Repositorio público de releases. No se usan tokens ni credenciales. */
    const val REPOSITORIO = "Dujani/STICKER-ANDROID-APK"
    private const val API = "https://api.github.com/repos/$REPOSITORIO/releases?per_page=100"
    private const val MIN_ESPACIO_EXTRA = 32L * 1024 * 1024
    private const val MAX_BYTES = 250L * 1024 * 1024

    data class Info(
        val version: String,
        val etiqueta: String,
        val notas: String,
        val publicada: String,
        val apkNombre: String,
        val apkUrl: String,
        val tamano: Long,
        val sha256: String,
        /** Otros APK del mismo release, en orden de preferencia (77). */
        val alternativas: List<Info> = emptyList()
    )

    /**
     * Nombre legible para la interfaz: «LABORATORIO DE STICKERS -
     * <version> - DEPURACION/RELEASE». El archivo real descargado
     * conserva su nombre tecnico en el servidor y en cache.
     */
    fun nombreVisible(info: Info): String {
        val tipo = if (info.apkNombre.contains("debug", ignoreCase = true)) {
            "DEPURACI\u00d3N"
        } else {
            "RELEASE"
        }
        return "LABORATORIO DE STICKERS - " + info.version + " - " + tipo
    }

    private data class Release(val info: Info, val version: List<Int>)

    fun versionInstalada(context: Context): String = runCatchingSeguro {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: BuildConfig.VERSION_NAME

    fun versionCodeInstalado(context: Context): Long = runCatchingSeguro {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    }.getOrNull() ?: BuildConfig.VERSION_CODE.toLong()

    /**
     * Decisión pura de cuándo comprobar: al abrir/volver a primer plano
     * (forzar) se comprueba en cuanto, sin que la espera por un error
     * anterior la bloquee; solo frena una comprobación en curso o una
     * hecha hace menos de 5 s (onCreate+onResume no duplican).
     */
    fun debeComprobar(
        ahora: Long,
        ultima: Long,
        proxima: Long,
        forzar: Boolean,
        enCurso: Boolean
    ): Boolean {
        if (enCurso) return false
        if (ahora - ultima < 5_000L) return false
        if (forzar) return true
        return ahora >= proxima
    }

    /** Comparación semántica de versiones («v2.65.4» > «2.65.3»). null si no parsea. */
    fun compararVersiones(a: String, b: String): Int? {
        val na = versionNumerica(a) ?: return null
        val nb = versionNumerica(b) ?: return null
        return comparar(na, nb)
    }

    /** Busca la última versión estable más nueva. null = no hay actualización. */
    suspend fun comprobar(context: Context): Result<Info?> = withContext(Dispatchers.IO) {
        val resultado = runCatchingSeguro {
            // Paginación: se siguen los enlaces «next» de GitHub
            // (máx. 3 páginas) y se analiza el conjunto; un release
            // válido no queda fuera por estar en la segunda página.
            val paginas = mutableListOf<String>()
            var siguiente: String? = API
            var vueltas = 0
            while (siguiente != null && vueltas < 3) {
                val (cuerpo, enlaceSiguiente) = leerPagina(siguiente)
                paginas += cuerpo
                siguiente = enlaceSiguiente
                vueltas++
            }
            val abis = Build.SUPPORTED_ABIS.map { it.lowercase() }
            analizarPaginas(paginas, versionInstalada(context), abis)
        }
        // Informe automático: versión subida detectada (con notas) o
        // comprobación fallida, con anti-duplicados.
        resultado.fold(
            onSuccess = { info ->
                if (info != null) {
                    InformesApp.actualizacionDetectada(context, info)
                }
            },
            onFailure = { error ->
                InformesApp.comprobacionActualizacionFallida(context, error)
            }
        )
        resultado
    }

    /**
     * Núcleo de la detección, separado de la red para poder probarlo con el
     * JSON real de GitHub: devuelve el release estable más nuevo que la
     * versión instalada con un APK compatible y digest SHA-256 publicado.
     */
    fun analizarReleases(textoJson: String, versionActual: String, abis: List<String>): Info? {
        val array = JSONArray(textoJson)
        val actualNum = versionNumerica(versionActual) ?: return null
        var mejor: Release? = null
        for (i in 0 until array.length()) {
            val release = array.optJSONObject(i) ?: continue
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue
            val etiqueta = release.optString("tag_name").trim()
            val numeros = versionNumerica(etiqueta) ?: continue
            if (comparar(numeros, actualNum) <= 0) continue
            val candidatos = apksOrdenados(
                release.optJSONArray("assets") ?: JSONArray(), abis
            ).map { apk ->
                Info(
                    version = etiqueta.removePrefix("v").removePrefix("V"),
                    etiqueta = etiqueta,
                    notas = release.optString("body").trim(),
                    publicada = release.optString("published_at").trim(),
                    apkNombre = nombreAssetSeguro(apk.optString("name")),
                    apkUrl = apk.optString("browser_download_url"),
                    tamano = apk.optLong("size"),
                    sha256 = digestSha256(apk.optString("digest"))
                )
            }.filter {
                it.sha256.isNotBlank() && it.tamano in 1..MAX_BYTES &&
                    urlDescargaValida(it.apkUrl, esRedireccion = false)
            }
            if (candidatos.isEmpty()) continue
            val info = candidatos.first()
                .copy(alternativas = candidatos.drop(1))
            if (mejor == null || comparar(numeros, mejor!!.version) > 0) {
                mejor = Release(info, numeros)
            }
        }
        return mejor?.info
    }

    /**
     * La más reciente entre TODAS las páginas, aunque salte números:
     * antes se devolvía la primera página con alguna actualización,
     * sin comparar con las demás.
     */
    fun analizarPaginas(
        paginas: List<String>,
        versionActual: String,
        abis: List<String>
    ): Info? = paginas
        .mapNotNull { analizarReleases(it, versionActual, abis) }
        .maxWithOrNull { a, b ->
            compararVersiones(a.version, b.version) ?: 0
        }

    /** Puente bloqueante para la interfaz Views; se llama fuera del hilo principal. */
    fun comprobarAhora(context: Context): Result<Info?> =
        runBlocking { comprobar(context) }

    fun descargarAhora(context: Context, info: Info): Result<File> =
        runBlocking { descargar(context, info) }

    /**
     * Variantes sin `Result` para Java/Views. Lanzan una excepción con el
     * mensaje real; la interfaz nunca convierte un fallo en «al día».
     */
    @Throws(Exception::class)
    fun comprobarBloqueante(context: Context): Info? {
        val resultado = comprobarAhora(context)
        return resultado.getOrElse { throw it }
    }

    @Throws(Exception::class)
    fun descargarBloqueante(context: Context, info: Info): File {
        val resultado = descargarAhora(context, info)
        return resultado.getOrElse { throw it }
    }

    /** Progreso de descarga para la interfaz Views (Java). */
    fun interface ProgresoDescarga {
        fun onProgreso(descargados: Long, total: Long)
    }

    @Throws(Exception::class)
    fun descargarBloqueante(
        context: Context,
        info: Info,
        progreso: ProgresoDescarga
    ): File {
        val resultado = runBlocking {
            descargar(context, info) { descargados, total ->
                progreso.onProgreso(descargados, total)
            }
        }
        return resultado.getOrElse { throw it }
    }

    /** Porcentaje entero 0..100 de la descarga, sin pasarse nunca. */
    fun porcentajeDescarga(descargados: Long, total: Long): Int {
        if (total <= 0) return 0
        return ((descargados * 100) / total).toInt().coerceIn(0, 100)
    }

    // Estado único de descarga (78): una sola a la vez y cancelable de
    // verdad cerrando la conexión; cerrar el diálogo ya no deja el hilo
    // vivo abriendo el instalador por sorpresa.
    private val descargaEnCurso = AtomicBoolean(false)
    private val descargaCancelada = AtomicBoolean(false)
    @Volatile private var conexionActiva: HttpURLConnection? = null

    /** Cancela la descarga en curso, si la hay. */
    fun cancelarDescarga() {
        descargaCancelada.set(true)
        runCatchingSeguro { conexionActiva?.disconnect() }
    }

    fun hayDescargaEnCurso(): Boolean = descargaEnCurso.get()

    /**
     * Descarga el APK probando los candidatos del release en orden (77) y
     * devuelve solo un archivo que superó todas las pruebas.
     */
    suspend fun descargar(
        context: Context,
        info: Info,
        progreso: (Long, Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!descargaEnCurso.compareAndSet(false, true)) {
            return@withContext Result.failure(
                IllegalStateException("Ya hay una descarga de actualización en curso.")
            )
        }
        descargaCancelada.set(false)
        InformesApp.descargaIniciada(context, info)
        try {
            var ultimoError: Throwable? = null
            for (candidato in listOf(info) + info.alternativas) {
                if (descargaCancelada.get()) break
                val resultado = descargarUno(context, candidato, progreso)
                if (resultado.isSuccess) {
                    InformesApp.descargaCompletada(context, info)
                    return@withContext resultado
                }
                ultimoError = resultado.exceptionOrNull()
                if (descargaCancelada.get()) break
            }
            val fallo = if (descargaCancelada.get()) {
                IllegalStateException("Descarga cancelada.")
            } else {
                ultimoError ?: IllegalStateException("No se pudo descargar el APK.")
            }
            InformesApp.descargaFallida(context, info, fallo)
            Result.failure(fallo)
        } finally {
            conexionActiva = null
            descargaEnCurso.set(false)
        }
    }

    private suspend fun descargarUno(
        context: Context,
        info: Info,
        progreso: (Long, Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatchingSeguro {
            limpiarApksTemporales(context)
            val dir = File(context.cacheDir, "actualizaciones").apply { mkdirs() }
            val destino = File(dir, nombreAssetSeguro(info.apkNombre))
            val parcial = File(dir, destino.name + ".part")
            val libre = StatFs(dir.path).availableBytes
            if (libre < info.tamano + MIN_ESPACIO_EXTRA) {
                throw IllegalStateException(
                    "Espacio insuficiente: faltan " +
                        formatoBytes(info.tamano + MIN_ESPACIO_EXTRA - libre)
                )
            }
            if (!urlDescargaValida(info.apkUrl, esRedireccion = false)) {
                throw IllegalStateException(
                    "URL de descarga no permitida; no se descargó nada."
                )
            }
            // Redirecciones a mano: cada salto debe seguir en HTTPS
            // hacia GitHub o su CDN de assets.
            var urlActual = info.apkUrl
            var conexion: HttpURLConnection
            var saltos = 0
            while (true) {
                conexion = ConexionHttpsFijada(
                    URL(urlActual), seguirRedirecciones = false
                ).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = false
                    setRequestProperty(
                        "User-Agent",
                        "SoundStickerStudio/${BuildConfig.VERSION_NAME}"
                    )
                }
                val codigoSalto = conexion.responseCode
                if (codigoSalto in setOf(301, 302, 303, 307, 308)) {
                    val destinoSalto = conexion.getHeaderField("Location")
                    conexion.disconnect()
                    if (destinoSalto.isNullOrBlank() || ++saltos > 5 ||
                        !urlDescargaValida(
                            destinoSalto, esRedireccion = true
                        )
                    ) {
                        throw IllegalStateException(
                            "Redirección de descarga no permitida."
                        )
                    }
                    urlActual = destinoSalto
                    continue
                }
                break
            }
            conexionActiva = conexion
            try {
                if (descargaCancelada.get()) {
                    throw IllegalStateException("Descarga cancelada.")
                }
                if (conexion.responseCode !in 200..299) {
                    throw IllegalStateException("GitHub respondió ${conexion.responseCode}")
                }
                val total = if (conexion.contentLengthLong > 0) {
                    conexion.contentLengthLong
                } else info.tamano
                progreso(0, total)
                conexion.inputStream.use { entrada ->
                    parcial.outputStream().use { salida ->
                        val buffer = ByteArray(128 * 1024)
                        var leidos = 0L
                        var ultimoAviso = 0L
                        while (true) {
                            if (descargaCancelada.get()) {
                                throw IllegalStateException("Descarga cancelada.")
                            }
                            val n = entrada.read(buffer)
                            if (n < 0) break
                            salida.write(buffer, 0, n)
                            leidos += n
                            if (leidos - ultimoAviso > 512 * 1024) {
                                ultimoAviso = leidos
                                progreso(leidos, total)
                            }
                            if (leidos > MAX_BYTES) {
                                throw IllegalStateException("El APK supera el tamaño máximo")
                            }
                        }
                        progreso(leidos, total)
                        if (leidos != info.tamano) {
                            throw IllegalStateException(
                                "Descarga incompleta: $leidos de ${info.tamano} bytes"
                            )
                        }
                    }
                }
            } finally {
                if (conexionActiva === conexion) conexionActiva = null
                conexion.disconnect()
            }
            if (descargaCancelada.get()) {
                parcial.delete()
                throw IllegalStateException("Descarga cancelada.")
            }

            val hash = sha256Archivo(parcial)
            if (!hash.equals(info.sha256, ignoreCase = true)) {
                parcial.delete()
                throw IllegalStateException(
                    "SHA-256 no coincide.\nEsperado: ${info.sha256}\nObtenido: $hash"
                )
            }
            verificarPaquete(context, parcial, info.version)
            verificarArquitectura(parcial)
            if (destino.exists()) destino.delete()
            if (!parcial.renameTo(destino)) {
                parcial.copyTo(destino, overwrite = true)
                parcial.delete()
            }
            destino
        }
    }


    /**
     * Limpieza del APK temporal de actualización.
     *
     * Borra los APK que la propia app descargó para actualizarse y que ya
     * son residuo: versión menor o igual que la instalada (ya instalada o
     * superada), descargas parciales viejas y archivos que ni siquiera son
     * un APK de esta app. Se conserva un APK de versión superior a la
     * instalada, porque es el que permite reintentar la instalación si el
     * usuario la canceló o falló. Nunca toca archivos ajenos al
     * actualizador: solo mira las carpetas propias de actualización y, en
     * Descargas públicas, nombres exactos del asset publicado.
     *
     * Se llama al abrir la app, al recibir MY_PACKAGE_REPLACED (justo tras
     * instalar la actualización) y antes de descargar otra. Devuelve
     * cuántos archivos se borraron.
     */
    fun limpiarApksTemporales(context: Context): Int {
        var borrados = 0
        var bytes = 0L
        runCatchingSeguro {
            val instalada = versionNumerica(versionInstalada(context))
            val propias = listOfNotNull(
                File(context.cacheDir, "actualizaciones"),
                context.externalCacheDir?.let { File(it, "actualizaciones") },
                File(context.filesDir, "actualizaciones"),
                context.getExternalFilesDir(null)?.let { File(it, "actualizaciones") },
                context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            )
            for (dir in propias) {
                val archivos = dir.listFiles() ?: continue
                for (archivo in archivos) {
                    if (!archivo.isFile) continue
                    val nombre = archivo.name.lowercase()
                    if (!nombre.endsWith(".apk") && !nombre.endsWith(".apk.part")) continue
                    if (!PATRON_ASSET_APK.matches(archivo.name) &&
                        !nombre.endsWith(".apk.part")
                    ) continue
                    if (esResiduoApk(context, archivo, instalada)) {
                        val tamano = archivo.length()
                        if (archivo.delete()) { borrados++; bytes += tamano }
                    }
                }
            }
            // Descargas públicas NO se tocan (79): un APK con el mismo
            // nombre puede ser del usuario; solo se limpia lo descargado
            // por la app en sus carpetas propias.
        }
        if (borrados > 0) {
            android.util.Log.i(
                "Actualizaciones",
                "Limpieza de APK temporales: $borrados archivo(s) borrado(s), " +
                    formatoBytes(bytes) + " liberados."
            )
        }
        return borrados
    }

    private val PATRON_ASSET_APK =
        Regex("^StickerWhatsappAndroid-.+\\.apk(\\.part)?$", RegexOption.IGNORE_CASE)

    /** true si el archivo es residuo borrable del actualizador. */
    private fun esResiduoApk(
        context: Context,
        archivo: File,
        instalada: List<Int>?
    ): Boolean {
        val parcial = archivo.name.lowercase().endsWith(".part")
        if (parcial) {
            // Una parcial reciente puede ser una descarga en curso: solo se
            // borra si es vieja o de una versión ya instalada/superada.
            val vieja = System.currentTimeMillis() - archivo.lastModified() >
                60L * 60 * 1000
            if (vieja) return true
        }
        val version = versionDeNombreApk(archivo.name)
            ?: versionDeArchivoApk(context, archivo)
        if (version == null) {
            // Ni el nombre ni el paquete declaran versión de esta app:
            // en las carpetas del actualizador es residuo.
            return !parcial
        }
        if (instalada == null) return false
        // Superior a la instalada: se conserva para reintentar la instalación.
        return comparar(version, instalada) <= 0
    }

    /** Versión declarada en el nombre del asset («…-2.65.44-debug.apk»). */
    fun versionDeNombreApk(nombre: String): List<Int>? {
        val limpio = nombre.removeSuffix(".part")
        val coincidencia = Regex("-(\\d+\\.\\d+\\.\\d+)").find(limpio)
            ?: return null
        return versionNumerica(coincidencia.groupValues[1])
    }

    private fun versionDeArchivoApk(context: Context, archivo: File): List<Int>? {
        if (archivo.name.lowercase().endsWith(".part")) return null
        val info = runCatchingSeguro {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(archivo.absolutePath, 0)
        }.getOrNull() ?: return null
        if (info.packageName != context.packageName) return null
        return info.versionName?.let { versionNumerica(it) }
    }

    /** Abre el instalador del sistema; los datos se conservan. */
    fun instalar(context: Context, archivo: File): Result<Unit> {
        val resultado = runCatchingSeguro {
            // Reverificación justo antes de instalar: paquete, firma
            // idéntica, no depurable y versionCode mayor, aunque el
            // archivo hubiera cambiado tras la descarga.
            val versionArchivo = versionDeArchivoApk(context, archivo)
                ?.joinToString(".")
                ?: throw IllegalStateException(
                    "El archivo no es un APK válido; no se instala."
                )
            verificarPaquete(context, archivo, versionArchivo)
            verificarArquitectura(archivo)
            if (!context.packageManager.canRequestPackageInstalls()) {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        "package:${context.packageName}".toUri()
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                throw IllegalStateException(
                    "Permite «Instalar apps desconocidas» para SoundStickerStudio y vuelve a intentarlo."
                )
            }
            val uri = FileProvider.getUriForFile(
                context, SharedFileProvider.AUTHORITY, archivo
            )
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        // Informe automático de instalación iniciada o fallida; el
        // resultado final se confirma al abrir tras actualizar.
        resultado.fold(
            onSuccess = {
                val destino = versionDeArchivoApk(context, archivo)
                    ?.joinToString(".") ?: ""
                InformesApp.instalacionIniciada(context, destino)
            },
            onFailure = { error ->
                InformesApp.instalacionFallida(context, error)
            }
        )
        return resultado
    }

    @Throws(Exception::class)
    fun instalarBloqueante(context: Context, archivo: File) {
        instalar(context, archivo).getOrElse { throw it }
    }

    // ETag de la última respuesta de releases. La petición condicional
    // (If-None-Match) siempre pregunta al servidor, así que un release
    // recién subido se detecta al instante; si nada cambió, GitHub responde
    // 304 y esa respuesta no consume el límite de 60 consultas/hora.
    // ETag y cuerpo son una pareja: se leen/escriben bajo el mismo
    // bloqueo para que dos comprobaciones simultáneas no los crucen.
    private val bloqueoEtag = Any()
    // ETag y cuerpo POR URL: compartirlos entre páginas hacía que la
    // segunda página pudiera responder 304 con el cuerpo de la primera.
    private val etagPorUrl = mutableMapOf<String, String>()
    private val cuerpoPorUrl = mutableMapOf<String, String>()

    private fun leerUrl(url: String): String = leerPagina(url).first

    /** Lee una página y devuelve cuerpo + URL «next» si la hay. */
    private fun leerPagina(url: String): Pair<String, String?> {
        // Solo la API oficial del repositorio propio.
        val destino = URL(url)
        require(destino.protocol == "https" &&
            destino.host == "api.github.com" &&
            destino.path.startsWith("/repos/$REPOSITORIO/releases")) {
            "URL de comprobación no permitida"
        }
        val conexion = ConexionHttpsFijada(URL(url)).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "SoundStickerStudio/${BuildConfig.VERSION_NAME}")
            setRequestProperty("Cache-Control", "no-cache")
            synchronized(bloqueoEtag) { etagPorUrl[url] }?.let {
                setRequestProperty("If-None-Match", it)
            }
            useCaches = false
        }
        try {
            if (conexion.responseCode == 304) {
                synchronized(bloqueoEtag) { cuerpoPorUrl[url] }?.let {
                    return it to enlaceSiguiente(
                        conexion.getHeaderField("Link")
                    )
                }
                // 304 sin cuerpo guardado: se olvida el ETag y se pide
                // de nuevo sin condición, en vez de fallar como error.
                synchronized(bloqueoEtag) { etagPorUrl.remove(url) }
                conexion.disconnect()
                return leerPagina(url)
            }
            if (conexion.responseCode == 403 || conexion.responseCode == 429) {
                throw IllegalStateException(
                    "GitHub limitó temporalmente las consultas " +
                        "(${conexion.responseCode}). Inténtalo en unos minutos."
                )
            }
            if (conexion.responseCode != 200) {
                throw IllegalStateException("GitHub respondió ${conexion.responseCode}")
            }
            val cuerpo = conexion.inputStream.use { entrada ->
                val salida = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val leidos = entrada.read(buffer)
                    if (leidos < 0) break
                    salida.write(buffer, 0, leidos)
                    if (salida.size() > 8 * 1024 * 1024) {
                        throw IllegalStateException(
                            "La respuesta de GitHub es demasiado grande"
                        )
                    }
                }
                salida.toString(Charsets.UTF_8.name())
            }
            synchronized(bloqueoEtag) {
                conexion.getHeaderField("ETag")?.let {
                    etagPorUrl[url] = it
                }
                cuerpoPorUrl[url] = cuerpo
            }
            return cuerpo to enlaceSiguiente(
                conexion.getHeaderField("Link")
            )
        } finally {
            conexion.disconnect()
        }
    }

    /** Extrae la URL rel="next" de la cabecera Link (lógica pura). */
    fun enlaceSiguiente(link: String?): String? {
        if (link.isNullOrBlank()) return null
        for (parte in link.split(',')) {
            val trozos = parte.split(';').map { it.trim() }
            if (trozos.size < 2) continue
            if (trozos.any { it == "rel=\"next\"" }) {
                val url = trozos[0].trim().removeSurrounding("<", ">")
                // Solo paginación de la API oficial del repo propio.
                val destino = runCatchingSeguro { URL(url) }.getOrNull()
                if (destino != null && destino.protocol == "https" &&
                    destino.host == "api.github.com" &&
                    destino.path.startsWith(
                        "/repos/$REPOSITORIO/releases"
                    )
                ) return url
                return null
            }
        }
        return null
    }

    /**
     * Nombre de asset seguro (lógica pura): solo basename con
     * caracteres inofensivos y extensión .apk; cualquier ruta del
     * nombre publicado se descarta.
     */
    fun nombreAssetSeguro(nombre: String): String {
        val base = nombre.replace('\\', '/').substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
        return if (base.lowercase().endsWith(".apk") &&
            base.length in 5..120
        ) base else "actualizacion.apk"
    }

    /**
     * URL de descarga permitida (lógica pura): HTTPS al release del
     * repositorio propio en GitHub, o a los CDN de assets de GitHub
     * tras redirección.
     */
    fun urlDescargaValida(url: String, esRedireccion: Boolean): Boolean {
        val destino = runCatchingSeguro { URL(url) }.getOrNull() ?: return false
        if (destino.protocol != "https" || destino.userInfo != null) {
            return false
        }
        return if (!esRedireccion) {
            destino.host == "github.com" &&
                destino.path.startsWith(
                    "/$REPOSITORIO/releases/download/"
                )
        } else {
            destino.host in setOf(
                "github.com",
                "objects.githubusercontent.com",
                "release-assets.githubusercontent.com"
            )
        }
    }

    /**
     * APK compatibles ordenados (77): release siempre antes que debug
     * (un debug ni siquiera se instala: verificarPaquete lo rechaza) y,
     * a igualdad, la arquitectura más específica primero.
     */
    private fun apksOrdenados(assets: JSONArray, abis: List<String>): List<JSONObject> {
        val lista = ArrayList<Pair<Int, JSONObject>>()
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val nombre = asset.optString("name")
            if (!nombre.endsWith(".apk", ignoreCase = true)) continue
            if (!abiCompatibleNombre(nombre, abis)) continue
            var puntaje = when {
                nombre.contains("arm64", true) -> 4
                nombre.contains("universal", true) -> 3
                !nombre.contains("arm", true) &&
                    !nombre.contains("x86", true) -> 2
                else -> 1
            }
            if (nombre.contains("release", true)) puntaje += 50
            if (nombre.contains("debug", true)) puntaje -= 100
            lista.add(puntaje to asset)
        }
        return lista.sortedByDescending { it.first }.map { it.second }
    }

    private fun abiCompatibleNombre(nombre: String, abis: List<String>): Boolean {
        val n = nombre.lowercase()
        val soportadas = abis.map { it.lowercase() }
        // Marcas también sin sufijo («arm64» a secas): antes un APK
        // «…-arm64.apk» pasaba como universal en un equipo x86.
        val marcas = listOf(
            "arm64-v8a" to "arm64-v8a", "arm64" to "arm64-v8a",
            "armeabi-v7a" to "armeabi-v7a", "armeabi" to "armeabi-v7a",
            "x86_64" to "x86_64", "x86" to "x86"
        )
        val declaradas = marcas.filter { n.contains(it.first) }
            .map { it.second }.distinct()
        if (declaradas.isEmpty()) return true
        return declaradas.any { it in soportadas }
    }

    private fun verificarPaquete(context: Context, archivo: File, version: String) {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val nuevo = pm.getPackageArchiveInfo(
            archivo.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES
        ) ?: throw IllegalStateException("El archivo descargado no es un APK válido")
        if ((nuevo.applicationInfo?.flags ?: 0) and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        ) {
            throw IllegalStateException(
                "El APK es de depuración (debuggable); no se instala como actualización."
            )
        }
        if (nuevo.packageName != context.packageName) {
            throw IllegalStateException(
                "El APK pertenece a ${nuevo.packageName}, no a ${context.packageName}."
            )
        }
        @Suppress("DEPRECATION")
        val instalado = pm.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
        )
        val firmaNueva = huellasFirma(nuevo)
        val firmaActual = huellasFirma(instalado)
        if (firmaNueva.isEmpty() || firmaNueva != firmaActual) {
            throw IllegalStateException(
                "La firma del APK no coincide con la app instalada. " +
                    "No se instala una actualización no firmada por el mismo autor."
            )
        }
        if (nuevo.versionName != version) {
            throw IllegalStateException(
                "El APK declara ${nuevo.versionName} y el release anuncia $version."
            )
        }
        if (nuevo.longVersionCode <= instalado.longVersionCode) {
            throw IllegalStateException(
                "El APK tiene versionCode ${nuevo.longVersionCode} y la app instalada " +
                    "${instalado.longVersionCode}. Android no permite una actualización " +
                    "descendente; el release debe subir el versionCode."
            )
        }
    }

    private fun huellasFirma(info: android.content.pm.PackageInfo): Set<String> {
        val firmas = info.signingInfo?.apkContentsSigners ?: return emptySet()
        return firmas.map { sha256(it.toByteArray()) }.toSet()
    }

    private fun verificarArquitectura(archivo: File) {
        val soportadas = Build.SUPPORTED_ABIS.map { it.lowercase() }.toSet()
        val abis = LinkedHashSet<String>()
        ZipFile(archivo).use { zip ->
            val entradas = zip.entries()
            while (entradas.hasMoreElements()) {
                val nombre = entradas.nextElement().name
                if (!nombre.startsWith("lib/")) continue
                val partes = nombre.split('/')
                if (partes.size >= 3) abis.add(partes[1].lowercase())
            }
        }
        if (abis.isEmpty()) return // APK sin bibliotecas nativas
        if (abis.none { it in soportadas }) {
            throw IllegalStateException(
                "El APK es para ${abis.joinToString()} y este equipo usa " +
                    Build.SUPPORTED_ABIS.joinToString()
            )
        }
    }

    private fun versionNumerica(valor: String): List<Int>? {
        // Estricta: v2.65.64 y nada más. Antes cualquier dígito suelto
        // («2.65.64-beta1» → 2.65.64.1) contaba como versión válida.
        val limpio = valor.trim()
        if (!limpio.matches(Regex("[vV]?\\d+(\\.\\d+){1,3}"))) return null
        val partes = limpio.removePrefix("v").removePrefix("V")
            .split('.')
        if (partes.any { it.length > 6 }) return null
        return partes.map { it.toIntOrNull() ?: return null }
    }

    private fun comparar(a: List<Int>, b: List<Int>): Int {
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val va = a.getOrElse(i) { 0 }
            val vb = b.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun digestSha256(digest: String): String {
        val texto = digest.trim()
        return when {
            texto.startsWith("sha256:", true) -> texto.substring(7).trim()
            texto.matches(Regex("[0-9a-fA-F]{64}")) -> texto
            else -> ""
        }
    }

    private fun sha256Archivo(archivo: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        archivo.inputStream().use { entrada ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val n = entrada.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(java.util.Locale.US, it) }
    }

    private fun sha256(datos: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(datos)
            .joinToString("") { "%02x".format(java.util.Locale.US, it) }

    fun formatoBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 ->
            String.format(java.util.Locale.getDefault(), "%.2f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024))
        bytes >= 1024L -> String.format(java.util.Locale.getDefault(), "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    fun fechaLegible(iso: String): String {
        if (iso.length < 10) return iso
        return iso.substring(0, 10)
    }
}
