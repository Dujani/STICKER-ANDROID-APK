package com.dujani.soundsticker

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Selector global de los 15 temas y 6 fondos animados. La pantalla usa el
 * mismo lenguaje visual que la principal (LabUi.kt); al aplicar, guarda el
 * preset en ThemeManager y MainActivity se recrea con la nueva paleta.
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
            var selected by remember { mutableIntStateOf(ThemeManager.getPreset(activity)) }
            var background by remember {
                mutableIntStateOf(ThemeManager.getBackgroundStyle(activity))
            }
            val palette = rememberLabPalette()
            ThemePresetScreen(
                palette = palette,
                selected = selected,
                background = background,
                currentLanguage = currentLanguage,
                followSystem = followSystem,
                onSelect = { selected = it },
                onBackground = {
                    background = it
                    ThemeManager.setBackgroundStyle(activity, it)
                },
                onApply = {
                    ThemeManager.setPreset(activity, selected)
                    activity.setResult(RESULT_OK)
                    activity.finish()
                },
                onRandom = {
                    ThemeManager.randomPreset(activity)
                    activity.setResult(RESULT_OK)
                    activity.finish()
                },
                onLanguage = { language ->
                    LocaleManager.set(activity, language)
                    activity.recreate()
                },
                onBack = { activity.finish() }
            )
        }
    }
}

@Composable
private fun ThemePresetScreen(
    palette: ThemeManager.Palette,
    selected: Int,
    background: Int,
    currentLanguage: AppLanguage,
    followSystem: Boolean,
    onSelect: (Int) -> Unit,
    onBackground: (Int) -> Unit,
    onApply: () -> Unit,
    onRandom: () -> Unit,
    onLanguage: (AppLanguage?) -> Unit,
    onBack: () -> Unit
) {
    val names = ThemeManager.PRESET_NAMES
    val backgroundNames = stringArrayResource(R.array.bg_names)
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
                    title = stringResource(R.string.theme_card_global),
                    sectionColor = Color(palette.accent)
                ) {
                    Text(
                        stringResource(R.string.theme_global_help),
                        color = Color(palette.muted),
                        fontSize = 9.5.sp,
                        lineHeight = 14.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    LabActionsRow {
                        LabAction(
                            stringResource(R.string.theme_apply),
                            LabActionStyle.FILLED_ACCENT,
                            palette,
                            onApply,
                            modifier = Modifier.weight(1f)
                        )
                        LabAction(
                            stringResource(R.string.theme_random),
                            LabActionStyle.OUTLINE_WHITE,
                            palette,
                            onRandom,
                            modifier = Modifier.weight(1f)
                        )
                    }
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
                    title = stringResource(R.string.theme_card_presets, names.size),
                    sectionColor = Color(palette.amber)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        names.forEachIndexed { index, name ->
                            PresetRow(
                                index = index,
                                name = name,
                                preset = ThemeManager.preset(index),
                                selected = index == selected,
                                palette = palette,
                                onSelect = { onSelect(index) }
                            )
                        }
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "04",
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
                Text(
                    stringResource(R.string.theme_footer),
                    color = Color(palette.muted),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 12.sp
                )
            }
        }
    }
}

@Composable
private fun PresetRow(
    index: Int,
    name: String,
    preset: ThemeManager.Palette,
    selected: Boolean,
    palette: ThemeManager.Palette,
    onSelect: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) Color(palette.accent).copy(alpha = 0.12f)
                else Color(palette.card)
            )
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) Color(palette.accent) else Color(palette.stroke),
                shape
            )
            .clickable { onSelect() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(preset.accent, preset.green, preset.amber, preset.red)
                .forEach { color ->
                    Box(
                        Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                    )
                }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                color = Color(palette.text),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "BG ${hex(preset.bg)} · ACCENT ${hex(preset.accent)}",
                color = Color(palette.muted),
                fontSize = 7.5.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            if (selected) stringResource(R.string.theme_active)
            else stringResource(R.string.theme_inactive),
            color = if (selected) Color(palette.green) else Color(palette.muted),
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)
