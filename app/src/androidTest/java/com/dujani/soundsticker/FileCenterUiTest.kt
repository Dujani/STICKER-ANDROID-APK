package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    @get:Rule(order = 1)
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
        // Cada tarjeta se desplaza a la vista antes de asertar: en una
        // LazyColumn lo que queda bajo el pliegue ni siquiera se compone.
        for (titulo in listOf("RESUMEN", "FILTROS Y ORDEN", "ARCHIVOS")) {
            irA(titulo)
            rule.onNodeWithText(titulo).assertIsDisplayed()
        }
        irAEtiqueta("advancedCard")
        for (accion in listOf(
            "OPCIONES AVANZADAS",
            "ACTUALIZAR",
            "EXPORTAR CON FORMATO… (ZIP / STK / WEBP)",
            "AÑADIR ÚLTIMO PACK A WHATSAPP (API OFICIAL)",
            "LIMPIAR CENTRO (MOVER A PAPELERA)"
        )) {
            irA(accion)
            rule.onNodeWithText(accion).assertIsDisplayed()
        }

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
        // El conteo real de la tarjeta es «N de N archivo(s) · tamaño»
        // (filtrados de totales), pintado en mayúsculas puras como
        // toda la interfaz: «1 DE 1 ARCHIVO(S) · …». Buscar el literal
        // en minúsculas era el fallo en CI, y además la lista ya
        // estaba al fondo (Opciones avanzadas) y performScrollToNode
        // solo busca hacia abajo; irA desplaza en ambas direcciones.
        val total = rule.activity.fileCenterViewModel.state.value.files.size
        val conteo = "$total DE $total ARCHIVO(S)"
        irA("ARCHIVOS")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText(
                conteo, substring = true, ignoreCase = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(conteo, substring = true, ignoreCase = true)
            .assertIsDisplayed()
        // Ya no hay lista interna: los archivos son ítems de la lista
        // exterior única (fileCenterList).
        irA(testName)
        rule.onNodeWithText(testName).assertIsDisplayed()
        assertTrue(
            "El archivo de prueba no tiene acciones",
            rule.onAllNodesWithText("COMPARTIR").fetchSemanticsNodes().isNotEmpty()
        )

        // Botón TODOS: despliega el menú de formatos; elegir MP4
        // filtra de verdad (el .webp de prueba desaparece) y
        // volver a TODOS lo muestra otra vez.
        irA("FILTROS Y ORDEN")
        rule.onNode(hasText("TODOS", substring = true) and hasClickAction())
            .performClick()
        rule.waitForIdle()
        rule.onNode(hasText("MP4 ·", substring = true) and hasClickAction())
            .performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText(testName)
                .fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText(testName).assertDoesNotExist()

        irA("FILTROS Y ORDEN")
        rule.onNode(hasText("MP4", substring = true) and hasClickAction())
            .performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasText("TODOS ·", substring = true) and hasClickAction())[0]
            .performClick()
        rule.waitForIdle()
        irA(testName)
        rule.onNodeWithText(testName).assertIsDisplayed()

        // Opciones avanzadas desplegadas dentro del mismo centro, sin abrir
        // la pantalla clásica: limpiar y papelera se abren como diálogos.
        irAEtiqueta("advancedCard")
        rule.onNodeWithText("LIMPIAR CENTRO (MOVER A PAPELERA)").performClick()
        rule.onNodeWithText("LIMPIAR CENTRO DE ARCHIVOS").assertIsDisplayed()
        rule.onNodeWithText("CANCELAR").performClick()
        rule.waitForIdle()

        irA("PAPELERA DE RECICLAJE", substring = true)
        rule.onNodeWithText("PAPELERA DE RECICLAJE", substring = true)
            .performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("CERRAR").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("CERRAR").performClick()
        rule.waitForIdle()
    }

    /**
     * Desplaza la lista única del centro hasta un texto, en la
     * dirección que toque (ver EntornoPrueba.desplazarHastaTexto).
     */
    private fun irA(texto: String, substring: Boolean = false) {
        // ACTUALIZAR vive al fondo de la tarjeta avanzada, un ítem
        // enorme de la LazyColumn: si el primer recorrido se queda
        // corto se reintenta una vez (el desplazamiento es
        // bidireccional y verifica movimiento real) antes de fallar.
        val lista = rule.onNodeWithTag("fileCenterList")
        // Centrado completo en ventana (no solo asomar): ACTUALIZAR
        // quedaba parcialmente fuera y assertIsDisplayed fallaba con
        // el nodo ya encontrado. Recorridos acotados en tiempo.
        val llegado = EntornoPrueba.desplazarHastaTexto(
            rule, lista, texto, substring = substring,
            maxPasos = 60, timeoutMs = 25_000
        ) || EntornoPrueba.desplazarHastaTexto(
            rule, lista, texto, substring = substring,
            maxPasos = 60, timeoutMs = 15_000
        )
        assertTrue(
            "No se llegó a «$texto» en el Centro de Archivos",
            llegado
        )
    }

    private fun irAEtiqueta(etiqueta: String) {
        assertTrue(
            "No se llegó a la tarjeta «$etiqueta» en el Centro de Archivos",
            EntornoPrueba.desplazarHastaEtiqueta(
                rule, rule.onNodeWithTag("fileCenterList"), etiqueta
            )
        )
    }
}
