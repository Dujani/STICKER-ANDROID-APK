package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Pruebas reales del optimizador 9.3: codifica un vídeo de prueba y verifica
 * que el WebP resultante respeta el objetivo, es animado y trae métricas.
 */
@RunWith(AndroidJUnit4::class)
class WebpOptimizerTest {

    private lateinit var context: Context
    private lateinit var video: File

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = File(context.cacheDir, "optimizador-original.mp4")
        InstrumentationRegistry.getInstrumentation().context.assets
            .open("prueba.mp4").use { entrada ->
            original.outputStream().use { salida -> entrada.copyTo(salida) }
        }
        video = File(context.cacheDir, "optimizador-prueba.mp4")
        StickerTranscoder.transcode(context, android.net.Uri.fromFile(original),
            video, false, 4_000_000L, null)
    }

    @Test
    fun elObjetivoDe499KbProduceUnWebpValidoConMetricas() {
        val salida = File(context.cacheDir, "optimizado-499.webp")
        val ajustes = WebpOptimizer.Ajustes().apply {
            optimizarExpreso = true
            automatico = true
            objetivoKb = 499
            calidadMinima = 0.80
        }
        val resultado = WebpOptimizer.optimizar(
            context, video, 0, 4_000_000, salida, ajustes, null
        )

        assertTrue("El WebP debe existir", salida.isFile)
        assertTrue("Debe respetar el objetivo", salida.length() <= 510_976)
        assertEquals(0, salida.length() % 2)
        val cabecera = ByteArray(12)
        salida.inputStream().use { it.read(cabecera) }
        assertEquals("RIFF", String(cabecera, 0, 4))
        assertEquals("WEBP", String(cabecera, 8, 4))

        assertNotNull(resultado.informe)
        assertTrue(resultado.intentos.isNotEmpty())
        assertTrue("SSIM debe medirse de verdad", resultado.ssim > 0.5)
        assertTrue(resultado.ssim <= 1.0001)
        assertTrue(resultado.msSsim > 0.5)
        assertTrue(resultado.vmaf in 0.0..100.0)
        assertEquals(508_928, resultado.objetivoBytes) // 499 KiB menos margen EXIF
        assertTrue(resultado.archivo.isFile)

        val informe = resultado.informe!!
        assertEquals("9.3", informe.getString("version"))
        assertTrue(informe.getJSONArray("intentos").length() >= 1)
        val elegido = informe.getJSONObject("elegido")
        assertTrue(elegido.getInt("bytes") <= 508_928)
        assertTrue(elegido.getDouble("ssim") > 0.5)
        assertTrue(WebpOptimizer.ultimoInforme(context) != null)
    }

    @Test
    fun unObjetivoPersonalizadoAjustadoActivaVariosNiveles() {
        val salida = File(context.cacheDir, "optimizado-personalizado.webp")
        val ajustes = WebpOptimizer.Ajustes().apply {
            optimizarExpreso = true
            automatico = false
            objetivoKb = 120
            calidadMinima = 0.60
        }
        val resultado = WebpOptimizer.optimizar(
            context, video, 0, 4_000_000, salida, ajustes, null
        )

        assertTrue(salida.isFile)
        assertTrue("Debe respetar el objetivo personalizado",
            salida.length() <= 122_880)
        assertTrue("Debe comparar varios intentos", resultado.intentos.size >= 2)
        assertEquals("personalizado", resultado.modo)
        val informe = resultado.informe!!
        assertEquals(122_880, informe.getInt("objetivoBytes")) // 120 KiB
        assertTrue(informe.getJSONArray("intentos").length() >= 2)
        assertTrue(resultado.vmaf in 0.0..100.0)
    }

    @Test
    fun crearSinOptimizarNoBajaCalidadNiAvisa() {
        // Flujo normal: búsqueda automática de máxima calidad;
        // con mínimo 0.50 el nivel 1 basta y no hay aviso.
        val salida = File(context.cacheDir, "normal-sin-optimizar.webp")
        val ajustes = WebpOptimizer.Ajustes().apply {
            optimizarExpreso = false
            objetivoKb = 499
            calidadMinima = 0.50
        }
        val resultado = WebpOptimizer.optimizar(
            context, video, 0, 4_000_000, salida, ajustes, null
        )
        assertEquals(1, resultado.nivel)
        assertEquals(512, resultado.escala)
        assertEquals("", resultado.avisoCalidad)
        assertTrue(salida.length() <= 510_976)
    }

    @Test
    fun crearSinOptimizarEntregaMejorCalidadPosibleSinFallar() {
        // Objetivo imposible con SSIM 0.99: la creación no falla;
        // entrega el mejor candidato medido que cabe, con aviso
        // honesto de cifras si quedó bajo el mínimo.
        val salida = File(context.cacheDir, "normal-imposible.webp")
        val ajustes = WebpOptimizer.Ajustes().apply {
            optimizarExpreso = false
            objetivoKb = 100
            calidadMinima = 0.99
        }
        val resultado = WebpOptimizer.optimizar(
            context, video, 0, 4_000_000, salida, ajustes, null
        )
        assertTrue(salida.length() in 1..102_400)
        assertTrue(resultado.ssim > 0.0)
        assertTrue(
            resultado.calidadSuficiente ||
                resultado.avisoCalidad.contains("Mejor calidad posible")
        )
    }
}
