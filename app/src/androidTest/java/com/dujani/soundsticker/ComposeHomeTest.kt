package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeHomeTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComposeMainActivity>()

    @Test
    fun homeShowsFuturisticMenuAndOpensSource() {
        rule.onNodeWithText("DE STICKERS").assertIsDisplayed()
        rule.onNodeWithText("CREAR STICKER").assertIsDisplayed()
        rule.onNodeWithText("CREAR STICKER").performClick()
        rule.onNodeWithText("FUENTE Y DURACIÓN").assertIsDisplayed()
        rule.onNodeWithText("ELEGIR VÍDEO").assertIsDisplayed()
    }
}
