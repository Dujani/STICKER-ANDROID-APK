package com.dujani.soundsticker

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Vistas de vista previa reutilizables para packs y stickers.
 *
 * Migrado a Kotlin en la fase 3 de Compose conservando la API clásica
 * ([bind], [bindAsync], [summary], [rounded], [dp]) para la pantalla
 * principal Java y añadiendo los equivalentes Compose
 * ([PackSummaryCompose], [StickerImageCompose]) con los mismos tamaños,
 * textos y decodificación asíncrona.
 */
object PackPreview {

    /** Clave de identidad de un archivo para vistas previas (84). */
    fun claveArchivo(file: File?): String =
        if (file == null) "sin-archivo"
        else "${file.absolutePath}|${file.length()}|${file.lastModified()}"

    /**
     * Número de par de un sticker por su nombre interno:
     * sticker_50.webp y sound_sticker_50.webp son el par 50.
     * Lógica pura.
     */
    internal fun numeroParDeNombre(nombre: String): Int? {
        val base = nombre.substringBeforeLast('.')
        val digitos = base.takeLastWhile { it.isDigit() }
        if (digitos.isEmpty()) return null
        val prefijo = base.dropLast(digitos.length)
        return if (prefijo == "sticker_" || prefijo == "sound_sticker_") {
            digitos.toIntOrNull()
        } else {
            null
        }
    }

    /** Texto meta del pack (lógica pura, probable en JVM). */
    internal fun textoMetaPack(
        total: Int,
        conAudio: Int,
        animado: Boolean,
        dimensiones: String?,
        publisher: String
    ): String {
        val tipo = when {
            animado && conAudio > 0 -> "animados con audio en $conAudio"
            animado -> "animados sin audio"
            else -> "imágenes"
        }
        val sustantivo = if (total == 1) "sticker" else "stickers"
        return "$total $sustantivo · $tipo" +
            (dimensiones?.let { " · $it" } ?: "") + " · " + publisher
    }

    /**
     * Meta real del pack (84): audio y dimensiones se comprueban en los
     * archivos, no se afirman «sin audio» ni «512×512» sin mirar.
     *
     * El audio se cuenta SOLO en los stickers de ESTA vista, par a
     * par y validado (hash EXIF del Ogg + duración WebP = duración
     * audio): la vista individual de REENVIAR ÚLTIMO comparte carpeta
     * con el pack completo y antes contaba los 50 .ogg de la carpeta
     * para 1 sticker («1 stickers · animados con audio en 50»). En
     * el menú de creación/STICKER CON AUDIO, con los 50 stickers en
     * la vista, dice «50 stickers · animados con audio en 50» solo
     * si los 50 pares validan íntegros y sincronizados.
     */
    fun metaPack(dir: File, pack: StickerPackBuilder.Pack): String {
        val conAudio = pack.stickers.indices.count { indice ->
            val sticker = pack.stickers[indice]
            val numero = numeroParDeNombre(sticker.fileName)
                ?: (indice + 1)
            val webpPar = File(dir, "sound_sticker_$numero.webp")
            val oggPar = File(dir, "sound_sticker_$numero.ogg")
            val (webp, ogg) = if (webpPar.isFile && oggPar.isFile) {
                webpPar to oggPar
            } else {
                // Pack importado con otro nombre: par por mismo nombre.
                File(dir, sticker.fileName) to File(
                    dir,
                    sticker.fileName.substringBeforeLast('.') + ".ogg"
                )
            }
            webp.isFile && ogg.isFile &&
                SoundStickerWriter.validarPar(webp, ogg, false) == null
        }
        val primero = pack.stickers.firstOrNull()
            ?.let { File(dir, it.fileName) }?.takeIf { it.isFile }
        val dimensiones = primero?.let {
            val opciones = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(it.absolutePath, opciones)
            if (opciones.outWidth > 0 && opciones.outHeight > 0) {
                "${opciones.outWidth}×${opciones.outHeight}"
            } else null
        }
        return textoMetaPack(
            pack.stickers.size, conAudio, pack.animated,
            dimensiones, pack.publisher
        )
    }

    private val DECODIFICADOR: ExecutorService =
        Executors.newFixedThreadPool(2)

    /**
     * Igual que [bind] pero decodificando fuera del hilo principal:
     * abrir un menú no debe congelarse decodificando la vista previa
     * animada ni las miniaturas del pack.
     */
    @JvmStatic
    fun bindAsync(view: ImageView?, file: File?, animate: Boolean, sizeDp: Int) {
        if (view == null || file == null || !file.isFile) return
        // Huella completa (84): mismo path con contenido nuevo no es la
        // misma imagen.
        val ruta = claveArchivo(file)
        view.tag = ruta
        DECODIFICADOR.execute {
            val imagen = decode(view, file, animate, sizeDp) ?: return@execute
            view.post {
                if (ruta != view.tag) return@post
                if (imagen is Drawable) {
                    view.setImageDrawable(imagen)
                    if (imagen is AnimatedImageDrawable) {
                        imagen.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        imagen.start()
                    }
                } else if (imagen is Bitmap) {
                    view.setImageBitmap(imagen)
                }
            }
        }
    }

    private fun decode(
        view: ImageView,
        file: File,
        animate: Boolean,
        sizeDp: Int
    ): Any? {
        val targetPx = maxOf(
            1,
            Math.round(sizeDp * view.resources.displayMetrics.density)
        )
        if (animate) {
            try {
                val source = ImageDecoder.createSource(file)
                return ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    if (width > 0 && height > 0) {
                        val scale = minOf(
                            targetPx.toFloat() / width,
                            targetPx.toFloat() / height
                        )
                        decoder.setTargetSize(
                            maxOf(1, Math.round(width * scale)),
                            maxOf(1, Math.round(height * scale))
                        )
                    }
                }
            } catch (ignored: Exception) {
            }
        }
        return try {
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.absolutePath, options)
            var sample = 1
            val side = maxOf(options.outWidth, options.outHeight)
            while (side / (sample * 2) >= targetPx) sample *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = sample
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (ignored: Exception) {
            null
        }
    }

    @JvmStatic
    fun summary(
        activity: Activity,
        pack: StickerPackBuilder.Pack
    ): LinearLayout {
        val palette = ThemeManager.load(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL

        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL

        val tray = ImageView(activity)
        tray.scaleType = ImageView.ScaleType.CENTER_CROP
        tray.background = rounded(activity, palette.card, 12f)
        bindAsync(
            tray,
            File(
                StickerPackBuilder.dir(activity, pack.id),
                pack.trayFile ?: "tray.png"
            ),
            false,
            56
        )
        head.addView(
            tray,
            LinearLayout.LayoutParams(dp(activity, 56f), dp(activity, 56f))
        )

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        val textsLp = LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        )
        textsLp.leftMargin = dp(activity, 10f)
        head.addView(texts, textsLp)

        val name = TextView(activity)
        name.text = pack.name
        name.textSize = 11f
        name.setTextColor(palette.text)
        name.typeface = AppearanceStore.fuenteActual(activity)
        AppearanceStore.aplicarSintesis(name)
        texts.addView(name)

        val meta = TextView(activity)
        meta.text = metaPack(StickerPackBuilder.dir(activity, pack.id), pack)
        meta.textSize = 9f
        meta.typeface = AppearanceStore.fuenteActual(activity)
        AppearanceStore.aplicarSintesis(meta)
        meta.setTextColor(palette.muted)
        meta.setPadding(0, dp(activity, 3f), 0, 0)
        texts.addView(meta)

        root.addView(head)

        val scroll = HorizontalScrollView(activity)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(activity, 9f), 0, 0)
        val dir = StickerPackBuilder.dir(activity, pack.id)
        val max = minOf(pack.stickers.size, 8)
        for (i in 0 until max) {
            val sticker = pack.stickers[i]
            val image = ImageView(activity)
            image.scaleType = ImageView.ScaleType.FIT_CENTER
            image.background = rounded(activity, palette.bg, 10f)
            bindAsync(image, File(dir, sticker.fileName), false, 64)
            val lp = LinearLayout.LayoutParams(
                dp(activity, 64f), dp(activity, 64f)
            )
            lp.rightMargin = dp(activity, 6f)
            row.addView(image, lp)
        }
        scroll.addView(row)
        root.addView(scroll)
        return root
    }

    @JvmStatic
    fun bind(view: ImageView, file: File?, animate: Boolean, sizeDp: Int) {
        if (file == null || !file.isFile) return
        val targetPx = maxOf(
            1,
            Math.round(sizeDp * view.resources.displayMetrics.density)
        )
        if (animate) {
            try {
                val source = ImageDecoder.createSource(file)
                val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    if (width > 0 && height > 0) {
                        val scale = minOf(
                            targetPx.toFloat() / width,
                            targetPx.toFloat() / height
                        )
                        decoder.setTargetSize(
                            maxOf(1, Math.round(width * scale)),
                            maxOf(1, Math.round(height * scale))
                        )
                    }
                }
                view.setImageDrawable(drawable)
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    drawable.start()
                }
                return
            } catch (ignored: Exception) {
            }
        }
        try {
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.absolutePath, options)
            var sample = 1
            val side = maxOf(options.outWidth, options.outHeight)
            while (side / (sample * 2) >= targetPx) sample *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = sample
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
            if (bitmap != null) view.setImageBitmap(bitmap)
        } catch (ignored: Exception) {
        }
    }

    @JvmStatic
    fun rounded(activity: Activity, color: Int, radiusDp: Float): GradientDrawable {
        val shape = GradientDrawable()
        shape.setColor(color)
        shape.cornerRadius = dp(
            activity,
            radiusDp * ThemeManager.cornerScale(activity)
        ).toFloat()
        return shape
    }

    @JvmStatic
    fun dp(activity: Activity, value: Float): Int =
        Math.round(value * activity.resources.displayMetrics.density)
}

/**
 * Imagen de sticker en Compose: la misma ImageView clásica incrustada con
 * [AndroidView] para conservar la decodificación animada WebP exacta
 * (AnimatedImageDrawable en bucle) y la asíncrona sin congelar el menú.
 */
@Composable
fun StickerImageCompose(
    file: File?,
    animate: Boolean,
    sizeDp: Int,
    async: Boolean,
    modifier: Modifier = Modifier,
    centerCrop: Boolean = false
) {
    // Clave por archivo (84): si cambia el sticker, la vista se recrea;
    // y update reenlaza si la huella cambió sin recrear.
    key(PackPreview.claveArchivo(file), animate, sizeDp, centerCrop) {
        AndroidView(
            factory = { contexto ->
                ImageView(contexto).apply {
                    scaleType = if (centerCrop) {
                        ImageView.ScaleType.CENTER_CROP
                    } else {
                        ImageView.ScaleType.FIT_CENTER
                    }
                    if (async) {
                        PackPreview.bindAsync(this, file, animate, sizeDp)
                    } else {
                        PackPreview.bind(this, file, animate, sizeDp)
                    }
                }
            },
            update = { vista ->
                if (vista.tag != PackPreview.claveArchivo(file)) {
                    if (async) {
                        PackPreview.bindAsync(vista, file, animate, sizeDp)
                    } else {
                        PackPreview.bind(vista, file, animate, sizeDp)
                    }
                }
            },
            modifier = modifier
        )
    }
}

/**
 * Equivalente Compose de [PackPreview.summary]: bandeja 56 dp, nombre,
 * meta y fila horizontal de hasta 8 miniaturas de 64 dp, con los mismos
 * textos, tamaños y fondos redondeados del tema.
 */
@Composable
fun PackSummaryCompose(
    pack: StickerPackBuilder.Pack,
    palette: ThemeManager.Palette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dir = StickerPackBuilder.dir(context, pack.id)
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(
                        RoundedCornerShape(
                            (12f * ThemeManager.cornerScale(context)).dp
                        )
                    )
                    .background(Color(palette.card))
            ) {
                StickerImageCompose(
                    file = File(dir, pack.trayFile ?: "tray.png"),
                    animate = false,
                    sizeDp = 56,
                    async = true,
                    centerCrop = true,
                    modifier = Modifier.size(56.dp)
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
            ) {
                Text(
                    UiText.mayusculas(pack.name).toString(),
                    color = Color(palette.text),
                    fontSize = fsp(11f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal()
                )
                Text(
                    UiText.mayusculas(
                        remember(
                            pack.id, pack.stickers.size,
                            pack.stickers.firstOrNull()?.fileName
                        ) {
                            PackPreview.metaPack(dir, pack)
                        }
                    ).toString(),
                    color = Color(palette.muted),
                    fontSize = fsp(9f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            val max = minOf(pack.stickers.size, 8)
            for (i in 0 until max) {
                val sticker = pack.stickers[i]
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(
                            RoundedCornerShape(
                                (10f * ThemeManager.cornerScale(context)).dp
                            )
                        )
                        .background(Color(palette.bg))
                ) {
                    StickerImageCompose(
                        file = File(dir, sticker.fileName),
                        animate = false,
                        sizeDp = 64,
                        async = true,
                        modifier = Modifier.size(64.dp)
                    )
                }
                if (i < max - 1) Spacer(Modifier.width(6.dp))
            }
        }
    }
}
