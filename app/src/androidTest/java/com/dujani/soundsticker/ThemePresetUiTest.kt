package com.dujani.soundsticker

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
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

    // Entorno determinista (español, sin diálogo de notificaciones)
    // antes de lanzar la actividad; ver EntornoPrueba.prepararUi.
    @get:Rule(order = 0)
    val entorno = EntornoPrueba.ReglaUiDeterminista()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ThemePresetActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("theme", android.content.Context.MODE_PRIVATE)
    private var saved: Map<String, *> = emptyMap<String, Any?>()
    private var savedStyle: Int = ThemeManager.STYLE_M3
    private var savedMiuix: MiuixSettings = MiuixSettings()

    @Before
    fun snapshot() {
        saved = HashMap(prefs.all)
        savedStyle = ThemeManager.getUiStyle(context)
        savedMiuix = MiuixStore.load(context)
    }

    @After
    fun restore() {
        ThemeManager.setUiStyle(context, savedStyle)
        MiuixStore.save(context, savedMiuix)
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
        // El subtítulo real de la cabecera anuncia las combinaciones;
        // ya no existe un título interno «COMBINACIÓN INFINITA».
        rule.onNodeWithText(activity.getString(R.string.theme_subtitle))
            .assertIsDisplayed()
        val fondo = activity.getString(R.string.theme_card_bg)
        irATarjeta(2, fondo)
        rule.onNodeWithText(fondo).assertIsDisplayed()
        val idioma = activity.getString(R.string.language_card)
        irATarjeta(3, idioma)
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
        for (texto in listOf(
            R.string.theme_card_archive,
            R.string.theme_save,
            R.string.theme_restore,
            R.string.theme_reset
        )) {
            val etiqueta = activity.getString(texto)
            irATarjeta(4, etiqueta)
            rule.onNodeWithText(etiqueta).assertIsDisplayed()
        }
    }

    @Test
    fun resetearPideConfirmacionAntesDeBorrarElTema() {
        val activity = rule.activity
        val resetear = activity.getString(R.string.theme_reset)
        irATarjeta(4, resetear)
        rule.onNodeWithText(resetear).performClick()

        // El diálogo de confirmación es otra ventana: se espera a que
        // exista en vez de leer la jerarquía en el mismo fotograma.
        // El diálogo pinta el texto en mayúsculas puras, como toda
        // la interfaz: buscar el recurso tal cual agotaba la espera.
        val confirmacion = MayusculasUi.aplicar(
            activity.getString(R.string.theme_reset_confirm)
        ).toString()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText(confirmacion)
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(confirmacion).assertIsDisplayed()
        rule.onNodeWithText(activity.getString(R.string.theme_cancel))
            .performClick()
        rule.onNodeWithText(confirmacion).assertDoesNotExist()
    }

    @Test
    fun aleatorioGeneraYAplicaUnaCombinacionNueva() {
        val activity = rule.activity
        ThemeManager.setMode(activity, ThemeManager.MODE_DARK)
        val before = ThemeManager.load(activity)
        val lista = rule.onNodeWithTag("theme_list")

        irATarjeta(1, "GENERAR NUEVA")
        rule.onNodeWithText("GENERAR NUEVA").performClick()
        rule.waitForIdle()
        // Por defecto la combinación se previsualiza hasta pulsar APLICAR.
        lista.performScrollToNode(hasText("APLICAR COMBINACIÓN"))
        rule.onNodeWithText("APLICAR COMBINACIÓN").performClick()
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
        val tipografia = activity.getString(R.string.typography_card)
        irATarjeta(5, tipografia)
        rule.onNodeWithText(tipografia).assertIsDisplayed()
        // Total real del catálogo empaquetado (font_catalog.json: 1961
        // familias), leído con el plural de la app en español.
        val total = activity.resources.getQuantityString(
            R.plurals.typography_total, 1961, 1961
        )
        rule.onNodeWithText(irATarjeta(5, total)).assertIsDisplayed()

        val contorno = activity.getString(R.string.typography_contour_card)
        irATarjeta(6, contorno)
        rule.onNodeWithText(contorno).assertIsDisplayed()
        val contornoTexto = activity.getString(R.string.typography_contour)
        irATarjeta(6, contornoTexto)
        rule.onNodeWithText(contornoTexto).assertIsDisplayed()
        // El grosor global 0–10 vive dentro del mismo apartado de contornos.
        val grosorTexto = activity.getString(R.string.typography_contour_thickness)
        irATarjeta(6, grosorTexto)
        rule.onNodeWithText(grosorTexto).assertIsDisplayed()
    }

    @Test
    fun redondeoViveSoloEnEstiloDeInterfazSinDuplicarEnContornos() {
        val activity = rule.activity
        // La tarjeta de contornos ya no edita el redondeo: remite al
        // apartado único ESTILO DE INTERFAZ, con esta nota exacta.
        irATarjeta(
            6, activity.getString(R.string.typography_contour_card)
        )
        val nota = "El redondeo de esquinas se configura por estilo en " +
            "ESTILO DE INTERFAZ."
        rule.onNodeWithText(irATarjeta(6, nota)).assertIsDisplayed()
        // Las tarjetas ya no llevan número: el título es solo el texto
        // del recurso, sin «01 ·» ni «07».
        val estilo = activity.getString(R.string.ui_style_card)
        irATarjeta(7, estilo)
        rule.onNodeWithText(estilo).assertIsDisplayed()
    }

    @Test
    fun selectorDeEstiloAplicaMaterialGlassYMiuixPersistente() {
        val activity = rule.activity
        val estiloOriginal = ThemeManager.getUiStyle(activity)
        val miuixOriginal = MiuixStore.load(activity)
        try {
            val lista = rule.onNodeWithTag("theme_list")
            irATarjeta(7, activity.getString(R.string.ui_style_card))
            lista.performScrollToNode(hasTestTag("ui_style_apply_${ThemeManager.STYLE_GLASS}"))
            rule.onNodeWithTag("ui_style_apply_${ThemeManager.STYLE_GLASS}").performClick()
            rule.waitForIdle()
            assertEquals(ThemeManager.STYLE_GLASS, ThemeManager.getUiStyle(activity))

            lista.performScrollToNode(hasTestTag("ui_style_apply_${ThemeManager.STYLE_MIUIX}"))
            rule.onNodeWithTag("ui_style_apply_${ThemeManager.STYLE_MIUIX}").performClick()
            rule.waitForIdle()
            assertEquals(ThemeManager.STYLE_MIUIX, ThemeManager.getUiStyle(activity))
            assertTrue(MiuixStore.load(activity).enabled)

            lista.performScrollToNode(hasTestTag("ui_style_apply_${ThemeManager.STYLE_M3}"))
            rule.onNodeWithTag("ui_style_apply_${ThemeManager.STYLE_M3}").performClick()
            rule.waitForIdle()
            assertEquals(ThemeManager.STYLE_M3, ThemeManager.getUiStyle(activity))
            assertEquals(false, MiuixStore.load(activity).enabled)
        } finally {
            ThemeManager.setUiStyle(activity, estiloOriginal)
            MiuixStore.save(activity, miuixOriginal)
        }
    }

    @Test
    fun aplicarEstiloConservaLaSeccionActualSinVolverAlPrincipio() {
        val activity = rule.activity
        val lista = rule.onNodeWithTag("theme_list")
        val estiloOriginal = ThemeManager.getUiStyle(activity)
        val miuixOriginal = MiuixStore.load(activity)
        try {
            val tagMiuix = "ui_style_apply_${ThemeManager.STYLE_MIUIX}"
            lista.performScrollToIndex(7)
            rule.waitForIdle()
            lista.performScrollToNode(hasTestTag(tagMiuix))
            rule.onNodeWithTag(tagMiuix).performClick()
            rule.waitForIdle()

            // El botón sigue formando parte de la lista y la cabecera del
            // inicio ya no está compuesta: no hemos vuelto al principio.
            rule.onNodeWithTag(tagMiuix).assertExists()
            rule.onNodeWithText(activity.getString(R.string.theme_title))
                .assertDoesNotExist()
        } finally {
            ThemeManager.setUiStyle(activity, estiloOriginal)
            MiuixStore.save(activity, miuixOriginal)
        }
    }

    @Test
    fun estiloDeInterfazOrganizaTodasLasFuncionesEnUnaSolaSeccion() {
        val lista = rule.onNodeWithTag("theme_list")
        irATarjeta(7, activityText(R.string.ui_style_card))
        for (texto in listOf(
            activityText(R.string.ui_style_card),
            "CONFIGURACIÓN POR ESTILO",
            "BARRAS DE NAVEGACIÓN",
            "BARRAS DE HERRAMIENTAS",
            "BARRAS DE PROGRESO",
            "BOTONES Y CONTROLES",
            "MENÚS Y SUBMENÚS",
            "DIÁLOGOS Y VENTANAS",
            "FONDOS, SUPERFICIES Y CONTORNOS"
        )) {
            lista.performScrollToNode(hasText(texto))
            rule.onNodeWithText(texto).assertIsDisplayed()
        }
    }

    @Test
    fun configurarBotonesRectosGuardaLaPreferenciaDelEstiloActivo() {
        val activity = rule.activity
        val estilo = ThemeManager.getUiStyle(activity)
        val original = StyleConfigStore.forStyle(activity, estilo)
        try {
            // RECTOS vive cerca del principio de la tarjeta 7
            // (BOTONES Y CONTROLES, columna weight(1f) junto a
            // BARRAS DE PROGRESO dentro del ítem enorme de estilo).
            // Ruta acotada y directa, la misma que ya funciona en
            // este archivo para los textos de la tarjeta 7
            // (estiloDeInterfazOrganiza...): salto por índice a la
            // tarjeta y performScrollToNode(hasText) hasta el chip,
            // sin gestos repetidos ni waitForIdle. No se exige el
            // centrado exacto en ventana: desplazarHastaTexto con
            // ScrollBy no lo alcanzó en CI (16 pasos/15 s) aunque el
            // chip ya estaba compuesto, y centrar no es lo que esta
            // prueba verifica; lo real es que RECTOS se muestra, su
            // clic guarda CONTROL_SQUARE y eso se comprueba abajo.
            // Las animaciones ya van reducidas desde prepararUi
            // (AnimacionesUi.reducirForzado), pero esta prueba no
            // depende de llegar a idle: espera por condición.
            val lista = rule.onNodeWithTag("theme_list")
            runCatching { lista.performScrollToIndex(7) }
            assertTrue(
                "RECTOS no se compuso en la tarjeta 7 de Temas",
                EntornoPrueba.esperarHasta(10_000) {
                    rule.onAllNodesWithText("RECTOS")
                        .fetchSemanticsNodes().isNotEmpty()
                }
            )
            lista.performScrollToNode(hasText("RECTOS"))
            assertTrue(
                "RECTOS no se mostró en la tarjeta 7 de Temas",
                EntornoPrueba.esperarHasta(10_000) {
                    rule.onNodeWithText("RECTOS").assertIsDisplayed()
                    true
                }
            )
            rule.onNodeWithText("RECTOS").assertIsDisplayed()
            // El chip vive en una columna de opciones apiladas: se
            // invoca su acción de clic para no depender de la posición
            // exacta en pantalla.
            rule.onNodeWithText("RECTOS")
                .performSemanticsAction(SemanticsActions.OnClick)
            assertTrue(
                "RECTOS no guardó la preferencia del estilo activo",
                EntornoPrueba.esperarHasta(10_000) {
                    StyleConfigStore.forStyle(activity, estilo).controls ==
                        StyleVisuals.CONTROL_SQUARE
                }
            )
            assertEquals(
                StyleVisuals.CONTROL_SQUARE,
                StyleConfigStore.forStyle(activity, estilo).controls
            )
        } finally {
            StyleConfigStore.save(activity, estilo, original)
            StyleConfigStore.aplicar(activity, estilo)
        }
    }

    private fun activityText(id: Int): String = rule.activity.getString(id)

    /**
     * Va a una tarjeta de la lista de Temas. Las tarjetas son ítems
     * enormes de la LazyColumn (aleatorio y fondo ocupan varias
     * pantallas), así que `performScrollToNode` desde el principio se
     * quedaba sin recorrido antes de componer la tarjeta destino:
     * primero se salta al índice de la tarjeta y luego se busca el
     * texto dentro de ella. Índices reales de ThemePresetScreen:
     * 0 cabecera, 1 aleatorio, 2 fondo, 3 idioma, 4 archivo,
     * 5 tipografía, 6 contornos, 7 estilo de interfaz, 8 pie.
     */
    private fun irATarjeta(indice: Int, texto: String): String {
        val lista = rule.onNodeWithTag("theme_list")
        runCatching { lista.performScrollToIndex(indice) }
        rule.waitForIdle()
        // El texto se pinta en mayúsculas puras (TextoMayusculas):
        // la nota de redondeo y el total de tipografías se buscaban
        // con el literal en minúsculas y nunca aparecían. Y dentro
        // de una tarjeta enorme el destino puede quedar por encima
        // de la ventana, donde performScrollToNode (solo hacia
        // abajo) se iba al final de la lista y fallaba.
        val mostrado = MayusculasUi.aplicar(texto).toString()
        // Si el recorrido dentro del ítem enorme se queda corto, se
        // vuelve al principio de la tarjeta y se recorre de nuevo
        // antes de fallar (desplazamiento bidireccional centrado con
        // movimiento verificado y límites de pasos/tiempo, ver
        // EntornoPrueba).
        var llegado = EntornoPrueba.desplazarHastaTexto(
            rule, lista, mostrado, maxPasos = 60, timeoutMs = 25_000
        )
        if (!llegado) {
            runCatching { lista.performScrollToIndex(indice) }
            llegado = EntornoPrueba.desplazarHastaTexto(
                rule, lista, mostrado, maxPasos = 60, timeoutMs = 20_000
            )
        }
        assertTrue(
            "No se llegó a «$mostrado» en la tarjeta $indice de Temas",
            llegado
        )
        rule.waitForIdle()
        return mostrado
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
