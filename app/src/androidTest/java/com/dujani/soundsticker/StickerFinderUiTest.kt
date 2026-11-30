package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba real del buscador: comprueba el cambio de nombre (BUSCAR en lugar de
 * DESCARGAS), que la pantalla usa las tarjetas 01/02/03 y que BUSCAR recorre
 * el almacenamiento y devuelve los .zip/.stk del dispositivo.
 *
 * Requiere que el permiso especial esté concedido en el dispositivo:
 *   adb shell appops set com.dujani.soundsticker MANAGE_EXTERNAL_STORAGE allow
 */
@RunWith(AndroidJUnit4::class)
class StickerFinderUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<StickerFinderActivity>()

    @Test
    fun buscarRecorreElAlmacenamientoYListaPaquetes() {
        grantAllFilesAccess()

        rule.onNodeWithText("BUSCADOR .ZIP / .STK").assertIsDisplayed()
        rule.onNodeWithText("ELEGIR CARPETA").assertIsDisplayed()
        rule.onNodeWithText("BUSCAR").assertIsDisplayed()
        rule.onNodeWithText("DESCARGAS").assertDoesNotExist()
        rule.onNodeWithText("FILTROS Y ORDEN").assertIsDisplayed()
        rule.onNodeWithText("RESULTADOS").performScrollTo().assertIsDisplayed()

        rule.onNodeWithText("BUSCAR").performClick()

        rule.waitUntil(timeoutMillis = 120_000) {
            rule.onAllNodesWithText("0 resultado(s)", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }

        val zipRows = rule.onAllNodesWithText(".ZIP").fetchSemanticsNodes()
        val stkRows = rule.onAllNodesWithText(".STK").fetchSemanticsNodes()
        assertTrue(
            "BUSCAR no encontró ningún .zip/.stk en el almacenamiento",
            zipRows.isNotEmpty() || stkRows.isNotEmpty()
        )
        rule.onNodeWithText("IMPORTAR (0)").assertIsDisplayed()
    }

    private fun grantAllFilesAccess() {
        val packageName =
            InstrumentationRegistry.getInstrumentation().targetContext.packageName
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(
                "appops set $packageName MANAGE_EXTERNAL_STORAGE allow"
            )
            .close()
    }
}
