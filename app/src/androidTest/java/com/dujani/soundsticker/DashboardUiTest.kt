package com.dujani.soundsticker

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

    @get:Rule
    val rule = createAndroidComposeRule<DashboardActivity>()

    @Test
    fun informacionMuestraDiagnosticoReal() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("GUÍA RÁPIDA", substring = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("LABORATORIO", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("INFORMACIÓN", substring = true).assertExists()
        assertTrue(rule.onAllNodesWithText("LABORATORIO", substring = true)
            .fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("GUÍA RÁPIDA", substring = true).assertExists()
        rule.onNodeWithText("VERSIÓN DE LA APP", substring = true)
            .assertExists()
        rule.onNodeWithText("VOLVER A STICKERS", substring = true)
            .assertExists()
        assertTrue(rule.onAllNodesWithText("ACTUALIZAR", substring = true)
            .fetchSemanticsNodes().isNotEmpty())
        val textos = rule.onAllNodesWithText("Versión actual:", substring = true)
            .fetchSemanticsNodes()
            .flatMap { nodo ->
                nodo.config.getOrElse(
                    androidx.compose.ui.semantics.SemanticsProperties.Text
                ) { emptyList() }.map { it.text }
            }
        assertTrue(
            "No apareció la versión actual instalada: $textos",
            textos.any { Regex("Versión actual: .+ \\(\\d+\\)").containsMatchIn(it) }
        )
    }
}
