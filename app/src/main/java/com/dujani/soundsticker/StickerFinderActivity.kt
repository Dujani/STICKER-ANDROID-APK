package com.dujani.soundsticker

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Buscador real de paquetes .zip y .stk con SAF, MediaStore, escaneo
 * cancelable, filtros, orden, duplicados, selección múltiple e importación
 * mediante el motor existente (MediaImporter/UniversalZip).
 */
class StickerFinderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val palette = ThemeManager.load(this)
        setContent {
            FinderTheme(palette) {
                StickerFinderScreen()
            }
        }
    }
}

@Composable
private fun FinderTheme(palette: ThemeManager.Palette, content: @Composable () -> Unit) {
    LabTheme(palette, content)
}

@Composable
private fun StickerFinderScreen(vm: StickerFinderViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val palette = remember { ThemeManager.load(context) }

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

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(Modifier.fillMaxSize()) {
            LabBackground(palette)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "◈",
                        color = Color(palette.amber),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text(
                            "BUSCADOR .ZIP / .STK",
                            color = Color(palette.accent),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                        Text(
                            "SCAN // SAF · MEDIASTORE · IMPORT ENGINE",
                            color = Color(palette.amber),
                            fontSize = 7.5.sp,
                            letterSpacing = 1.sp
                        )
                    }
                }
                Text(
                    "Escanea carpetas con SAF, detecta duplicados y reutiliza el " +
                        "importador existente. Sin permisos amplios de almacenamiento.",
                    color = Color(palette.muted),
                    fontSize = 10.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { folderLauncher.launch(null) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(palette.accent),
                            contentColor = Color(palette.bg)
                        )
                    ) {
                        Text("ELEGIR CARPETA", fontSize = 10.sp)
                    }
                    OutlinedButton(
                        onClick = { vm.scanDownloads() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("DESCARGAS", fontSize = 10.sp)
                    }
                }

                if (state.scanning) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(palette.card).copy(alpha = 0.85f)
                        ),
                        border = BorderStroke(1.dp, Color(palette.accent).copy(alpha = 0.5f))
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = Color(palette.accent)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Analizando… ${state.scanned} archivos" +
                                    if (state.current.isNotEmpty())
                                        " · ${state.current}" else "",
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = { vm.cancelScan() }) {
                                Text("CANCELAR BÚSQUEDA", fontSize = 9.sp)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = state.filter == null,
                        onClick = { vm.setFilter(null) },
                        label = { Text("TODOS", fontSize = 9.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(palette.accent).copy(alpha = 0.30f)
                        )
                    )
                    FilterChip(
                        selected = state.filter == StickerFileKind.ZIP,
                        onClick = { vm.setFilter(StickerFileKind.ZIP) },
                        label = { Text("ZIP", fontSize = 9.sp) }
                    )
                    FilterChip(
                        selected = state.filter == StickerFileKind.STK,
                        onClick = { vm.setFilter(StickerFileKind.STK) },
                        label = { Text(".STK", fontSize = 9.sp) }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("ORDEN", fontSize = 8.sp, color = Color(palette.muted))
                    SortChip("NOMBRE", state.sort == StickerSort.NAME) {
                        vm.setSort(StickerSort.NAME)
                    }
                    SortChip("FECHA", state.sort == StickerSort.DATE) {
                        vm.setSort(StickerSort.DATE)
                    }
                    SortChip("TAMAÑO", state.sort == StickerSort.SIZE) {
                        vm.setSort(StickerSort.SIZE)
                    }
                }

                state.message?.let { message ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(palette.amber).copy(alpha = 0.14f)
                        ),
                        border = BorderStroke(
                            1.dp, Color(palette.amber).copy(alpha = 0.5f)
                        )
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                message,
                                modifier = Modifier.weight(1f),
                                fontSize = 9.sp
                            )
                            TextButton(onClick = { vm.clearMessage() }) {
                                Text("OK", fontSize = 9.sp)
                            }
                        }
                    }
                }

                Text(
                    "${filtered.size} resultado(s) · ${state.selected.size} seleccionado(s)",
                    fontSize = 9.sp,
                    color = Color(palette.muted)
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { vm.selectAll(filtered) }) {
                        Text("TODO", fontSize = 9.sp)
                    }
                    TextButton(onClick = { vm.clearSelection() }) {
                        Text("NADA", fontSize = 9.sp)
                    }
                    Button(
                        onClick = { vm.importSelected() },
                        enabled = state.selected.isNotEmpty() && !state.importing,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(palette.green),
                            contentColor = Color(palette.bg)
                        )
                    ) {
                        Text(
                            if (state.importing) "IMPORTANDO…"
                            else "IMPORTAR (${state.selected.size})",
                            fontSize = 10.sp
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
                    Toast.makeText(context, "El pack importado ya no existe",
                        Toast.LENGTH_LONG).show()
                } else {
                    try {
                        context.startActivity(WhatsAppStickerApi.buildAddIntent(pkg, pack))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context,
                            "WhatsApp no acepta packs en esta versión",
                            Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            label,
            fontSize = 8.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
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
    Card(
        onClick = onToggle,
        colors = CardDefaults.cardColors(
            containerColor = if (checked) Color(palette.accent).copy(alpha = 0.16f)
            else Color(palette.card).copy(alpha = 0.82f)
        ),
        border = BorderStroke(
            1.dp,
            if (checked) Color(palette.accent).copy(alpha = 0.7f)
            else Color(palette.stroke).copy(alpha = 0.55f)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        file.name,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (file.kind == StickerFileKind.STK) ".STK" else ".ZIP",
                        fontSize = 8.sp,
                        color = Color(palette.accent)
                    )
                    if (file.duplicate) {
                        Spacer(Modifier.width(5.dp))
                        Text("DUPLICADO", fontSize = 7.sp, color = Color(palette.amber))
                    }
                }
                Text(
                    "${formatBytes(file.size)} · ${formatDate(file.modified)}",
                    fontSize = 8.sp,
                    color = Color(palette.muted)
                )
                Text(
                    file.path,
                    fontSize = 7.5.sp,
                    color = Color(palette.muted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("RESULTADO DE IMPORTACIÓN", fontSize = 12.sp) },
        text = {
            Column(
                modifier = Modifier
                    .height(320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                outcomes.forEach { outcome ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (outcome.ok)
                                Color(palette.green).copy(alpha = 0.12f)
                            else Color(palette.red).copy(alpha = 0.12f)
                        )
                    ) {
                        Column(Modifier.padding(9.dp)) {
                            Text(
                                outcome.name,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(outcome.message, fontSize = 8.sp)
                            if (outcome.ok && outcome.packId != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    TextButton(onClick = {
                                        onAdd(outcome.packId, WhatsAppStickerApi.CONSUMER_PACKAGE)
                                    }) {
                                        Text("WHATSAPP", fontSize = 8.sp)
                                    }
                                    TextButton(onClick = {
                                        onAdd(outcome.packId, WhatsAppStickerApi.BUSINESS_PACKAGE)
                                    }) {
                                        Text("BUSINESS", fontSize = 8.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("CERRAR") }
        }
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "tamaño desconocido"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun formatDate(millis: Long): String =
    if (millis <= 0) "fecha desconocida"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))
