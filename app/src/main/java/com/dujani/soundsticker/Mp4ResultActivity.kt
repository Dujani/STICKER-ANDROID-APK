/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Resultado de exportación MP4 migrado a Kotlin + Jetpack Compose. */
class Mp4ResultActivity : ComponentActivity() {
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
        val paths = intent.getStringArrayListExtra("paths") ?: arrayListOf()
        val palette = ThemeManager.load(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme(palette = palette) {
                    CabinaShell("RESULTADO MP4") {
                        Mp4ResultScreen(paths)
                    }
                }
            }
        }
    }
}

@Composable
private fun Mp4ResultScreen(paths: List<String>) {
    val context = LocalContext.current
    val palette = rememberLabPalette()
    val files = remember(paths) {
        paths.map { File(it) }.filter { it.isFile }
    }
    // 125: códec/resolución reales leídos de cada archivo en IO; nunca se
    // afirman «H.264 + AAC» ni «512×512» sin comprobarlos.
    val metadatos by produceState<Map<String, String>>(emptyMap(), files) {
        value = withContext(Dispatchers.IO) {
            files.associate { it.absolutePath to describirMp4(it) }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(Modifier.fillMaxSize()) {
            GlobalAnimatedBackground(palette)
            Column(
                Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconoLaboratorioAnimado(palette)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "MP4 GENERADOS",
                            color = Color(palette.accent),
                            fontSize = fsp(15f),
                            fontFamily = appFontFamily(),
                            fontWeight = pesoGlobal(),
                            letterSpacing = fsp(1.3f)
                        )
                        Text(
                            "${files.size} ARCHIVO(S) MP4",
                            color = Color(palette.amber),
                            fontSize = fsp(7.5f),
                            fontFamily = appFontFamily(),
                            letterSpacing = fsp(1f)
                        )
                    }
                }
                Text(
                    "Cada MP4 conserva la duración elegida en «Duración de stickers», " +
                        "con vídeo y audio sincronizados desde 0.",
                    fontSize = fsp(9.5f),
                            fontFamily = appFontFamily(),
                    color = Color(palette.muted)
                )
                if (files.isEmpty()) {
                    // 125: lista vacía explícita, sin afirmar resultados.
                    LabSurface(palette) {
                        Text(
                            "No hay MP4 para mostrar: la lista llegó vacía o " +
                                "los archivos ya no existen. Genera los MP4 " +
                                "de nuevo desde la pantalla anterior.",
                            fontSize = fsp(9.5f),
                            fontFamily = appFontFamily(),
                            color = Color(palette.amber)
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(files, key = { it.absolutePath }) { file ->
                        LabSurface(palette) {
                            Column {
                                Text(
                                    file.name,
                                    fontSize = fsp(10f),
                            fontFamily = appFontFamily(),
                                    fontWeight = pesoGlobal(),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${ShareableFiles.formatSize(file.length())} · " +
                                        formatDate(file.lastModified()) +
                                        "\n" + (metadatos[file.absolutePath]
                                            ?: "Leyendo metadatos…"),
                                    fontSize = fsp(8f),
                            fontFamily = appFontFamily(),
                                    color = Color(palette.muted)
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    LabAction(
                                        "COMPARTIR",
                                        LabActionStyle.OUTLINE_ACCENT,
                                        palette,
                                        onClick = {
                                            WhatsAppIntegrationManager.shareFileAny(
                                                context as ComponentActivity,
                                                file,
                                                "video/mp4"
                                            )
                                        },
                                        compact = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    LabAction(
                                        "ABRIR",
                                        LabActionStyle.OUTLINE_MUTED,
                                        palette,
                                        onClick = {
                                            WhatsAppIntegrationManager.openFile(
                                                context as ComponentActivity,
                                                file,
                                                "video/mp4"
                                            )
                                        },
                                        compact = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
                if (files.size > 1) {
                    LabAction(
                        "COMPARTIR TODOS LOS MP4",
                        LabActionStyle.FILLED_GREEN,
                        palette,
                        onClick = {
                            WhatsAppIntegrationManager.shareFilesAny(
                                context as ComponentActivity,
                                files,
                                "video/mp4",
                                "Compartir MP4"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LabAction(
                    "ABRIR WHATSAPP",
                    LabActionStyle.FILLED_ACCENT,
                    palette,
                    onClick = {
                        WhatsAppIntegrationManager.openWhatsApp(
                            context as ComponentActivity
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                LabAction(
                    "CERRAR",
                    LabActionStyle.OUTLINE_MUTED,
                    palette,
                    onClick = { (context as? ComponentActivity)?.finish() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun formatDate(millis: Long): String =
    if (millis <= 0) "fecha desconocida"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))

/** Descripción real del MP4 (códecs y resolución) o aviso si no se lee. */
private fun describirMp4(file: File): String {
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(file.absolutePath)
        var video: String? = null
        var audio: String? = null
        for (i in 0 until extractor.trackCount) {
            val formato = extractor.getTrackFormat(i)
            val mime = formato.getString(MediaFormat.KEY_MIME) ?: continue
            when {
                mime.startsWith("video/") -> {
                    val ancho = formato.getInteger(MediaFormat.KEY_WIDTH)
                    val alto = formato.getInteger(MediaFormat.KEY_HEIGHT)
                    video = "${nombreCodec(mime)} · ${ancho}×$alto"
                }
                mime.startsWith("audio/") -> audio = nombreCodec(mime)
            }
        }
        when {
            video != null && audio != null -> "$video · audio $audio"
            video != null -> "$video · sin pista de audio"
            audio != null -> "sin pista de vídeo · audio $audio"
            else -> "sin pistas legibles"
        }
    } catch (e: Exception) {
        "metadatos no legibles (${e.message ?: "error"})"
    } finally {
        extractor.release()
    }
}

private fun nombreCodec(mime: String): String = when (mime) {
    "video/avc" -> "H.264"
    "video/hevc" -> "H.265"
    "video/mp4v-es" -> "MPEG-4"
    "video/av01" -> "AV1"
    "audio/mp4a-latm" -> "AAC"
    "audio/opus" -> "Opus"
    "audio/mpeg" -> "MP3"
    else -> mime.substringAfter('/')
}
