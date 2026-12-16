package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
        rule.onNodeWithText("GUÍA RÁPIDA", substring = true)
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("VERSIÓN DE LA APP", substring = true)
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("VOLVER A STICKERS", substring = true)
            .performScrollTo().assertIsDisplayed()
        // Botón real de actualización manual al final de Información.
        rule.onNodeWithText("Actualizar aplicación", substring = true)
            .performScrollTo().assertIsDisplayed()

        // La versión instalada vive debajo de ese botón, al final del
        // scroll: hay que desplazar hasta ella y esperar a que exista
        // (antes se leía sin desplazar y la lista salía vacía).
        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithText(
                "Versión actual:", substring = true, useUnmergedTree = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(
            "Versión actual:", substring = true, useUnmergedTree = true
        ).performScrollTo().assertIsDisplayed()
        val textos = rule.onAllNodesWithText(
            "Versión actual:", substring = true, useUnmergedTree = true
        ).fetchSemanticsNodes().flatMap { nodo ->
            nodo.config.getOrElse(
                androidx.compose.ui.semantics.SemanticsProperties.Text
            ) { emptyList() }.map { it.text }
        }
        assertTrue(
            "No apareció la versión actual instalada: $textos",
            textos.any { Regex("""Versión actual: .+ \(\d+\)""").containsMatchIn(it) }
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
