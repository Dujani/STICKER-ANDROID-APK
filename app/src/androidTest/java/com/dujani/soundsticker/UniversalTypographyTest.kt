package com.dujani.soundsticker

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tipografía universal: cada familia del catálogo se resuelve por el único
 * proveedor y el ámbito Compose publica la familia elegida en MaterialTheme y
 * en LocalTextStyle, que es lo que heredan todos los `Text`.
 */
@RunWith(AndroidJUnit4::class)
class UniversalTypographyTest {

    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var previa = AppTypography()

    @Before
    fun guardar() {
        previa = AppearanceStore.tipografia()
    }

    @After
    fun restaurar() {
        AppearanceStore.setTipografia(context, previa)
    }

    @Test
    fun todasLasFamiliasDelCatalogoSeResuelvenSinExcepcion() {
        val familias = AppearanceStore.Catalogo.cargar(context) +
            AppearanceStore.Catalogo.sistema()
        assertTrue("El catálogo debe superar 1000 familias", familias.size > 1000)
        for (info in familias) {
            val familia = familiaTipografica(
                context,
                AppTypography(family = info.family, weight = 400, italic = false)
            )
            assertNotNull("La familia ${info.family} no se pudo resolver", familia)
        }
        // Las familias del sistema se mapean a su equivalente real.
        assertEquals(
            FontFamily.Serif,
            familiaTipografica(context, AppTypography(family = "serif"))
        )
        assertEquals(
            FontFamily.Monospace,
            familiaTipografica(context, AppTypography(family = "monospace"))
        )
        assertEquals(
            FontFamily.Cursive,
            familiaTipografica(context, AppTypography(family = "cursive"))
        )
    }

    @Test
    fun elProveedorPublicaLaFamiliaEnTodoMaterialYLocalTextStyle() {
        var body: FontFamily? = null
        var title: FontFamily? = null
        var label: FontFamily? = null
        var local: FontFamily? = null
        var anchoMaterial: Float? = null
        var anchoLocal: Float? = null
        rule.setContent {
            AppTypographyScope {
                body = MaterialTheme.typography.bodyMedium.fontFamily
                title = MaterialTheme.typography.titleLarge.fontFamily
                label = MaterialTheme.typography.labelLarge.fontFamily
                local = LocalTextStyle.current.fontFamily
                anchoMaterial = MaterialTheme.typography.bodyMedium
                    .textGeometricTransform?.scaleX
                anchoLocal = LocalTextStyle.current
                    .textGeometricTransform?.scaleX
                Text("PRUEBA DE TIPOGRAFÍA")
            }
        }
        rule.runOnIdle {
            AppearanceStore.setTipografia(
                context,
                previa.copy(family = "serif", weight = 400, italic = false)
            )
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(FontFamily.Serif, body)
            assertEquals(FontFamily.Serif, title)
            assertEquals(FontFamily.Serif, label)
            assertEquals(FontFamily.Serif, local)
        }

        rule.runOnIdle {
            AppearanceStore.setTipografia(
                context,
                previa.copy(family = "monospace", weight = 400, italic = false)
            )
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(FontFamily.Monospace, body)
            assertEquals(FontFamily.Monospace, local)
        }

        // La variante condensada se publica también en Material y en el estilo
        // local, que es lo que hereda cada `Text` sin configuración propia.
        rule.runOnIdle {
            AppearanceStore.setTipografia(
                context,
                previa.copy(widthStyle = 1)
            )
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(0.88f, anchoMaterial!!, 0.0001f)
            assertEquals(0.88f, anchoLocal!!, 0.0001f)
        }
        rule.runOnIdle {
            AppearanceStore.setTipografia(context, previa.copy(widthStyle = 0))
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(1f, anchoMaterial!!, 0.0001f)
            assertEquals(1f, anchoLocal!!, 0.0001f)
        }
    }
}
