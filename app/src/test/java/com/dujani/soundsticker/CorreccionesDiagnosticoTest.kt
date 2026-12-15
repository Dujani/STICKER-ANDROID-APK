package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Correcciones 2.65.76: exportados protegidos no son falso [ALTO],
 * historial reconciliado, comandos, endpoint sin secretos y temas
 * infinitos con fondos negros e intensidad/grosor reales.
 */
class CorreccionesDiagnosticoTest {

    private fun evento(codigo: String, apartado: String = "componentes") =
        EventoDiagnostico(
            id = "id-$codigo", codigo = codigo, apartadoId = apartado,
            tipo = TipoHallazgo.SOSPECHA, gravedad = GravedadDiagnostico.ALTO,
            problema = "Problema $codigo", descripcion = "Descripción",
            causaProbable = "Hipótesis", consecuencias = "Consecuencias",
            componente = "componente", fechaMs = 1_000_000L,
            recomendacion = "Recomendación", evidencia = "evidencia"
        )

    @Test
    fun exportadosProtegidosPorSistemaNoSonInesperados() {
        val detalle = listOf(
            MotorDiagnostico.ComponenteExportado(
                "actividad:MainActivity", null
            ),
            MotorDiagnostico.ComponenteExportado(
                "receptor:BootReceiver", null
            ),
            MotorDiagnostico.ComponenteExportado(
                "proveedor:StickerPackProvider",
                "com.whatsapp.sticker.READ"
            ),
            MotorDiagnostico.ComponenteExportado(
                "servicio:SystemJobService",
                "android.permission.BIND_JOB_SERVICE"
            ),
            MotorDiagnostico.ComponenteExportado(
                "receptor:ProfileInstallReceiver",
                "android.permission.DUMP"
            )
        )
        assertTrue(MotorDiagnostico.exportadosInesperados(detalle).isEmpty())
        val conIntruso = detalle + MotorDiagnostico.ComponenteExportado(
            "actividad:Intrusa", null
        )
        assertEquals(
            listOf("actividad:Intrusa"),
            MotorDiagnostico.exportadosInesperados(conIntruso)
                .map { it.clave }
        )
    }

    @Test
    fun historialSeResuelveCuandoElApartadoDaCorrecto() {
        val abierto = evento("COMPONENTE_EXPORTADO_INESPERADO")
        val resultados = listOf(
            ResultadoApartado(
                "componentes", EstadoApartado.CORRECTO, "ok", "ev"
            )
        )
        val reconciliado = LogicaHistorialDiagnostico.reconciliar(
            listOf(abierto), resultados, emptyList()
        )
        assertEquals("RESUELTO", reconciliado.single().estadoEvento)
        // Si reaparece, se informa de nuevo aunque la evidencia coincida.
        val reaparecido = abierto.copy(estadoEvento = "ABIERTO")
        val paraInformar = LogicaHistorialDiagnostico.eventosParaInformar(
            reconciliado, listOf(reaparecido)
        )
        assertEquals(1, paraInformar.size)
    }

    @Test
    fun mencionesShizukuQuedanHistoricas() {
        val prueba = DiagnosticoStore.Prueba(
            clave = "shizuku", nombre = "Shizuku", estado = "ADVERTENCIA",
            detalle = "no disponible", evidencia = "", hora = "",
            solucion = ""
        )
        val reconciliada = DiagnosticoStore.reconciliar(
            listOf(prueba), emptyList()
        ).single()
        assertTrue(reconciliada.estado.startsWith("HISTÓRICO"))
        val socket = prueba.copy(
            clave = "socket", nombre = "Socket conectado"
        )
        val conCorrecto = DiagnosticoStore.reconciliar(
            listOf(socket),
            listOf(
                ResultadoApartado(
                    "baileys", EstadoApartado.CORRECTO, "ok", "ev"
                )
            )
        ).single()
        assertTrue(conCorrecto.estado.contains("RESUELTO"))
    }

    @Test
    fun comandosReconocidos() {
        assertEquals("/estado", TelegramBot.comandoDe("/estado"))
        assertEquals(
            "/diagnostico", TelegramBot.comandoDe("/diagnostico@MiBot ya")
        )
        assertEquals(null, TelegramBot.comandoDe("hola"))
        assertEquals(null, TelegramBot.comandoDe("/borrar"))
    }

    @Test
    fun endpointServicioSinSecretos() {
        assertTrue(
            ServicioInformes.esEndpointValido(
                "https://soundsticker-informes.ejemplo.workers.dev/informe"
            )
        )
        assertFalse(
            ServicioInformes.esEndpointValido(
                "http://soundsticker-informes.ejemplo.workers.dev/informe"
            )
        )
        assertFalse(ServicioInformes.esEndpointValido(""))
    }

    @Test
    fun temasInfinitosConNegrosYContornoReal() {
        val ajustes = ThemeLabSettings()
        val combinaciones = (1L..400L).map { semilla ->
            InfiniteThemeLab.generate(semilla * 7919L, ajustes, null)
        }
        // Prácticamente infinitos: acentos casi todos distintos.
        assertTrue(
            combinaciones.map { it.accent }.toSet().size > 350
        )
        // Familia de fondos negros presente de verdad.
        val negros = combinaciones.count {
            val r = (it.bg shr 16) and 0xFF
            val g = (it.bg shr 8) and 0xFF
            val b = it.bg and 0xFF
            r < 12 && g < 12 && b < 12
        }
        assertTrue("fondos negros: $negros", negros > 40)
        assertTrue(combinaciones.any { it.bg == 0xFF000000.toInt() })
        // Intensidad 0-100 y grosor 1-10, no el antiguo 0-10 invisible.
        assertTrue(combinaciones.all { it.outlineIntensity in 20..100 })
        assertTrue(combinaciones.all { it.outlineThickness in 1..10 })
    }
}
