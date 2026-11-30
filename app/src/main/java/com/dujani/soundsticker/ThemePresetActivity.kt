package com.dujani.soundsticker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Selector global de los 15 temas futuristas. Al aplicar, guarda el preset en
 * ThemeManager y MainActivity se recrea: todas las pantallas de Views leen el
 * mismo palette, por lo que el cambio es global.
 */
class ThemePresetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activity = this
        setContent {
            var selected by remember { mutableIntStateOf(ThemeManager.getPreset(activity)) }
            var background by remember {
                mutableIntStateOf(ThemeManager.getBackgroundStyle(activity))
            }
            val palette = remember(selected) { ThemeManager.preset(selected) }
            LabTheme(palette) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(palette.bg),
                                    Color(palette.card).copy(alpha = 0.8f),
                                    Color(palette.bg)
                                )
                            )
                        )
                ) {
                    LabBackground(palette, background)
                    ThemePicker(
                        selected = selected,
                        background = background,
                        onBackground = {
                            background = it
                            ThemeManager.setBackgroundStyle(activity, it)
                        },
                        onSelect = { selected = it },
                        onApply = {
                            ThemeManager.setPreset(activity, selected)
                            activity.setResult(RESULT_OK)
                            activity.finish()
                        },
                        onRandom = {
                            ThemeManager.randomPreset(activity)
                            activity.setResult(RESULT_OK)
                            activity.finish()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemePicker(
    selected: Int,
    background: Int,
    onBackground: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    onApply: () -> Unit,
    onRandom: () -> Unit
) {
    val context = LocalContext.current
    val names = ThemeManager.PRESET_NAMES
    val active = ThemeManager.preset(selected)
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("◈", color = Color(active.amber), fontSize = 16.sp)
            Spacer(Modifier.width(7.dp))
            Column {
                Text(
                    "TEMAS FUTURISTAS",
                    color = Color(active.accent),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp
                )
                Text(
                    "15 PRESETS // CAMBIO GLOBAL",
                    color = Color(active.amber),
                    fontSize = 7.5.sp,
                    letterSpacing = 1.sp
                )
            }
        }
        Text(
            "El tema se aplica a la pantalla principal, menús, submenús, diálogos " +
                "y pantallas Compose. Se guarda al instante.",
            fontSize = 9.5.sp,
            color = Color(active.muted)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Button(
                onClick = onApply,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(active.accent),
                    contentColor = Color(active.bg)
                )
            ) {
                Text("APLICAR TEMA", fontSize = 9.sp)
            }
            OutlinedButton(
                onClick = onRandom,
                modifier = Modifier.weight(1f)
            ) {
                Text("ALEATORIO", fontSize = 9.sp)
            }
        }

        Text(
            "FONDO ANIMADO",
            fontSize = 8.sp,
            letterSpacing = 1.sp,
            color = Color(active.amber)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            ThemeManager.BG_NAMES.forEachIndexed { index, name ->
                FilterChip(
                    selected = background == index,
                    onClick = { onBackground(index) },
                    label = { Text(name, fontSize = 7.5.sp) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(names.indices.toList()) { _, index ->
                val p = ThemeManager.preset(index)
                val isSelected = index == selected
                Card(
                    onClick = { onSelect(index) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected)
                            Color(p.accent).copy(alpha = 0.17f)
                        else Color(p.card).copy(alpha = 0.86f)
                    ),
                    border = BorderStroke(
                        if (isSelected) 2.dp else 1.dp,
                        if (isSelected) Color(p.accent)
                        else Color(p.stroke).copy(alpha = 0.65f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            listOf(p.accent, p.green, p.amber, p.red).forEach { color ->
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
                                names[index],
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(p.text)
                            )
                            Text(
                                "BG ${hex(p.bg)} · ACCENT ${hex(p.accent)}",
                                fontSize = 7.5.sp,
                                color = Color(p.muted)
                            )
                        }
                        Text(
                            if (isSelected) "● ACTIVO" else "○",
                            fontSize = 8.sp,
                            color = if (isSelected) Color(p.green) else Color(p.muted)
                        )
                    }
                }
            }
        }
        Text(
            "El tema activo se guarda en ThemeManager y se restaura al reiniciar.",
            fontSize = 8.sp,
            color = Color(active.muted)
        )
    }
}

private fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)
