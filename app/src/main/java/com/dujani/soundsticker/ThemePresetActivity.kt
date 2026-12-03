package com.dujani.soundsticker

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pantalla global de temas y fondos. Ya no existe una lista de temas
 * predefinidos: la única acción de tema es ALEATORIO, que combina colores,
 * fondo, estilo de interfaz, contornos y opacidad en una combinación nueva
 * cada vez. También permite fijar el fondo animado y el idioma.
 */
class ThemePresetActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activity = this
        val currentLanguage = LocaleManager.current(activity)
        val followSystem = LocaleManager.isSystem(activity)
        setContent {
            var palette by remember { mutableStateOf(ThemeManager.load(activity)) }
            var background by remember {
                mutableIntStateOf(ThemeManager.getBackgroundStyle(activity))
            }
            var generation by remember { mutableIntStateOf(0) }
            var corners by remember { mutableIntStateOf(ThemeManager.getCornerPercent(activity)) }
            var uiStyle by remember { mutableIntStateOf(ThemeManager.getUiStyle(activity)) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageIsError by remember { mutableStateOf(false) }
            var confirmReset by remember { mutableStateOf(false) }

            fun recargarTema() {
                palette = ThemeManager.load(activity)
                background = ThemeManager.getBackgroundStyle(activity)
                corners = ThemeManager.getCornerPercent(activity)
                uiStyle = ThemeManager.getUiStyle(activity)
                generation += 1
            }

            val guardar = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument(ThemeArchive.MIME)
            ) { uri ->
                if (uri != null) {
                    val resultado = ThemeArchive.guardar(activity, uri)
                    messageIsError = !resultado.ok
                    message = if (resultado.ok) {
                        activity.getString(R.string.theme_save_ok)
                    } else {
                        activity.getString(R.string.theme_archive_error, resultado.mensaje)
                    }
                }
            }

            val restaurar = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val resultado = ThemeArchive.restaurar(activity, uri)
                    messageIsError = !resultado.ok
                    message = if (resultado.ok) {
                        recargarTema()
                        // MainActivity aplica el tema al volver de esta pantalla.
                        activity.setResult(RESULT_OK)
                        activity.getString(R.string.theme_restore_ok)
                    } else {
                        activity.getString(R.string.theme_archive_error, resultado.mensaje)
                    }
                }
            }

            ThemePresetScreen(
                palette = palette,
                background = background,
                generation = generation,
                corners = corners,
                uiStyle = uiStyle,
                currentLanguage = currentLanguage,
                followSystem = followSystem,
                message = message,
                messageIsError = messageIsError,
                onDismissMessage = { message = null },
                onBackground = {
                    background = it
                    ThemeManager.setBackgroundStyle(activity, it)
                },
                onRandom = {
                    ThemeManager.randomTheme(activity)
                    recargarTema()
                    // MainActivity aplica el tema al volver de esta pantalla.
                    activity.setResult(RESULT_OK)
                },
                onSave = { guardar.launch(ThemeArchive.nombreSugerido()) },
                onRestore = {
                    restaurar.launch(
                        arrayOf(
                            ThemeArchive.MIME,
                            "application/x-zip-compressed",
                            "application/octet-stream"
                        )
                    )
                },
                onReset = { confirmReset = true },
                onLanguage = { language ->
                    LocaleManager.set(activity, language)
                    activity.recreate()
                },
                onBack = { activity.finish() }
            )

            if (confirmReset) {
                LabDialog(
                    title = activity.getString(R.string.theme_reset),
                    palette = palette,
                    onDismiss = { confirmReset = false }
                ) {
                    Text(
                        activity.getString(R.string.theme_reset_confirm),
                        color = Color(palette.muted),
                        fontSize = 10.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    LabActionsRow {
                        LabAction(
                            activity.getString(R.string.theme_cancel),
                            LabActionStyle.OUTLINE_MUTED,
                            palette,
                            { confirmReset = false },
                            modifier = Modifier.weight(1f)
                        )
                        LabAction(
                            activity.getString(R.string.theme_reset_do),
                            LabActionStyle.FILLED_RED,
                            palette,
                            {
                                val resultado = ThemeArchive.resetear(activity)
                                confirmReset = false
                                messageIsError = !resultado.ok
                                message = if (resultado.ok) {
                                    recargarTema()
                                    activity.setResult(RESULT_OK)
                                    activity.getString(R.string.theme_reset_ok)
                                } else {
                                    activity.getString(
                                        R.string.theme_archive_error,
                                        resultado.mensaje
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePresetScreen(
    palette: ThemeManager.Palette,
    background: Int,
    generation: Int,
    corners: Int,
    uiStyle: Int,
    currentLanguage: AppLanguage,
    followSystem: Boolean,
    message: String?,
    messageIsError: Boolean,
    onDismissMessage: () -> Unit,
    onBackground: (Int) -> Unit,
    onRandom: () -> Unit,
    onSave: () -> Unit,
    onRestore: () -> Unit,
    onReset: () -> Unit,
    onLanguage: (AppLanguage?) -> Unit,
    onBack: () -> Unit
) {
    val backgroundNames = stringArrayResource(R.array.bg_names)
    val uiNames = arrayOf("MATERIAL 3", "LIQUID GLASS", "MIUIX")
    Box(Modifier.fillMaxSize()) {
        LabLegacyBackground(palette)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("theme_list"),
            contentPadding = LabScreenPadding,
            verticalArrangement = Arrangement.spacedBy(LabCardSpacing)
        ) {
            item {
                LabHeader(
                    palette = palette,
                    title = stringResource(R.string.theme_title),
                    subtitle = stringResource(R.string.theme_subtitle),
                    onBack = onBack
                )
            }

            item {
                LabCard(
                    palette = palette,
                    number = "01",
                    title = stringResource(R.string.theme_card_random),
                    sectionColor = Color(palette.accent)
                ) {
                    Text(
                        stringResource(R.string.theme_global_help),
                        color = Color(palette.muted),
                        fontSize = 9.5.sp,
                        lineHeight = 14.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    LabAction(
                        stringResource(R.string.theme_random) + " · ∞",
                        LabActionStyle.FILLED_ACCENT,
                        palette,
                        onRandom,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(palette.accent, palette.green, palette.amber, palette.red)
                            .forEach { color ->
                                Box(
                                    Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(color))
                                        .border(
                                            1.dp,
                                            Color(palette.stroke),
                                            CircleShape
                                        )
                                )
                            }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "#${generation.toString().padStart(4, '0')}",
                            color = Color(palette.muted),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "FONDO ${backgroundNames.getOrElse(background) { "?" }} · " +
                            "CONTORNOS $corners% · " +
                            uiNames.getOrElse(uiStyle) { "?" } + "\n" +
                            "BG ${hex(palette.bg)} · ACENTO ${hex(palette.accent)}",
                        color = Color(palette.muted),
                        fontSize = 7.5.sp,
                        lineHeight = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "02",
                    title = stringResource(R.string.theme_card_bg),
                    sectionColor = Color(palette.green)
                ) {
                    Text(
                        stringResource(R.string.theme_bg_help),
                        color = Color(palette.muted),
                        fontSize = 9.sp,
                        lineHeight = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        backgroundNames.forEachIndexed { index, name ->
                            LabChip(
                                name,
                                background == index,
                                palette,
                                Color(palette.green)
                            ) { onBackground(index) }
                        }
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "03",
                    title = stringResource(R.string.language_card),
                    sectionColor = Color(palette.red)
                ) {
                    Text(
                        stringResource(R.string.language_help),
                        color = Color(palette.muted),
                        fontSize = 9.sp,
                        lineHeight = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf<AppLanguage?>(null) + AppLanguage.values().toList())
                            .chunked(3)
                            .forEach { row ->
                                LabActionsRow {
                                    row.forEach { language ->
                                        if (language == null) {
                                            LabChip(
                                                stringResource(R.string.language_system),
                                                followSystem,
                                                palette,
                                                Color(palette.red)
                                            ) { onLanguage(null) }
                                        } else {
                                            LabChip(
                                                language.nativeName,
                                                !followSystem &&
                                                    currentLanguage == language,
                                                palette,
                                                Color(palette.red)
                                            ) { onLanguage(language) }
                                        }
                                    }
                                }
                            }
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "04",
                    title = stringResource(R.string.theme_card_archive),
                    sectionColor = Color(palette.amber)
                ) {
                    Text(
                        stringResource(R.string.theme_archive_help),
                        color = Color(palette.muted),
                        fontSize = 9.sp,
                        lineHeight = 13.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    LabAction(
                        stringResource(R.string.theme_save),
                        LabActionStyle.FILLED_GREEN,
                        palette,
                        onSave,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LabAction(
                        stringResource(R.string.theme_restore),
                        LabActionStyle.OUTLINE_GREEN,
                        palette,
                        onRestore,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LabAction(
                        stringResource(R.string.theme_reset),
                        LabActionStyle.OUTLINE_RED,
                        palette,
                        onReset,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                Text(
                    stringResource(R.string.theme_footer),
                    color = Color(palette.muted),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 12.sp
                )
            }
        }

        // El aviso flota sobre la lista: guardar o restaurar ocurre al final
        // de la pantalla y el resultado debe verse sin tener que subir.
        val aviso = message
        if (aviso != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                LabMessage(
                    text = aviso,
                    palette = palette,
                    color = Color(if (messageIsError) palette.red else palette.green),
                    onDismiss = onDismissMessage
                )
            }
        }
    }
}

private fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)
