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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Resultado de exportación MP4 migrado a Kotlin + Jetpack Compose. */
class Mp4ResultActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        val paths = intent.getStringArrayListExtra("paths") ?: arrayListOf()
        val palette = ThemeManager.load(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme(palette = palette) {
                    Mp4ResultScreen(paths)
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

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(Modifier.fillMaxSize()) {
            GlobalAnimatedBackground(palette)
            Column(
                Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("◈", color = Color(palette.amber), fontSize = fsp(16f))
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text(
                            "MP4 GENERADOS",
                            color = Color(palette.accent),
                            fontSize = fsp(15f),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = fsp(1.3f)
                        )
                        Text(
                            "${files.size} ARCHIVO(S) · H.264 + AAC",
                            color = Color(palette.amber),
                            fontSize = fsp(7.5f),
                            letterSpacing = fsp(1f)
                        )
                    }
                }
                Text(
                    "Cada MP4 conserva la duración elegida en «Duración de stickers», " +
                        "con vídeo y audio sincronizados desde 0.",
                    fontSize = fsp(9.5f),
                    color = Color(palette.muted)
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(files, key = { it.absolutePath }) { file ->
                        val forma = RoundedCornerShape(12.dp)
                        Card(
                            modifier = Modifier.then(labBorder(
                                Color(palette.stroke).copy(alpha = 0.85f), forma
                            )),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(palette.card).copy(alpha = 0.82f)
                            ),
                            shape = forma
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    file.name,
                                    fontSize = fsp(10f),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${ShareableFiles.formatSize(file.length())} · " +
                                        formatDate(file.lastModified()) +
                                        "\nH.264/AAC · 512×512",
                                    fontSize = fsp(8f),
                                    color = Color(palette.muted)
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(
                                        onClick = {
                                            WhatsAppIntegrationManager.shareFileAny(
                                                context as ComponentActivity,
                                                file,
                                                "video/mp4"
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            "COMPARTIR",
                                            fontSize = fsp(7.5f),
                                            color = Color(palette.accent)
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            WhatsAppIntegrationManager.openFile(
                                                context as ComponentActivity,
                                                file,
                                                "video/mp4"
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            "ABRIR",
                                            fontSize = fsp(7.5f),
                                            color = Color(palette.muted)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (files.size > 1) {
                    Button(
                        onClick = {
                            WhatsAppIntegrationManager.shareFilesAny(
                                context as ComponentActivity,
                                files,
                                "video/mp4",
                                "Compartir MP4"
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(palette.green),
                            contentColor = Color(palette.bg)
                        )
                    ) {
                        Text("COMPARTIR TODOS LOS MP4", fontSize = fsp(9f))
                    }
                }
                Button(
                    onClick = {
                        WhatsAppIntegrationManager.openWhatsApp(
                            context as ComponentActivity
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(palette.accent),
                        contentColor = Color(palette.bg)
                    )
                ) {
                    Text("ABRIR WHATSAPP", fontSize = fsp(9f))
                }
                OutlinedButton(
                    onClick = {
                        (context as? ComponentActivity)?.finish()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("CERRAR", fontSize = fsp(9f))
                }
            }
        }
    }
}

private fun formatDate(millis: Long): String =
    if (millis <= 0) "fecha desconocida"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))
