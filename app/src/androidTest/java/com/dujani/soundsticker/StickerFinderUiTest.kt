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
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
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

    // El permiso se concede antes de lanzar la actividad: cambiarlo con la
    // pantalla ya abierta provoca una recreación por el cambio de almacenamiento
    // y la jerarquía Compose desaparece a mitad de la prueba.
    @get:Rule(order = 0)
    val permisoAlmacenamiento = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    grantAllFilesAccess()
                    base.evaluate()
                }
            }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<StickerFinderActivity>()

    @Test
    fun buscarRecorreElAlmacenamientoYListaPaquetes() {
        // Se usan los textos traducidos de la app: otra prueba pudo dejar el
        // idioma en inglés, y esta prueba comprueba la búsqueda, no el idioma.
        val titulo = rule.activity.getString(R.string.finder_title)
        val elegir = rule.activity.getString(R.string.finder_choose_folder)
        val buscar = rule.activity.getString(R.string.finder_search)
        val filtros = rule.activity.getString(R.string.finder_filters)
        val resultados = rule.activity.getString(R.string.finder_results)
        val cero = rule.activity.resources.getQuantityString(R.plurals.finder_results_count, 0, 0)
        val importarCero = rule.activity.getString(R.string.finder_import_count, 0)

        rule.onNodeWithText(titulo).assertIsDisplayed()
        rule.onNodeWithText(elegir).assertIsDisplayed()
        rule.onNodeWithText(buscar).assertIsDisplayed()
        rule.onNodeWithText("DESCARGAS").assertDoesNotExist()
        rule.onNodeWithText(filtros).assertIsDisplayed()
        rule.onNodeWithText(resultados).performScrollTo().assertIsDisplayed()

        rule.onNodeWithText(buscar).performClick()

        rule.waitUntil(timeoutMillis = 120_000) {
            rule.onAllNodesWithText(cero, substring = true)
                .fetchSemanticsNodes().isEmpty()
        }

        val zipRows = rule.onAllNodesWithText(".ZIP").fetchSemanticsNodes()
        val stkRows = rule.onAllNodesWithText(".STK").fetchSemanticsNodes()
        assertTrue(
            "BUSCAR no encontró ningún .zip/.stk en el almacenamiento",
            zipRows.isNotEmpty() || stkRows.isNotEmpty()
        )
        rule.onNodeWithText(importarCero).assertIsDisplayed()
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
