package com.dujani.soundsticker

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dujani.soundsticker.dashboard.DashboardActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba real de la pantalla INFORMACIÓN (DashboardActivity): comprueba que
 * arranca, lee el dispositivo y muestra las secciones con el mismo lenguaje
 * visual que la pantalla principal.
 */
@RunWith(AndroidJUnit4::class)
class DashboardUiTest {

    @Test
    fun informacionMuestraDiagnosticoReal() {
        val scenario = ActivityScenario.launch(DashboardActivity::class.java)
        try {
            val deadline = System.currentTimeMillis() + 20_000
            var texts = emptySet<String>()
            while (System.currentTimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    texts = collectTexts(activity.window.decorView)
                }
                if (texts.any { it.contains("GUÍA RÁPIDA") } &&
                    texts.any { it.contains("LABORATORIO") }
                ) {
                    break
                }
                Thread.sleep(300)
            }
            assertTrue(
                "No apareció el título INFORMACIÓN: $texts",
                texts.any { it.contains("INFORMACIÓN") }
            )
            assertTrue(
                "No apareció el encabezado LABORATORIO: $texts",
                texts.any { it.contains("LABORATORIO") }
            )
            assertTrue(
                "No se renderizaron las secciones del diagnóstico: $texts",
                texts.any { it.contains("GUÍA RÁPIDA") }
            )
            assertTrue(
                "No se detectó la versión de la app: $texts",
                texts.any { it.contains("VERSIÓN DE LA APP") }
            )
            assertTrue(
                "No apareció el botón de volver: $texts",
                texts.any { it.contains("VOLVER A STICKERS") }
            )
            assertTrue(
                "No apareció el botón Actualizar aplicación: $texts",
                texts.any { it.contains("Actualizar aplicación") }
            )
            assertTrue(
                "No apareció la versión actual instalada: $texts",
                texts.any { Regex("Versión actual: .+ \\(\\d+\\)").containsMatchIn(it) }
            )
        } finally {
            scenario.close()
        }
    }

    private fun collectTexts(view: View, out: MutableSet<String> = HashSet()): Set<String> {
        if (view is TextView) {
            view.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                collectTexts(view.getChildAt(index), out)
            }
        }
        return out
    }
}
