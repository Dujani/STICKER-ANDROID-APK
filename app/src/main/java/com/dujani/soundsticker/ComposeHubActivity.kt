package com.dujani.soundsticker

import android.content.ActivityNotFoundException
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Pantalla de migración incremental a Kotlin + Jetpack Compose.
 *
 * No sustituye todavía al motor ni a MainActivity: usa exactamente las mismas
 * clases Java (StickerPackBuilder, WhatsAppStickerApi, PackValidator) para que
 * la incorporación oficial y la verificación por whitelist sigan siendo las
 * mismas que ya están probadas.
 */
class ComposeHubActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activity = this
        setContent {
            LabTheme {
                ComposeHubScreen(activity)
            }
        }
    }
}

private data class TargetRow(
    val target: WhatsAppStickerApi.Target,
    val state: Int
)

private data class PackRow(
    val pack: StickerPackBuilder.Pack,
    val validation: PackValidator.Result,
    val targets: List<TargetRow>
)

private val LabScheme = darkColorScheme(
    primary = Color(0xFF25D366),
    onPrimary = Color(0xFF04170D),
    secondary = Color(0xFFFFC857),
    onSecondary = Color(0xFF1A1200),
    background = Color(0xFF070C11),
    onBackground = Color(0xFFE8F0F4),
    surface = Color(0xFF101820),
    onSurface = Color(0xFFE8F0F4),
    surfaceVariant = Color(0xFF16232D),
    onSurfaceVariant = Color(0xFF9FB3C2),
    error = Color(0xFFFF5C5C)
)

@Composable
private fun LabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LabScheme, content = content)
}

@Composable
private fun ComposeHubScreen(activity: ComponentActivity) {
    val context = LocalContext.current
    var packs by remember { mutableStateOf<List<PackRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refresh) {
        if (refresh > 0) delay(1200)
        loading = true
        packs = withContext(Dispatchers.IO) {
            StickerPackBuilder.all(context).map { pack ->
                PackRow(
                    pack = pack,
                    validation = PackValidator.validate(context, pack),
                    targets = WhatsAppStickerApi.targets(context).map { target ->
                        TargetRow(
                            target = target,
                            state = WhatsAppStickerApi.queryWhitelist(
                                context, target.packageName, pack.id
                            )
                        )
                    }
                )
            }
        }
        loading = false
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "CENTRO KOTLIN · COMPOSE",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Text(
                text = "Migración incremental real: esta pantalla se compila con " +
                    "Gradle + kotlinc + AndroidX Compose. El motor multimedia y el " +
                    "provider oficial siguen siendo los mismos, sin duplicarlos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )

            CapabilitiesCard(activity)
            AdapterCard(activity)
            ModesCard()

            Text(
                text = "PACKS (${packs.size})",
                color = MaterialTheme.colorScheme.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )

            if (loading) {
                Text("Consultando packs y whitelist…", fontSize = 11.sp)
            } else if (packs.isEmpty()) {
                Text(
                    "No hay packs guardados. Crea uno en la pantalla principal y " +
                        "vuelve aquí para añadirlo o verificarlo.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                packs.forEach { row -> PackCard(activity, row) }
            }

            OutlinedButton(
                onClick = { refresh++ },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("VOLVER A VERIFICAR TODO", fontSize = 11.sp)
            }

            Text(
                text = "Kotlin 2.1 · Compose BOM 2025.05 · AGP 8.10 · Gradle 8.14",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
            )
        }
    }
}

@Composable
private fun CapabilitiesCard(activity: ComponentActivity) {
    val context = LocalContext.current
    val targets = remember { WhatsAppStickerApi.targets(context) }
    Card(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant
    )) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("CAPACIDADES DE WHATSAPP", fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary)
            targets.forEach { target ->
                Text(
                    "${target.label} ${target.versionName} · " +
                        (if (target.installed) "instalado" else "no instalado") +
                        (if (target.addIntent) " · acepta packs" else "") +
                        (if (target.whitelistProvider) " · whitelist" else ""),
                    fontSize = 10.sp
                )
            }
            Spacer(Modifier.height(2.dp))
            OutlinedButton(
                onClick = {
                    try {
                        activity.startActivity(
                            android.content.Intent(
                                activity, MainActivity::class.java
                            )
                        )
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(activity, "No se pudo abrir la pantalla principal",
                            Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Text("ABRIR MOTOR / PANTALLA PRINCIPAL", fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun AdapterCard(activity: ComponentActivity) {
    val context = LocalContext.current
    val adapter = remember { AudioStickerProviderAdapter.Registry.current(context) }
    Card(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant
    )) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("C · STICKER SONORO NATIVO", fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error)
            Text(
                if (adapter.isAvailable(context)) "API oficial disponible"
                else "NO DISPONIBLE · sin API pública verificada",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(adapter.unavailableReason(context), fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModesCard() {
    Card(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surface
    )) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("MODALIDADES", fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Text("A · Pack WebP por la API oficial (sin audio).", fontSize = 10.sp)
            Text("B · MP4 H.264/AAC compartido como vídeo.", fontSize = 10.sp)
            Text("C · Audio nativo: sólo cuando Meta publique la API.", fontSize = 10.sp)
        }
    }
}

@Composable
private fun PackCard(activity: ComponentActivity, row: PackRow) {
    val pack = row.pack
    Card(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surface
    )) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(pack.name, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                "${pack.stickers.size} stickers · " +
                    (if (pack.animated) "animado" else "estático") +
                    " · versión ${pack.imageDataVersion}",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                row.validation.message,
                fontSize = 10.sp,
                color = if (row.validation.ok) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.error
            )

            row.targets.filter { it.target.installed }.forEach { targetRow ->
                val target = targetRow.target
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(target.label, fontSize = 10.sp)
                        Text(
                            WhatsAppStickerApi.statusLabel(targetRow.state),
                            fontSize = 9.sp,
                            color = when (targetRow.state) {
                                WhatsAppStickerApi.WHITELIST_ADDED ->
                                    MaterialTheme.colorScheme.primary
                                WhatsAppStickerApi.WHITELIST_NOT_ADDED ->
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.secondary
                            }
                        )
                    }
                    Button(
                        onClick = {
                            if (!row.validation.ok) {
                                Toast.makeText(activity, row.validation.message,
                                    Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            try {
                                activity.startActivity(
                                    WhatsAppStickerApi.buildAddIntent(
                                        target.packageName, pack
                                    )
                                )
                            } catch (e: ActivityNotFoundException) {
                                Toast.makeText(activity,
                                    "WhatsApp no acepta packs en esta versión",
                                    Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = row.validation.ok && target.enabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (targetRow.state ==
                                WhatsAppStickerApi.WHITELIST_ADDED
                            ) MaterialTheme.colorScheme.surfaceVariant
                            else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            if (targetRow.state == WhatsAppStickerApi.WHITELIST_ADDED)
                                "AÑADIDO" else "AÑADIR",
                            fontSize = 9.sp
                        )
                    }
                }
            }
        }
    }
}
