package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

    @get:Rule
    val rule = createAndroidComposeRule<ThemePresetActivity>()

    private val originalTag: String = LocaleManager.savedTag(
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
    )
    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restore() {
        LocaleManager.set(
            rule.activity,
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

    private fun scrollTo(text: String) {
        rule.onNodeWithTag("theme_list").performScrollToNode(hasText(text))
        rule.waitForIdle()
    }
}
