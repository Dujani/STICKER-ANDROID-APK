package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** El idioma elegido llega de verdad a la pantalla Compose del buscador. */
@RunWith(AndroidJUnit4::class)
class FinderLocaleUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<StickerFinderActivity>()

    private val originalTag: String = LocaleManager.savedTag(
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
    )
    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restore() {
        LocaleManager.set(rule.activity, AppLanguage.fromTag(originalTag))
        Locale.setDefault(originalLocale)
    }

    @Test
    fun inglesSeAplicaAlBuscadorYALosMensajes() {
        LocaleManager.set(rule.activity, AppLanguage.ENGLISH)
        rule.runOnUiThread { rule.activity.recreate() }
        rule.waitForIdle()

        rule.onNodeWithText("ZIP / .STK FINDER").assertIsDisplayed()
        rule.onNodeWithText("SEARCH PACKAGES").assertIsDisplayed()
        rule.onNodeWithText("CHOOSE FOLDER").assertIsDisplayed()
    }
}
