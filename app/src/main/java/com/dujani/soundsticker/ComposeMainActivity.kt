package com.dujani.soundsticker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.dujani.soundsticker.dashboard.DashboardActivity

/**
 * Menú principal futurista en Compose + Navigation Compose.
 *
 * Las secciones ya migradas se abren como rutas Compose o actividades Compose.
 * Las herramientas que todavía viven en Views quedan accesibles de forma
 * explícita mientras se migran sus diálogos.
 */
class ComposeMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val palette = ThemeManager.load(this)
        setContent {
            LabTheme(palette) {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        ComposeHomeScreen(
                            onSource = { nav.navigate("source") },
                            onFinder = { startActivity(Intent(this@ComposeMainActivity,
                                StickerFinderActivity::class.java)) },
                            onFiles = { startActivity(Intent(this@ComposeMainActivity,
                                FileCenterActivity::class.java)) },
                            onThemes = { startActivity(Intent(this@ComposeMainActivity,
                                ThemePresetActivity::class.java)) },
                            onDashboard = { startActivity(Intent(this@ComposeMainActivity,
                                DashboardActivity::class.java)) },
                            onAdvanced = { startActivity(Intent(this@ComposeMainActivity,
                                MainActivity::class.java)) }
                        )
                    }
                    composable("source") {
                        SourceDurationScreen(onClose = { nav.popBackStack() })
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposeHomeScreen(
    onSource: () -> Unit,
    onFinder: () -> Unit,
    onFiles: () -> Unit,
    onThemes: () -> Unit,
    onDashboard: () -> Unit,
    onAdvanced: () -> Unit
) {
    val context = LocalContext.current
    val palette = remember { ThemeManager.load(context) }
    val targets = remember { WhatsAppStickerApi.targets(context) }
    val installed = targets.count { it.installed }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(Modifier.fillMaxSize()) {
            LabBackground(palette)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Text(
                    "◈ LABORATORIO",
                    color = Color(palette.amber),
                    fontSize = 9.sp,
                    letterSpacing = 2.sp
                )
                Text(
                    "DE STICKERS",
                    color = Color(palette.accent),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Text(
                    "FUTURE UI // KOTLIN + COMPOSE",
                    color = Color(palette.muted),
                    fontSize = 8.sp,
                    letterSpacing = 1.4.sp
                )

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(palette.card).copy(alpha = 0.78f)
                    ),
                    border = BorderStroke(
                        1.dp, Color(palette.accent).copy(alpha = 0.4f)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "WHATSAPP $installed/2",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(palette.green)
                            )
                            Text(
                                targets.joinToString(" · ") { target ->
                                    "${target.label} ${target.versionName}"
                                },
                                fontSize = 7.5.sp,
                                color = Color(palette.muted)
                            )
                        }
                        Text(
                            "v${BuildConfig.VERSION_NAME}",
                            fontSize = 9.sp,
                            color = Color(palette.amber)
                        )
                    }
                }

                HomeCard(
                    number = "01",
                    title = "CREAR STICKER",
                    description = "Fuente, duración, plan de segmentos y MP4 " +
                        "H.264/AAC en Compose.",
                    accent = palette.accent,
                    palette = palette,
                    onClick = onSource
                )
                HomeCard(
                    number = "02",
                    title = "BUSCAR ARCHIVO .ZIP / .STK",
                    description = "SAF, Descargas, duplicados, filtros e importación.",
                    accent = palette.amber,
                    palette = palette,
                    onClick = onFinder
                )
                HomeCard(
                    number = "03",
                    title = "CENTRO DE ARCHIVOS",
                    description = "Compartir, abrir, guardar y papelera.",
                    accent = palette.green,
                    palette = palette,
                    onClick = onFiles
                )
                HomeCard(
                    number = "04",
                    title = "TEMAS Y FONDOS",
                    description = "15 presets, aleatorio y fondos animados.",
                    accent = palette.section[3],
                    palette = palette,
                    onClick = onThemes
                )
                HomeCard(
                    number = "05",
                    title = "DASHBOARD DEL SISTEMA",
                    description = "Estado del dispositivo, Android y WhatsApp.",
                    accent = palette.section[2],
                    palette = palette,
                    onClick = onDashboard
                )
                HomeCard(
                    number = "06",
                    title = "HERRAMIENTAS AVANZADAS",
                    description = "Recorte fino, fotogramas, packs y envío. " +
                        "Todavía en Views durante la migración.",
                    accent = palette.muted,
                    palette = palette,
                    onClick = onAdvanced
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    "El motor multimedia, el provider oficial y la whitelist son " +
                        "los mismos. Compose sólo consume la arquitectura existente.",
                    fontSize = 8.sp,
                    color = Color(palette.muted)
                )
            }
        }
    }
}

@Composable
private fun HomeCard(
    number: String,
    title: String,
    description: String,
    accent: Int,
    palette: ThemeManager.Palette,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = Color(palette.card).copy(alpha = 0.82f)
        ),
        border = BorderStroke(1.dp, Color(accent).copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                number,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(accent),
                letterSpacing = 1.sp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(palette.text)
                )
                Text(description, fontSize = 8.5.sp, color = Color(palette.muted))
            }
            Text("›", fontSize = 18.sp, color = Color(accent))
        }
    }
}
