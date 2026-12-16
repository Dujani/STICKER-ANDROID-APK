/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.graphics.scale
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Importa un pack .wastickers desde una URL pública o desde un archivo/URI.
 *
 * Migrado de Java a Kotlin conservando el contrato público: las funciones se
 * exponen como métodos estáticos (`@JvmStatic`) para que el resto del proyecto,
 * todavía en Java, siga llamando a `PackImporter.importZip(...)` sin cambios.
 */
object PackImporter {

    private const val MAX_BYTES = 20L * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 1024 * 1024
    private const val MAX_ENTRY_BYTES = 1024 * 1024

    @JvmStatic
    @Throws(Exception::class)
    fun importFromUrl(context: Context, url: String?): StickerPackBuilder.Pack {
        var last: Exception? = null
        for (attempt in 0 until 2) {
            try {
                return importFromUrlOnce(context, url)
            } catch (e: Exception) {
                last = e
                try {
                    Thread.sleep(1500L * (attempt + 1))
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
        throw last ?: IOException("No se pudo descargar el pack")
    }

    /**
     * Solo HTTPS hacia un host público: un enlace no puede descargar de la
     * red local (localhost, LAN, link-local) ni en claro, ni llevar
     * credenciales incrustadas. La resolución, el bloqueo de direcciones
     * privadas y la fijación de la IP ocurren en [ConexionHttpsFijada],
     * que conecta a la IP validada con SNI y verificación de certificado
     * contra el host original (anti DNS-rebinding, residual 33).
     */
    @JvmStatic
    @Throws(IOException::class)
    fun validarUrlPublica(url: String?): URL {
        if (url.isNullOrEmpty()) throw IOException("El enlace está vacío")
        val destino = try {
            URL(url)
        } catch (e: Exception) {
            throw IOException("El enlace no es válido")
        }
        if (!"https".equals(destino.protocol, true)) {
            throw IOException("Solo se descargan enlaces HTTPS")
        }
        if (!destino.userInfo.isNullOrEmpty()) {
            throw IOException("El enlace lleva credenciales y se bloqueó")
        }
        val host = destino.host?.trim()?.lowercase()
        if (host.isNullOrEmpty() || host == "localhost" ||
            host.endsWith(".local") || host.endsWith(".localhost")
        ) {
            throw IOException("El enlace apunta a un destino local y se bloqueó")
        }
        return destino
    }

    /**
     * Abre la conexión HTTPS con la IP fijada tras validarla como
     * pública; cada redirección (máx. 3) repite validación, resolución,
     * fijación de IP, SNI y verificación de certificado en el nuevo
     * destino. Ver [ConexionHttpsFijada].
     */
    @JvmStatic
    @Throws(IOException::class)
    fun abrirConexionPublica(url: String?): HttpURLConnection {
        val conexion = ConexionHttpsFijada(validarUrlPublica(url))
        conexion.connectTimeout = 20_000
        conexion.readTimeout = 60_000
        conexion.connect()
        return conexion
    }

    private fun importFromUrlOnce(
        context: Context,
        url: String?
    ): StickerPackBuilder.Pack {
        val temp = File(
            context.cacheDir,
            "import_" + System.nanoTime() + ".wastickers"
        )
        val connection = abrirConexionPublica(url)
        try {
            val code = connection.responseCode
            if (code < 200 || code >= 300) throw IOException("HTTP $code")
            val declared = connection.contentLengthLong
            if (declared > MAX_BYTES) throw IOException("Archivo demasiado grande")
            var total = 0L
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { out ->
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } > 0) {
                        total += read
                        if (total > MAX_BYTES) {
                            throw IOException("Archivo demasiado grande")
                        }
                        out.write(buffer, 0, read)
                    }
                }
            }
            if (total == 0L) {
                throw IOException("El servidor devolvió un archivo vacío")
            }
            try {
                return importZip(context, temp, url)
            } finally {
                temp.delete()
            }
        } finally {
            connection.disconnect()
        }
    }

    @JvmStatic
    @Throws(Exception::class)
    fun importZip(
        context: Context,
        zip: File?,
        sourceUrl: String?
    ): StickerPackBuilder.Pack {
        if (zip == null || !zip.isFile) throw IOException("Archivo no encontrado")
        // Staging + sustitución atómica: el pack existente no se toca hasta
        // que el nuevo está extraído y validado por completo. Un fallo a
        // mitad ya no deja el pack anterior mezclado/corrupto.
        var staging: File? = null
        var respaldo: File? = null
        var destinoFinal: File? = null
        try {
        ZipFile(zip).use { zipFile ->
            val entradas = zipFile.entries().toList()
            if (entradas.size > 200) {
                throw IOException("El ZIP tiene demasiadas entradas (${entradas.size})")
            }
            val nombresEntradas = entradas.map { it.name }
            if (nombresEntradas.size != nombresEntradas.toSet().size) {
                throw IOException("El ZIP contiene entradas duplicadas")
            }
            val manifestEntry = zipFile.getEntry("manifest.json")
                ?: throw IOException("Falta manifest.json")
            val manifest = JSONObject(readEntry(zipFile, manifestEntry))

            var identifier = sanitize(manifest.optString("identifier", ""))
            if (identifier.isEmpty()) {
                identifier = "com.dujani.soundsticker.import." +
                    System.currentTimeMillis()
            }
            var name = manifest.optString("name", "Pack importado").trim()
            if (name.isEmpty()) name = "Pack importado"
            val publisher = manifest.optString(
                "publisher",
                "Laboratorio de stickers"
            ).trim().take(120)
                .ifBlank { "Laboratorio de stickers" }
            val trayName = baseName(
                manifest.optString("tray_image_file", "tray.png")
            )
            val animated = manifest.optBoolean("animated_sticker_pack", false)

            val pack = StickerPackBuilder.Pack()
            pack.id = identifier
            pack.name = if (name.length > 120) name.substring(0, 120) else name
            pack.publisher = publisher
            pack.trayFile = "tray.png"
            pack.animated = animated
            pack.imageDataVersion = 1
            pack.sourcePath = sourceUrl
            pack.sourceKey = sourceUrl
            pack.publicUrl = sourceUrl
            pack.createdAt = System.currentTimeMillis()

            // Colisión de identificador: reimportar el mismo pack lo
            // actualiza, pero un pack distinto con el mismo id no
            // pisa el existente; recibe un id único derivado.
            val existente = runCatchingSeguro {
                StickerPackBuilder.load(context, identifier)
            }.getOrNull()
            if (existente != null &&
                (existente.name != name ||
                    existente.publisher != publisher) &&
                existente.sourceKey != sourceUrl
            ) {
                identifier = identifier.take(100) + ".imp" +
                    Integer.toHexString(
                        (name + publisher +
                            System.currentTimeMillis()).hashCode()
                    )
                pack.id = identifier
            }
            destinoFinal = StickerPackBuilder.dir(context, identifier)
            val padre = destinoFinal!!.parentFile
                ?: throw IOException("Carpeta de packs no disponible")
            if (!padre.isDirectory && !padre.mkdirs()) {
                throw IOException("No se pudo crear la carpeta de packs")
            }
            staging = File(
                padre, ".staging-" + identifier.hashCode().toString(16) +
                    "-" + System.nanoTime())
            val dir = staging!!
            if (!dir.mkdirs()) {
                throw IOException("No se pudo crear la carpeta temporal del pack")
            }

            var tray = zipFile.getEntry(trayName)
            if (tray == null) tray = zipFile.getEntry("tray.png")
            if (tray == null) throw IOException("Falta la portada del pack")
            val trayFile = File(dir, "tray.png")
            extract(zipFile, tray, trayFile)
            normalizeTray(trayFile)

            val stickers: JSONArray = manifest.optJSONArray("stickers")
                ?: throw IOException("El pack no contiene stickers")
            if (stickers.length() == 0) {
                throw IOException("El pack no contiene stickers")
            }
            // Sin tope de 30 al importar el formato propio: ese límite
            // es solo del pack de bandeja de WhatsApp y se comprueba al
            // añadirlo allí. Sanidad anti-abuso: 10000.
            if (stickers.length() < PackValidator.MIN_STICKERS
                || stickers.length() > 10000
            ) {
                throw IOException(
                    "El pack tiene " + stickers.length() +
                        " stickers; mínimo " + PackValidator.MIN_STICKERS
                )
            }
            var animatedCount = 0
            val nombresVistos = HashSet<String>()
            for (i in 0 until stickers.length()) {
                val item = stickers.getJSONObject(i)
                val imageFile = baseName(item.optString("image_file", ""))
                if (imageFile.isEmpty() || imageFile == "tray.png" ||
                    !imageFile.lowercase().endsWith(".webp")
                ) {
                    throw IOException("El manifiesto declara un sticker sin archivo válido")
                }
                if (!nombresVistos.add(imageFile)) {
                    throw IOException("El manifiesto repite el sticker $imageFile")
                }
                val entry = zipFile.getEntry(imageFile)
                    ?: throw IOException("Falta en el ZIP el sticker declarado: $imageFile")
                val out = File(dir, imageFile)
                extract(zipFile, entry, out)
                val stickerAnimated = PackValidator.isAnimatedWebp(out)
                if (stickerAnimated) animatedCount++
                val max = if (stickerAnimated) {
                    PackValidator.ANIMATED_MAX_BYTES.toLong()
                } else {
                    PackValidator.STATIC_MAX_BYTES.toLong()
                }
                if (out.length() > max) {
                    throw IOException(
                        "«" + imageFile + "» ocupa " + (out.length() / 1024) +
                            " KB y el límite es " + (max / 1024) + " KB"
                    )
                }
                validateWebp(out)
                var emoji = "🎬"
                val emojis = item.optJSONArray("emojis")
                if (emojis != null && emojis.length() > 0) {
                    // Emoji acotado: un manifiesto no mete textos
                    // largos en el campo de emoji.
                    emoji = emojis.optString(0, emoji)
                        .take(16).ifBlank { emoji }
                }
                val accessibility = item.optString(
                    "accessibility_text",
                    "Sticker importado"
                ).trim().take(200).ifBlank { "Sticker importado" }
                pack.stickers.add(
                    StickerPackBuilder.StickerFile(
                        imageFile,
                        emoji,
                        accessibility
                    )
                )
            }
            if (pack.stickers.size < PackValidator.MIN_STICKERS ||
                pack.stickers.size > 10000
            ) {
                throw IOException(
                    "El pack importado tendría ${pack.stickers.size} stickers")
            }
            if (animatedCount != 0 && animatedCount != pack.stickers.size) {
                throw IOException("El pack mezcla stickers estáticos y animados")
            }
            pack.animated = animatedCount > 0
            // Pares con audio declarados en el manifiesto: se copian junto
            // al pack y se validan; antes se ignoraban y el pack importado
            // quedaba mudo aunque el ZIP llevara todos los Ogg.
            val sonidos = manifest.optJSONArray("sound_stickers")
            if (sonidos != null) {
                if (sonidos.length() > 10000) {
                    throw IOException(
                        "El manifiesto declara demasiados stickers " +
                            "con audio (" + sonidos.length() + ")"
                    )
                }
                // Espacio de nombres único: pares, stickers, portada
                // y manifiesto no pueden pisarse entre sí.
                val nombresUsados = HashSet(nombresVistos)
                nombresUsados += "tray.png"
                nombresUsados += "manifest.json"
                for (i in 0 until sonidos.length()) {
                    val item = sonidos.getJSONObject(i)
                    val webpName = baseName(item.optString("webp", ""))
                    val audioName = baseName(item.optString("audio", ""))
                    if (!webpName.lowercase().endsWith(".webp") ||
                        !audioName.lowercase().endsWith(".ogg")
                    ) {
                        throw IOException(
                            "Par con audio fuera de la lista permitida " +
                                "(.webp + .ogg): $webpName / $audioName"
                        )
                    }
                    if (!nombresUsados.add(webpName) ||
                        !nombresUsados.add(audioName)
                    ) {
                        throw IOException(
                            "Nombre repetido en el pack importado: " +
                                "$webpName / $audioName"
                        )
                    }
                    if (webpName.isEmpty() || audioName.isEmpty()) {
                        throw IOException(
                            "El manifiesto declara un sticker con audio sin nombres de archivo"
                        )
                    }
                    val webpEntry = zipFile.getEntry(webpName)
                        ?: throw IOException(
                            "Falta en el ZIP el WebP con audio declarado: $webpName"
                        )
                    val audioEntry = zipFile.getEntry(audioName)
                        ?: throw IOException(
                            "Falta en el ZIP el audio declarado: $audioName; " +
                                "no se importa el sticker mudo"
                        )
                    val webpOut = File(dir, webpName)
                    val audioOut = File(dir, audioName)
                    extract(zipFile, webpEntry, webpOut)
                    extract(zipFile, audioEntry, audioOut)
                    val errorPar = SoundStickerWriter.validarPar(webpOut, audioOut)
                    if (errorPar != null) {
                        throw IOException(
                            "Par con audio inválido al importar ($webpName): $errorPar"
                        )
                    }
                }
            }
            // Validación completa superada: sustitución atómica con
            // respaldo del anterior hasta confirmar el guardado.
            val destino = destinoFinal!!
            if (destino.exists()) {
                respaldo = File(
                    destino.parentFile,
                    ".respaldo-" + identifier.hashCode().toString(16) +
                        "-" + System.nanoTime())
                if (!destino.renameTo(respaldo)) {
                    throw IOException(
                        "No se pudo apartar el pack anterior; no se sobrescribió nada")
                }
            }
            if (!dir.renameTo(destino)) {
                respaldo?.let { it.renameTo(destino) }
                respaldo = null
                throw IOException("No se pudo instalar el pack importado")
            }
            staging = null
            try {
                StickerPackBuilder.save(context, pack)
            } catch (e: Exception) {
                // Rollback: fuera el nuevo, dentro el anterior.
                destino.deleteRecursively()
                respaldo?.let { it.renameTo(destino) }
                respaldo = null
                throw e
            }
            respaldo?.deleteRecursively()
            respaldo = null
            return pack
        }
        } catch (e: Exception) {
            staging?.deleteRecursively()
            // Si el respaldo quedó apartado y el destino no existe, se
            // restaura el pack anterior tal cual estaba.
            val destino = destinoFinal
            if (respaldo != null && destino != null && !destino.exists()) {
                respaldo!!.renameTo(destino)
            }
            throw e
        }
    }

    @Throws(IOException::class)
    private fun normalizeTray(tray: File) {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(tray.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw IOException("La portada no es una imagen válida")
        }
        if (options.outWidth == 96 && options.outHeight == 96 &&
            tray.length() <= PackValidator.TRAY_MAX_BYTES
        ) {
            return
        }
        // Bomba de imagen: muestreo por el lado mayor antes de
        // decodificar; nunca se materializa la imagen completa.
        val pixeles = options.outWidth.toLong() * options.outHeight
        if (pixeles > 64L * 1024 * 1024) {
            throw IOException(
                "La portada es demasiado grande: " +
                    options.outWidth + "×" + options.outHeight
            )
        }
        var muestra = 1
        while (maxOf(options.outWidth, options.outHeight) /
            (muestra * 2) >= 192
        ) {
            muestra *= 2
        }
        val opcionesDecodificar = BitmapFactory.Options().apply {
            inSampleSize = muestra
        }
        val bitmap = BitmapFactory.decodeFile(
            tray.absolutePath, opcionesDecodificar
        ) ?: throw IOException("No se pudo leer la portada")
        val scaled = bitmap.scale(96, 96)
        if (scaled !== bitmap) bitmap.recycle()
        try {
            FileOutputStream(tray).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            scaled.recycle()
        }
        if (tray.length() > PackValidator.TRAY_MAX_BYTES) {
            throw IOException("La portada supera 50 KB incluso a 96×96")
        }
    }

    @Throws(IOException::class)
    private fun validateWebp(file: File) {
        if (!file.isFile || file.length() == 0L || file.length() > 510_976) {
            throw IOException(
                "WebP inválido o mayor de 500 KB: " + file.name
            )
        }
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.absolutePath, options)
        if (options.outWidth != 512 || options.outHeight != 512) {
            throw IOException("El WebP no es 512×512: " + file.name)
        }
    }

    @Throws(IOException::class)
    private fun readEntry(zip: ZipFile, entry: ZipEntry): String {
        zip.getInputStream(entry).use { input ->
            val data = LecturaLimitada.leerHasta(input, MAX_MANIFEST_BYTES + 1)
            if (data.size > MAX_MANIFEST_BYTES) {
                throw IOException("manifest.json demasiado grande")
            }
            return String(data, StandardCharsets.UTF_8)
        }
    }

    @Throws(IOException::class)
    private fun extract(zip: ZipFile, entry: ZipEntry, destination: File) {
        zip.getInputStream(entry).use { input ->
            FileOutputStream(destination).use { out ->
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                var read: Int
                while (input.read(buffer).also { read = it } > 0) {
                    total += read
                    if (total > MAX_ENTRY_BYTES) {
                        throw IOException(
                            "Entrada del ZIP demasiado grande: " + entry.name
                        )
                    }
                    out.write(buffer, 0, read)
                }
            }
        }
    }

    /** Solo el nombre base: evita rutas absolutas y ZIP Slip. */
    fun baseName(value: String?): String {
        if (value == null) return ""
        var clean = value.replace('\\', '/')
        val slash = clean.lastIndexOf('/')
        if (slash >= 0) clean = clean.substring(slash + 1)
        clean = clean.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (clean == ".." || clean == ".") return ""
        return if (clean.length > 120) clean.substring(0, 120) else clean
    }

    fun sanitize(value: String?): String {
        if (value == null) return ""
        val clean = value.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (clean == ".." || clean == ".") return ""
        return if (clean.length > 120) clean.substring(0, 120) else clean
    }
}
