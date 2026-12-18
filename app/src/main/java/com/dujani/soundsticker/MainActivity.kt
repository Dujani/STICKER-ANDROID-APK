/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Actividad principal de SoundStickerStudio, en Kotlin sobre
 * [androidx.activity.ComponentActivity] (conversión final de la
 * migración a Compose, 2.65.43).
 *
 * Toda la lógica y el estado de siempre viven en el controlador Java
 * extraído [MainActivityControlador] (vídeo, fotogramas, creación,
 * packs, audio integrado, actualización al abrir, permisos, intents
 * y ciclo de vida, sin cambios); esta actividad solo aloja la raíz
 * Compose única de la pantalla principal —fondo animado, scroll y
 * secciones de [SeccionesPrincipalesCompose] en una sola
 * composición— con [setContent], conservando exactamente el diseño,
 * el orden, el estado y el repintado en vivo anteriores.
 *
 * Además, la prueba de conexión automática se ejecuta sola al abrir
 * la interfaz principal: si no hay conexión o la prueba falla, el
 * aviso queda encolado para enviarse automáticamente en cuanto sea
 * posible y aquí aparece un cuadro de diálogo automático avisándolo
 * (con enfriamiento para no repetirlo en cada apertura seguida).
 */
class MainActivity : MainActivityControlador() {

    override fun mostrarPantallaPrincipal(
        datos: SeccionesPrincipalesCompose.DatosPantallaPrincipal
    ) {
        setContent {
            AppTypographyScope {
                MiuixAppTheme {
                    CabinaShell("PRINCIPAL") {
                    Box(Modifier.fillMaxSize()) {
                        SeccionesPrincipalesCompose.PantallaPrincipal(datos)
                        AvisoConexionAutomatico()
                        ConsentimientoInformesPrimerUso()
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun AvisoConexionAutomatico() {
    val context = LocalContext.current
    val palette = rememberLabPalette()
    var aviso by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val resultado = withContext(Dispatchers.IO) {
            PruebaConexionAutomatica.verificar(context)
        }
        if (!resultado.ok &&
            PruebaConexionAutomatica.debeMostrarDialogo(context, resultado)
        ) {
            PruebaConexionAutomatica.marcarDialogoMostrado(context)
            aviso = resultado.detalle
        }
    }

    aviso?.let { detalle ->
        Dialog(onDismissRequest = { aviso = null }) {
            val shape = RoundedCornerShape(
                (20f * ThemeManager.cornerScale(context)).dp
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(
                        Color(StyleConfigStore.surfaceColor(context, palette))
                    )
                    .labBorder(
                        Color(palette.red).copy(alpha = 0.55f), shape
                    )
                    .padding(18.dp)
            ) {
                Text(
                    "SIN CONEXIÓN",
                    color = Color(palette.red),
                    fontSize = fsp(13f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "No hay conexión a internet o la prueba de " +
                        "conexión automática falló.\n\n$detalle\n\n" +
                        "El aviso se enviará automáticamente en cuanto " +
                        "vuelva la conexión, sin que tengas que hacer " +
                        "nada.",
                    color = Color(palette.text),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(14.dp))
                LabAction(
                    label = "ENTENDIDO",
                    style = LabActionStyle.FILLED_ACCENT,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { aviso = null }
                )
            }
        }
    }
}

/**
 * Consentimiento específico en el primer uso (A1): una instalación
 * sin configuración directa propia no envía diagnósticos al servicio
 * de informes hasta aceptarlo aquí. La instalación del propietario
 * (con bóveda directa) nunca ve este diálogo ni se bloquea.
 */
@Composable
private fun ConsentimientoInformesPrimerUso() {
    val context = LocalContext.current
    val palette = rememberLabPalette()
    var preguntar by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        preguntar = withContext(Dispatchers.IO) {
            !AlmacenTelegram.leer(context).hayToken &&
                ServicioInformes.consentimiento(context) ==
                ServicioInformes.Consentimiento.SIN_PREGUNTAR
        }
    }

    if (preguntar) {
        Dialog(onDismissRequest = { /* elegir una opción */ }) {
            val shape = RoundedCornerShape(
                (20f * ThemeManager.cornerScale(context)).dp
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(
                        Color(StyleConfigStore.surfaceColor(context, palette))
                    )
                    .labBorder(
                        Color(palette.accent).copy(alpha = 0.55f), shape
                    )
                    .padding(18.dp)
            ) {
                Text(
                    "INFORMES DE FALLOS",
                    color = Color(palette.accent),
                    fontSize = fsp(13f),
                    fontFamily = appFontFamily(),
                    fontWeight = pesoGlobal(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "¿Quieres ayudar a corregir fallos enviando " +
                        "informes automáticos de diagnóstico al " +
                        "desarrollador?\n\nSe envía solo el informe " +
                        "del fallo (versión de la app, gravedad y " +
                        "registro técnico minimizado, sin rutas ni " +
                        "datos personales) con un identificador " +
                        "aleatorio de instalación. Nada de tus " +
                        "stickers, vídeos, contactos ni mensajes.\n\n" +
                        "Puedes desactivarlo cuando quieras en " +
                        "Información → Diagnóstico del sistema, y " +
                        "borrar el identificador allí mismo.",
                    color = Color(palette.text),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(14.dp))
                LabAction(
                    label = "ACEPTAR Y ENVIAR INFORMES",
                    style = LabActionStyle.FILLED_GREEN,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ServicioInformes.guardarConsentimiento(
                            context,
                            ServicioInformes.Consentimiento.ACEPTADO
                        )
                        preguntar = false
                    }
                )
                Spacer(Modifier.height(8.dp))
                LabAction(
                    label = "NO ENVIAR",
                    style = LabActionStyle.OUTLINE_MUTED,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ServicioInformes.guardarConsentimiento(
                            context,
                            ServicioInformes.Consentimiento.RECHAZADO
                        )
                        ServicioInformes.borrarInstalacionId(context)
                        preguntar = false
                    }
                )
            }
        }
    }
}
