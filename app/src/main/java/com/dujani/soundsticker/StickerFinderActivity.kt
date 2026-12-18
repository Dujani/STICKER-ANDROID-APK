/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.ActivityNotFoundException
import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Buscador real de paquetes .zip y .stk con SAF, MediaStore, escaneo
 * cancelable, filtros, orden, duplicados, selección múltiple e importación
 * mediante el motor existente (MediaImporter/UniversalZip).
 *
 * La interfaz usa los mismos componentes que la pantalla principal
 * (LabUi.kt): fondo, tarjetas numeradas, etiquetas monoespaciadas y botones
 * de contorno/relleno con los mismos radios y colores.
 */
class StickerFinderActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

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
                    CabinaShell("BUSCADOR") {
                        StickerFinderScreen(onBack = { finish() })
                    }
                }
            }
        }
    }
}

@Composable
private fun StickerFinderScreen(
    onBack: () -> Unit,
    vm: StickerFinderViewModel = viewModel()
) {
    val context = LocalContext.current
    val textoPackGone = stringResource(R.string.finder_pack_gone)
    val textoSinWhatsApp = stringResource(R.string.finder_no_whatsapp)
    val state by vm.state.collectAsStateWithLifecycle()
    val palette = rememberLabPalette()

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            vm.scanTree(uri)
        }
    }

    val manageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Environment.isExternalStorageManager()) vm.scanAll()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                vm.hasAllFilesAccess() &&
                vm.state.value.needsAllFilesAccess
            ) {
                vm.scanAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val filtered = remember(state.files, state.filter, state.sort) {
        val list = state.files.filter {
            state.filter == null || it.kind == state.filter
        }
        when (state.sort) {
            StickerSort.NAME -> list.sortedBy { it.name.lowercase(Locale.getDefault()) }
            StickerSort.DATE -> list.sortedByDescending { it.modified }
            StickerSort.SIZE -> list.sortedByDescending { it.size }
        }
    }

    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = LabScreenPadding,
            verticalArrangement = Arrangement.spacedBy(LabCardSpacing)
        ) {
            item {
                LabHeader(
                    palette = palette,
                    title = stringResource(R.string.finder_title),
                    subtitle = stringResource(R.string.finder_subtitle),
                    onBack = onBack
                )
            }

            item {
                LabCard(
                    palette = palette,
                    number = "01",
                    title = stringResource(R.string.finder_card_search),
                    sectionColor = Color(palette.accent)
                ) {
                    Text(
                        stringResource(R.string.finder_help),
                        color = Color(palette.muted),
                        fontSize = fsp(9.5f),
                        lineHeight = fsp(14f)
                    )
                    Spacer(Modifier.height(12.dp))
                    LabActionsRow {
                        LabAction(
                            stringResource(R.string.finder_choose_folder),
                            LabActionStyle.FILLED_ACCENT,
                            palette,
                            { folderLauncher.launch(null) },
                            enabled = !state.importing,
                            modifier = Modifier.weight(1f)
                        )
                        LabAction(
                            stringResource(R.string.finder_search),
                            LabActionStyle.OUTLINE_WHITE,
                            palette,
                            { vm.scanAll() },
                            enabled = !state.importing,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (state.needsAllFilesAccess) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.finder_access_warning),
                            color = Color(palette.amber),
                            fontSize = fsp(8.5f),
                            lineHeight = fsp(12f)
                        )
                        Spacer(Modifier.height(8.dp))
                        LabAction(
                            stringResource(R.string.finder_grant),
                            LabActionStyle.FILLED_ACCENT,
                            palette,
                            { openAllFilesSettings(context, manageLauncher) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "02",
                    title = stringResource(R.string.finder_filters),
                    sectionColor = Color(palette.green)
                ) {
                    LabSectionLabel(stringResource(R.string.finder_file_type), palette)
                    Spacer(Modifier.height(8.dp))
                    LabActionsRow {
                        LabChip(
                            stringResource(R.string.finder_all),
                            state.filter == null,
                            palette,
                            Color(palette.accent)
                        ) { vm.setFilter(null) }
                        LabChip(
                            "ZIP",
                            state.filter == StickerFileKind.ZIP,
                            palette,
                            Color(palette.accent)
                        ) { vm.setFilter(StickerFileKind.ZIP) }
                        LabChip(
                            ".STK",
                            state.filter == StickerFileKind.STK,
                            palette,
                            Color(palette.accent)
                        ) { vm.setFilter(StickerFileKind.STK) }
                    }
                    Spacer(Modifier.height(12.dp))
                    LabSectionLabel(stringResource(R.string.finder_sort_by), palette)
                    Spacer(Modifier.height(8.dp))
                    LabActionsRow {
                        LabChip(
                            stringResource(R.string.finder_name),
                            state.sort == StickerSort.NAME,
                            palette,
                            Color(palette.green)
                        ) { vm.setSort(StickerSort.NAME) }
                        LabChip(
                            stringResource(R.string.finder_date),
                            state.sort == StickerSort.DATE,
                            palette,
                            Color(palette.green)
                        ) { vm.setSort(StickerSort.DATE) }
                        LabChip(
                            stringResource(R.string.finder_size),
                            state.sort == StickerSort.SIZE,
                            palette,
                            Color(palette.green)
                        ) { vm.setSort(StickerSort.SIZE) }
                    }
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
                    title = stringResource(R.string.finder_results),
                    sectionColor = Color(palette.amber)
                ) {
                    Text(
                        pluralStringResource(
                            R.plurals.finder_results_count,
                            filtered.size,
                            filtered.size
                        ) + " · " + pluralStringResource(
                            R.plurals.finder_selected_count,
                            state.selected.size,
                            state.selected.size
                        ) + if (state.parcial) " · PARCIAL" else "",
                        color = Color(palette.muted),
                        fontSize = fsp(9f),
                    )

                    if (state.scanning) {
                        Spacer(Modifier.height(10.dp))
                        LabProgress(progress = null, palette = palette)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (state.current.isEmpty()) {
                                pluralStringResource(
                                    R.plurals.finder_analyzing,
                                    state.scanned,
                                    state.scanned
                                )
                            } else {
                                pluralStringResource(
                                    R.plurals.finder_analyzing_current,
                                    state.scanned,
                                    state.scanned,
                                    state.current
                                )
                            },
                            color = Color(palette.muted),
                            fontSize = fsp(8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                        LabAction(
                            stringResource(R.string.finder_cancel),
                            LabActionStyle.OUTLINE_AMBER,
                            palette,
                            { vm.cancelScan() }
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    if (filtered.isEmpty()) {
                        Text(
                            if (state.scanning) stringResource(R.string.finder_searching)
                            else stringResource(R.string.finder_empty),
                            color = Color(palette.muted),
                            fontSize = fsp(9f),
                            lineHeight = fsp(13f)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(340.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            items(filtered, key = { it.id }) { file ->
                                FileRow(
                                    file = file,
                                    checked = file.id in state.selected,
                                    palette = palette,
                                    onToggle = { vm.toggle(file) }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    LabActionsRow {
                        LabAction(
                            stringResource(R.string.finder_select_all),
                            LabActionStyle.OUTLINE_MUTED,
                            palette,
                            { vm.selectAll(filtered) }
                        )
                        LabAction(
                            stringResource(R.string.finder_select_none),
                            LabActionStyle.OUTLINE_MUTED,
                            palette,
                            { vm.clearSelection() }
                        )
                        LabAction(
                            if (state.importing) stringResource(R.string.finder_importing)
                            else stringResource(
                                R.string.finder_import_count,
                                state.selected.size
                            ),
                            LabActionStyle.FILLED_GREEN,
                            palette,
                            { vm.importSelected() },
                            enabled = state.selected.isNotEmpty() && !state.importing && !state.scanning,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (state.outcomes.isNotEmpty() && !state.importing) {
        ImportOutcomesDialog(
            outcomes = state.outcomes,
            palette = palette,
            onDismiss = { vm.dismissOutcomes() },
            onAdd = { packId, pkg ->
                val pack = StickerPackBuilder.load(context, packId)
                if (pack == null) {
                    Toast.makeText(
                        context,
                        textoPackGone,
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    try {
                        context.startActivity(
                            WhatsAppStickerApi.buildAddIntent(pkg, pack)
                        )
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(
                            context,
                            textoSinWhatsApp,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun FileRow(
    file: FoundStickerFile,
    checked: Boolean,
    palette: ThemeManager.Palette,
    onToggle: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
    val borderColor =
        if (checked) Color(palette.accent) else Color(palette.stroke)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (checked) Color(palette.accent).copy(alpha = 0.14f)
                else Color(StyleConfigStore.surfaceColor(androidx.compose.ui.platform.LocalContext.current, palette))
            )
            .labBorder(borderColor, shape)
            .clickable { onToggle() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .labBorder(
                    if (checked) Color(palette.accent) else Color(palette.stroke),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(palette.accent))
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    file.name,
                    modifier = Modifier.weight(1f, fill = false),
                    color = Color(palette.text),
                    fontSize = fsp(10f),
                    fontWeight = pesoGlobal(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (file.kind == StickerFileKind.STK) ".STK" else ".ZIP",
                    color = Color(palette.accent),
                    fontSize = fsp(8f),
                )
                if (file.duplicate) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.finder_duplicate),
                        color = Color(palette.amber),
                        fontSize = fsp(7f),
                    )
                }
            }
            Text(
                "${formatBytes(context, file.size)} · ${formatDate(context, file.modified)}",
                color = Color(palette.muted),
                fontSize = fsp(8f),
            )
            Text(
                file.path,
                color = Color(palette.muted),
                fontSize = fsp(7.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImportOutcomesDialog(
    outcomes: List<StickerImportOutcome>,
    palette: ThemeManager.Palette,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    LabDialog(
        title = stringResource(R.string.finder_outcomes),
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            outcomes.forEach { outcome ->
                val color =
                    if (outcome.ok) Color(palette.green) else Color(palette.red)
                val shape = RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(color.copy(alpha = 0.10f))
                        .labBorder(color.copy(alpha = 0.55f), shape)
                        .padding(10.dp)
                ) {
                    Text(
                        outcome.name,
                        color = Color(palette.text),
                        fontSize = fsp(9.5f),
                        fontWeight = pesoGlobal(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        outcome.message,
                        color = Color(palette.muted),
                        fontSize = fsp(8.5f),
                        lineHeight = fsp(12f)
                    )
                    if (outcome.ok && outcome.packId != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LabAction(
                                "WHATSAPP",
                                LabActionStyle.OUTLINE_GREEN,
                                palette,
                                {
                                    onAdd(
                                        outcome.packId,
                                        WhatsAppStickerApi.CONSUMER_PACKAGE
                                    )
                                }
                            )
                            LabAction(
                                "BUSINESS",
                                LabActionStyle.OUTLINE_GREEN,
                                palette,
                                {
                                    onAdd(
                                        outcome.packId,
                                        WhatsAppStickerApi.BUSINESS_PACKAGE
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LabAction(
            stringResource(R.string.finder_close),
            LabActionStyle.OUTLINE_ACCENT,
            palette,
            onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun openAllFilesSettings(
    context: Context,
    launcher: androidx.activity.result.ActivityResultLauncher<Intent>
) {
    val perApp = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        "package:${context.packageName}".toUri()
    )
    try {
        launcher.launch(perApp)
        return
    } catch (_: ActivityNotFoundException) {
    }
    try {
        launcher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(
            context,
            context.getString(R.string.finder_settings_hint),
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun formatBytes(context: Context, bytes: Long): String = when {
    bytes <= 0 -> context.getString(R.string.finder_unknown_size)
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun formatDate(context: Context, millis: Long): String =
    if (millis <= 0) context.getString(R.string.finder_unknown_date)
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))
