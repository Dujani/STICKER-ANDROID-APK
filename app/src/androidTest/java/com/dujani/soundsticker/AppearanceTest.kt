package com.dujani.soundsticker

import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tipografía y contornos globales: catálogo real, persistencia en DataStore,
 * intensidad 0–100, tamaños independientes de funciones/descripciones y
 * aplicación universal (el Laboratorio ya no es una excepción).
 */
@RunWith(AndroidJUnit4::class)
class AppearanceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private var tipografiaPrevia = AppTypography()
    private var tamanoPrevio = 0f
    private var contornoPrevio = 0
    private var grosorPrevio = 0
    private var modoPrevio = 0

    @Before
    fun guardarEstado() {
        tipografiaPrevia = AppearanceStore.tipografia()
        tamanoPrevio = AppearanceStore.tipografia().sizeSp
        contornoPrevio = AppearanceStore.intensidadContorno()
        grosorPrevio = AppearanceStore.grosorContorno()
        modoPrevio = ThemeManager.getMode(context)
    }

    @After
    fun restaurarEstado() {
        AppearanceStore.setTipografia(context, tipografiaPrevia)
        AppearanceStore.setTamano(context, tamanoPrevio)
        AppearanceStore.setContorno(context, contornoPrevio)
        AppearanceStore.setGrosor(context, grosorPrevio)
        ThemeManager.setMode(context, modoPrevio)
        AppearanceStore.guardarTema(context)
    }

    @Test
    fun catalogoTieneMasDeMilFamiliasRealesSinDuplicados() {
        val familias = AppearanceStore.Catalogo.cargar(context)
        assertTrue("El catálogo debe superar 1000 familias reales",
            familias.size > 1000)
        assertEquals(familias.size, familias.map { it.family.lowercase() }.toSet().size)
        assertTrue(familias.any { it.family == "Roboto" })
        assertTrue(familias.any { it.category == "MANUSCRITAS" })
        // Los pesos y cursivas provienen de los metadatos reales de la familia.
        val roboto = familias.first { it.family == "Roboto" }
        assertTrue(roboto.soportaPeso(900))
        assertTrue(roboto.italics)
    }

    @Test
    fun tipografiaSeGuardaYSeReleeDelDisco() {
        AppearanceStore.setTipografia(
            context,
            AppTypography(
                sizeSp = 17f,
                family = "Lobster",
                weight = 400,
                italic = false,
                catalogName = "LOBSTER"
            )
        )
        val leido = esperarPersistencia { estado ->
            estado.typography.sizeSp == 17f && estado.typography.family == "Lobster"
        }
        assertEquals(17f, leido.typography.sizeSp, 0.01f)
        assertEquals("Lobster", leido.typography.family)
        assertEquals(400, leido.typography.weight)
    }

    @Test
    fun contornoSeGuardaYSeReleeDelDisco() {
        AppearanceStore.setContorno(context, 37)
        val leido = esperarPersistencia { it.outlineIntensity == 37 }
        assertEquals(37, leido.outlineIntensity)
        assertEquals(0.37f, AppearanceStore.factorContorno(), 0.001f)
    }

    @Test
    fun grosorSeGuardaYSeReleeDelDisco() {
        AppearanceStore.setGrosor(context, 7)
        val leido = esperarPersistencia { it.outlineThickness == 7 }
        assertEquals(7, leido.outlineThickness)
        assertEquals(7, AppearanceStore.grosorContorno())
    }

    @Test
    fun contornoCeroOcultaElTrazoYElGrosorGlobalEsUniforme() {
        AppearanceStore.setContorno(context, 0)
        assertFalse(OutlineIntensity.visible())
        assertEquals(0, OutlineIntensity.color(0xFF22D3EE.toInt()) ushr 24)
        assertEquals(0f, OutlineIntensity.ancho(2f), 0.0001f)

        AppearanceStore.setContorno(context, 100)
        assertTrue(OutlineIntensity.visible())
        assertEquals(255, OutlineIntensity.color(0xFF22D3EE.toInt()) ushr 24)

        AppearanceStore.setGrosor(context, 1)
        assertEquals(1f, OutlineIntensity.ancho(2f), 0.0001f)
        // Todos los elementos comparten exactamente el mismo grosor global.
        assertEquals(1f, OutlineIntensity.ancho(1.5f), 0.0001f)

        AppearanceStore.setGrosor(context, 10)
        assertEquals(10f, OutlineIntensity.ancho(2f), 0.0001f)

        // 0 desactiva el trazo por completo, sin líneas residuales.
        AppearanceStore.setGrosor(context, 0)
        assertEquals(0f, OutlineIntensity.ancho(2f), 0.0001f)
        AppearanceStore.setGrosor(context, 2)
    }

    @Test
    fun aplicarTipografiaAlcanzaTambienElLaboratorio() {
        var dentroLab = 0f
        var fueraLab = 0f
        instrumentation.runOnMainSync {
            AppearanceStore.setTamano(context, 18f)
            val raiz = LinearLayout(context)
            val dentro = TextView(context).apply {
                text = "EDITOR 512"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                tag = UiText.LAB
            }
            val fuera = TextView(context).apply {
                text = "MENÚ GLOBAL"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            }
            raiz.addView(dentro)
            raiz.addView(fuera)
            AppearanceStore.aplicar(raiz)
            dentroLab = dentro.textSize
            fueraLab = fuera.textSize
        }
        val densidad = context.resources.displayMetrics.scaledDensity
        // 18 sp es 1,5× la base funcional de 12 sp: ambas vistas escalan.
        assertEquals(13.5f * densidad, dentroLab, 0.6f)
        assertEquals(13.5f * densidad, fueraLab, 0.6f)
    }

    @Test
    fun marcarLaRaizComoLabYaNoExcluyeElSubarbol() {
        var tamanoHijo = 0f
        instrumentation.runOnMainSync {
            AppearanceStore.setTamano(context, 20f)
            val raiz = LinearLayout(context)
            raiz.tag = UiText.LAB
            val hijo = TextView(context)
            hijo.text = "CENTRAR IMAGEN"
            hijo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            raiz.addView(hijo)
            AppearanceStore.aplicar(raiz)
            tamanoHijo = hijo.textSize
        }
        val densidad = context.resources.displayMetrics.scaledDensity
        // La marca histórica ya no excluye: 11 × (20/12) ≈ 18,33 sp.
        assertEquals(18.33f, tamanoHijo / densidad, 0.6f)
    }

    @Test
    fun escalarConservaLaJerarquiaYTambienEscalaElLaboratorio() {
        val densidad = context.resources.displayMetrics.scaledDensity
        AppearanceStore.setTamano(context, 18f)
        val raiz = LinearLayout(context)
        val normal = TextView(context)
        normal.text = "Texto normal"
        normal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        val lab = TextView(context)
        lab.text = "Laboratorio"
        lab.tag = UiText.LAB
        lab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        raiz.addView(normal)
        raiz.addView(lab)
        AppearanceStore.escalar(raiz)
        // 18 sp es 1,5× el tamaño funcional de 12 sp.
        assertEquals(15f, normal.textSize / densidad, 0.35f)
        assertEquals(15f, lab.textSize / densidad, 0.35f)
    }

    @Test
    fun funcionesYDescripcionesTienenTamanoUniformeEIndependiente() {
        val densidad = context.resources.displayMetrics.scaledDensity
        AppearanceStore.setTamano(context, 12f)
        AppearanceStore.setFunciones(context, 18f)
        AppearanceStore.setDescripciones(context, 8f)
        val raiz = LinearLayout(context)
        fun vista(etiqueta: String, texto: String, baseSp: Float) = TextView(context).apply {
            text = texto
            tag = etiqueta
            setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp)
            raiz.addView(this)
        }
        val f1 = vista(UiText.FUNCION, "FUNCIÓN 1", 12f)
        val f2 = vista(UiText.FUNCION, "FUNCIÓN 2", 20f)
        val d1 = vista(UiText.DESCRIPCION, "DESCRIPCIÓN 1", 9f)
        val d2 = vista(UiText.DESCRIPCION, "DESCRIPCIÓN 2", 15f)
        val normal = TextView(context).apply {
            text = "OTRO TEXTO"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            raiz.addView(this)
        }
        AppearanceStore.escalar(raiz)
        // Todas las funciones comparten 18 sp aunque nacieran con bases distintas.
        assertEquals(18f, f1.textSize / densidad, 0.3f)
        assertEquals(18f, f2.textSize / densidad, 0.3f)
        // Todas las descripciones comparten 8 sp.
        assertEquals(8f, d1.textSize / densidad, 0.3f)
        assertEquals(8f, d2.textSize / densidad, 0.3f)
        // El texto normal conserva su jerarquía (10 sp) a escala 1.0.
        assertEquals(10f, normal.textSize / densidad, 0.3f)

        // La escala global multiplica ambos grupos sin mezclarlos.
        AppearanceStore.setTamano(context, 18f)
        AppearanceStore.escalar(raiz)
        assertEquals(27f, f1.textSize / densidad, 0.5f)
        assertEquals(12f, d1.textSize / densidad, 0.4f)
        assertEquals(15f, normal.textSize / densidad, 0.4f)
    }

    @Test
    fun funcionesYDescripcionesPersistenEnDataStore() {
        AppearanceStore.setTipografia(
            context,
            AppTypography(sizeSp = 14f, functionsSp = 16f, descriptionsSp = 9f)
        )
        val leido = esperarPersistencia {
            it.typography.functionsSp == 16f && it.typography.descriptionsSp == 9f
        }
        assertEquals(16f, leido.typography.functionsSp, 0.01f)
        assertEquals(9f, leido.typography.descriptionsSp, 0.01f)
        assertEquals(16f, AppearanceStore.leerPersistido(context).typography.functionsSp, 0.01f)
    }

    @Test
    fun elTamanoSeAcotaAlRangoSeguro() {
        AppearanceStore.setTamano(context, 500f)
        assertEquals(AppearanceStore.TAMANO_MAX, AppearanceStore.tamanoSp(), 0.01f)
        AppearanceStore.setTamano(context, -5f)
        assertEquals(AppearanceStore.TAMANO_MIN, AppearanceStore.tamanoSp(), 0.01f)
    }

    private fun esperarPersistencia(
        condicion: (AppearanceState) -> Boolean
    ): AppearanceState {
        val limite = System.currentTimeMillis() + 8_000
        var ultimo = AppearanceStore.leerPersistido(context)
        while (!condicion(ultimo) && System.currentTimeMillis() < limite) {
            Thread.sleep(80)
            ultimo = AppearanceStore.leerPersistido(context)
        }
        assertTrue("La configuración no llegó a DataStore", condicion(ultimo))
        return ultimo
    }
    @Test
    fun elTemaCompletoSeCopiaADataStore() {
        ThemeManager.setMode(context, ThemeManager.MODE_AMOLED)
        ThemeManager.setBackgroundStyle(context, 3)
        ThemeManager.setCornerPercent(context, 42)
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_MIUIX)
        AppearanceStore.guardarTema(context)

        val esperado = ThemeManager.amoled()
        val limite = System.currentTimeMillis() + 8_000
        var datos = AppearanceStore.temaPersistido(context)
        while (datos["bg"] != esperado.bg && System.currentTimeMillis() < limite) {
            Thread.sleep(80)
            datos = AppearanceStore.temaPersistido(context)
        }
        assertEquals(ThemeManager.MODE_AMOLED, datos["modo"])
        assertEquals(esperado.bg, datos["bg"])
        assertEquals(esperado.card, datos["card"])
        assertEquals(esperado.stroke, datos["stroke"])
        assertEquals(esperado.accent, datos["accent"])
        assertEquals(esperado.green, datos["verde"])
        assertEquals(3, datos["fondo"])
        assertEquals(42, datos["esquinas"])
        assertEquals(ThemeManager.STYLE_MIUIX, datos["estilo"])
        // También sobrevive a una nueva lectura desde disco sin estado previo.
        assertEquals(ThemeManager.MODE_AMOLED,
            AppearanceStore.leerPersistido(context).themeMode)
    }
}
