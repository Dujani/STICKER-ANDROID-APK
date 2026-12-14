package com.dujani.soundsticker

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

    private fun importFromUrlOnce(
        context: Context,
        url: String?
    ): StickerPackBuilder.Pack {
        if (url.isNullOrEmpty()) throw IOException("El enlace no es http/https")
        val uri = Uri.parse(url)
        val scheme = uri.scheme
        if (scheme == null || !(scheme.equals("https", true)
                    || scheme.equals("http", true))
        ) {
            throw IOException("El enlace no es http/https")
        }
        val temp = File(
            context.cacheDir,
            "import_" + System.nanoTime() + ".wastickers"
        )
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36"
        )
        connection.setRequestProperty("Accept-Encoding", "identity")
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
        ZipFile(zip).use { zipFile ->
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
            )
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

            val dir = StickerPackBuilder.dir(context, identifier)
            if (!dir.isDirectory && !dir.mkdirs()) {
                throw IOException("No se pudo crear la carpeta del pack")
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
            if (stickers.length() < PackValidator.MIN_STICKERS
                || stickers.length() > PackValidator.MAX_STICKERS
            ) {
                throw IOException(
                    "WhatsApp exige entre " + PackValidator.MIN_STICKERS +
                        " y " + PackValidator.MAX_STICKERS +
                        " stickers; el pack tiene " + stickers.length()
                )
            }
            var animatedCount = 0
            for (i in 0 until stickers.length()) {
                val item = stickers.getJSONObject(i)
                val imageFile = baseName(item.optString("image_file", ""))
                if (imageFile.isEmpty() || imageFile == "tray.png") continue
                val entry = zipFile.getEntry(imageFile) ?: continue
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
                    emoji = emojis.optString(0, emoji)
                }
                val accessibility = item.optString(
                    "accessibility_text",
                    "Sticker importado"
                )
                pack.stickers.add(
                    StickerPackBuilder.StickerFile(
                        imageFile,
                        emoji,
                        accessibility
                    )
                )
            }
            if (pack.stickers.isEmpty()) {
                throw IOException("Sin stickers válidos")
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
                for (i in 0 until sonidos.length()) {
                    val item = sonidos.getJSONObject(i)
                    val webpName = baseName(item.optString("webp", ""))
                    val audioName = baseName(item.optString("audio", ""))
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
            StickerPackBuilder.save(context, pack)
            return pack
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
        val bitmap = BitmapFactory.decodeFile(tray.absolutePath)
            ?: throw IOException("No se pudo leer la portada")
        val scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true)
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
            val data = input.readNBytes(MAX_MANIFEST_BYTES + 1)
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
