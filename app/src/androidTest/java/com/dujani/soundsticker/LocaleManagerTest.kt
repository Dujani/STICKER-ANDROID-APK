package com.dujani.soundsticker

import android.content.Context
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** Idioma real de la app: 12 locales, RTL y detección del sistema. */
@RunWith(AndroidJUnit4::class)
class LocaleManagerTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var originalDefault: Locale
    private var originalTag: String = "system"

    @Before
    fun snapshot() {
        originalDefault = Locale.getDefault()
        originalTag = LocaleManager.savedTag(context)
    }

    @After
    fun restore() {
        Locale.setDefault(originalDefault)
        LocaleManager.set(context, AppLanguage.fromTag(originalTag))
    }

    @Test
    fun hayDoceIdiomasConEtiquetaUnica() {
        assertEquals(12, AppLanguage.values().size)
        assertEquals(12, AppLanguage.values().map { it.tag }.toSet().size)
        assertTrue(AppLanguage.values().all { it.nativeName.isNotBlank() })
        assertEquals(
            AppLanguage.ARABIC,
            AppLanguage.fromTag("AR")
        )
    }

    @Test
    fun cadaIdiomaTraduceLaPantallaDelBuscador() {
        val spanish = wrappedFor(AppLanguage.SPANISH).getString(R.string.finder_title)
        AppLanguage.values().forEach { language ->
            val text = wrappedFor(language).getString(R.string.finder_title)
            assertTrue("vacío en ${language.tag}", text.isNotBlank())
            if (language != AppLanguage.SPANISH) {
                assertNotEquals("sin traducir en ${language.tag}", spanish, text)
            }
        }
        assertEquals(
            "ZIP / .STK FINDER",
            wrappedFor(AppLanguage.ENGLISH).getString(R.string.finder_title)
        )
        assertEquals(
            "ТЕМЫ И ФОНЫ",
            wrappedFor(AppLanguage.RUSSIAN).getString(R.string.theme_title)
        )
    }

    @Test
    fun arabeEsRTLYElRestoEsLTR() {
        val arabic = wrappedFor(AppLanguage.ARABIC)
        assertEquals(
            View.LAYOUT_DIRECTION_RTL,
            arabic.resources.configuration.layoutDirection
        )
        assertTrue(arabic.getString(R.string.finder_search).isNotBlank())

        val english = wrappedFor(AppLanguage.ENGLISH)
        assertEquals(
            View.LAYOUT_DIRECTION_LTR,
            english.resources.configuration.layoutDirection
        )
        val japanese = wrappedFor(AppLanguage.JAPANESE)
        assertEquals(
            View.LAYOUT_DIRECTION_LTR,
            japanese.resources.configuration.layoutDirection
        )
    }

    @Test
    fun idiomaGuardadoMandaSobreElSistema() {
        Locale.setDefault(Locale.forLanguageTag("de"))
        LocaleManager.set(context, AppLanguage.JAPANESE)
        assertEquals(AppLanguage.JAPANESE, LocaleManager.current(context))
        assertEquals("検索", wrapped().getString(R.string.finder_search))
        assertEquals(AppLanguage.JAPANESE, LocaleManager.current(context))
    }

    @Test
    fun modoSistemaDetectaIdiomaAdmitido() {
        LocaleManager.set(context, null)
        assertTrue(LocaleManager.isSystem(context))
        assertEquals(AppLanguage.PORTUGUESE, LocaleManager.resolveSystem("pt"))
        assertEquals(AppLanguage.RUSSIAN, LocaleManager.resolveSystem("ru"))
        assertEquals(AppLanguage.CHINESE, LocaleManager.resolveSystem("zh"))
        assertTrue(
            AppLanguage.values().contains(LocaleManager.current(context))
        )
    }

    @Test
    fun idiomaDeSistemaNoAdmitidoCaeEnEspanol() {
        assertEquals(AppLanguage.SPANISH, LocaleManager.resolveSystem("pl"))
        assertEquals(AppLanguage.SPANISH, LocaleManager.resolveSystem(null))
    }

    private fun wrappedFor(language: AppLanguage): Context {
        LocaleManager.set(context, language)
        return LocaleManager.wrap(context)
    }

    private fun wrapped(): Context = LocaleManager.wrap(context)
}
