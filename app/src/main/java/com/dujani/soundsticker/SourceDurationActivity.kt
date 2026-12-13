package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import java.io.File
import java.util.Locale

class SourceDurationActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        val palette = ThemeManager.load(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme(palette = palette) {
                    SourceDurationScreen(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
fun SourceDurationScreen(
    onClose: () -> Unit,
    vm: SourceDurationViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val palette = rememberLabPalette()
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            vm.loadVideo(uri)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(Modifier.fillMaxSize()) {
            GlobalAnimatedBackground(palette)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("◈", color = Color(palette.amber), fontSize = fsp(16f))
                    Spacer(Modifier.width(7.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "FUENTE Y DURACIÓN",
                            color = Color(palette.accent),
                            fontSize = fsp(15f),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = fsp(1.3f)
                        )
                        Text(
                            "COMPOSE // STICKER PLAN",
                            color = Color(palette.amber),
                            fontSize = fsp(7.5f),
                            letterSpacing = fsp(1f)
                        )
                    }
                    TextButton(onClick = onClose) {
                        Text("CERRAR", fontSize = fsp(8f))
                    }
                }

                SourceCard(
                    state = state,
                    palette = palette,
                    onPick = { picker.launch(arrayOf("video/*")) },
                    onRemove = { vm.removeVideo() }
                )

                if (state.uri != null) {
                    DurationCard(state = state, palette = palette) { seconds ->
                        vm.toggleDuration(seconds)
                    }
                    PlanCard(state = state, palette = palette)
                    ExportCard(
                        state = state,
                        palette = palette,
                        onExport = { vm.export() },
                        onResults = {
                            val paths = ArrayList(state.results.map { it.absolutePath })
                            if (paths.isNotEmpty()) {
                                context.startActivity(
                                    Intent(context, Mp4ResultActivity::class.java)
                                        .putStringArrayListExtra("paths", paths)
                                )
                            }
                        },
                        onAdvanced = {
                            context.startActivity(
                                Intent(context, MainActivity::class.java)
                            )
                        }
                    )
                } else {
                    val forma = RoundedCornerShape(12.dp)
                    Card(
                        modifier = Modifier.then(labBorder(
                            Color(palette.stroke).copy(alpha = 0.85f), forma
                        )),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(palette.card).copy(alpha = 0.78f)
                        ),
                        shape = forma
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "Elige un vídeo para calcular la duración, el plan de " +
                                    "segmentos y los MP4. El motor es el mismo " +
                                    "StickerTranscoder de la app, sin duplicarlo.",
                                fontSize = fsp(9.5f),
                                color = Color(palette.muted)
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
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(message, modifier = Modifier.weight(1f), fontSize = fsp(9f))
                            TextButton(onClick = { vm.clearMessage() }) {
                                Text("OK", fontSize = fsp(8f))
                            }
                        }
                    }
                }

                Text(
                    "Recorte fino, fotogramas y packs siguen disponibles en " +
                        "Herramientas avanzadas mientras se migran sus diálogos.",
                    fontSize = fsp(8f),
                    color = Color(palette.muted)
                )
            }
        }
    }
}

@Composable
private fun SourceCard(
    state: SourceDurationState,
    palette: ThemeManager.Palette,
    onPick: () -> Unit,
    onRemove: () -> Unit
) {
    val forma = RoundedCornerShape(14.dp)
    Card(
        modifier = Modifier.then(labBorder(
            Color(palette.accent).copy(alpha = 0.7f), forma
        )),
        colors = CardDefaults.cardColors(
            containerColor = Color(palette.card).copy(alpha = 0.82f)
        ),
        shape = forma
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                "01 · FUENTE",
                fontSize = fsp(9f),
                fontWeight = FontWeight.Bold,
                color = Color(palette.accent),
                letterSpacing = fsp(0.8f)
            )
            if (state.uri == null) {
                Text(
                    "Sin vídeo cargado.",
                    fontSize = fsp(10f),
                    color = Color(palette.muted)
                )
                Button(
                    onClick = onPick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(palette.accent),
                        contentColor = Color(palette.bg)
                    )
                ) {
                    Text("ELEGIR VÍDEO", fontSize = fsp(10f))
                }
            } else {
                Text(
                    state.name,
                    fontSize = fsp(10f),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${formatDuration(state.durationMs)} · " +
                        ShareableFiles.formatSize(state.sizeBytes) +
                        "\nRecorte actual: completo · centrado",
                    fontSize = fsp(9f),
                    color = Color(palette.muted)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onPick, modifier = Modifier.weight(1f)) {
                        Text("CAMBIAR", fontSize = fsp(9f))
                    }
                    OutlinedButton(onClick = onRemove, modifier = Modifier.weight(1f)) {
                        Text("QUITAR", fontSize = fsp(9f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DurationCard(
    state: SourceDurationState,
    palette: ThemeManager.Palette,
    onToggle: (Int) -> Unit
) {
    val plan = state.plan
    val forma = RoundedCornerShape(14.dp)
    Card(
        modifier = Modifier.then(labBorder(
            Color(palette.stroke).copy(alpha = 0.85f), forma
        )),
        colors = CardDefaults.cardColors(
            containerColor = Color(palette.card).copy(alpha = 0.78f)
        ),
        shape = forma
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                "02 · DURACIÓN DE STICKERS",
                fontSize = fsp(9f),
                fontWeight = FontWeight.Bold,
                color = Color(palette.green),
                letterSpacing = fsp(0.8f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf(3, 5, 10, 20, 30).forEach { seconds ->
                    FilterChip(
                        selected = seconds in state.durations,
                        onClick = { onToggle(seconds) },
                        label = {
                            val count = plan?.counts?.get(seconds) ?: 0
                            Text(
                                "$seconds s" + if (count > 0) " · $count" else "",
                                fontSize = fsp(8f)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(palette.accent).copy(alpha = 0.28f)
                        )
                    )
                }
            }
            Text(
                if (plan == null) "Cargando plan…"
                else if (plan.isEmpty) "Selecciona al menos una duración que quepa."
                else plan.summary(),
                fontSize = fsp(9f),
                color = Color(palette.muted)
            )
        }
    }
}

@Composable
private fun PlanCard(state: SourceDurationState, palette: ThemeManager.Palette) {
    val plan = state.plan ?: return
    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(palette.card).copy(alpha = 0.66f)
        )
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                "PLAN",
                fontSize = fsp(8f),
                letterSpacing = fsp(1f),
                color = Color(palette.amber)
            )
            Text(
                "Original ${formatDuration(plan.originalMs)} · " +
                    "usado ${formatDuration(plan.usedMs)} · " +
                    "sobrante ${formatDuration(plan.leftoverMs)}",
                fontSize = fsp(8.5f),
                color = Color(palette.muted)
            )
            plan.segments.forEach { segment ->
                Text(
                    "${segment.index}. ${formatDuration(segment.startMs)} – " +
                        "${formatDuration(segment.endMs)} · ${segment.durationSeconds} s",
                    fontSize = fsp(8.5f)
                )
            }
        }
    }
}

@Composable
private fun ExportCard(
    state: SourceDurationState,
    palette: ThemeManager.Palette,
    onExport: () -> Unit,
    onResults: () -> Unit,
    onAdvanced: () -> Unit
) {
    val plan = state.plan
    val forma = RoundedCornerShape(14.dp)
    Card(
        modifier = Modifier.then(labBorder(
            Color(palette.green).copy(alpha = 0.7f), forma
        )),
        colors = CardDefaults.cardColors(
            containerColor = Color(palette.card).copy(alpha = 0.82f)
        ),
        shape = forma
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                "03 · GENERAR MP4",
                fontSize = fsp(9f),
                fontWeight = FontWeight.Bold,
                color = Color(palette.green),
                letterSpacing = fsp(0.8f)
            )
            Text(
                "Un MP4 por segmento, H.264 + AAC, 512×512 y timestamps desde 0. " +
                    "Se guarda en la galería.",
                fontSize = fsp(9f),
                color = Color(palette.muted)
            )
            if (state.exporting) {
                LinearProgressIndicator(
                    progress = { state.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(palette.accent)
                )
                Text(state.stage, fontSize = fsp(8.5f), color = Color(palette.muted))
            }
            Button(
                onClick = onExport,
                enabled = !state.exporting && plan != null && !plan.isEmpty,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(palette.green),
                    contentColor = Color(palette.bg)
                )
            ) {
                Text(
                    if (state.exporting) "EXPORTANDO…" else
                        "GENERAR ${plan?.segments?.size ?: 0} MP4",
                    fontSize = fsp(10f)
                )
            }
            if (state.results.isNotEmpty() && !state.exporting) {
                Button(
                    onClick = onResults,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(palette.accent),
                        contentColor = Color(palette.bg)
                    )
                ) {
                    Text("VER ${state.results.size} MP4", fontSize = fsp(10f))
                }
            }
            OutlinedButton(onClick = onAdvanced, modifier = Modifier.fillMaxWidth()) {
                Text("HERRAMIENTAS AVANZADAS (RECORTE/PACKS)", fontSize = fsp(8.5f))
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
