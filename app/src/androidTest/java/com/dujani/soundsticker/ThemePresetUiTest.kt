package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba real del selector de temas con el nuevo aspecto de la pantalla
 * principal: tarjetas numeradas, botones APLICAR TEMA / ALEATORIO y lista de
 * los 15 presets. No aplica el tema para no alterar la configuración del
 * dispositivo durante las pruebas.
 */
@RunWith(AndroidJUnit4::class)
class ThemePresetUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ThemePresetActivity>()

    @Test
    fun temasUsaTarjetasYSeleccionaPreset() {
        val activity = rule.activity
        rule.onNodeWithText(activity.getString(R.string.theme_title))
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_apply))
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_random))
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_card_bg))
            .assertIsDisplayed()
        rule.onNodeWithText(
            activity.getString(R.string.theme_card_presets, ThemeManager.PRESET_NAMES.size)
        ).assertIsDisplayed()

        val before = ThemeManager.getPreset(rule.activity)
        val targetIndex = 3
        val targetName = ThemeManager.PRESET_NAMES[targetIndex]
        rule.onNodeWithText(targetName).performClick()

        rule.onNode(
            hasText(targetName) and hasText(activity.getString(R.string.theme_active))
        )
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(
            "Seleccionar un preset no debe aplicarlo hasta pulsar APLICAR TEMA",
            before,
            ThemeManager.getPreset(rule.activity)
        )
    }
}
