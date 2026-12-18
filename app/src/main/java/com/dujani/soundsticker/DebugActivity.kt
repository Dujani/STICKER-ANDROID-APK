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
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Panel de pruebas (build de depuración).
 *
 * Esta pantalla NO forma parte del flujo normal del usuario: sirve para
 * inspeccionar en el propio teléfono lo que la app ha generado y detectar
 * rápido si MediaStore, los permisos o los archivos temporales fallan.
 *
 * Migrada a Kotlin + Jetpack Compose (fase 1) conservando los mismos textos,
 * datos, botones, acciones y la misma superficie visual que la versión de
 * vistas clásicas: fondo animado global, tarjeta con degradado y contorno,
 * informe seleccionable en mayúsculas de presentación y tipografía global.
 */
class DebugActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.cargarBloqueante(this)
        StyleConfigStore.aplicarBarrasDeEstilo(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme {
                    CabinaShell("DEPURACIÓN") {
                        PantallaDebug()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Ventana de actualización compartida también en esta pantalla.
        VigilanteActualizacionGlobal.alReanudar(this)
        // Las barras siguen el estilo activo; el informe se refresca en el
        // observador de ciclo de vida de la pantalla, como antes en onResume.
        StyleConfigStore.aplicarBarrasDeEstilo(this)
    }
}

@Composable
private fun PantallaDebug() {
    val context = LocalContext.current
    val palette = rememberLabPalette()
    // Tema, tipografía, contorno y estilo se observan en tiempo real: al
    // cambiarlos en TEMAS esta pantalla se repinta sin recrearse.
    val apariencia by AppearanceStore.estado.collectAsState()
    val estiloActual by StyleConfigStore.estado.collectAsState()
    val escala = apariencia.typography.sizeSp / UiText.FUNCTION_SP
    val tamanoTitulo = 22f * escala
    val tamanoDescripcion =
        apariencia.typography.descriptionsSp * escala
    val tamanoFuncion = apariencia.typography.functionsSp * escala

    // 110: el informe se genera en IO (nunca en composición ni en
    // onResume en el hilo principal) y una generación nueva cancela la
    // anterior para que un resultado viejo no tape al nuevo.
    var informe by remember { mutableStateOf("Generando informe…") }
    val alcance = rememberCoroutineScope()
    var trabajoInforme by remember { mutableStateOf<Job?>(null) }
    fun refrescarInforme() {
        trabajoInforme?.cancel()
        trabajoInforme = alcance.launch {
            informe = withContext(Dispatchers.IO) { generarInforme(context) }
        }
    }
    val propietario = LocalLifecycleOwner.current
    DisposableEffect(propietario, context) {
        val observador = LifecycleEventObserver { _, evento ->
            if (evento == Lifecycle.Event.ON_RESUME) {
                refrescarInforme()
            }
        }
        propietario.lifecycle.addObserver(observador)
        onDispose {
            propietario.lifecycle.removeObserver(observador)
            trabajoInforme?.cancel()
        }
    }

    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        Column(
            Modifier
                .fillMaxSize()
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Misma superficie que el resto: opacidad y redondeo elegidos.
            val forma = RoundedCornerShape(
                (20f * ThemeManager.cornerScale(context)).dp
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(forma)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(
                                    StyleConfigStore.conOpacidadTarjeta(
                                        context, palette.card
                                    )
                                ),
                                Color(
                                    StyleConfigStore.conOpacidadTarjeta(
                                        context, palette.bg
                                    )
                                )
                            ),
                            start = Offset.Zero,
                            end = Offset.Infinite
                        )
                    )
                    .bordeClasico(palette.stroke, forma)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconoLaboratorioAnimado(palette)
                    Text(
                        UiText.mayusculas("Diagnóstico (debug)").toString(),
                        color = Color(palette.text),
                        fontSize = tamanoTitulo.sp,
                        lineHeight = (tamanoTitulo * 1.3f).sp,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                // El informe clásico llevaba 24 px (no dp) arriba y abajo.
                val rellenoInforme = with(LocalDensity.current) { 24.toDp() }
                SelectionContainer {
                    Text(
                        UiText.mayusculas(informe).toString(),
                        color = Color(palette.muted),
                        fontSize = tamanoDescripcion.sp,
                        lineHeight = (tamanoDescripcion * 1.3f).sp,
                        modifier = Modifier.padding(
                            top = rellenoInforme,
                            bottom = rellenoInforme
                        )
                    )
                }
                BotonDebug(
                    texto = "Actualizar informe",
                    palette = palette,
                    tamanoFuncion = tamanoFuncion,
                    onClick = { refrescarInforme() }
                )
                BotonDebug(
                    texto = "Abrir carpeta en la galería",
                    palette = palette,
                    tamanoFuncion = tamanoFuncion,
                    onClick = { abrirGaleria(context) }
                )
            }
        }
    }
    // La lectura de estiloActual mantiene viva la suscripción anterior.
    check(estiloActual.isNotEmpty() || estiloActual.isEmpty())
}

@Composable
private fun BotonDebug(
    texto: String,
    palette: ThemeManager.Palette,
    tamanoFuncion: Float,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val forma = RoundedCornerShape(
        (14f * ThemeManager.cornerScale(context)).dp
    )
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(
                min = StyleConfigStore.controlHeightBaseDp(context, 46).dp
            )
            .clip(forma)
            .background(
                Color(
                    StyleConfigStore.conOpacidadTarjeta(context, palette.card)
                )
            )
            .bordeClasico(palette.stroke, forma)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color(palette.accent)),
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            UiText.mayusculas(texto).toString(),
            color = Color(palette.accent),
            fontSize = tamanoFuncion.sp,
            lineHeight = (tamanoFuncion * 1.3f).sp,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Contorno global con la misma fórmula que la vista clásica
 * ([OutlineIntensity]): grosor elegido en dp e intensidad como alfa.
 * A 0 en cualquiera de los dos controles no se dibuja nada.
 */
@Composable
private fun Modifier.bordeClasico(colorBase: Int, forma: Shape): Modifier {
    val apariencia by AppearanceStore.estado.collectAsState()
    if (apariencia.outlineIntensity <= 0 || apariencia.outlineThickness <= 0) {
        return this
    }
    return border(
        apariencia.outlineThickness.dp,
        Color(OutlineIntensity.color(colorBase)),
        forma
    )
}

private fun generarInforme(context: Context): String {
    val sb = StringBuilder()
    sb.append("Paquete: ").append(context.packageName).append('\n')
    sb.append("Versión: ").append(nombreVersion(context))
        .append(" (").append(codigoVersion(context)).append(")\n")
    sb.append("SDK: ").append(Build.VERSION.SDK_INT)
        .append(" · ").append(Build.MANUFACTURER)
        .append(' ').append(Build.MODEL).append('\n')
    sb.append("Depuración: ").append(
        if ((context.applicationInfo.flags and
                ApplicationInfo.FLAG_DEBUGGABLE) != 0
        ) "sí" else "no"
    ).append('\n')
    sb.append("Ajustes: ").append(volcarPreferencias(context)).append("\n\n")

    sb.append("Carpeta privada:\n").append(carpetaExports(context).absolutePath)
        .append('\n')
    val files = carpetaExports(context).listFiles()
    if (files == null || files.isEmpty()) {
        sb.append("  (vacía)\n")
    } else {
        files.sortByDescending { it.lastModified() }
        // 110: lista acotada; el resto se resume, no se vuelca entero.
        for (f in files.take(50)) {
            sb.append("  · ").append(f.name)
                .append(" — ").append(f.length() / 1024).append(" KB\n")
        }
        if (files.size > 50) {
            sb.append("  … y ").append(files.size - 50)
                .append(" archivo(s) más (lista limitada a 50).\n")
        }
    }

    sb.append("\nÚltimos MP4 en la galería (Movies/SoundStickerStudio):\n")
    try {
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED
            ),
            MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?",
            arrayOf("%" + "SoundStickerStudio" + "%"),
            MediaStore.Video.Media.DATE_ADDED + " DESC"
        )?.use { c ->
            var count = 0
            while (c.moveToNext() && count < 10) {
                sb.append("  · ").append(c.getString(0))
                    .append(" — ").append(c.getLong(1) / 1024).append(" KB\n")
                count++
            }
            if (count == 0) sb.append("  (ninguno)\n")
        } ?: sb.append("  (ninguno)\n")
    } catch (e: Exception) {
        sb.append("  error: ").append(e).append('\n')
    }

    sb.append("\nPermisos:\n")
    sb.append("  READ_MEDIA_VIDEO: ")
        .append(permiso(context, "android.permission.READ_MEDIA_VIDEO"))
        .append('\n')

    return sb.toString()
}

/**
 * 110: solo claves permitidas y redactadas. Nunca se vuelcan todas las
 * preferencias (podían contener rutas, nombres o datos de sesión) ni
 * valores largos; el resto se resume por cantidad.
 */
private fun volcarPreferencias(context: Context): String {
    val todas = context.getSharedPreferences("sound_sticker", Context.MODE_PRIVATE).all
    // Claves reales y no sensibles de «sound_sticker» (el resto, p. ej.
    // rutas de medios, nunca se muestra).
    val permitidas = setOf("notif_pedido")
    val visibles = todas.entries
        .filter { it.key in permitidas }
        .sortedBy { it.key }
        .take(20)
        .joinToString(", ") { (clave, valor) ->
            val texto = when (valor) {
                is Boolean, is Number -> valor.toString()
                else -> "(oculto)"
            }
            "$clave=$texto"
        }
    val ocultas = todas.size - todas.keys.count { it in permitidas }
    return buildString {
        append(if (visibles.isEmpty()) "(sin ajustes visibles)" else visibles)
        if (ocultas > 0) append(" · +$ocultas clave(s) no mostradas")
    }
}

private fun permiso(context: Context, nombre: String): String =
    if (context.checkSelfPermission(nombre) ==
        PackageManager.PERMISSION_GRANTED
    ) "concedido" else "denegado"

private fun nombreVersion(context: Context): String? = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
} catch (e: Exception) {
    "?"
}

private fun codigoVersion(context: Context): Long = try {
    context.packageManager.getPackageInfo(context.packageName, 0)
        .longVersionCode
} catch (e: Exception) {
    -1
}

private fun carpetaExports(context: Context): File {
    val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
        ?: File(context.filesDir, "movies")
    return File(base, "SoundStickerStudio")
}

private fun abrirGaleria(context: Context) {
    try {
        val intent = Intent(Intent.ACTION_PICK).apply {
            setDataAndType(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*"
            )
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(
            context,
            "No se pudo abrir la galería: " + e.message,
            Toast.LENGTH_LONG
        ).show()
    }
}
