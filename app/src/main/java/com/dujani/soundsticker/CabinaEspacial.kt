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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Interfaz Cabina Espacial (diseño 2 elegido por Dujani).
 *
 * No es un tema ni una capa encima: al activarla, la organización de
 * TODA la aplicación cambia a cabina de nave —consola lateral
 * izquierda de navegación con el átomo 3D (SceneView + Filament),
 * pantalla central enmarcada donde vive el contenido de cada
 * apartado y consola lateral derecha de estado con la vuelta a la
 * interfaz original—. Las funciones, datos y acciones son exactamente
 * los mismos; solo cambia la presentación y la organización.
 *
 * Por defecto (y al actualizar desde la 2.65.143) manda la interfaz
 * original. La elección se guarda con commit síncrono y se restaura
 * en [SoundStickerApplication] antes del primer frame, así cerrar,
 * detener o reiniciar la aplicación conserva la cabina sin parpadeo.
 */
object CabinaStore {

    private const val PREFS = "cabina_espacial"
    private const val CLAVE = "activa"

    private val _estado = MutableStateFlow(false)
    val estado: StateFlow<Boolean> = _estado

    /** Restaura la elección guardada; llamar antes del primer frame. */
    fun cargar(context: Context) {
        _estado.value = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(CLAVE, false)
    }

    /** Aplica y persiste al momento (disco incluido). */
    @android.annotation.SuppressLint("ApplySharedPref", "UseKtx")
    fun aplicar(context: Context, activa: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(CLAVE, activa).commit()
        _estado.value = activa
    }
}

private val FondoCabina = Brush.verticalGradient(
    listOf(Color(0xFF02141C), Color(0xFF04303A), Color(0xFF010A10))
)
private val ConsolaCabina = Brush.verticalGradient(
    listOf(Color(0xFF0A3D47), Color(0xFF06222B), Color(0xFF0A3D47))
)

/**
 * Carcasa cabina que envuelve el contenido de cada pantalla. Con la
 * cabina apagada devuelve el contenido tal cual (interfaz original).
 */
@Composable
fun CabinaShell(
    titulo: String,
    content: @Composable () -> Unit
) {
    val activa by CabinaStore.estado.collectAsState()
    if (!activa) {
        content()
        return
    }
    val context = LocalContext.current
    val palette = rememberLabPalette()
    val acento = Color(palette.accent)
    val barras = WindowInsets.systemBars
        .only(androidx.compose.foundation.layout.WindowInsetsSides.Vertical)
        .asPaddingValues()
    Box(Modifier.fillMaxSize().background(FondoCabina)) {
        // Rejilla HUD de la cabina detrás de todo.
        Canvas(Modifier.fillMaxSize()) {
            val paso = 44.dp.toPx()
            var x = paso
            while (x < size.width) {
                drawLine(
                    acento.copy(alpha = 0.07f),
                    Offset(x, 0f), Offset(x, size.height), 1f
                )
                x += paso
            }
            var y = paso
            while (y < size.height) {
                drawLine(
                    acento.copy(alpha = 0.07f),
                    Offset(0f, y), Offset(size.width, y), 1f
                )
                y += paso
            }
        }
        Row(
            Modifier
                .fillMaxSize()
                .padding(barras)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ConsolaNavegacion(palette)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                // Barra superior de la pantalla central.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CutCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        .background(ConsolaCabina)
                        .border(
                            1.dp, acento.copy(alpha = 0.65f),
                            CutCornerShape(topStart = 14.dp, topEnd = 14.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(9.dp).clip(CircleShape)
                            .background(Color(palette.green))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "CABINA ESPACIAL",
                        color = acento,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        titulo,
                        color = Color(palette.text),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                // Pantalla central: aquí vive cada apartado, enmarcado.
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(
                            CutCornerShape(
                                bottomStart = 18.dp, bottomEnd = 18.dp
                            )
                        )
                        .background(Color(0xFF03161D).copy(alpha = 0.92f))
                        .border(
                            1.dp, acento.copy(alpha = 0.55f),
                            CutCornerShape(
                                bottomStart = 18.dp, bottomEnd = 18.dp
                            )
                        )
                ) {
                    content()
                }
            }
            ConsolaEstado(palette) {
                CabinaStore.aplicar(context, false)
            }
        }
    }
}

@Composable
private fun ConsolaNavegacion(palette: ThemeManager.Palette) {
    val context = LocalContext.current
    val acento = Color(palette.accent)
    fun ir(clase: Class<*>) {
        context.startActivity(
            Intent(context, clase).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        )
    }
    Column(
        Modifier
            .width(56.dp)
            .fillMaxHeight()
            .clip(CutCornerShape(topStart = 18.dp, bottomStart = 18.dp))
            .background(ConsolaCabina)
            .border(
                1.dp, acento.copy(alpha = 0.6f),
                CutCornerShape(topStart = 18.dp, bottomStart = 18.dp)
            )
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Motor 3D real visible en la consola de la cabina.
        Atomo3D(palette, Modifier.size(46.dp))
        BotonConsola("INICIO", palette) { ir(MainActivity::class.java) }
        BotonConsola("ARCHIVOS", palette) {
            ir(FileCenterActivity::class.java)
        }
        BotonConsola("DIAGNÓST.", palette) {
            ir(DiagnosticoActivity::class.java)
        }
        BotonConsola("TERMINAL", palette) {
            ir(TerminalActivity::class.java)
        }
        BotonConsola("TEMAS", palette) {
            ir(ThemePresetActivity::class.java)
        }
        Spacer(Modifier.weight(1f))
        Text(
            "3D",
            color = acento,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )
    }
}

@Composable
private fun ConsolaEstado(
    palette: ThemeManager.Palette,
    alVolverOriginal: () -> Unit
) {
    val acento = Color(palette.accent)
    Column(
        Modifier
            .width(46.dp)
            .fillMaxHeight()
            .clip(CutCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
            .background(ConsolaCabina)
            .border(
                1.dp, acento.copy(alpha = 0.6f),
                CutCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
            )
            .padding(vertical = 12.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        listOf(
            "CREAR" to palette.green,
            "ENTREGA" to palette.accent,
            "FOTOS" to palette.amber,
            "PACKS" to palette.section[1]
        ).forEach { (etiqueta, color) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(10.dp).clip(CircleShape)
                        .background(Color(color))
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    etiqueta,
                    color = Color(palette.text),
                    fontSize = 6.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.weight(1f))
        // Vuelta clara a la interfaz original, siempre visible.
        Column(
            Modifier
                .clip(CutCornerShape(8.dp))
                .background(Color(0xFF3A1408))
                .border(1.dp, Color(palette.amber), CutCornerShape(8.dp))
                .clickable { alVolverOriginal() }
                .padding(vertical = 9.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "VOLVER\nORIGINAL",
                color = Color(palette.amber),
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 9.sp
            )
        }
    }
}

@Composable
private fun BotonConsola(
    etiqueta: String,
    palette: ThemeManager.Palette,
    onClick: () -> Unit
) {
    val forma = CutCornerShape(9.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(Color(0xFF04222B))
            .border(1.dp, Color(palette.accent).copy(alpha = 0.7f), forma)
            .clickable { onClick() }
            .padding(vertical = 9.dp, horizontal = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            etiqueta,
            color = Color(palette.text),
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 9.sp
        )
    }
}

/**
 * Marco cabina para diálogos y menús Compose (envío incluido): con la
 * cabina activa el menú vive en una consola angular; apagada, tal cual.
 */
@Composable
fun CabinaMarcoMenu(content: @Composable () -> Unit) {
    val activa by CabinaStore.estado.collectAsState()
    if (!activa) {
        content()
        return
    }
    val palette = rememberLabPalette()
    val forma = CutCornerShape(topStart = 20.dp, bottomEnd = 20.dp)
    Box(
        Modifier
            .fillMaxSize()
            .background(FondoCabina)
            .padding(10.dp)
    ) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .clip(CutCornerShape(topStart = 14.dp, bottomStart = 14.dp))
                    .background(ConsolaCabina)
                    .border(
                        1.dp, Color(palette.accent).copy(alpha = 0.6f),
                        CutCornerShape(topStart = 14.dp, bottomStart = 14.dp)
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Atomo3D(
                    palette,
                    Modifier.padding(top = 8.dp).size(22.dp)
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(forma)
                    .background(Color(0xFF03161D).copy(alpha = 0.95f))
                    .border(
                        1.dp, Color(palette.accent).copy(alpha = 0.55f),
                        forma
                    )
            ) {
                content()
            }
            Box(
                Modifier
                    .width(18.dp)
                    .fillMaxHeight()
                    .clip(CutCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                    .background(ConsolaCabina)
                    .border(
                        1.dp, Color(palette.accent).copy(alpha = 0.6f),
                        CutCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
                    )
            )
        }
    }
}
