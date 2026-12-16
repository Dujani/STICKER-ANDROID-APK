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
 * que la segunda llamada lo reutilice sin red.
 *
 * No hay costura de inyección de red (y no debe haberla en la versión
 * publicada), así que sin red real hacia Google Fonts —como en el CI— la
 * descarga se salta con un supuesto explícito que lleva la causa, en vez
 * de fingir éxito o de fallar como si la app estuviera rota: el estado
 * ERROR (red caída) se distingue del INCOMPATIBLE (400/404, familia
 * inexistente), que sí es un resultado comprobable y se exige.
 * La reutilización de caché se prueba aparte sin red, con una fuente real
 * del sistema como archivo ya descargado.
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
        if (!descarga.ok) {
            // ERROR = red caída o servidor (reintentable): sin red real
            // en este entorno la descarga no es comprobable y se salta
            // con la causa. INCOMPATIBLE para una familia real sí sería
            // un fallo de la app y no se salta.
            val estado = AppearanceStore
                .estadoFuente(context, familia, 400, false).estado
            org.junit.Assume.assumeTrue(
                "Sin red real hacia Google Fonts en este entorno: " +
                    descarga.motivo,
                estado == EstadoFuente.ERROR
            )
        }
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
        val estado = AppearanceStore
            .estadoFuente(context, familia, 400, false).estado
        // Con red, Google Fonts responde 400/404 y el estado debe ser
        // INCOMPATIBLE. Sin red el estado honesto es ERROR y la
        // clasificación no es comprobable aquí: supuesto con la causa,
        // sin fingir un 404 que nunca llegó.
        org.junit.Assume.assumeTrue(
            "Sin red real hacia Google Fonts en este entorno: " +
                espera.motivo,
            estado != EstadoFuente.ERROR
        )
        assertEquals(EstadoFuente.INCOMPATIBLE, estado)
        assertTrue(
            "El motivo debe citar el HTTP de familia inexistente: " +
                espera.motivo,
            espera.motivo.contains("400") || espera.motivo.contains("404")
        )
    }

    @Test
    fun cacheValidaSeReutilizaSinRed() {
        // Archivo ya descargado y cargable (fuente real del sistema):
        // la segunda llamada debe reutilizarlo sin tocar la red. No se
        // finge una descarga; se prueba solo la reutilización.
        val sistema = listOf(
            "Roboto-Regular.ttf", "NotoSans-Regular.ttf", "DroidSans.ttf"
        ).map { File("/system/fonts", it) }
            .firstOrNull { it.isFile && it.length() > 1024 }
        org.junit.Assume.assumeTrue(
            "Sin fuente del sistema conocida para sembrar la caché",
            sistema != null
        )
        val familia = "CachePruebaXYZ"
        val archivo = AppearanceStore.archivoFuente(context, familia, 400, false)
        assertNotNull(archivo)
        try {
            sistema!!.copyTo(archivo!!, overwrite = true)
            val espera = Espera()
            AppearanceStore.descargarFuente(context, familia, 400, false) { ok, motivo ->
                espera.completar(ok, motivo)
            }
            assertTrue("La caché no respondió al instante", espera.await(5))
            assertTrue("La caché no reutilizó el archivo: ${espera.motivo}",
                espera.ok)
            assertTrue(espera.motivo.contains("sin conexión", ignoreCase = true))
            assertEquals(
                EstadoFuente.DESCARGADA,
                AppearanceStore.estadoFuente(context, familia, 400, false).estado
            )
        } finally {
            archivo!!.delete()
        }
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
