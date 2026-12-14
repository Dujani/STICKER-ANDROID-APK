package com.dujani.soundsticker

import androidx.activity.compose.setContent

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
 */
class MainActivity : MainActivityControlador() {

    override fun mostrarPantallaPrincipal(
        datos: SeccionesPrincipalesCompose.DatosPantallaPrincipal
    ) {
        setContent {
            AppTypographyScope {
                MiuixAppTheme {
                    SeccionesPrincipalesCompose.PantallaPrincipal(datos)
                }
            }
        }
    }
}
