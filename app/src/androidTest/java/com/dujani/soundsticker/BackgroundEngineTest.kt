package com.dujani.soundsticker

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * Verifica el motor global de fondos y el administrador del segundo plano sin
 * necesitar una cuenta real de WhatsApp.
 *
 * Lo importante: recorre TODOS los efectos del catálogo y dibuja cada uno en
 * un mapa de bits real. Si un efecto lanza una excepción o no pinta nada, la
 * prueba falla.
 */
@RunWith(AndroidJUnit4::class)
class BackgroundEngineTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun ajustes(efecto: String) = BackgroundSettings(
        effect = efecto,
        intensity = 1.3f,
        speed = 1.2f,
        density = 1f,
        size = 1f,
        opacity = 1f,
        direction = BackgroundSettings.DIRECCION_ABAJO,
        depth = 1f
    )

    @Test
    fun catalogoConservaLosSeisClasicos() {
        assertEquals("malla", BackgroundCatalog.desdeLegado(0))
        assertEquals("particulas", BackgroundCatalog.desdeLegado(1))
        assertEquals("matrix", BackgroundCatalog.desdeLegado(2))
        assertEquals("galaxia", BackgroundCatalog.desdeLegado(3))
        assertEquals("nebulosa", BackgroundCatalog.desdeLegado(4))
        assertEquals("circuitos", BackgroundCatalog.desdeLegado(5))
        assertEquals(null, BackgroundCatalog.indiceLegado("navidad"))
    }

    @Test
    fun todosLosEfectosSeDibujanSinErrores() {
        val palette = ThemeManager.load(context)
        val mapa = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val lienzo = Canvas(mapa)
        val renderizador = BackgroundRenderer()
        assertEquals(28, BackgroundCatalog.themes.size)
        for (tema in BackgroundCatalog.themes) {
            mapa.eraseColor(0)
            val ajustesTema = ajustes(tema.id)
            val escena = BackgroundSceneFactory.crear(ajustesTema)
            renderizador.dibujar(
                lienzo, 360f, 720f, 12.5f, ajustesTema, palette, escena, 2.75f
            )
            var pintados = 0
            var x = 0
            while (x < 360) {
                var y = 0
                while (y < 720) {
                    if (mapa.getPixel(x, y) != 0) pintados++
                    y += 24
                }
                x += 24
            }
            assertTrue(
                "El efecto ${tema.id} no dibujó nada",
                pintados > 10
            )
        }
        mapa.recycle()
    }

    @Test
    fun todosLosEfectosCambianEntreFotogramas() {
        val palette = ThemeManager.load(context)
        val antes = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val despues = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val lienzoAntes = Canvas(antes)
        val lienzoDespues = Canvas(despues)
        val renderizador = BackgroundRenderer()
        for (tema in BackgroundCatalog.themes) {
            val configuracion = ajustes(tema.id)
            val escena = BackgroundSceneFactory.crear(configuracion)
            antes.eraseColor(0)
            despues.eraseColor(0)
            renderizador.dibujar(
                lienzoAntes, 360f, 720f, 3.0f, configuracion, palette, escena, 2.75f
            )
            renderizador.dibujar(
                lienzoDespues, 360f, 720f, 4.4f, configuracion, palette, escena, 2.75f
            )
            var cambios = 0
            var x = 0
            while (x < 360) {
                var y = 0
                while (y < 720) {
                    if (antes.getPixel(x, y) != despues.getPixel(x, y)) cambios++
                    y += 8
                }
                x += 8
            }
            assertTrue(
                "El efecto ${tema.id} no cambió entre dos tiempos: parece estático",
                cambios > 2
            )
        }
        antes.recycle()
        despues.recycle()
    }

    @Test
    fun calendarioRespetaFestividadesYHemisferio() {
        val base = BackgroundSettings(autoSeason = true, region = "MX")
        assertEquals("navidad", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 12, 25)))
        assertEquals("ano_nuevo", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2027, 1, 2)))
        assertEquals("dia_muertos", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 11, 2)))
        assertEquals("halloween", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 10, 20)))
        assertEquals("san_valentin", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 2, 14)))
        assertEquals("san_patricio", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 3, 17)))
        assertEquals("independencia_mx", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 9, 15)))
        assertEquals("pascua", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 4, 5)))
        assertEquals("verano", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 7, 1)))
        assertEquals("invierno", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2027, 1, 15)))

        val sur = base.copy(region = "OTRA", hemisphere = BackgroundSettings.HEMISFERIO_SUR)
        assertEquals("invierno", SeasonCalendar.efectoEfectivo(sur, LocalDate.of(2026, 7, 1)))
        assertEquals("verano", SeasonCalendar.efectoEfectivo(sur, LocalDate.of(2027, 1, 10)))
    }

    @Test
    fun rangoPersonalizadoTienePrioridadSoloDentro() {
        val base = BackgroundSettings(
            autoSeason = true,
            region = "MX",
            customStart = "12-20",
            customEnd = "01-10",
            effect = "matrix"
        )
        assertEquals("matrix", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 12, 25)))
        assertEquals("matrix", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2027, 1, 3)))
        // Fuera del rango personalizado vuelve al calendario.
        assertEquals("verano", SeasonCalendar.efectoEfectivo(base, LocalDate.of(2026, 7, 1)))
    }

    @Test
    fun desactivarAutomaticoTambienVuelveAlEfectoManual() {
        val manual = BackgroundSettings(autoSeason = false, effect = "circuitos")
        assertEquals("circuitos", SeasonCalendar.efectoEfectivo(manual, LocalDate.of(2026, 12, 25)))
    }

    @Test
    fun configuracionPersisteEnDataStore() = runBlocking {
        BackgroundStore.preparar(context)
        BackgroundStore.actualizarAhora(context) {
            it.copy(
                effect = "otono",
                intensity = 1.65f,
                speed = 0.8f,
                density = 1.4f,
                size = 1.25f,
                opacity = 0.9f,
                direction = BackgroundSettings.DIRECCION_IZQUIERDA,
                depth = 1.1f,
                colorPrimary = 0xFF22D3EE.toInt(),
                colorSecondary = 0xFFF472B6.toInt(),
                autoSeason = true,
                hemisphere = BackgroundSettings.HEMISFERIO_SUR,
                customStart = "10-01",
                customEnd = "11-15"
            )
        }
        val guardado = BackgroundStore.estado.value
        assertEquals("otono", guardado.effect)
        assertEquals(1.65f, guardado.intensity, 0.001f)
        assertEquals(0.8f, guardado.speed, 0.001f)
        assertEquals(1.4f, guardado.density, 0.001f)
        assertEquals(1.25f, guardado.size, 0.001f)
        assertEquals(0.9f, guardado.opacity, 0.001f)
        assertEquals(BackgroundSettings.DIRECCION_IZQUIERDA, guardado.direction)
        assertEquals(0xFF22D3EE.toInt(), guardado.colorPrimary)
        assertEquals(0xFFF472B6.toInt(), guardado.colorSecondary)
        assertTrue(guardado.autoSeason)
        assertEquals(BackgroundSettings.HEMISFERIO_SUR, guardado.hemisphere)

        // Se restaura un valor razonable para no alterar la app tras la prueba.
        BackgroundStore.actualizarAhora(context) {
            it.copy(
                effect = BackgroundCatalog.PREDETERMINADO,
                intensity = 1f,
                speed = 1f,
                density = 1f,
                size = 1f,
                opacity = 1f,
                direction = BackgroundSettings.DIRECCION_ABAJO,
                depth = 1f,
                colorPrimary = 0,
                colorSecondary = 0,
                autoSeason = false
            )
        }
    }

    @Test
    fun segundoPlanoSinSesionQuedaDetenidoYPublicaEstadoReal() {
        org.junit.Assume.assumeFalse(
            "Requiere que no haya una sesión vinculada",
            WhatsAppFondo.vinculado(context)
        )
        // Sin archivo previo: inspeccionar debe publicar el estado real
        // para la CLI también sin sesión (antes nadie lo escribía y el
        // archivo simplemente no existía).
        val archivo = File(WhatsAppFondo.almacen(context), "segundo_plano.txt")
        archivo.delete()
        val inspeccion = WhatsAppFondoManager.inspeccionar(context)
        assertEquals(EstadoSegundoPlano.DETENIDO, inspeccion.estado)
        assertEquals("DESVINCULADA", inspeccion.sesion)
        assertTrue(inspeccion.actualizado > 0L)
        assertTrue("Debe existir el archivo de estado para la CLI", archivo.isFile)
        val texto = archivo.readText()
        assertTrue(texto, texto.contains("estado=DETENIDO"))
        assertTrue(texto, texto.contains("sesion=DESVINCULADA"))
    }
}
