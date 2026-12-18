/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Centro de Archivos migrado a Kotlin + Jetpack Compose. Usa el mismo
 * lenguaje visual que la pantalla principal (LabUi.kt): tarjetas numeradas,
 * etiquetas monoespaciadas y botones de contorno/relleno.
 */
class FileCenterActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }


    internal val fileCenterViewModel: FileCenterViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        // Ventana de actualización compartida también en esta pantalla.
        VigilanteActualizacionGlobal.alReanudar(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme() {
                    CabinaShell("ARCHIVOS") {
                        FileCenterScreen(
                            onBack = { finish() },
                            vm = fileCenterViewModel
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileCenterScreen(
    onBack: () -> Unit,
    vm: FileCenterViewModel = viewModel()
) {
    val context = LocalContext.current
    // El listado debe seguir actualizándose aunque la actividad quede en
    // segundo plano (por ejemplo, al volver de otra app); solo se detiene al
    // destruirse la pantalla.
    val state by vm.state.collectAsStateWithLifecycle(
        minActiveState = Lifecycle.State.CREATED
    )
    val palette = rememberLabPalette()
    val scope = rememberCoroutineScope()

    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(StickerSort.DATE) }
    // SAF (73): la ruta pendiente sobrevive a recrear la pantalla mientras
    // el selector del sistema está abierto; un File no es guardable.
    var pendingSavePath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTrash by remember { mutableStateOf<FileCenterItem?>(null) }
    var exportPack by remember { mutableStateOf<StickerPackBuilder.Pack?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportedResult by remember { mutableStateOf<File?>(null) }
    var addPack by remember { mutableStateOf<StickerPackBuilder.Pack?>(null) }
    var cleanupOpen by remember { mutableStateOf(false) }
    var trashOpen by remember { mutableStateOf(false) }
    // Confirmación previa a cualquier borrado permanente (73).
    var confirmDeleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }
    // Selección de archivos guardados, solo del mismo formato entre sí
    // (ids separados por salto de línea para sobrevivir a recrear la
    // pantalla). El menú avanzado opera sobre esta selección.
    var seleccionTexto by rememberSaveable { mutableStateOf("") }
    var menuSeleccionOpen by remember { mutableStateOf(false) }
    var confirmTrashSeleccion by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val source = pendingSavePath?.let { File(it) }
        pendingSavePath = null
        if (uri == null || source == null) return@rememberLauncherForActivityResult
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        source.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Salida no disponible")
                    null
                } catch (e: Exception) {
                    e.message ?: e.javaClass.simpleName
                }
            }
            Toast.makeText(
                context,
                if (error == null) "Guardado: ${source.name}"
                else "Error al guardar: $error",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Busqueda automatica real: al entrar o volver a primer plano y
    // al elegir un formato o TODOS se reescanean las carpetas de la
    // app (shared, stickerpacks, motion) sin pulsar ACTUALIZAR.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(filter) { vm.refresh() }

    val filtered = remember(state.files, filter, sort) {
        val list = state.files.filter {
            filter == null || it.extension == filter
        }
        when (sort) {
            StickerSort.NAME -> list.sortedBy { it.name.lowercase(Locale.getDefault()) }
            StickerSort.DATE -> list.sortedByDescending { it.modified }
            StickerSort.SIZE -> list.sortedByDescending { it.size }
        }
    }

    val totalBytes = state.files.sumOf { it.size }

    val seleccionIds = remember(seleccionTexto) {
        seleccionTexto.split('\n').filter { it.isNotEmpty() }
    }
    val seleccionados = remember(state.files, seleccionIds) {
        state.files.filter { it.id in seleccionIds }
    }
    val formatoSeleccion = seleccionados.firstOrNull()?.extension
    val tipoSeleccion = seleccionados.firstOrNull()?.tipo
    // Con selección activa solo quedan a la vista los seleccionables
    // del mismo formato y tipo; al deseleccionar todo vuelve la
    // vista completa.
    val visibles = if (seleccionados.isEmpty()) {
        filtered
    } else {
        filtered.filter {
            it.extension == formatoSeleccion && it.tipo == tipoSeleccion
        }
    }

    // Si un archivo seleccionado desaparece (papelera, limpieza), sale
    // de la selección sin dejar ids fantasma.
    LaunchedEffect(state.files, state.loading) {
        if (!state.loading && seleccionIds.isNotEmpty()) {
            val vivos = seleccionados.map { it.id }
            if (vivos.size != seleccionIds.size) {
                seleccionTexto = vivos.joinToString("\n")
            }
        }
    }

    fun alternarSeleccion(item: FileCenterItem) {
        val nueva = SeleccionMismoFormato.alternar(
            seleccionIds,
            if (formatoSeleccion == null || tipoSeleccion == null) null
            else formatoSeleccion + "|" + tipoSeleccion.name,
            item.id,
            item.extension + "|" + item.tipo.name
        )
        if (nueva == null) {
            Toast.makeText(
                context,
                "Solo puedes seleccionar archivos del mismo formato " +
                    "y tipo: ya tienes " +
                    (formatoSeleccion?.uppercase(Locale.US) ?: "") +
                    " " + (tipoSeleccion?.etiqueta ?: "") +
                    " seleccionados. Deselecciona primero para " +
                    "cambiar de formato o tipo.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            seleccionTexto = nueva.joinToString("\n")
        }
    }

    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("fileCenterList"),
            contentPadding = LabScreenPadding,
            verticalArrangement = Arrangement.spacedBy(LabCardSpacing)
        ) {
            item {
                LabHeader(
                    palette = palette,
                    title = "CENTRO DE ARCHIVOS",
                    subtitle = "SAF · FILEPROVIDER · PAPELERA",
                    onBack = onBack
                )
            }

            item {
                LabCard(
                    palette = palette,
                    number = "01",
                    title = "RESUMEN",
                    sectionColor = Color(palette.accent)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                if (filter == null) {
                                    "${state.files.size} archivos"
                                } else {
                                    "${filtered.size} de " +
                                        "${state.files.size} archivos"
                                },
                                color = Color(palette.text),
                                fontSize = fsp(11f),
                                fontWeight = pesoGlobal()
                            )
                            Text(
                                ShareableFiles.formatSize(
                                    if (filter == null) totalBytes
                                    else filtered.sumOf { it.size }
                                ),
                                color = Color(palette.muted),
                                fontSize = fsp(9f),
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "PAPELERA ${state.trashCount}",
                                color = Color(palette.amber),
                                fontSize = fsp(9f),
                            )
                            LabAction(
                                "ABRIR PAPELERA",
                                LabActionStyle.OUTLINE_AMBER,
                                palette,
                                {
                                    vm.loadTrash()
                                    trashOpen = true
                                },
                                compact = true
                            )
                        }
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "02",
                    title = "FILTROS Y ORDEN",
                    sectionColor = Color(palette.green)
                ) {
                    LabSectionLabel("TIPO DE ARCHIVO", palette)
                    Spacer(Modifier.height(8.dp))
                    // Botón TODOS: despliega el menú de formatos con
                    // el mismo diseño de la app (contornos, colores,
                    // mayúsculas). Formatos: todos los que admite
                    // WhatsApp y la aplicación según MediaMime
                    // (packs, imagen, vídeo, audio y documentos).
                    var menuFormatos by remember { mutableStateOf(false) }
                    val formatos = listOf(
                        "wastickers", "stk", "zip", "webp", "png",
                        "jpg", "jpeg", "gif", "mp4", "webm", "mkv",
                        "ogg", "opus", "mp3", "m4a", "wav", "aac",
                        "flac", "pdf", "json", "txt", "md"
                    )
                    LabChip(
                        (filter?.uppercase(Locale.US) ?: "TODOS") + "  ▾",
                        true,
                        palette,
                        Color(palette.accent)
                    ) { menuFormatos = !menuFormatos }
                    if (menuFormatos) {
                        Spacer(Modifier.height(8.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(palette.card))
                                .border(
                                    1.dp, Color(palette.stroke),
                                    RoundedCornerShape(12.dp)
                                )
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LabChip(
                                "TODOS",
                                filter == null,
                                palette,
                                Color(palette.accent),
                                modifier = Modifier.fillMaxWidth(),
                                tamanoEtiqueta = UiText.FUNCTION_SP
                            ) {
                                filter = null
                                menuFormatos = false
                                vm.refresh()
                            }
                            formatos.forEach { ext ->
                                LabChip(
                                    ext.uppercase(Locale.US),
                                    filter == ext,
                                    palette,
                                    Color(palette.accent),
                                    modifier = Modifier.fillMaxWidth(),
                                    tamanoEtiqueta = UiText.FUNCTION_SP
                                ) {
                                    filter = ext
                                    menuFormatos = false
                                    vm.refresh()
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LabSectionLabel("ORDENAR POR", palette)
                    Spacer(Modifier.height(8.dp))
                    LabActionsRow {
                        listOf(
                            "FECHA" to StickerSort.DATE,
                            "NOMBRE" to StickerSort.NAME,
                            "TAMAÑO" to StickerSort.SIZE
                        ).forEach { (label, mode) ->
                            LabChip(
                                label,
                                sort == mode,
                                palette,
                                Color(palette.green)
                            ) { sort = mode }
                        }
                    }
                }
            }

            state.error?.let { error ->
                item {
                    LabMessage(error, palette, Color(palette.red)) { vm.refresh() }
                }
            }

            state.message?.let { message ->
                item {
                    LabMessage(
                        message,
                        palette,
                        Color(palette.amber),
                        { vm.clearMessage() }
                    )
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "03",
                    title = "ARCHIVOS",
                    sectionColor = Color(palette.amber),
                    modifier = Modifier.testTag("filesCard")
                ) {
                    Text(
                        "${filtered.size} de ${state.files.size} archivo(s) · " +
                            ShareableFiles.formatSize(filtered.sumOf { it.size }),
                        color = Color(palette.muted),
                        fontSize = fsp(9f),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (seleccionados.isEmpty()) {
                            "Toca un archivo para seleccionarlo y otro " +
                                "toque para deseleccionarlo. Solo se " +
                                "pueden seleccionar archivos del mismo " +
                                "formato entre sí; desplazar la lista " +
                                "no selecciona nada."
                        } else {
                            "✓ ${seleccionados.size} archivo(s) " +
                                (formatoSeleccion?.uppercase(Locale.US)
                                    ?: "") +
                                " " + (tipoSeleccion?.etiqueta ?: "") +
                                " seleccionado(s) · " +
                                ShareableFiles.formatSize(
                                    seleccionados.sumOf { it.size }
                                ) +
                                ". El MENÚ AVANZADO de Opciones " +
                                "avanzadas operará sobre esta selección."
                        },
                        color = if (seleccionados.isEmpty()) {
                            Color(palette.muted)
                        } else Color(palette.accent),
                        fontSize = fsp(9f),
                        lineHeight = fsp(13f)
                    )
                    if (seleccionados.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LabAction(
                            "LIMPIAR SELECCIÓN",
                            LabActionStyle.OUTLINE_MUTED,
                            palette,
                            { seleccionTexto = "" },
                            compact = true
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (state.loading) {
                        Text(
                            "Leyendo almacenamiento…",
                            color = Color(palette.muted),
                            fontSize = fsp(9f)
                        )
                    } else if (filtered.isEmpty()) {
                        Text(
                            "No hay archivos con este filtro. Crea un pack, " +
                                "exporta un MP4 o importa un ZIP/.STK.",
                            color = Color(palette.muted),
                            fontSize = fsp(9f),
                            lineHeight = fsp(13f)
                        )
                    }
                }
            }

            // 99: una sola lista con scroll (la exterior); antes había
            // una LazyColumn de 340 dp dentro de otra y el gesto quedaba
            // atrapado. Los totales de la tarjeta ya son los filtrados.
            if (!state.loading && visibles.isNotEmpty()) {
                items(visibles, key = { it.id }) { item ->
                    FileCenterRow(
                        item = item,
                        palette = palette,
                        selected = item.id in seleccionIds,
                        onToggle = { alternarSeleccion(item) },
                        onShare = {
                            WhatsAppIntegrationManager.shareFileAny(
                                context as ComponentActivity,
                                item.file,
                                item.mime
                            )
                        },
                        onOpen = {
                            WhatsAppIntegrationManager.openFile(
                                context as ComponentActivity,
                                item.file,
                                item.mime
                            )
                        },
                        onSave = {
                            pendingSavePath = item.file.absolutePath
                            saveLauncher.launch(item.name)
                        },
                        onTrash = { pendingTrash = item }
                    )
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "04",
                    title = "OPCIONES AVANZADAS",
                    sectionColor = Color(palette.red),
                    modifier = Modifier.testTag("advancedCard")
                ) {
                    Text(
                        "Las mismas acciones del centro clásico, desplegadas " +
                            "aquí con este diseño. No se abre otra pantalla.",
                        color = Color(palette.muted),
                        fontSize = fsp(9.5f),
                        lineHeight = fsp(14f)
                    )
                    Spacer(Modifier.height(12.dp))
                    LabSectionLabel("EXPORTAR Y COMPARTIR", palette)
                    Spacer(Modifier.height(8.dp))
                    if (seleccionados.isNotEmpty()) {
                        Text(
                            "Seleccionados ${seleccionados.size} " +
                                "archivo(s) " +
                                (formatoSeleccion?.uppercase(Locale.US)
                                    ?: "") +
                                " " + (tipoSeleccion?.etiqueta ?: "") +
                                ": el menú avanzado operará sobre ellos.",
                            color = Color(palette.accent),
                            fontSize = fsp(9.5f),
                            lineHeight = fsp(14f)
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    LabAction(
                        if (seleccionados.isEmpty()) "MENÚ AVANZADO"
                        else "MENÚ AVANZADO (${seleccionados.size} " +
                            (formatoSeleccion?.uppercase(Locale.US) ?: "") +
                            " " + (tipoSeleccion?.etiqueta ?: "") + ")",
                        LabActionStyle.OUTLINE_GREEN,
                        palette,
                        {
                          if (seleccionados.isNotEmpty()) {
                            // Menú completo según tipo detectado, con
                            // vista previa: se resuelve el pack real
                            // de la selección y lo abre la pantalla
                            // principal con su lógica (Baileys con
                            // audio, nativo sin audio/estático).
                            val elegidos = seleccionados
                            scope.launch {
                                val sinAudio =
                                    tipoSeleccion ==
                                        TipoArchivoGuardado
                                            .MOVIMIENTO_SIN_AUDIO ||
                                        tipoSeleccion ==
                                        TipoArchivoGuardado.ESTATICO
                                val pack = withContext(Dispatchers.IO) {
                                    resolverPackSeleccion(
                                        context, elegidos, sinAudio
                                    )
                                }
                                if (pack != null) {
                                    val intent = Intent(
                                        context, MainActivity::class.java
                                    ).apply {
                                        putExtra(
                                            MainActivityControlador
                                                .EXTRA_MENU_AVANZADO_PACK,
                                            pack.id
                                        )
                                        addFlags(
                                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                                        )
                                    }
                                    context.startActivity(intent)
                                } else {
                                    menuSeleccionOpen = true
                                }
                            }
                          } else {
                            val pack = StickerPackBuilder.lastPack(context)
                            if (pack == null || pack.stickers.isEmpty()) {
                                Toast.makeText(
                                    context,
                                    "Crea un pack primero",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                // Mismo menú completo que STICKER CON
                                // AUDIO y REENVIAR ÚLTIMO STICKER,
                                // aplicado a este pack: lo abre la
                                // pantalla principal con su lógica.
                                val intent = Intent(
                                    context, MainActivity::class.java
                                ).apply {
                                    putExtra(
                                        MainActivityControlador
                                            .EXTRA_MENU_AVANZADO_PACK,
                                        pack.id
                                    )
                                    addFlags(
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                                    )
                                }
                                context.startActivity(intent)
                            }
                          }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    LabSectionLabel("MANTENIMIENTO", palette)
                    Spacer(Modifier.height(8.dp))
                    LabAction(
                        "LIMPIAR CENTRO (MOVER A PAPELERA)",
                        LabActionStyle.OUTLINE_RED,
                        palette,
                        {
                            vm.refresh()
                            cleanupOpen = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LabAction(
                        "PAPELERA DE RECICLAJE (${state.trashCount})",
                        LabActionStyle.OUTLINE_AMBER,
                        palette,
                        {
                            vm.loadTrash()
                            trashOpen = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    LabActionsRow {
                        LabAction(
                            "ACTUALIZAR",
                            LabActionStyle.FILLED_ACCENT,
                            palette,
                            { vm.refresh() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // MENÚ AVANZADO sobre la selección de archivos guardados: detecta
    // automáticamente lo seleccionado antes (mismo formato) y opera
    // sobre la selección completa.
    if (menuSeleccionOpen && seleccionados.isNotEmpty()) {
        val formato = formatoSeleccion?.uppercase(Locale.US) ?: ""
        LabDialog(
            title = "MENÚ AVANZADO",
            palette = palette,
            onDismiss = { menuSeleccionOpen = false }
        ) {
            Text(
                "${seleccionados.size} archivo(s) $formato " +
                    (tipoSeleccion?.etiqueta ?: "") +
                    " seleccionado(s) · " +
                    ShareableFiles.formatSize(
                        seleccionados.sumOf { it.size }
                    ) + "\n" +
                    seleccionados.take(6).joinToString("\n") {
                        "· " + it.name
                    } +
                    if (seleccionados.size > 6) {
                        "\n· y ${seleccionados.size - 6} más"
                    } else "",
                color = Color(palette.muted),
                fontSize = fsp(9.5f),
                lineHeight = fsp(14f)
            )
            // Vista previa del sticker como en el menú completo.
            val preview = seleccionados.firstOrNull {
                it.extension in setOf("webp", "png", "jpg", "jpeg", "gif")
            }?.file
            if (preview != null) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    StickerImageCompose(
                        file = preview,
                        animate = true,
                        sizeDp = 170,
                        async = true,
                        modifier = Modifier.size(170.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                MenuAvanzadoPorTipo.opciones(
                    tipoSeleccion ?: TipoArchivoGuardado.OTRO
                ).joinToString(" · "),
                color = Color(palette.muted),
                fontSize = fsp(8f),
                lineHeight = fsp(12f)
            )
            Spacer(Modifier.height(12.dp))
            LabAction(
                if (tipoSeleccion == TipoArchivoGuardado.CON_AUDIO &&
                    formatoSeleccion == "webp"
                ) {
                    "COMPARTIR SELECCIÓN CON SU AUDIO " +
                        "(${seleccionados.size})"
                } else {
                    "COMPARTIR SELECCIÓN (${seleccionados.size})"
                },
                LabActionStyle.OUTLINE_ACCENT,
                palette,
                {
                    // WebP con audio: viaja también su Ogg emparejado,
                    // para no compartir el sticker mudo.
                    val archivos = seleccionados.flatMap { item ->
                        val ogg = if (
                            item.extension == "webp" &&
                            item.tipo == TipoArchivoGuardado.CON_AUDIO
                        ) {
                            DetectorTipoArchivo.oggPar(item.file)
                        } else {
                            null
                        }
                        if (ogg != null) listOf(item.file, ogg)
                        else listOf(item.file)
                    }
                    WhatsAppIntegrationManager.shareFilesAny(
                        context as ComponentActivity,
                        archivos,
                        if (archivos.size > seleccionados.size) "*/*"
                        else seleccionados.first().mime,
                        "Compartir ${seleccionados.size} archivo(s) " +
                            formato
                    )
                    menuSeleccionOpen = false
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LabAction(
                if (seleccionados.size == 1) "ABRIR"
                else "ABRIR EL PRIMERO DE LA SELECCIÓN",
                LabActionStyle.OUTLINE_MUTED,
                palette,
                {
                    val primero = seleccionados.first()
                    WhatsAppIntegrationManager.openFile(
                        context as ComponentActivity,
                        primero.file,
                        primero.mime
                    )
                    if (seleccionados.size > 1) {
                        Toast.makeText(
                            context,
                            "Android abre un archivo por app: se abrió " +
                                "el primero de la selección.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    menuSeleccionOpen = false
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LabAction(
                "GUARDAR SELECCIÓN EN DESCARGAS",
                LabActionStyle.OUTLINE_GREEN,
                palette,
                {
                    val elegidos = seleccionados
                    menuSeleccionOpen = false
                    scope.launch {
                        var ok = 0
                        var fallos = 0
                        var primerError: String? = null
                        withContext(Dispatchers.IO) {
                            for (item in elegidos) {
                                try {
                                    MediaImporter.saveFileToDownloads(
                                        context, item.file, item.mime
                                    )
                                    ok++
                                } catch (e: Exception) {
                                    fallos++
                                    if (primerError == null) {
                                        primerError = e.message
                                            ?: e.javaClass.simpleName
                                    }
                                }
                            }
                        }
                        Toast.makeText(
                            context,
                            "Guardados en Descargas: $ok de " +
                                "${elegidos.size}" +
                                if (fallos > 0) {
                                    " · $fallos con error: $primerError"
                                } else "",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LabAction(
                "MOVER SELECCIÓN A LA PAPELERA",
                LabActionStyle.OUTLINE_RED,
                palette,
                {
                    menuSeleccionOpen = false
                    confirmTrashSeleccion = true
                },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LabActionsRow {
                LabAction(
                    "LIMPIAR SELECCIÓN",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    {
                        seleccionTexto = ""
                        menuSeleccionOpen = false
                    },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    "CERRAR",
                    LabActionStyle.FILLED_ACCENT,
                    palette,
                    { menuSeleccionOpen = false },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (confirmTrashSeleccion && seleccionados.isNotEmpty()) {
        LabDialog(
            title = "MOVER SELECCIÓN A LA PAPELERA",
            palette = palette,
            onDismiss = { confirmTrashSeleccion = false }
        ) {
            Text(
                "Los ${seleccionados.size} archivo(s) " +
                    (formatoSeleccion?.uppercase(Locale.US) ?: "") +
                    " seleccionados se moverán a la papelera de la " +
                    "app. Podrás restaurarlos desde Opciones avanzadas.",
                color = Color(palette.muted),
                fontSize = fsp(10f),
                lineHeight = fsp(15f)
            )
            Spacer(Modifier.height(14.dp))
            LabActionsRow {
                LabAction(
                    "CANCELAR",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    { confirmTrashSeleccion = false },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    "MOVER (${seleccionados.size})",
                    LabActionStyle.FILLED_RED,
                    palette,
                    {
                        vm.trashItems(seleccionados)
                        seleccionTexto = ""
                        confirmTrashSeleccion = false
                    },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    pendingTrash?.let { item ->
        LabDialog(
            title = "MOVER A LA PAPELERA",
            palette = palette,
            onDismiss = { pendingTrash = null }
        ) {
            Text(
                "«${item.name}» se moverá a la papelera de la app. " +
                    "Podrás restaurarlo desde Opciones avanzadas." +
                    if (item.esDePack) {
                        "\n\nAVISO: forma parte de un pack. Mover solo este " +
                            "archivo deja el pack incompleto y puede impedir " +
                            "añadirlo a WhatsApp o enviarlo con audio."
                    } else "",
                color = if (item.esDePack) Color(palette.amber)
                else Color(palette.muted),
                fontSize = fsp(10f),
                lineHeight = fsp(15f)
            )
            Spacer(Modifier.height(14.dp))
            if (item.esDePack) {
                LabAction(
                    "MOVER PACK COMPLETO A LA PAPELERA",
                    LabActionStyle.FILLED_RED,
                    palette,
                    {
                        vm.trashPackOf(item)
                        pendingTrash = null
                    },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            LabActionsRow {
                LabAction(
                    "CANCELAR",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    { pendingTrash = null },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    if (item.esDePack) "SOLO ESTE" else "MOVER",
                    LabActionStyle.FILLED_RED,
                    palette,
                    {
                        vm.trash(item)
                        pendingTrash = null
                    },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // ---------------------------------------------------- Exportar con formato
    if (exportPack != null && !exporting && exportedResult == null) {
        val pack = exportPack!!
        val single = pack.stickers.size == 1
        val runExport: (ComposeExportFormat) -> Unit = { format ->
            exportPack = null
            exporting = true
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    try {
                        when (format) {
                            ComposeExportFormat.ZIP -> UniversalZip.writeZip(
                                context, pack, pack.stickers, null, null,
                                emptyList<SoundStickerWriter.SoundSticker>()
                            )
                            ComposeExportFormat.STK_PACKAGE ->
                                UniversalZip.writeStkPackage(
                                    context, pack, pack.stickers, null, null, null
                                )
                            ComposeExportFormat.STK_SINGLE ->
                                UniversalZip.writeStkSingle(
                                    context, pack, pack.stickers[0],
                                    null, null, null
                                )
                            ComposeExportFormat.WEBP_SINGLE ->
                                UniversalZip.writeWebpSingle(
                                    context, pack, pack.stickers[0]
                                )
                        }
                    } catch (e: Exception) {
                        e
                    }
                }
                exporting = false
                if (outcome is File) {
                    exportedResult = outcome
                    vm.refresh()
                } else {
                    val error = (outcome as? Exception)?.let {
                        it.message ?: it.javaClass.simpleName
                    } ?: "error desconocido"
                    Toast.makeText(
                        context,
                        "No se pudo exportar: $error",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        LabDialog(
            title = "ELEGIR FORMATO DE EXPORTACIÓN",
            palette = palette,
            onDismiss = { exportPack = null }
        ) {
            Text(
                "${pack.stickers.size} sticker(s) · la fecha y el contador se " +
                    "asignan automáticamente.\nFormatos compatibles: " +
                    if (single) "ZIP, STK comprimido, STK individual y WebP individual."
                    else "ZIP y STK comprimido (varios stickers).",
                color = Color(palette.muted),
                fontSize = fsp(9.5f),
                lineHeight = fsp(14f)
            )
            Spacer(Modifier.height(12.dp))
            LabAction(
                "ZIP COMPRIMIDO",
                LabActionStyle.FILLED_ACCENT,
                palette,
                { runExport(ComposeExportFormat.ZIP) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                "STK COMPRIMIDO",
                LabActionStyle.FILLED_GREEN,
                palette,
                { runExport(ComposeExportFormat.STK_PACKAGE) },
                modifier = Modifier.fillMaxWidth()
            )
            if (single) {
                Spacer(Modifier.height(6.dp))
                LabAction(
                    "STK INDIVIDUAL",
                    LabActionStyle.OUTLINE_GREEN,
                    palette,
                    { runExport(ComposeExportFormat.STK_SINGLE) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                LabAction(
                    "WEBP INDIVIDUAL",
                    LabActionStyle.OUTLINE_ACCENT,
                    palette,
                    { runExport(ComposeExportFormat.WEBP_SINGLE) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(12.dp))
            LabAction(
                "CANCELAR",
                LabActionStyle.OUTLINE_MUTED,
                palette,
                { exportPack = null },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (exporting) {
        LabDialog(
            title = "EXPORTANDO",
            palette = palette,
            onDismiss = {}
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LabSpinner(palette, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(14.dp))
                Text(
                    "Generando el archivo con fecha actual y contador propio…",
                    color = Color(palette.muted),
                    fontSize = fsp(9.5f),
                    lineHeight = fsp(14f)
                )
            }
        }
    }

    exportedResult?.let { file ->
        LabDialog(
            title = "ARCHIVO EXPORTADO",
            palette = palette,
            onDismiss = { exportedResult = null }
        ) {
            Text(
                file.name,
                color = Color(palette.text),
                fontSize = fsp(10.5f),
                fontWeight = pesoGlobal()
            )
            Text(
                "${ShareableFiles.formatSize(file.length())} · " +
                    StickerPackShare.mimeFor(file),
                color = Color(palette.muted),
                fontSize = fsp(8.5f),
            )
            Spacer(Modifier.height(12.dp))
            LabAction(
                "COMPARTIR CON OTRA APP",
                LabActionStyle.FILLED_ACCENT,
                palette,
                {
                    WhatsAppIntegrationManager.shareFileAny(
                        context as ComponentActivity,
                        file,
                        StickerPackShare.mimeFor(file)
                    )
                    exportedResult = null
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                "GUARDAR EN LA CARPETA QUE ELIJA (SAF)",
                LabActionStyle.OUTLINE_GREEN,
                palette,
                {
                    pendingSavePath = file.absolutePath
                    saveLauncher.launch(file.name)
                    exportedResult = null
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LabAction(
                "CERRAR",
                LabActionStyle.OUTLINE_MUTED,
                palette,
                { exportedResult = null },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // ------------------------------------------------- Añadir pack a WhatsApp
    addPack?.let { pack ->
        val validation = remember(pack) {
            PackValidator.validate(context, pack)
        }
        val targets = remember(pack) {
            WhatsAppStickerApi.targets(context)
        }
        val available = targets.filter { it.installed && it.enabled }
        LabDialog(
            title = "AÑADIR PACK A WHATSAPP",
            palette = palette,
            onDismiss = { addPack = null }
        ) {
            Text(
                (if (validation.ok) validation.message
                else "El pack no cumple el contrato oficial:\n" + validation.message),
                color = if (validation.ok) Color(palette.green) else Color(palette.red),
                fontSize = fsp(9.5f),
                lineHeight = fsp(14f)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "A · Sticker nativo convencional (API oficial). WhatsApp " +
                    "incorpora los WebP y reproduce la animación; el audio NO " +
                    "forma parte del pack.\n\nVídeo MP4 audiovisual con su " +
                    "audio sincronizado (se comparte como vídeo)." +
                    if (pack.animated && java.io.File(
                            StickerPackBuilder.dir(context, pack.id), ""
                        ).listFiles()?.any {
                            it.isFile && it.name.lowercase().endsWith(".ogg") &&
                                it.length() > 0
                        } == true
                    ) "\n\nSticker sonoro nativo: no disponible con la " +
                        "API pública."
                    else "",
                color = Color(palette.muted),
                fontSize = fsp(8.5f),
                lineHeight = fsp(13f)
            )
            Spacer(Modifier.height(12.dp))
            if (available.isEmpty()) {
                Text(
                    "No hay WhatsApp Messenger ni Business activos. " +
                        "Instálalos o actívalos para usar la API oficial.",
                    color = Color(palette.red),
                    fontSize = fsp(9f)
                )
            }
            available.forEach { target ->
                val status = remember(pack, target.packageName) {
                    WhatsAppStickerApi.queryWhitelist(
                        context, target.packageName, pack.id
                    )
                }
                Spacer(Modifier.height(6.dp))
                LabAction(
                    "AÑADIR A ${target.label.uppercase(Locale.US)} · " +
                        WhatsAppStickerApi.statusLabel(status),
                    LabActionStyle.OUTLINE_GREEN,
                    palette,
                    {
                        try {
                            context.startActivity(
                                WhatsAppStickerApi.buildAddIntent(
                                    target.packageName, pack
                                )
                            )
                            Toast.makeText(
                                context,
                                "Confirma el pack en WhatsApp",
                                Toast.LENGTH_LONG
                            ).show()
                            addPack = null
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(
                                context,
                                "WhatsApp no acepta el intent de packs en esta versión",
                                Toast.LENGTH_LONG
                            ).show()
                        } catch (e: RuntimeException) {
                            Toast.makeText(
                                context,
                                "No se pudo abrir WhatsApp: " +
                                    e.javaClass.simpleName,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    enabled = validation.ok,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(10.dp))
            LabAction(
                "VERIFICAR ESTADO DEL PACK",
                LabActionStyle.OUTLINE_ACCENT,
                palette,
                {
                    val report = targets.filter { it.installed }
                        .joinToString("\n") { target ->
                            target.label + ": " + WhatsAppStickerApi.statusLabel(
                                WhatsAppStickerApi.queryWhitelist(
                                    context, target.packageName, pack.id
                                )
                            )
                        }
                    Toast.makeText(
                        context,
                        report.ifEmpty { "WhatsApp no está instalado" },
                        Toast.LENGTH_LONG
                    ).show()
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LabAction(
                "CERRAR",
                LabActionStyle.OUTLINE_MUTED,
                palette,
                { addPack = null },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // ------------------------------------------------------ Limpiar centro
    if (cleanupOpen) {
        val files = state.files
        var selected by remember(cleanupOpen) { mutableStateOf(setOf<String>()) }
        LabDialog(
            title = "LIMPIAR CENTRO DE ARCHIVOS",
            palette = palette,
            onDismiss = { cleanupOpen = false }
        ) {
            Text(
                "${selected.size} seleccionados de ${files.size}. Se moverán a " +
                    "la papelera y podrás restaurarlos." +
                    if (files.any { it.id in selected && it.esDePack }) {
                        " AVISO: hay archivos de packs; mover solo parte de " +
                            "un pack lo deja incompleto."
                    } else "",
                color = if (selected.isEmpty()) Color(palette.muted)
                else Color(palette.red),
                fontSize = fsp(9.5f),
                lineHeight = fsp(14f)
            )
            Spacer(Modifier.height(10.dp))
            if (files.isEmpty()) {
                Text(
                    "No hay archivos en el Centro de archivos.",
                    color = Color(palette.muted),
                    fontSize = fsp(9.5f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(files, key = { it.id }) { item ->
                        val on = item.id in selected
                        SelectableRow(
                            title = item.name,
                            meta = ShareableFiles.formatSize(item.size) + " · " +
                                item.extension.uppercase(Locale.US),
                            selected = on,
                            palette = palette,
                            accent = Color(palette.red)
                        ) {
                            selected = if (on) selected - item.id
                            else selected + item.id
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LabActionsRow {
                    LabAction(
                        "TODOS",
                        LabActionStyle.OUTLINE_WHITE,
                        palette,
                        { selected = files.map { it.id }.toSet() },
                        modifier = Modifier.weight(1f)
                    )
                    LabAction(
                        "NINGUNO",
                        LabActionStyle.OUTLINE_MUTED,
                        palette,
                        { selected = emptySet() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LabActionsRow {
                LabAction(
                    "CANCELAR",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    { cleanupOpen = false },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    "ENVIAR (${selected.size})",
                    LabActionStyle.FILLED_RED,
                    palette,
                    {
                        val chosen = files.filter { it.id in selected }
                        vm.trashItems(chosen)
                        cleanupOpen = false
                    },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // ------------------------------------------------------------ Papelera
    if (trashOpen) {
        val entries = state.trashEntries
        var selected by remember(trashOpen) { mutableStateOf(setOf<String>()) }
        LabDialog(
            title = "PAPELERA DE RECICLAJE",
            palette = palette,
            onDismiss = { trashOpen = false }
        ) {
            if (entries.isEmpty()) {
                Text(
                    "La papelera está vacía. Los archivos que envíes desde " +
                        "«Limpiar centro» aparecerán aquí y podrás restaurarlos.",
                    color = Color(palette.muted),
                    fontSize = fsp(9.5f),
                    lineHeight = fsp(14f)
                )
            } else {
                Text(
                    "${selected.size} seleccionados de ${entries.size}",
                    color = if (selected.isEmpty()) Color(palette.muted)
                    else Color(palette.amber),
                    fontSize = fsp(9.5f)
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val on = entry.id in selected
                        SelectableRow(
                            title = entry.displayName,
                            meta = entry.mime + " · " +
                                ShareableFiles.formatSize(entry.size) + "\nEliminado: " +
                                formatDate(entry.deletedAt),
                            selected = on,
                            palette = palette,
                            accent = Color(palette.amber)
                        ) {
                            selected = if (on) selected - entry.id
                            else selected + entry.id
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LabActionsRow {
                    LabAction(
                        "RESTAURAR (${selected.size})",
                        LabActionStyle.OUTLINE_GREEN,
                        palette,
                        {
                            vm.restoreEntries(entries.filter { it.id in selected })
                            selected = emptySet()
                        },
                        enabled = selected.isNotEmpty() && !state.busy,
                        modifier = Modifier.weight(1f)
                    )
                    LabAction(
                        "RESTAURAR TODOS",
                        LabActionStyle.FILLED_GREEN,
                        palette,
                        {
                            vm.restoreEntries(entries)
                            selected = emptySet()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                LabActionsRow {
                    LabAction(
                        "ELIMINAR (${selected.size})",
                        LabActionStyle.FILLED_RED,
                        palette,
                        { confirmDeleteIds = selected },
                        enabled = selected.isNotEmpty() && !state.busy,
                        modifier = Modifier.weight(1f)
                    )
                    LabAction(
                        "VACIAR PAPELERA",
                        LabActionStyle.OUTLINE_RED,
                        palette,
                        { confirmEmpty = true },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LabAction(
                "CERRAR",
                LabActionStyle.OUTLINE_MUTED,
                palette,
                { trashOpen = false },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    confirmDeleteIds?.let { ids ->
        LabDialog(
            title = "ELIMINAR DEFINITIVAMENTE",
            palette = palette,
            onDismiss = { confirmDeleteIds = null }
        ) {
            Text(
                "Se eliminarán definitivamente ${ids.size} archivo(s) de la " +
                    "papelera. Esta acción no se puede deshacer.",
                color = Color(palette.red),
                fontSize = fsp(10f),
                lineHeight = fsp(15f)
            )
            Spacer(Modifier.height(14.dp))
            LabActionsRow {
                LabAction(
                    "CANCELAR", LabActionStyle.OUTLINE_MUTED, palette,
                    { confirmDeleteIds = null },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    "ELIMINAR", LabActionStyle.FILLED_RED, palette,
                    {
                        vm.deleteEntries(
                            state.trashEntries.filter { it.id in ids }
                        )
                        confirmDeleteIds = null
                    },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (confirmEmpty) {
        LabDialog(
            title = "VACIAR PAPELERA",
            palette = palette,
            onDismiss = { confirmEmpty = false }
        ) {
            Text(
                "Se eliminarán definitivamente los ${state.trashCount} " +
                    "archivo(s) de la papelera. Esta acción no se puede deshacer.",
                color = Color(palette.red),
                fontSize = fsp(10f),
                lineHeight = fsp(15f)
            )
            Spacer(Modifier.height(14.dp))
            LabActionsRow {
                LabAction(
                    "CANCELAR", LabActionStyle.OUTLINE_MUTED, palette,
                    { confirmEmpty = false },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    "VACIAR", LabActionStyle.FILLED_RED, palette,
                    {
                        vm.emptyTrash()
                        confirmEmpty = false
                    },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private enum class ComposeExportFormat {
    ZIP,
    STK_PACKAGE,
    STK_SINGLE,
    WEBP_SINGLE
}

@Composable
private fun SelectableRow(
    title: String,
    meta: String,
    selected: Boolean,
    palette: ThemeManager.Palette,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape((10f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) accent.copy(alpha = 0.16f) else Color(StyleConfigStore.surfaceColor(androidx.compose.ui.platform.LocalContext.current, palette))
            )
            .labBorder(
                if (selected) accent else Color(palette.stroke),
                shape,
                if (selected) 2.dp else 1.dp
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (selected) "●" else "○",
            color = accent,
            fontSize = fsp(13f)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = Color(palette.text),
                fontSize = fsp(9.5f),
                fontWeight = pesoGlobal(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                meta,
                color = Color(palette.muted),
                fontSize = fsp(7.5f),
                lineHeight = fsp(11f)
            )
        }
    }
}

@Composable
private fun FileCenterRow(
    item: FileCenterItem,
    palette: ThemeManager.Palette,
    selected: Boolean,
    onToggle: () -> Unit,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onTrash: () -> Unit
) {
    val shape = RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) {
                    Color(palette.accent).copy(alpha = 0.14f)
                } else {
                    Color(
                        StyleConfigStore.surfaceColor(
                            androidx.compose.ui.platform.LocalContext.current,
                            palette
                        )
                    )
                }
            )
            .labBorder(
                if (selected) Color(palette.accent)
                else Color(palette.stroke),
                shape
            )
            // Toque = seleccionar/deseleccionar; el desplazamiento de
            // la lista sigue siendo scroll y no selecciona nada.
            .selectable(
                selected = selected,
                role = Role.Checkbox
            ) { onToggle() }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.name,
                modifier = Modifier.weight(1f),
                color = Color(palette.text),
                fontSize = fsp(10f),
                fontWeight = pesoGlobal(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(6.dp))
            if (selected) {
                Text(
                    "✓ SELECCIONADO",
                    color = Color(palette.accent),
                    fontSize = fsp(8.5f),
                    fontWeight = pesoGlobal()
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                item.extension.uppercase(Locale.US),
                color = Color(palette.amber),
                fontSize = fsp(7.5f),
            )
        }
        Text(
            "${ShareableFiles.formatSize(item.size)} · ${formatDate(item.modified)}",
            color = Color(palette.muted),
            fontSize = fsp(8f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.tipo.etiqueta,
                color = when (item.tipo) {
                    TipoArchivoGuardado.CON_AUDIO,
                    TipoArchivoGuardado.ESTATICO_CON_AUDIO,
                    TipoArchivoGuardado.AUDIO -> Color(palette.green)
                    TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO ->
                        Color(palette.accent)
                    else -> Color(palette.muted)
                },
                fontSize = fsp(8f),
                fontWeight = pesoGlobal()
            )
            Spacer(Modifier.width(8.dp))
            Text(
                item.mime,
                color = Color(palette.muted),
                fontSize = fsp(7.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            LabAction(
                "COMPARTIR",
                LabActionStyle.OUTLINE_ACCENT,
                palette,
                onShare,
                compact = true,
                modifier = Modifier.weight(1f)
            )
            LabAction(
                "ABRIR",
                LabActionStyle.OUTLINE_MUTED,
                palette,
                onOpen,
                compact = true,
                modifier = Modifier.weight(1f)
            )
            LabAction(
                "GUARDAR",
                LabActionStyle.OUTLINE_GREEN,
                palette,
                onSave,
                compact = true,
                modifier = Modifier.weight(1f)
            )
            LabAction(
                "BORRAR",
                LabActionStyle.OUTLINE_RED,
                palette,
                onTrash,
                compact = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun formatDate(millis: Long): String =
    if (millis <= 0) "fecha desconocida"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))

/**
 * Pack real de la selección para abrir el menú completo según tipo:
 * un comprimido se importa, WebP de un pack usan su pack/subconjunto
 * y WebP sueltos forman un pack con sus pares Ogg si los tienen.
 * null si la selección no puede ser pack (vídeo, audio, documentos):
 * entonces se usa el diálogo de reserva filtrado por tipo.
 */
private fun resolverPackSeleccion(
    context: Context,
    seleccionados: List<FileCenterItem>,
    sinAudio: Boolean = false
): StickerPackBuilder.Pack? {
    if (seleccionados.isEmpty()) return null
    val primero = seleccionados.first()
    return try {
        when {
            seleccionados.size == 1 &&
                primero.extension in setOf("zip", "stk", "wastickers") ->
                PackImporter.importZip(context, primero.file, null)
            seleccionados.all { it.extension == "webp" && it.esDePack } -> {
                val packId = primero.file.parentFile?.name ?: return null
                if (seleccionados.any {
                        it.file.parentFile?.name != packId
                    }) return null
                val pack = StickerPackBuilder.load(context, packId)
                    ?: return null
                val nombres = seleccionados.map { it.name }.toSet()
                val elegidos = pack.stickers.filter {
                    it.fileName in nombres
                }
                if (elegidos.isEmpty()) null
                else if (elegidos.size == pack.stickers.size && !sinAudio) {
                    pack
                } else {
                    // Sin audio: subconjunto sin pares, para que el
                    // menú no muestre Baileys ni pack con audio.
                    StickerPackBuilder.buildSubset(
                        context, pack, elegidos, null, !sinAudio
                    )
                }
            }
            seleccionados.all { it.extension == "webp" } -> {
                val pack = StickerPackBuilder.Pack()
                pack.id = "com.dujani.soundsticker.pack.sel." +
                    System.currentTimeMillis()
                pack.name = "Selección"
                pack.publisher = "Laboratorio de stickers"
                pack.trayFile = "tray.png"
                pack.animated = primero.tipo ==
                    TipoArchivoGuardado.CON_AUDIO ||
                    primero.tipo ==
                    TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
                pack.createdAt = System.currentTimeMillis()
                val dir = StickerPackBuilder.dir(context, pack.id)
                if (!dir.isDirectory && !dir.mkdirs()) return null
                seleccionados.forEachIndexed { i, item ->
                    val n = i + 1
                    item.file.copyTo(File(dir, "sticker_$n.webp"), true)
                    val ogg = if (sinAudio) {
                        null
                    } else {
                        DetectorTipoArchivo.oggPar(item.file)
                    }
                    if (ogg != null) {
                        item.file.copyTo(
                            File(dir, "sound_sticker_$n.webp"), true
                        )
                        ogg.copyTo(
                            File(dir, "sound_sticker_$n.ogg"), true
                        )
                    }
                    pack.stickers.add(
                        StickerPackBuilder.StickerFile(
                            "sticker_$n.webp", "🎬", "Sticker seleccionado"
                        )
                    )
                }
                val bmp = BitmapFactory.decodeFile(
                    seleccionados.first().file.absolutePath
                ) ?: return null
                val tray = Bitmap.createScaledBitmap(bmp, 96, 96, true)
                java.io.FileOutputStream(File(dir, "tray.png")).use {
                    tray.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                StickerPackBuilder.save(context, pack)
                pack
            }
            seleccionados.size == 1 &&
                primero.extension in setOf("png", "jpg", "jpeg") -> {
                val bmp = BitmapFactory.decodeFile(
                    primero.file.absolutePath
                ) ?: return null
                StickerPackBuilder.buildFromBitmap(
                    context, bmp, primero.name
                )
            }
            else -> null
        }
    } catch (e: Exception) {
        null
    }
}
