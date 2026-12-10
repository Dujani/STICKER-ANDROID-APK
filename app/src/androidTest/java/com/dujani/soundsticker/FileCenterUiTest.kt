package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Prueba real del Centro de Archivos con el nuevo aspecto de la pantalla
 * principal: tarjetas 01/02/03, listado real, filtros y acciones por archivo.
 *
 * Crea un archivo de prueba en files/shared, pulsa ACTUALIZAR y comprueba que
 * aparece listado; al terminar lo elimina para no dejar basura.
 */
@RunWith(AndroidJUnit4::class)
class FileCenterUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<FileCenterActivity>()

    private val testName = "centro_prueba_tiempo_real.webp"
    private val testFile: File
        get() {
            val context =
                InstrumentationRegistry.getInstrumentation().targetContext
            return File(File(context.filesDir, "shared"), testName)
        }

    @After
    fun cleanup() {
        testFile.delete()
    }

    @Test
    fun centroUsaTarjetasYListaArchivos() {
        rule.onNodeWithText("CENTRO DE ARCHIVOS").assertIsDisplayed()
        rule.onNodeWithText("RESUMEN").assertIsDisplayed()
        rule.onNodeWithText("FILTROS Y ORDEN").assertIsDisplayed()
        rule.onNodeWithText("ARCHIVOS").assertIsDisplayed()
        rule.onNodeWithTag("fileCenterList")
            .performScrollToNode(hasTestTag("advancedCard"))
        rule.onNodeWithText("OPCIONES AVANZADAS").assertIsDisplayed()
        rule.onNodeWithText("ACTUALIZAR").assertIsDisplayed()
        rule.onNodeWithText("EXPORTAR CON FORMATO… (ZIP / STK / WEBP)")
            .assertIsDisplayed()
        rule.onNodeWithText("AÑADIR ÚLTIMO PACK A WHATSAPP (API OFICIAL)")
            .assertIsDisplayed()
        rule.onNodeWithText("LIMPIAR CENTRO (MOVER A PAPELERA)")
            .assertIsDisplayed()

        testFile.parentFile?.mkdirs()
        testFile.writeBytes(ByteArray(64) { 0x2A })

        // Refresco real del ViewModel (el botón ACTUALIZAR llama a este mismo
        // método). Se invoca directamente para que la prueba no dependa de que
        // el dispositivo mantenga el foco en la app durante la inyección táctil.
        rule.activity.runOnUiThread {
            rule.activity.fileCenterViewModel.refresh()
        }
        rule.waitForIdle()
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.activity.fileCenterViewModel.state.value.files
                .any { it.name == testName }
        }
        rule.onNodeWithTag("fileCenterList")
            .performScrollToNode(hasTestTag("filesCard"))
        val total = rule.activity.fileCenterViewModel.state.value.files.size
        rule.onNodeWithText("$total archivo(s)", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithTag("filesInnerList")
            .performScrollToNode(hasText(testName))
        rule.onNodeWithText(testName).assertIsDisplayed()
        assertTrue(
            "El archivo de prueba no tiene acciones",
            rule.onAllNodesWithText("COMPARTIR").fetchSemanticsNodes().isNotEmpty()
        )

        rule.onNode(hasText("MP4") and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(testName).assertDoesNotExist()

        rule.onNodeWithText("TODO").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("filesInnerList")
            .performScrollToNode(hasText(testName))
        rule.onNodeWithText(testName).assertIsDisplayed()

        // Opciones avanzadas desplegadas dentro del mismo centro, sin abrir
        // la pantalla clásica: limpiar y papelera se abren como diálogos.
        rule.onNodeWithTag("fileCenterList")
            .performScrollToNode(hasTestTag("advancedCard"))
        rule.onNodeWithText("LIMPIAR CENTRO (MOVER A PAPELERA)").performClick()
        rule.onNodeWithText("LIMPIAR CENTRO DE ARCHIVOS").assertIsDisplayed()
        rule.onNodeWithText("CANCELAR").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("fileCenterList")
            .performScrollToNode(
                hasText("PAPELERA DE RECICLAJE", substring = true)
            )
        rule.onNodeWithText("PAPELERA DE RECICLAJE", substring = true)
            .performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("CERRAR").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("CERRAR").performClick()
        rule.waitForIdle()
    }
}
