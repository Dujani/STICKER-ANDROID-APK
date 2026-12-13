package com.dujani.soundsticker

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pruebas reales del ZIP de tema: ida y vuelta completa, rechazo de archivos
 * ajenos o corruptos sin tocar el tema actual y reseteo a los valores por
 * defecto. Usa las preferencias reales de la app, con copia y restauración
 * alrededor de cada prueba para no dejar residuos.
 */
@RunWith(AndroidJUnit4::class)
class ThemeArchiveTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs =
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)
    private var saved: Map<String, *> = emptyMap<String, Any?>()
    private var savedStyle: Int = ThemeManager.STYLE_M3
    private var savedMiuix: MiuixSettings = MiuixSettings()

    /**
     * Tema personalizado completo y determinista para las pruebas del ZIP.
     * Sustituye al antiguo generador aleatorio, eliminado de la app.
     */
    private fun temaPersonalizadoDePrueba() {
        ThemeManager.setMode(context, ThemeManager.MODE_CUSTOM)
        ThemeManager.setCustom(context, ThemeManager.KEY_BG, 0xFF101820.toInt())
        ThemeManager.setCustom(context, ThemeManager.KEY_CARD, 0xFF1B2836.toInt())
        ThemeManager.setCustom(context, ThemeManager.KEY_ACCENT, 0xFF33CC99.toInt())
        ThemeManager.setCustom(context, ThemeManager.KEY_TEXT, 0xFFF2F7FA.toInt())
        ThemeManager.setBackgroundStyle(context, ThemeManager.BG_NEBULA)
        ThemeManager.setCardOpacity(context, 181)
        ThemeManager.setGlassBlur(context, 17)
        ThemeManager.setBottomStyle(context, ThemeManager.BOTTOM_MINIMAL)
        ThemeManager.setUiStyle(context, ThemeManager.STYLE_MIUIX)
    }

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
    fun idaYVueltaConservaTodoElTema() {
        temaPersonalizadoDePrueba()
        ThemeManager.setCornerPercent(context, 37)
        val estiloAntes = ThemeManager.getUiStyle(context)
        // `preset_index` es una clave muerta de los presets anteriores y el
        // ZIP no la incluye; se compara el resto del tema.
        val antes = HashMap(prefs.all).filterKeys { it != "preset_index" }

        val salida = ByteArrayOutputStream()
        ThemeArchive.escribir(context, salida)
        val zip = salida.toByteArray()

        val entradas = entradasDe(zip)
        assertTrue("El ZIP debe incluir ${ThemeArchive.ENTRY}", ThemeArchive.ENTRY in entradas)
        assertTrue("El ZIP debe incluir ${ThemeArchive.LEEME}", ThemeArchive.LEEME in entradas)

        prefs.edit().clear().commit()
        assertTrue(prefs.all.isEmpty())

        ThemeArchive.leer(context, ByteArrayInputStream(zip))

        assertEquals(antes, HashMap(prefs.all))
        assertEquals(37, ThemeManager.getCornerPercent(context))
        assertEquals(estiloAntes, ThemeManager.getUiStyle(context))
        assertEquals(
            ThemeManager.getBackgroundStyle(context),
            prefs.getInt("bg_style", -1)
        )
    }

    @Test
    fun guardarYRestaurarPorUriRealDeArchivo() {
        temaPersonalizadoDePrueba()
        ThemeManager.setCornerPercent(context, 63)
        val antes = HashMap(prefs.all).filterKeys { it != "preset_index" }
        val archivo = File(context.cacheDir, "tema-prueba-${System.nanoTime()}.zip")
        val uri = Uri.fromFile(archivo)
        try {
            val guardado = ThemeArchive.guardar(context, uri)
            assertTrue(guardado.mensaje, guardado.ok)
            assertTrue("El ZIP debe existir y no estar vacío", archivo.length() > 0)

            prefs.edit().clear().commit()
            assertTrue(prefs.all.isEmpty())

            val restaurado = ThemeArchive.restaurar(context, uri)
            assertTrue(restaurado.mensaje, restaurado.ok)
            assertEquals(antes, HashMap(prefs.all))
            assertEquals(63, ThemeManager.getCornerPercent(context))
        } finally {
            archivo.delete()
        }
    }

    @Test
    fun resetearVuelveALosValoresPorDefecto() {
        temaPersonalizadoDePrueba()
        assertTrue(prefs.all.isNotEmpty())

        val resultado = ThemeArchive.resetear(context)

        assertTrue(resultado.ok)
        assertTrue("Resetear debe borrar los ajustes de tema", prefs.all.isEmpty())
        assertEquals(ThemeManager.MODE_CUSTOM, ThemeManager.getMode(context))
        assertEquals(ThemeManager.BG_GRID, ThemeManager.getBackgroundStyle(context))
        assertEquals(50, ThemeManager.getCornerPercent(context))
        assertEquals(ThemeManager.STYLE_M3, ThemeManager.getUiStyle(context))
        val paleta = ThemeManager.load(context)
        assertEquals(ThemeManager.COLOR_BG, paleta.bg)
        assertEquals(ThemeManager.COLOR_CARD, paleta.card)
        assertEquals(ThemeManager.COLOR_ACCENT, paleta.accent)
    }

    @Test
    fun unZipAjenoSeRechazaSinTocarElTema() {
        temaPersonalizadoDePrueba()
        val antes = HashMap(prefs.all)
        val zip = zipDe(
            mapOf(
                ThemeArchive.ENTRY to
                    "{\"formato\":\"otra-app\",\"version\":1,\"preferencias\":{}}"
            )
        )

        try {
            ThemeArchive.leer(context, ByteArrayInputStream(zip))
            fail("Un ZIP de otra app no debe aceptarse")
        } catch (esperado: IllegalArgumentException) {
            assertTrue(esperado.message!!.contains("no es un tema"))
        }
        assertEquals(antes, HashMap(prefs.all))
    }

    @Test
    fun unZipSinTemaSeRechazaSinTocarElTema() {
        temaPersonalizadoDePrueba()
        val antes = HashMap(prefs.all)
        val zip = zipDe(mapOf("LEEME.txt" to "sin tema"))

        try {
            ThemeArchive.leer(context, ByteArrayInputStream(zip))
            fail("Un ZIP sin tema.json no debe aceptarse")
        } catch (esperado: IllegalArgumentException) {
            assertTrue(esperado.message!!.contains(ThemeArchive.ENTRY))
        }
        assertEquals(antes, HashMap(prefs.all))
    }

    @Test
    fun unaVersionFuturaSeRechazaSinTocarElTema() {
        temaPersonalizadoDePrueba()
        val antes = HashMap(prefs.all)
        val zip = zipDe(
            mapOf(
                ThemeArchive.ENTRY to
                    "{\"formato\":\"${ThemeArchive.FORMATO}\",\"version\":99," +
                    "\"preferencias\":{\"corner_percent\":12}}"
            )
        )

        try {
            ThemeArchive.leer(context, ByteArrayInputStream(zip))
            fail("Una versión más nueva no debe aceptarse")
        } catch (esperado: IllegalArgumentException) {
            assertTrue(esperado.message!!.contains("más nueva"))
        }
        assertEquals(antes, HashMap(prefs.all))
    }

    @Test
    fun lasClavesDesconocidasNoSeAplican() {
        val zip = zipDe(
            mapOf(
                ThemeArchive.ENTRY to
                    "{\"formato\":\"${ThemeArchive.FORMATO}\",\"version\":1," +
                    "\"preferencias\":{\"ajeno\":1,\"corner_percent\":33}}"
            )
        )

        ThemeArchive.leer(context, ByteArrayInputStream(zip))

        assertFalse(prefs.contains("ajeno"))
        assertEquals(33, ThemeManager.getCornerPercent(context))
    }

    @Test
    fun unTemaSinAjustesCompatiblesSeRechaza() {
        temaPersonalizadoDePrueba()
        val antes = HashMap(prefs.all)
        val zip = zipDe(
            mapOf(
                ThemeArchive.ENTRY to
                    "{\"formato\":\"${ThemeArchive.FORMATO}\",\"version\":1," +
                    "\"preferencias\":{\"ajeno\":1}}"
            )
        )

        try {
            ThemeArchive.leer(context, ByteArrayInputStream(zip))
            fail("Un tema sin ajustes conocidos no debe aplicarse")
        } catch (esperado: IllegalArgumentException) {
            assertTrue(esperado.message!!.contains("compatibles"))
        }
        assertEquals(antes, HashMap(prefs.all))
    }

    private fun zipDe(entradas: Map<String, String>): ByteArray {
        val salida = ByteArrayOutputStream()
        ZipOutputStream(salida).use { zip ->
            for ((nombre, contenido) in entradas) {
                zip.putNextEntry(ZipEntry(nombre))
                zip.write(contenido.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return salida.toByteArray()
    }

    private fun entradasDe(zip: ByteArray): List<String> {
        val nombres = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { entrada ->
            var actual = entrada.nextEntry
            while (actual != null) {
                nombres.add(actual.name)
                actual = entrada.nextEntry
            }
        }
        return nombres
    }
}
