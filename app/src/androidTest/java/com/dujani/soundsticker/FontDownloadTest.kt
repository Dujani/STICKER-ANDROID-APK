package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Descarga real contra Google Fonts. No usa dobles ni respuestas simuladas:
 * comprueba que el archivo exista, empiece con una firma TrueType/OpenType y
 * que la segunda llamada lo reutilice sin red. Si no hay red, la prueba falla
 * con el motivo real en lugar de declarar éxito.
 */
@RunWith(AndroidJUnit4::class)
class FontDownloadTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun descargaRealVerificaFirmaYReutilizaLaCache() {
        val familia = "ABeeZee"
        val archivo = AppearanceStore.archivoFuente(context, familia, 400, false)
        assertNotNull(archivo)
        archivo!!.delete()

        val descarga = Espera()
        AppearanceStore.descargarFuente(context, familia, 400, false) { ok, motivo ->
            descarga.completar(ok, motivo)
        }
        assertTrue(
            "La descarga real no terminó: ${descarga.motivo}",
            descarga.await(90)
        )
        assertTrue("Google Fonts rechazó la descarga: ${descarga.motivo}", descarga.ok)
        assertTrue("El archivo no existe", archivo.isFile)
        assertTrue("El archivo es demasiado pequeño", archivo.length() > 1024)
        assertEquals(
            "El estado publicado debe ser DESCARGADA",
            EstadoFuente.DESCARGADA,
            AppearanceStore.estadoFuente(context, familia, 400, false).estado
        )
        assertTrue("La firma no es TTF/OTF", firmaValida(archivo))

        val cache = Espera()
        AppearanceStore.descargarFuente(context, familia, 400, false) { ok, motivo ->
            cache.completar(ok, motivo)
        }
        assertTrue("La caché no respondió al instante", cache.await(5))
        assertTrue("La caché no reutilizó el archivo: ${cache.motivo}", cache.ok)
        assertTrue(cache.motivo.contains("sin conexión", ignoreCase = true))
    }

    @Test
    fun familiaInexistenteQuedaIncompatibleYNoCreaArchivo() {
        val familia = "NoExisteSoundStickerXYZ"
        val archivo = AppearanceStore.archivoFuente(context, familia, 400, false)
        assertNotNull(archivo)
        archivo!!.delete()

        val espera = Espera()
        AppearanceStore.descargarFuente(context, familia, 400, false) { ok, motivo ->
            espera.completar(ok, motivo)
        }
        assertTrue("La petición inválida no terminó", espera.await(60))
        assertFalse("No debe declarar éxito una familia inexistente", espera.ok)
        assertFalse("No debe dejar un TTF inválido", archivo.isFile)
        assertEquals(
            EstadoFuente.INCOMPATIBLE,
            AppearanceStore.estadoFuente(context, familia, 400, false).estado
        )
    }

    private fun firmaValida(archivo: File): Boolean {
        val cabecera = ByteArray(4)
        FileInputStream(archivo).use { entrada ->
            if (entrada.read(cabecera) != 4) return false
        }
        val firma = ((cabecera[0].toInt() and 0xFF) shl 24) or
            ((cabecera[1].toInt() and 0xFF) shl 16) or
            ((cabecera[2].toInt() and 0xFF) shl 8) or
            (cabecera[3].toInt() and 0xFF)
        return firma == 0x00010000 || firma == 0x74727565 ||
            firma == 0x4F54544F || firma == 0x74746366
    }

    private class Espera {
        private val latch = CountDownLatch(1)
        @Volatile var ok = false
        @Volatile var motivo = ""

        fun completar(exito: Boolean, razon: String) {
            ok = exito
            motivo = razon
            latch.countDown()
        }

        fun await(segundos: Long): Boolean =
            latch.await(segundos, TimeUnit.SECONDS)
    }
}
