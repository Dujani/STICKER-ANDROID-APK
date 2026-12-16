package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dujani.soundsticker.dashboard.DashboardActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba real de la pantalla INFORMACIÓN (DashboardActivity, Compose desde
 * la fase 2): comprueba que arranca, lee el dispositivo y muestra las
 * secciones con el mismo lenguaje visual que la pantalla principal.
 */
@RunWith(AndroidJUnit4::class)
class DashboardUiTest {

    // Español y sin diálogo de notificaciones antes de abrir (ver
    // EntornoPrueba.prepararUi): con clearPackageData el emulador en
    // inglés dejaba la pantalla tapada o en otro idioma.
    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<DashboardActivity>()

    @Test
    fun informacionMuestraDiagnosticoReal() {
        // La lectura del dispositivo es asíncrona: se espera a que el
        // contenido real (no el «LEYENDO EL DISPOSITIVO…») esté compuesto.
        rule.waitUntil(timeoutMillis = 30_000) {
            rule.onAllNodesWithText("GUÍA RÁPIDA", substring = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("LABORATORIO", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("INFORMACIÓN", substring = true).assertExists()
        assertTrue(rule.onAllNodesWithText("LABORATORIO", substring = true)
            .fetchSemanticsNodes().isNotEmpty())
        // La columna de Información es el único scroll de la pantalla.
        // Se desplaza con ScrollBy en ambas direcciones (ver
        // EntornoPrueba.desplazarHastaTexto): performScrollTo fallaba
        // al final porque el botón de actualización se pinta en
        // mayúsculas puras («ACTUALIZAR APLICACIÓN», TextoMayusculas)
        // y la prueba buscaba el literal del código.
        val columna = rule.onAllNodes(hasScrollAction()).onFirst()
        for (seccion in listOf(
            "GUÍA RÁPIDA", "VERSIÓN DE LA APP", "VOLVER A STICKERS"
        )) {
            // Árbol sin fusionar: el texto real de la sección, no el
            // nodo fusionado del botón/tarjeta que lo contiene
            // (VOLVER A STICKERS vive en un Box clickable que fusiona
            // su texto y el centro fusionado no entraba en ventana).
            assertTrue(
                "No se llegó a «$seccion» en Información",
                EntornoPrueba.desplazarHastaTexto(
                    rule, columna, seccion, substring = true,
                    useUnmergedTree = true
                )
            )
            rule.onNodeWithText(
                seccion, substring = true, useUnmergedTree = true
            ).assertIsDisplayed()
        }
        // Botón real de actualización manual al final de Información,
        // tal como se muestra: en mayúsculas.
        assertTrue(
            "No se llegó a «ACTUALIZAR APLICACIÓN» en Información",
            EntornoPrueba.desplazarHastaTexto(
                rule, columna, "ACTUALIZAR APLICACIÓN",
                substring = true, useUnmergedTree = true
            )
        )
        rule.onNodeWithText(
            "ACTUALIZAR APLICACIÓN", substring = true,
            useUnmergedTree = true
        ).assertIsDisplayed()

        // La versión instalada vive debajo de ese botón, al final del
        // scroll, también en mayúsculas («VERSIÓN ACTUAL: …»).
        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithText(
                "VERSIÓN ACTUAL:", substring = true, useUnmergedTree = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "No se llegó a la versión actual en Información",
            EntornoPrueba.desplazarHastaTexto(
                rule, columna, "VERSIÓN ACTUAL:",
                substring = true, useUnmergedTree = true
            )
        )
        rule.onNodeWithText(
            "VERSIÓN ACTUAL:", substring = true, useUnmergedTree = true
        ).assertIsDisplayed()
        val textos = rule.onAllNodesWithText(
            "VERSIÓN ACTUAL:", substring = true, useUnmergedTree = true
        ).fetchSemanticsNodes().flatMap { nodo ->
            nodo.config.getOrElse(
                androidx.compose.ui.semantics.SemanticsProperties.Text
            ) { emptyList() }.map { it.text }
        }
        assertTrue(
            "No apareció la versión actual instalada: $textos",
            textos.any {
                Regex("""VERSIÓN ACTUAL: .+ \(\d+\)""").containsMatchIn(it)
            }
        )
        // Y coincide con la versión real del paquete instalado.
        val instalada = Actualizaciones.versionInstalada(rule.activity)
        val codigo = Actualizaciones.versionCodeInstalado(rule.activity)
        assertTrue(
            "La versión mostrada no es la instalada ($instalada/$codigo): $textos",
            textos.any { it.contains("$instalada ($codigo)") }
        )
    }
}
