package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.view.View
import java.util.Locale

/** Cambio real de idioma desde la tarjeta 04, incluido árabe RTL. */
@RunWith(AndroidJUnit4::class)
class LanguageSwitchUiTest {

    // Arranca siempre en español (ver EntornoPrueba.prepararUi): la
    // prueba comprueba el cambio de idioma, no el del emulador.
    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ThemePresetActivity>()

    private val originalTag: String = LocaleManager.savedTag(
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
    )
    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restore() {
        // Tras cambiar de idioma la actividad se recrea; el contexto de la app
        // sigue siendo válido aunque la instancia anterior esté destruida.
        LocaleManager.set(
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext,
            AppLanguage.fromTag(originalTag)
        )
        Locale.setDefault(originalLocale)
    }

    @Test
    fun cambiaAInglesYVuelveAEspanol() {
        scrollTo("English")
        rule.onNodeWithText("English").performClick()
        rule.waitForIdle()
        scrollTo("THEMES AND BACKGROUNDS")
        rule.onNodeWithText("THEMES AND BACKGROUNDS").assertIsDisplayed()
        assertEquals(View.LAYOUT_DIRECTION_LTR, rule.activity.resources.configuration.layoutDirection)

        scrollTo("Español")
        rule.onNodeWithText("Español").performClick()
        rule.waitForIdle()
        scrollTo("TEMAS Y FONDOS")
        rule.onNodeWithText("TEMAS Y FONDOS").assertIsDisplayed()
    }

    @Test
    fun arabeSeAplicaEnRTL() {
        scrollTo("العربية")
        rule.onNodeWithText("العربية").performClick()
        rule.waitForIdle()
        scrollTo("السمات والخلفيات")
        rule.onNodeWithText("السمات والخلفيات").assertIsDisplayed()
        assertEquals(
            View.LAYOUT_DIRECTION_RTL,
            rule.activity.resources.configuration.layoutDirection
        )

        scrollTo("Español")
        rule.onNodeWithText("Español").performClick()
    }

    /**
     * Desplaza hasta un texto de la tarjeta de idioma (índice 3 de la
     * LazyColumn de Temas) o de la cabecera (índice 0). Las tarjetas
     * anteriores (aleatorio y fondo) ocupan varias pantallas: un
     * `performScrollToNode` desde arriba se quedaba sin recorrido y
     * nunca componía Español/English, que era el fallo en CI.
     */
    private fun scrollTo(text: String) {
        // Al cambiar de idioma la actividad se recrea; hay que esperar a que
        // la nueva jerarquía Compose esté montada antes de desplazarse.
        rule.waitUntil(20_000) {
            rule.onAllNodesWithTag("theme_list").fetchSemanticsNodes().isNotEmpty()
        }
        val indice = if (text == "Español" || text == "English" ||
            text == "العربية"
        ) 3 else 0
        rule.onNodeWithTag("theme_list").performScrollToIndex(indice)
        rule.waitForIdle()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() ||
                runCatching {
                    rule.onNodeWithTag("theme_list")
                        .performScrollToNode(hasText(text))
                    true
                }.getOrDefault(false)
        }
        rule.waitForIdle()
    }
}
