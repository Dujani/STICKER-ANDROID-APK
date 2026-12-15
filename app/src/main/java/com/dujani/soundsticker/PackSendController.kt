package com.dujani.soundsticker

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Controlador del «MENÚ» de envío de packs y stickers.
 * Detecta si el pack es de imágenes o de movimiento/vídeo y ofrece solo las
 * modalidades compatibles.
 *
 * Migrado a Kotlin Compose en la fase 3 sin cambiar textos, opciones,
 * orden, acciones ni resultados: solo cambia quién pinta los menús.
 * La lógica de envío/packs/ZIP/Baileys es la misma y los diálogos se
 * alojan con [mostrarDialogoCompose] conservando el retroceso ventana
 * a ventana de [DialogNav] y los temas globales en tiempo real.
 */
class PackSendController(private val activity: Activity) {

    /**
     * El antiguo menú «PACK COMPLETO DE VÍDEOS/IMÁGENES» se eliminó por
     * completo (pedido de Dujani): el flujo llega directamente al menú de
     * envío que queda, que ya cubre ZIP, .STK, enlace de pack, añadir a
     * WhatsApp con/sin audio y compartir WebP.
     */
    fun showFullOptions(pack: StickerPackBuilder.Pack?) {
        show(pack)
    }

    /**
     * El menú «ENVIAR PACK A CHAT O GRUPO» se eliminó por completo
     * (pedido de Dujani, 2026-12-14): la entrada se llama solo «MENÚ» y
     * abre directamente el menú de «Sticker con audio»
     * (MainActivity.abrirMenuStickerConAudio), que ya cubre enviar ZIP a
     * chat o grupo, .STK, compartir, añadir pack con/sin audio, enlace
     * de pack, compartir WebP y guardar ZIP.
     */
    fun show(pack: StickerPackBuilder.Pack?) {
        if (pack == null) {
            message(
                "NO HAY PACK PARA ENVIAR",
                "Primero crea stickers desde la pantalla principal con " +
                    "«STICKER CON AUDIO» o importa un pack ZIP/.STK " +
                    "desde el buscador de stickers."
            )
            return
        }
        if (!PackTypeDetector.isValid(pack)) {
            message("PACK VACÍO", "El pack no contiene stickers. Vuelve a crearlo.")
            return
        }
        if (activity is MainActivity) {
            activity.abrirMenuStickerConAudio(pack, null, null)
        } else {
            message(
                "MENÚ NO DISPONIBLE",
                "Abre el menú desde la pantalla principal de la app."
            )
        }
    }

    private fun showItemPicker(pack: StickerPackBuilder.Pack) {
        val video = PackTypeDetector.isAnimated(pack)
        val dir = StickerPackBuilder.dir(activity, pack.id)
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            val selected = remember {
                mutableStateListOf<StickerPackBuilder.StickerFile>()
            }
            PanelEnvio(palette) {
                TituloEnvio(
                    if (video) "SELECCIONA STICKERS ANIMADOS"
                    else "SELECCIONA STICKERS",
                    palette.accent
                )
                TextoEnvio(
                    "Toca un sticker para marcarlo y enviar varios a la vez. Pulsa VER " +
                        "para la vista previa individual. Se envían los WebP 512×512 reales.",
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .height(330.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    for (sticker in pack.stickers) {
                        val file = File(dir, sticker.fileName)
                        val marcado = selected.contains(sticker)
                        // Cada fila es una opción con contorno propio y
                        // estados normal, pulsado y seleccionado, igual
                        // que los botones.
                        val formaFila = RoundedCornerShape(
                            (StyleConfigStore.controlRadius(
                                context,
                                if (ThemeManager.getUiStyle(context) ==
                                    ThemeManager.STYLE_MIUIX
                                ) 24f else 14f
                            ) * ThemeManager.cornerScale(context)).dp
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 5.dp)
                                .clip(formaFila)
                                .background(
                                    Color(palette.accent).copy(
                                        alpha = if (marcado) 0.18f else 0.06f
                                    )
                                )
                                .then(
                                    labBorder(
                                        Color(palette.accent),
                                        formaFila,
                                        if (marcado) 2.dp else 1.dp
                                    )
                                )
                                .clickable {
                                    if (!file.isFile || file.length() == 0L) {
                                        Toast.makeText(
                                            activity,
                                            "«" + sticker.fileName + "» está vacío. " +
                                                "Vuelve a crear el pack para poder compartirlo.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else if (marcado) {
                                        selected.remove(sticker)
                                    } else {
                                        selected.add(sticker)
                                    }
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = marcado,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = Color(palette.accent),
                                    uncheckedColor = Color(palette.accent)
                                ),
                                modifier = Modifier.size(34.dp)
                            )
                            StickerImageCompose(
                                file = file,
                                animate = false,
                                sizeDp = 52,
                                async = false,
                                modifier = Modifier.size(52.dp)
                            )
                            Column(
                                Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp)
                            ) {
                                TextoEnvio(sticker.fileName, palette.text, 10f)
                                TextoEnvio(
                                    (file.length() / 1024).toString() +
                                        " KB · " + sticker.emoji,
                                    palette.muted,
                                    8f
                                )
                            }
                            val formaVer = RoundedCornerShape(
                                (StyleConfigStore.controlRadius(
                                    context,
                                    if (ThemeManager.getUiStyle(context) ==
                                        ThemeManager.STYLE_MIUIX
                                    ) 24f else 14f
                                ) * ThemeManager.cornerScale(context)).dp
                            )
                            Box(
                                Modifier
                                    .heightIn(min = 34.dp)
                                    .clip(formaVer)
                                    .then(
                                        labBorder(
                                            Color(palette.accent),
                                            formaVer,
                                            1.5.dp
                                        )
                                    )
                                    .clickable {
                                        if (!file.isFile ||
                                            file.length() == 0L
                                        ) {
                                            Toast.makeText(
                                                activity,
                                                "El sticker no existe o está vacío en disco. " +
                                                    "Vuelve a crear el pack.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        } else {
                                            showStickerPreview(
                                                pack, sticker, video
                                            )
                                        }
                                    }
                                    .padding(
                                        start = 8.dp, top = 8.dp,
                                        end = 4.dp, bottom = 8.dp
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    UiText.mayusculas("VER").toString(),
                                    color = Color(palette.accent),
                                    fontSize = fspFuncion(),
                                    fontFamily = appFontFamily(),
                                    fontWeight = pesoGlobal(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                BotonEnvio(
                    "ENVIAR SELECCIÓN A WHATSAPP (" + selected.size + ")",
                    estiloOpcionEnvio(context, palette.green),
                    margenSuperiorDp = 8
                ) {
                    if (selected.isEmpty()) {
                        Toast.makeText(
                            activity, "Selecciona al menos un sticker",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        cerrar()
                        WhatsAppIntegrationManager.shareWebps(
                            activity, pack, ArrayList(selected)
                        )
                    }
                }
                BotonEnvio(
                    "COMPARTIR SELECCIONADOS CON OTRA APP",
                    estiloOpcionEnvio(context, palette.amber)
                ) {
                    if (selected.isEmpty()) {
                        Toast.makeText(
                            activity, "Selecciona al menos un sticker",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        cerrar()
                        WhatsAppIntegrationManager.shareWebpsAny(
                            activity, pack, ArrayList(selected)
                        )
                    }
                }
                BotonEnvio(
                    "MÁS OPCIONES: PACK/ENLACE/ZIP/.STK",
                    estiloOpcionEnvio(context, palette.amber)
                ) {
                    if (selected.isEmpty()) {
                        Toast.makeText(
                            activity, "Selecciona al menos un sticker",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        cerrar()
                        buildSubsetAndShow(pack, ArrayList(selected))
                    }
                }
                BotonEnvio(
                    "BUSCAR ZIP/.STK EN EL TELÉFONO",
                    estiloOpcionEnvio(context, palette.muted)
                ) {
                    cerrar()
                    openFileExplorer()
                }
                BotonEnvio(
                    "CANCELAR",
                    estiloOpcionEnvio(context, palette.muted),
                    onClick = atras
                )
            }
        }
    }

    private fun buildSubsetAndShow(
        source: StickerPackBuilder.Pack,
        chosen: List<StickerPackBuilder.StickerFile>
    ) {
        val progress = mostrarProgreso("PREPARANDO SELECCIÓN", null, null)
        val progressId = StickerProgress.iniciar("Preparar selección de pack")
        StickerProgress.reportar(
            progressId, 5, "Selección · " + chosen.size + " stickers"
        )
        Thread({
            try {
                val subset = StickerPackBuilder.buildSubset(
                    activity, source, chosen
                ) { hechos, total ->
                    StickerProgress.reportar(
                        progressId,
                        5 + (85 * hechos / total.coerceAtLeast(1)),
                        "Copiando pares $hechos/$total"
                    )
                }
                // Validación real del pack resultante, no solo no-vacío.
                val validacion = PackValidator.validate(activity, subset)
                val paresOk = StickerPackBuilder.validarParesDelPack(
                    activity, subset, chosen.size
                )
                val valido = validacion.ok && paresOk == null
                StickerProgress.completar(
                    progressId,
                    if (valido) "SELECCIÓN VALIDADA"
                    else "SELECCIÓN NO VALIDADA: " +
                        (paresOk ?: validacion.message),
                    valido
                )
                if (!valido) {
                    throw IllegalStateException(paresOk ?: validacion.message)
                }
                activity.runOnUiThread {
                    progress?.dismiss()
                    showFullOptions(subset)
                }
            } catch (e: Exception) {
                val text = e.message ?: e.javaClass.simpleName
                StickerProgress.fallar(progressId, text)
                activity.runOnUiThread {
                    progress?.dismiss()
                    message("NO SE PUDO PREPARAR LA SELECCIÓN", text)
                }
            }
        }, "subset-options").start()
    }

    private fun openFileExplorer() {
        if (activity is MainActivity) {
            activity.openStickerFilePicker()
        } else {
            Toast.makeText(
                activity, "Explorador no disponible", Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun showSticker(
        pack: StickerPackBuilder.Pack,
        sticker: StickerPackBuilder.StickerFile
    ) {
        showStickerPreview(pack, sticker, PackTypeDetector.isAnimated(pack))
    }

    private fun showStickerPreview(
        pack: StickerPackBuilder.Pack,
        sticker: StickerPackBuilder.StickerFile,
        video: Boolean
    ) {
        val file = File(
            StickerPackBuilder.dir(activity, pack.id), sticker.fileName
        )
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio("VISTA PREVIA DEL STICKER", palette.accent)
                val formaPreview = RoundedCornerShape(
                    (StyleConfigStore.controlRadius(
                        context,
                        if (ThemeManager.getUiStyle(context) ==
                            ThemeManager.STYLE_MIUIX
                        ) 24f else 14f
                    ) * ThemeManager.cornerScale(context)).dp
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(240.dp)
                            .clip(formaPreview)
                            .background(Color(palette.bg))
                            .then(
                                labBorder(
                                    Color(palette.stroke), formaPreview, 1.dp
                                )
                            )
                    ) {
                        StickerImageCompose(
                            file = file,
                            animate = true,
                            sizeDp = 240,
                            async = false,
                            modifier = Modifier.size(240.dp)
                        )
                    }
                }
                TextoEnvio(
                    sticker.fileName + "\n" + (file.length() / 1024) +
                        " KB · 512×512 · " +
                        (if (video) "WebP animado sin audio"
                        else "WebP estático con transparencia"),
                    palette.muted,
                    tamanoBase = 9f,
                    centrado = true,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                BotonEnvio(
                    "ENVIAR A UN CHAT O GRUPO",
                    estiloOpcionEnvio(context, palette.accent)
                ) {
                    cerrar()
                    WhatsAppIntegrationManager.shareOneWebp(
                        activity, pack, sticker
                    )
                    Toast.makeText(
                        activity, "WhatsApp abrirá el selector de chat",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                BotonEnvio(
                    "COMPARTIR CON OTRA APP",
                    estiloOpcionEnvio(context, palette.amber)
                ) {
                    cerrar()
                    WhatsAppIntegrationManager.shareFileAny(
                        activity, file, "image/webp"
                    )
                }
                BotonEnvio(
                    "GUARDAR STICKER COMO… (ELEGIR CARPETA)",
                    estiloOpcionEnvio(context, palette.green)
                ) {
                    cerrar()
                    if (activity is MainActivity) {
                        activity.saveFileWithPicker(file, "image/webp")
                    }
                }
                BotonEnvio(
                    "CREAR ENLACE DE PACK DE 1 STICKER",
                    estiloOpcionEnvio(context, palette.green)
                ) {
                    cerrar()
                    createSinglePack(pack, sticker, video)
                }
                BotonEnvio(
                    "MÁS OPCIONES: PACK/ENLACE/ZIP/.STK",
                    estiloOpcionEnvio(context, palette.amber)
                ) {
                    cerrar()
                    buildSubsetAndShow(pack, listOf(sticker))
                }
                TextoEnvio(
                    "ENVIAR A UN CHAT usa ACTION_SEND con el WebP real. WhatsApp puede " +
                        "mostrarlo como imagen o sticker según tu versión; si no aparece " +
                        "«Añadir a stickers», el destinatario puede usar el enlace de pack de " +
                        "1 sticker. WhatsApp exige mínimo 3, así que el enlace crea 3 copias " +
                        "del mismo sticker y le ofrece AÑADIR A MI WHATSAPP.",
                    palette.muted,
                    tamanoBase = 8f,
                    modifier = Modifier.padding(top = 8.dp)
                )
                BotonEnvio(
                    "CANCELAR",
                    estiloOpcionEnvio(context, palette.muted),
                    margenSuperiorDp = 10,
                    onClick = atras
                )
            }
        }
    }

    private fun createSinglePack(
        pack: StickerPackBuilder.Pack,
        sticker: StickerPackBuilder.StickerFile,
        video: Boolean
    ) {
        val progress = mostrarProgreso(
            "PREPARANDO PACK DE 1 STICKER",
            "Se crearán 3 copias para cumplir el mínimo de WhatsApp…",
            null
        )
        val progressId = StickerProgress.iniciar("Crear pack individual")
        StickerProgress.reportar(progressId, 5, "Creando copias del sticker")
        Thread({
            try {
                val single = StickerPackBuilder.buildSingle(
                    activity, pack, sticker
                )
                StickerProgress.reportar(
                    progressId, 90, "Validando el pack individual"
                )
                val validacion = PackValidator.validate(activity, single)
                val paresOk = StickerPackBuilder.validarParesDelPack(
                    activity, single, 1
                )
                val valido = validacion.ok && paresOk == null
                StickerProgress.completar(
                    progressId,
                    if (valido) "PACK INDIVIDUAL VALIDADO"
                    else "PACK INDIVIDUAL NO VALIDADO: " +
                        (paresOk ?: validacion.message),
                    valido
                )
                if (!valido) {
                    throw IllegalStateException(paresOk ?: validacion.message)
                }
                activity.runOnUiThread {
                    progress?.dismiss()
                    confirmUpload(single, video)
                }
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                StickerProgress.fallar(progressId, message)
                activity.runOnUiThread {
                    progress?.dismiss()
                    message("NO SE PUDO CREAR EL PACK INDIVIDUAL", message)
                }
            }
        }, "single-pack").start()
    }

    private fun confirmStk(pack: StickerPackBuilder.Pack) {
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio("ABRIR .STK AUTOMÁTICAMENTE", palette.accent)
                TextoEnvio(
                    "El archivo .stk es el mismo ZIP universal, pero con un formato que solo " +
                        "abre esta app.\n\nLa primera vez Android puede mostrar «Abrir con». " +
                        "Elige «Laboratorio de stickers» y pulsa «Siempre»: los próximos .stk y " +
                        "los ZIP se abrirán directamente con vista previa de los stickers.\n\n" +
                        "El destinatario también debe tener instalada esta app.",
                    palette.text,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                BotonEnvio(
                    "CREAR Y COMPARTIR .STK",
                    estiloOpcionEnvio(context, palette.accent)
                ) {
                    cerrar()
                    shareUniversalZip(pack, true)
                }
                BotonEnvio(
                    "CANCELAR",
                    estiloOpcionEnvio(context, palette.muted),
                    margenSuperiorDp = 10,
                    onClick = atras
                )
            }
        }
    }

    private fun shareUniversalZip(pack: StickerPackBuilder.Pack, stk: Boolean) {
        val media: File? = if (activity is MainActivity) {
            activity.exportedStickerFile()
        } else {
            null
        }
        val hint = (if (media == null) {
            "Empaquetando el pack WebP…"
        } else {
            "Empaquetando el pack WebP y el vídeo con audio (Ogg/Opus)…"
        }) + (if (stk) "\nFormato STK real con stk.json."
        else "\nFormato ZIP estándar.")
        val progress = mostrarProgreso(
            "CREANDO ARCHIVO DE STICKERS", hint, true
        )
        val progressId = StickerProgress.iniciar(
            if (stk) "Crear archivo STK" else "Crear archivo ZIP"
        )
        StickerProgress.reportar(progressId, 5, "Preparando el paquete")
        Thread({
            var ogg: File? = null
            try {
                var sound: SoundStickerWriter.SoundSticker? = null
                var falloAudio: String? = null
                // Si el pack ya tiene sus pares por sticker, UniversalZip
                // los incluye todos; crear aquí un único par de 10 s dejaba
                // el resto de stickers mudos en el ZIP/STK.
                val tienePares = File(
                    StickerPackBuilder.dir(activity, pack.id),
                    "sound_sticker_1.webp"
                ).isFile
                if (media != null && !tienePares) {
                    StickerProgress.reportar(
                        progressId, 20, "Codificando audio Ogg/Opus"
                    )
                    ogg = File(
                        activity.cacheDir,
                        "sound_" + System.currentTimeMillis() + ".ogg"
                    )
                    // Sin 10 s fijos: el audio de reserva dura exactamente
                    // lo que dura su WebP (antes podía no coincidir).
                    val webpReserva = if (pack.stickers.isEmpty()) null
                    else File(
                        StickerPackBuilder.dir(activity, pack.id),
                        pack.stickers[0].fileName
                    )
                    val duracionReservaMs = if (webpReserva == null) 0L
                    else SoundStickerWriter.duracionMs(webpReserva)
                    val opus = duracionReservaMs > 0 && OpusEncoder.encode(
                        media, ogg, duracionReservaMs * 1000L
                    )
                    val oggValido = OggOpusValidator.validar(ogg)
                    if (!opus) {
                        falloAudio = "no se pudo codificar el audio del vídeo"
                    } else if (!oggValido.valido) {
                        falloAudio = "Ogg/Opus rechazado: " + oggValido.motivo
                    } else if (oggValido.durationMs != duracionReservaMs) {
                        falloAudio = "duración del audio (" +
                            oggValido.durationMs +
                            " ms) distinta de la del sticker (" +
                            duracionReservaMs + " ms)"
                    } else if (webpReserva != null) {
                        sound = SoundStickerWriter.create(
                            activity, webpReserva, ogg,
                            pack.id, pack.name, pack.publisher
                        )
                        val motivoPar = SoundStickerWriter.validarPar(
                            sound.webp, sound.ogg
                        )
                        if (motivoPar != null) falloAudio = motivoPar
                    }
                    if (falloAudio != null) {
                        StickerProgress.reportar(progressId, 30, falloAudio)
                        // Nunca se empaqueta un ZIP silencioso como si el audio
                        // hubiera quedado integrado.
                        throw IllegalStateException(falloAudio)
                    }
                }
                StickerProgress.reportar(
                    progressId, 60, "Empaquetando stickers y audio"
                )
                val zip = if (stk) {
                    UniversalZip.writeStkPackage(
                        activity, pack, media, media?.name, sound
                    )
                } else {
                    UniversalZip.write(
                        activity, pack, media, media?.name, sound
                    )
                }
                val withSound = sound != null || tienePares
                val valido = zip != null && zip.isFile && zip.length() > 0
                StickerProgress.completar(progressId, "ARCHIVO VALIDADO", valido)
                activity.runOnUiThread {
                    progress?.dismiss()
                    showFileResult(zip, stk, withSound)
                }
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                StickerProgress.fallar(progressId, message)
                activity.runOnUiThread {
                    progress?.dismiss()
                    message("NO SE PUDO CREAR EL ZIP", message)
                }
            } finally {
                ogg?.delete()
            }
        }, "universal-zip").start()
    }

    private fun showFileResult(file: File, stk: Boolean, withSound: Boolean) {
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio("ARCHIVO LISTO PARA COMPARTIR", palette.green)
                TextoEnvio(
                    file.name + "\n" + (file.length() / 1024) + " KB · " +
                        StickerPackShare.mimeFor(file) +
                        (if (withSound) {
                            "\nIncluye WebP + Ogg/Opus" +
                                if (UniversalZip.contieneEntrada(
                                        file, "video_1.mp4"
                                    )
                                ) {
                                    " + MP4"
                                } else {
                                    " (sin MP4)"
                                }
                        } else if (UniversalZip.contieneEntrada(
                                file, "video_1.mp4"
                            )
                        ) {
                            "\nIncluye MP4 (sin pares Ogg)"
                        } else {
                            "\nSolo WebP, sin audio ni MP4"
                        }),
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                )
                BotonEnvio(
                    "COMPARTIR CON OTRA APP",
                    estiloOpcionEnvio(context, palette.accent)
                ) {
                    cerrar()
                    WhatsAppIntegrationManager.shareFileAny(
                        activity, file, if (stk) MediaMime.STK else MediaMime.ZIP
                    )
                }
                BotonEnvio(
                    "GUARDAR EN LA CARPETA QUE ELIJA (SAF)",
                    estiloOpcionEnvio(context, palette.green)
                ) {
                    cerrar()
                    if (activity is MainActivity) {
                        activity.saveFileWithPicker(
                            file, if (stk) MediaMime.STK else MediaMime.ZIP
                        )
                    } else {
                        Toast.makeText(
                            activity, "Selector de carpetas no disponible",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                BotonEnvio(
                    "ABRIR CON OTRA APP",
                    estiloOpcionEnvio(context, palette.amber)
                ) {
                    cerrar()
                    WhatsAppIntegrationManager.openFile(
                        activity, file, StickerPackShare.mimeFor(file)
                    )
                }
                BotonEnvio(
                    "ENVIAR A WHATSAPP",
                    estiloOpcionEnvio(context, palette.muted)
                ) {
                    cerrar()
                    if (stk) {
                        WhatsAppIntegrationManager.shareStk(activity, file)
                    } else {
                        WhatsAppIntegrationManager.shareZip(activity, file)
                    }
                }
                BotonEnvio(
                    "CERRAR",
                    estiloOpcionEnvio(context, palette.muted),
                    margenSuperiorDp = 10,
                    onClick = atras
                )
            }
        }
    }

    private fun confirmUpload(pack: StickerPackBuilder.Pack, video: Boolean) {
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio("CREAR ENLACE DE PACK", palette.accent)
                TextoEnvio(
                    "Para que otra persona reciba el pack completo, el archivo " +
                        ".wastickers se subirá a Litterbox, alojamiento público temporal " +
                        "(se borra a las 72 h). Si Litterbox falla, se te preguntará antes " +
                        "de usar cualquier otro alojamiento. Cualquiera que tenga el enlace " +
                        "podrá descargar el pack.\n\n" +
                        "El destinatario abre el enlace, la app importa el pack y le ofrece " +
                        "añadirlo a su WhatsApp. No se comparte ningún dato de tu cuenta.",
                    palette.text,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                BotonEnvio(
                    "SUBIR Y CREAR ENLACE",
                    estiloOpcionEnvio(context, palette.accent)
                ) {
                    cerrar()
                    uploadAndShareLink(pack, video)
                }
                BotonEnvio(
                    "CANCELAR",
                    estiloOpcionEnvio(context, palette.muted),
                    margenSuperiorDp = 10,
                    onClick = atras
                )
            }
        }
    }

    /** Consentimiento expreso para Catbox: alojamiento permanente. */
    private fun confirmarCatboxPermanente(
        pack: StickerPackBuilder.Pack,
        video: Boolean,
        falloLitterbox: String
    ) {
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio("LITTERBOX NO RESPONDIÓ", palette.amber)
                TextoEnvio(
                    "No se pudo subir a Litterbox (72 h): " + falloLitterbox +
                        "\n\nLa alternativa es Catbox, donde el archivo queda " +
                        "alojado de forma PERMANENTE, sin caducidad. Cualquiera " +
                        "con el enlace podrá descargarlo siempre.\n\n" +
                        "¿Subirlo a Catbox?",
                    palette.text,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                BotonEnvio(
                    "SUBIR A CATBOX (PERMANENTE)",
                    estiloOpcionEnvio(context, palette.amber)
                ) {
                    cerrar()
                    uploadAndShareLink(pack, video, catboxConfirmado = true)
                }
                BotonEnvio(
                    "CANCELAR",
                    estiloOpcionEnvio(context, palette.muted),
                    margenSuperiorDp = 10,
                    onClick = atras
                )
            }
        }
    }

    private fun uploadAndShareLink(
        pack: StickerPackBuilder.Pack,
        video: Boolean,
        catboxConfirmado: Boolean = false
    ) {
        val cancelacion = PackUploader.Cancelacion()
        val progress = mostrarProgreso(
            "SUBIENDO PACK…",
            "Preparando el enlace público del pack… " +
                "Toca fuera o Atrás para cancelar la subida.",
            null,
            centrarHint = true, margenHintSuperior = 10,
            cancelable = true
        )
        progress?.setOnDismissListener { cancelacion.cancelar() }
        val progressId = StickerProgress.iniciar("Subir pack y crear enlace")
        StickerProgress.reportar(progressId, 5, "Preparando el pack")
        Thread({
            try {
                val file = StickerPackShare.write(activity, pack)
                StickerProgress.reportar(progressId, 35, "Subiendo el pack")
                val publicUrl = if (catboxConfirmado) {
                    PackUploader.uploadCatboxPermanente(file, cancelacion)
                } else {
                    PackUploader.upload(file, cancelacion)
                }
                StickerProgress.reportar(progressId, 90, "Creando el enlace")
                val link = PackUploader.appLink(publicUrl)
                val valido = link != null && link.startsWith("http")
                StickerProgress.completar(progressId, "ENLACE VALIDADO", valido)
                activity.runOnUiThread {
                    progress?.dismiss()
                    showLinkResult(pack, link, video)
                }
            } catch (e: PackUploader.SubidaInciertaException) {
                // Pudo quedar subida: no se crea otra copia en otro host.
                val message = e.message ?: e.javaClass.simpleName
                StickerProgress.fallar(progressId, message)
                activity.runOnUiThread {
                    progress?.dismiss()
                    message("SUBIDA CON ESTADO INCIERTO", message)
                }
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                StickerProgress.fallar(progressId, message)
                activity.runOnUiThread {
                    progress?.dismiss()
                    if (catboxConfirmado) {
                        message(
                            "NO SE PUDO CREAR EL ENLACE",
                            message + "\n\nPuedes enviar el archivo .wastickers directamente " +
                                "o añadir el pack a tu WhatsApp."
                        )
                    } else {
                        confirmarCatboxPermanente(pack, video, message)
                    }
                }
            }
        }, "pack-upload").start()
    }

    private fun showLinkResult(
        pack: StickerPackBuilder.Pack,
        link: String,
        video: Boolean
    ) {
        val clipboard = activity.getSystemService(
            Context.CLIPBOARD_SERVICE
        ) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText("Pack de stickers", link)
        )
        mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio("ENLACE DE PACK LISTO", palette.green)
                Spacer(Modifier.height(6.dp))
                PackSummaryCompose(pack, palette)
                TextoEnvio(
                    "Copia guardada en el portapapeles. Compártela con el chat o grupo. " +
                        "Al abrirla, la app del destinatario importa «" + pack.name + "» y le " +
                        "ofrece añadirlo a WhatsApp.",
                    palette.text,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                val formaEnlace = RoundedCornerShape(
                    (StyleConfigStore.controlRadius(
                        context,
                        if (ThemeManager.getUiStyle(context) ==
                            ThemeManager.STYLE_MIUIX
                        ) 24f else 14f
                    ) * ThemeManager.cornerScale(context)).dp
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(formaEnlace)
                        .background(Color(palette.bg))
                        .then(labBorder(Color(palette.stroke), formaEnlace, 1.dp))
                        .padding(10.dp)
                ) {
                    TextoEnvio(link, palette.accent, 9f, seleccionable = true)
                }
                BotonEnvio(
                    "ENVIAR ENLACE POR WHATSAPP",
                    estiloOpcionEnvio(context, palette.accent),
                    margenSuperiorDp = 8
                ) {
                    cerrar()
                    WhatsAppIntegrationManager.shareText(
                        activity,
                        "Pack de stickers «" + pack.name + "»\n\n" +
                            "Abre este enlace para añadirlo a tu WhatsApp:\n" + link,
                        "Enviar enlace de pack"
                    )
                }
                BotonEnvio(
                    "COPIAR ENLACE OTRA VEZ",
                    estiloOpcionEnvio(context, palette.green)
                ) {
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText("Pack de stickers", link)
                    )
                    Toast.makeText(
                        activity, "Enlace copiado", Toast.LENGTH_SHORT
                    ).show()
                }
                BotonEnvio(
                    "CERRAR",
                    estiloOpcionEnvio(context, palette.muted),
                    margenSuperiorDp = 10,
                    onClick = atras
                )
            }
        }
    }

    private fun message(titleText: String, body: String) {
        mostrarDialogoCompose(activity) { atras, _ ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            PanelEnvio(palette) {
                TituloEnvio(titleText, palette.accent)
                TextoEnvio(
                    body,
                    palette.text,
                    tamanoBase = 10f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                BotonEnvio(
                    "CERRAR",
                    estiloOpcionEnvio(context, palette.accent),
                    margenSuperiorDp = 8,
                    onClick = atras
                )
            }
        }
    }

    /**
     * Diálogo de progreso no cancelable de las operaciones de envío,
     * con el mismo título (12 sp), pista y colores que el clásico.
     * [tituloAmbar] reproduce el título ámbar de crear ZIP/.STK.
     */
    private fun mostrarProgreso(
        titulo: String,
        pista: String?,
        tituloAmbar: Boolean?,
        centrarHint: Boolean = false,
        margenHintSuperior: Int = 8,
        cancelable: Boolean = false
    ): android.app.Dialog? = mostrarDialogoCompose(
        activity,
        cancelable = cancelable,
        canceledOnTouchOutside = cancelable
    ) { _, _ ->
        val palette = rememberLabPalette()
        PanelEnvio(palette) {
            TituloEnvio(
                titulo,
                if (tituloAmbar == true) palette.amber else palette.accent,
                tamanoBase = 12f
            )
            if (pista != null) {
                TextoEnvio(
                    pista,
                    palette.muted,
                    tamanoBase = 9f,
                    centrado = centrarHint,
                    modifier = Modifier.padding(
                        top = margenHintSuperior.dp, bottom = 4.dp
                    )
                )
            }
        }
    }
}
