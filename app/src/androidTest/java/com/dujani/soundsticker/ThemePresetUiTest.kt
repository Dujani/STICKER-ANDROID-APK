package com.dujani.soundsticker

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dujani.soundsticker.dashboard.EqualizerView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La pantalla de temas ya no ofrece una lista de presets: solo conserva la
 * función ALEATORIO, que combina colores, fondo, contornos y estilo.
 */
@RunWith(AndroidJUnit4::class)
class ThemePresetUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ThemePresetActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("theme", android.content.Context.MODE_PRIVATE)
    private var saved: Map<String, *> = emptyMap<String, Any?>()

    @Before
    fun snapshot() {
        saved = HashMap(prefs.all)
    }

    @After
    fun restore() {
        val editor = prefs.edit().clear()
        for ((key, value) in saved) {
            when (value) {
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    editor.putStringSet(key, value as Set<String>)
                }
            }
        }
        editor.commit()
    }

    @Test
    fun temasSoloOfreceAleatorioInfinito() {
        val activity = rule.activity
        rule.onNodeWithText(activity.getString(R.string.theme_title))
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_card_random))
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_random) + " · ∞")
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_card_bg))
            .assertIsDisplayed()
        val idioma = activity.getString(R.string.language_card)
        rule.onNodeWithTag("theme_list").performScrollToNode(hasText(idioma))
        rule.onNodeWithText(idioma).assertIsDisplayed()

        // No debe quedar ningún tema predefinido de la lista anterior.
        assertEquals(
            0,
            rule.onAllNodesWithText("Cyberpunk Neon").fetchSemanticsNodes().size
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("PRESETS", substring = true)
                .fetchSemanticsNodes().size
        )
    }

    @Test
    fun archivoDelTemaOfreceGuardarRestaurarYResetear() {
        val activity = rule.activity
        val lista = rule.onNodeWithTag("theme_list")
        for (texto in listOf(
            R.string.theme_card_archive,
            R.string.theme_save,
            R.string.theme_restore,
            R.string.theme_reset
        )) {
            val etiqueta = activity.getString(texto)
            lista.performScrollToNode(hasText(etiqueta))
            rule.onNodeWithText(etiqueta).assertIsDisplayed()
        }
    }

    @Test
    fun resetearPideConfirmacionAntesDeBorrarElTema() {
        val activity = rule.activity
        val lista = rule.onNodeWithTag("theme_list")
        val resetear = activity.getString(R.string.theme_reset)
        lista.performScrollToNode(hasText(resetear))
        rule.onNodeWithText(resetear).performClick()

        rule.onNodeWithText(activity.getString(R.string.theme_reset_confirm))
            .assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_cancel))
            .performClick()
        rule.onNodeWithText(activity.getString(R.string.theme_reset_confirm))
            .assertDoesNotExist()
    }

    @Test
    fun aleatorioGeneraYAplicaUnaCombinacionNueva() {
        val activity = rule.activity
        ThemeManager.setMode(activity, ThemeManager.MODE_DARK)
        val before = ThemeManager.load(activity)

        rule.onNodeWithText(activity.getString(R.string.theme_random) + " · ∞")
            .performClick()
        rule.waitForIdle()

        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(activity))
        val after = ThemeManager.load(activity)
        assertTrue(
            "La combinación debe cambiar respecto al tema anterior",
            before.accent != after.accent ||
                before.bg != after.bg ||
                before.card != after.card
        )
        assertTrue(ThemeManager.getCornerPercent(activity) in 1..100)
        assertTrue(
            ThemeManager.getBackgroundStyle(activity) in
                0 until ThemeManager.BG_NAMES.size
        )
    }
    @Test
    fun tipografiaYContornosEstanEnLaPantallaDeTemas() {
        val activity = rule.activity
        val lista = rule.onNodeWithTag("theme_list")
        val tipografia = activity.getString(R.string.typography_card)
        lista.performScrollToNode(hasText(tipografia))
        rule.onNodeWithText(tipografia).assertIsDisplayed()
        lista.performScrollToNode(hasText("1961 tipografías reales disponibles"))
        rule.onNodeWithText("1961 tipografías reales disponibles").assertIsDisplayed()

        val contorno = activity.getString(R.string.typography_contour_card)
        lista.performScrollToNode(hasText(contorno))
        rule.onNodeWithText(contorno).assertIsDisplayed()
        val contornoTexto = activity.getString(R.string.typography_contour)
        lista.performScrollToNode(hasText(contornoTexto))
        rule.onNodeWithText(contornoTexto).assertIsDisplayed()
        // El grosor global 0–10 vive dentro del mismo apartado de contornos.
        val grosorTexto = activity.getString(R.string.typography_contour_thickness)
        lista.performScrollToNode(hasText(grosorTexto))
        rule.onNodeWithText(grosorTexto).assertIsDisplayed()
    }

    @Test
    fun cabeceraReutilizaElIconoNeonAnimadoDelLaboratorio() {
        val icono = buscarEqualizer(rule.activity.window.decorView)
        assertNotNull("La cabecera debe mostrar el icono animado compartido", icono)
        assertEquals("Icono de ecualizador StickerTech", icono!!.contentDescription)
    }

    private fun buscarEqualizer(view: View): EqualizerView? {
        if (view is EqualizerView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                buscarEqualizer(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
