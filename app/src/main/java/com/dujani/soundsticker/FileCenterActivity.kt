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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Centro de Archivos migrado a Kotlin + Jetpack Compose. */
class FileCenterActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val palette = ThemeManager.load(this)
        setContent {
            LabTheme(palette) {
                FileCenterScreen()
            }
        }
    }
}

@Composable
private fun FileCenterScreen(vm: FileCenterViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val palette = remember { ThemeManager.load(context) }
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(StickerSort.DATE) }
    var pendingSave by remember { mutableStateOf<File?>(null) }
    var pendingTrash by remember { mutableStateOf<FileCenterItem?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val source = pendingSave
        pendingSave = null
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
                if (error == null) "Guardado: ${source.name}" else "Error al guardar: $error",
                Toast.LENGTH_LONG
            ).show()
        }
    }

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

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(Modifier.fillMaxSize()) {
            LabBackground(palette)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("◈", color = Color(palette.amber), fontSize = 16.sp)
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text(
                            "CENTRO DE ARCHIVOS",
                            color = Color(palette.accent),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp
                        )
                        Text(
                            "LAB // STORAGE GRID",
                            color = Color(palette.amber),
                            fontSize = 7.5.sp,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(palette.card).copy(alpha = 0.78f)
                    ),
                    border = BorderStroke(
                        1.dp, Color(palette.accent).copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "${state.files.size} archivos",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                ShareableFiles.formatSize(totalBytes),
                                fontSize = 9.sp,
                                color = Color(palette.muted)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "PAPELERA ${state.trashCount}",
                                fontSize = 9.sp,
                                color = Color(palette.amber)
                            )
                            Text(
                                "SAF · FILEPROVIDER",
                                fontSize = 8.sp,
                                color = Color(palette.muted)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = filter == null,
                        onClick = { filter = null },
                        label = { Text("TODO", fontSize = 8.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(palette.accent).copy(alpha = 0.28f)
                        )
                    )
                    listOf("zip", "stk", "webp", "mp4", "png", "ogg").forEach { ext ->
                        FilterChip(
                            selected = filter == ext,
                            onClick = { filter = if (filter == ext) null else ext },
                            label = { Text(ext.uppercase(Locale.US), fontSize = 8.sp) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("ORDEN", fontSize = 8.sp, color = Color(palette.muted))
                    listOf(
                        "FECHA" to StickerSort.DATE,
                        "NOMBRE" to StickerSort.NAME,
                        "TAMAÑO" to StickerSort.SIZE
                    ).forEach { (label, mode) ->
                        TextButton(onClick = { sort = mode }) {
                            Text(
                                label,
                                fontSize = 8.sp,
                                fontWeight = if (sort == mode) FontWeight.Bold
                                else FontWeight.Normal
                            )
                        }
                    }
                }

                state.message?.let { message ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(palette.amber).copy(alpha = 0.14f)
                        )
                    ) {
                        Row(
                            Modifier.padding(9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(message, modifier = Modifier.weight(1f), fontSize = 9.sp)
                            TextButton(onClick = { vm.clearMessage() }) {
                                Text("OK", fontSize = 9.sp)
                            }
                        }
                    }
                }

                if (state.loading) {
                    Text("Leyendo almacenamiento…", fontSize = 10.sp)
                } else if (filtered.isEmpty()) {
                    Text(
                        "No hay archivos con este filtro. Crea un pack, exporta un MP4 " +
                            "o importa un ZIP/.STK.",
                        fontSize = 10.sp,
                        color = Color(palette.muted)
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        FileCenterRow(
                            item = item,
                            palette = palette,
                            onShare = {
                                WhatsAppIntegrationManager.shareFileAny(
                                    context as ComponentActivity, item.file, item.mime
                                )
                            },
                            onOpen = {
                                WhatsAppIntegrationManager.openFile(
                                    context as ComponentActivity, item.file, item.mime
                                )
                            },
                            onSave = {
                                pendingSave = item.file
                                saveLauncher.launch(item.name)
                            },
                            onTrash = { pendingTrash = item }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(context, MainActivity::class.java)
                                .putExtra("open_legacy_center", true)
                            try {
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "No se pudo abrir",
                                    Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("OPCIONES AVANZADAS", fontSize = 9.sp)
                    }
                    Button(
                        onClick = { vm.refresh() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(palette.accent),
                            contentColor = Color(palette.bg)
                        )
                    ) {
                        Text("ACTUALIZAR", fontSize = 9.sp)
                    }
                }
            }
        }
    }

    pendingTrash?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingTrash = null },
            title = { Text("MOVER A LA PAPELERA", fontSize = 12.sp) },
            text = {
                Text(
                    "«${item.name}» se moverá a la papelera de la app. " +
                        "Podrás restaurarlo desde Opciones avanzadas.",
                    fontSize = 10.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.trash(item)
                    pendingTrash = null
                }) { Text("MOVER") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTrash = null }) { Text("CANCELAR") }
            }
        )
    }
}

@Composable
private fun FileCenterRow(
    item: FileCenterItem,
    palette: ThemeManager.Palette,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onTrash: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(palette.card).copy(alpha = 0.80f)
        ),
        border = BorderStroke(1.dp, Color(palette.stroke).copy(alpha = 0.65f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "▣",
                    color = Color(palette.accent),
                    fontSize = 13.sp
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    item.name,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    item.extension.uppercase(Locale.US),
                    fontSize = 7.5.sp,
                    color = Color(palette.amber)
                )
            }
            Text(
                "${ShareableFiles.formatSize(item.size)} · ${formatDate(item.modified)}" +
                    "\n${item.mime}",
                fontSize = 8.sp,
                color = Color(palette.muted)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SmallAction("COMPARTIR", palette.accent, onShare, Modifier.weight(1f))
                SmallAction("ABRIR", palette.muted, onOpen, Modifier.weight(1f))
                SmallAction("GUARDAR", palette.green, onSave, Modifier.weight(1f))
                SmallAction("BORRAR", palette.red, onTrash, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SmallAction(
    label: String,
    color: Int,
    onClick: () -> Unit,
    modifier: Modifier
) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(label, fontSize = 7.5.sp, color = Color(color))
    }
}

private fun formatDate(millis: Long): String =
    if (millis <= 0) "fecha desconocida"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))
