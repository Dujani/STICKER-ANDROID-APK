/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.util.Locale

class SourceDurationActivity : ComponentActivity() {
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
        val palette = ThemeManager.load(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme(palette = palette) {
                    CabinaShell("FUENTE Y DURACIÓN") {
                        SourceDurationScreen(onClose = { finish() })
                    }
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
                    IconoLaboratorioAnimado(palette)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "FUENTE Y DURACIÓN",
                            color = Color(palette.accent),
                            fontSize = fsp(15f), fontFamily = appFontFamily(),
                            fontWeight = pesoGlobal(),
                            letterSpacing = fsp(1.3f)
                        )
                        Text(
                            "COMPOSE // STICKER PLAN",
                            color = Color(palette.amber),
                            fontSize = fsp(7.5f), fontFamily = appFontFamily(),
                            letterSpacing = fsp(1f)
                        )
                    }
                    LabAction(
                        "CERRAR", LabActionStyle.OUTLINE_MUTED, palette,
                        onClick = onClose, compact = true
                    )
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
                            // 126: CLEAR_TOP|SINGLE_TOP reutiliza la
                            // principal existente en vez de duplicarla
                            // sobre esta pantalla (singleTop solo evita
                            // duplicar si ya está arriba del todo).
                            context.startActivity(
                                Intent(context, MainActivity::class.java)
                                    .addFlags(
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                                    )
                            )
                        }
                    )
                } else {
                    LabSurface(palette) {
                        Column {
                            Text(
                                "Elige un vídeo para calcular la duración, el plan de " +
                                    "segmentos y los MP4. El motor es el mismo " +
                                    "StickerTranscoder de la app, sin duplicarlo.",
                                fontSize = fsp(9.5f), fontFamily = appFontFamily(),
                                color = Color(palette.muted)
                            )
                        }
                    }
                }

                state.message?.let { message ->
                    LabMessage(
                        message, palette, Color(palette.amber)
                    ) { vm.clearMessage() }
                }

                Text(
                    "Recorte fino, fotogramas y packs siguen disponibles en " +
                        "Herramientas avanzadas mientras se migran sus diálogos.",
                    fontSize = fsp(8f), fontFamily = appFontFamily(),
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
    LabSurface(palette) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                "01 · FUENTE",
                fontSize = fsp(9f), fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                color = Color(palette.accent),
                letterSpacing = fsp(0.8f)
            )
            if (state.uri == null) {
                Text(
                    "Sin vídeo cargado.",
                    fontSize = fsp(10f), fontFamily = appFontFamily(),
                    color = Color(palette.muted)
                )
                LabAction(
                    "ELEGIR VÍDEO", LabActionStyle.FILLED_ACCENT, palette,
                    onClick = onPick, modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    state.name,
                    fontSize = fsp(10f), fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${formatDuration(state.durationMs)} · " +
                        ShareableFiles.formatSize(state.sizeBytes) +
                        "\nRecorte actual: completo · centrado",
                    fontSize = fsp(9f), fontFamily = appFontFamily(),
                    color = Color(palette.muted)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LabAction(
                        "CAMBIAR", LabActionStyle.OUTLINE_ACCENT, palette,
                        onClick = onPick, compact = true,
                        enabled = !state.exporting,
                        modifier = Modifier.weight(1f)
                    )
                    LabAction(
                        "QUITAR", LabActionStyle.OUTLINE_RED, palette,
                        onClick = onRemove, compact = true,
                        enabled = !state.exporting,
                        modifier = Modifier.weight(1f)
                    )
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
    LabSurface(palette) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                "02 · DURACIÓN DE STICKERS",
                fontSize = fsp(9f), fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                color = Color(palette.green),
                letterSpacing = fsp(0.8f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf(3, 5, 10, 20, 30).forEach { seconds ->
                    val count = plan?.counts?.get(seconds) ?: 0
                    LabChip(
                        label = "$seconds s" + if (count > 0) " · $count" else "",
                        selected = seconds in state.durations,
                        palette = palette,
                        color = Color(palette.accent),
                        enabled = !state.exporting
                    ) { onToggle(seconds) }
                }
            }
            Text(
                if (plan == null) "Cargando plan…"
                else if (plan.isEmpty) "Selecciona al menos una duración que quepa."
                else plan.summary(),
                fontSize = fsp(9f), fontFamily = appFontFamily(),
                color = Color(palette.muted)
            )
        }
    }
}

@Composable
private fun PlanCard(state: SourceDurationState, palette: ThemeManager.Palette) {
    val plan = state.plan ?: return
    LabSurface(palette) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                "PLAN",
                fontSize = fsp(8f), fontFamily = appFontFamily(),
                letterSpacing = fsp(1f),
                color = Color(palette.amber)
            )
            Text(
                "Original ${formatDuration(plan.originalMs)} · " +
                    "usado ${formatDuration(plan.usedMs)} · " +
                    "sobrante ${formatDuration(plan.leftoverMs)}",
                fontSize = fsp(8.5f), fontFamily = appFontFamily(),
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
    LabSurface(palette) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                "03 · GENERAR MP4",
                fontSize = fsp(9f), fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                color = Color(palette.green),
                letterSpacing = fsp(0.8f)
            )
            Text(
                "Un MP4 por segmento, H.264 + AAC, 512×512 y timestamps desde 0. " +
                    "Se guarda en la galería.",
                fontSize = fsp(9f), fontFamily = appFontFamily(),
                color = Color(palette.muted)
            )
            if (state.exporting) {
                LabProgress(
                    progress = state.progress / 100f,
                    palette = palette,
                    color = Color(palette.accent)
                )
                Text(state.stage, fontSize = fsp(8.5f), fontFamily = appFontFamily(), color = Color(palette.muted))
            }
            LabAction(
                if (state.exporting) "EXPORTANDO…" else
                    "GENERAR ${plan?.segments?.size ?: 0} MP4",
                LabActionStyle.FILLED_GREEN, palette,
                onClick = onExport,
                enabled = !state.exporting && plan != null && !plan.isEmpty,
                modifier = Modifier.fillMaxWidth()
            )
            if (state.results.isNotEmpty() && !state.exporting) {
                LabAction(
                    "VER ${state.results.size} MP4",
                    LabActionStyle.FILLED_ACCENT, palette,
                    onClick = onResults, modifier = Modifier.fillMaxWidth()
                )
            }
            LabAction(
                "HERRAMIENTAS AVANZADAS (RECORTE/PACKS)",
                LabActionStyle.OUTLINE_MUTED, palette,
                onClick = onAdvanced, compact = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
