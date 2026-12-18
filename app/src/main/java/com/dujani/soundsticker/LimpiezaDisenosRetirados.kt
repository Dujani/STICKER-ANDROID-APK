/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.runBlocking

/**
 * Retirada de los 24 diseños futuristas (2.65.143, orden de Dujani:
 * «Quita todos los temas que son de diseño», conservando el motor 3D).
 *
 * Los diseños ya no existen en Temas ni en código. Al actualizar, si un
 * diseño estaba activo su paleta/fondo/contorno/estilo quedaron escritos
 * en las preferencias del tema: esta limpieza, ejecutada en
 * [SoundStickerApplication] antes del primer fotograma, devuelve el
 * tema original/predeterminado y borra la preferencia, sin dejar
 * paleta ni organización fantasma. También purga las combinaciones de
 * diseño del historial/favoritos de «Combinación infinita» (semillas
 * -61001..-61024), para que no puedan reaplicarse.
 *
 * No toca lo que el diseño no escribió: tipografía y fuentes
 * descargadas, barra inferior de Aspecto y tamaño de controles (se
 * conservan del estilo que se estaba viendo), ajustes del fondo
 * animado salvo el efecto, temas originales y todas las funciones.
 * El icono de cabecera es el átomo animado original (2.65.121).
 */
object LimpiezaDisenosRetirados {

    private const val PREF = "diseno_futurista_activo"

    /** Semillas fijas que tenían los 24 diseños en el laboratorio. */
    private val SEMILLAS_DISENO: Set<Long> = (-61024L..-61001L).toSet()

    /**
     * Ejecuta la limpieza una sola vez: sin la preferencia guardada no
     * hay nada que retirar y no se toca ningún tema elegido.
     * Devuelve true si había preferencia de diseño que limpiar.
     */
    fun ejecutar(context: Context): Boolean {
        val prefs = context.getSharedPreferences("theme", Context.MODE_PRIVATE)
        if (!prefs.contains(PREF)) return false
        val id = prefs.getInt(PREF, 0)
        if (id in 1..24) {
            restablecerTemaOriginal(context)
        }
        purgarCombinacionesDiseno(context)
        // La preferencia se borra al final y con commit: si el proceso
        // muere antes, el siguiente arranque repite la limpieza, que
        // es idempotente.
        prefs.edit(commit = true) { remove(PREF) }
        ThemeManager.notificarCambio()
        return true
    }

    /** Tema original/predeterminado, sin restos del diseño activo. */
    private fun restablecerTemaOriginal(context: Context) {
        // Aspecto que se estaba viendo (barra inferior y tamaño de
        // controles): el diseño no los escribió y se conservan.
        val estiloActivo = ThemeManager.getUiStyle(context)
        val visualesActivos = StyleConfigStore.forStyle(context, estiloActivo)
        val visualesGlass = StyleConfigStore.forStyle(
            context, ThemeManager.STYLE_GLASS
        )

        // Paleta original (colores del icono átomo, MATERIAL OSCURO)
        // y fondo predeterminado, en legado y en el motor de fondos.
        ThemeManager.resetCustom(context)
        ThemeManager.setBackgroundStyle(context, ThemeManager.BG_GRID)
        runBlocking {
            BackgroundStore.actualizarAhora(context) { actual ->
                actual.copy(effect = BackgroundCatalog.PREDETERMINADO)
            }
        }
        // Modo de opciones que fijó el diseño: vuelve el de siempre.
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)
            .edit(commit = true) { remove("opt_global_mode") }

        // Contorno global a sus valores predeterminados, sin tocar
        // tipografía ni fuentes.
        AppearanceStore.cargarBloqueante(context)
        AppearanceStore.setContorno(context, 70)
        AppearanceStore.setGrosor(context, AppearanceStore.GROSOR_DEFECTO)

        // Estilo de interfaz original (Material 3, como el
        // restablecimiento de tema) y visuales predeterminados de
        // Material 3 y Liquid Glass: el diseño pudo escribir en
        // cualquiera de las dos copias. La copia MIUIX, que ningún
        // diseño tocó, queda intacta.
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_M3)
        MiuixStore.save(
            context,
            MiuixStore.load(context).copy(
                enabled = false,
                previousStyle = ThemeManager.STYLE_M3
            )
        )
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_M3,
            StyleVisuals(
                cornerPercent = 50,
                cardOpacity = 210,
                blur = 18,
                bottomStyle = visualesActivos.bottomStyle,
                navBar = StyleVisuals.NAV_SOLID,
                toolbar = StyleVisuals.TOOLBAR_STANDARD,
                progress = StyleVisuals.PROGRESS_LINE,
                controls = StyleVisuals.CONTROL_SOFT,
                menus = StyleVisuals.MENU_PANEL,
                dialogs = StyleVisuals.DIALOG_PANEL,
                surfaces = StyleVisuals.SURFACE_THEME,
                controlScale = visualesActivos.controlScale,
                controlSizePercent = visualesActivos.controlSizePercent
            )
        )
        StyleConfigStore.save(
            context,
            ThemeManager.STYLE_GLASS,
            StyleVisuals(
                cornerPercent = 62,
                cardOpacity = 188,
                blur = 22,
                bottomStyle = visualesGlass.bottomStyle,
                navBar = StyleVisuals.NAV_AUTO,
                toolbar = StyleVisuals.TOOLBAR_STANDARD,
                progress = StyleVisuals.PROGRESS_NEON,
                controls = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_SHEET,
                dialogs = StyleVisuals.DIALOG_SHEET,
                surfaces = StyleVisuals.SURFACE_ELEVATED,
                controlScale = visualesGlass.controlScale,
                controlSizePercent = visualesGlass.controlSizePercent
            )
        )

        // Instantánea del tema en DataStore ya con el tema original.
        AppearanceStore.guardarTema(context)

        // Esperar a que las escrituras asíncronas lleguen a disco
        // antes de borrar la preferencia que dispara la limpieza.
        StyleConfigStore.esperarPersistencia()
        MiuixStore.esperarPersistencia()
        InterfaceStyleStore.esperarPersistencia()
        AppearanceStore.esperarPersistencia()
    }

    /** Fuera del historial/favoritos/última las combinaciones de diseño. */
    private fun purgarCombinacionesDiseno(context: Context) {
        val estado = InfiniteThemeLab.load(context)
        val limpio = estado.copy(
            history = estado.history.filter { it.seed !in SEMILLAS_DISENO },
            favorites = estado.favorites.filter { it.seed !in SEMILLAS_DISENO },
            last = estado.last?.takeIf { it.seed !in SEMILLAS_DISENO }
        )
        if (limpio != estado) {
            InfiniteThemeLab.save(context, limpio)
            InfiniteThemeLab.esperarPersistencia()
        }
    }
}
