package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lógica pura del centro de diagnóstico: fusión, filtros, paginación. */
class CentroDiagnosticoTest {

    private fun evento(
        codigo: String,
        gravedad: GravedadDiagnostico = GravedadDiagnostico.MEDIO,
        tipo: TipoHallazgo = TipoHallazgo.ANOMALIA,
        apartado: String = "memoria",
        fecha: Long = 1_000_000L
    ) = EventoDiagnostico(
        id = "id-$codigo",
        codigo = codigo,
        apartadoId = apartado,
        tipo = tipo,
        gravedad = gravedad,
        problema = "Problema $codigo",
        descripcion = "Descripción",
        causaProbable = "Hipótesis",
        consecuencias = "Consecuencias",
        componente = "componente",
        fechaMs = fecha,
        recomendacion = "Recomendación",
        evidencia = "evidencia $codigo",
        verificaciones = "verificación"
    )

    @Test
    fun hay24ApartadosNumerados() {
        assertEquals(24, ApartadosDiagnostico.TODOS.size)
        assertEquals((1..24).toList(), ApartadosDiagnostico.TODOS.map { it.numero })
        assertEquals(24, ApartadosDiagnostico.TODOS.map { it.id }.toSet().size)
    }

    @Test
    fun fusionDeduplicaYSumaOcurrencias() {
        val ahora = 2_000_000L
        val fusion = LogicaHistorialDiagnostico.fusionar(
            listOf(evento("A", fecha = 1_000_000L)),
            listOf(evento("A", fecha = 1_500_000L), evento("B")),
            ahora
        )
        assertEquals(2, fusion.size)
        val a = fusion.first { it.codigo == "A" }
        assertEquals(2, a.ocurrencias)
        assertEquals(1_000_000L, a.primeraVezMs)
        assertEquals(1_500_000L, a.ultimaVezMs)
    }

    @Test
    fun retencionSoloDescartaEnviadosOResueltos() {
        val ahora = 200L * 24 * 3600 * 1000
        // Sin enviar: nunca se borra por antigüedad.
        val viejoSinEnviar = evento("VIEJO", fecha = 1_000L)
        val nuevo = evento("NUEVO", fecha = ahora)
        val fusion = LogicaHistorialDiagnostico.fusionar(
            listOf(viejoSinEnviar), listOf(nuevo), ahora
        )
        assertEquals(
            setOf("VIEJO", "NUEVO"), fusion.map { it.codigo }.toSet()
        )
        // Ya enviado y antiguo: la retención sí lo descarta.
        val viejoEnviado = evento("ENVIADO", fecha = 1_000L)
            .copy(enviadoMs = 2_000L)
        val fusion2 = LogicaHistorialDiagnostico.fusionar(
            listOf(viejoEnviado), listOf(nuevo), ahora
        )
        assertEquals(listOf("NUEVO"), fusion2.map { it.codigo })
    }

    @Test
    fun enviadoNoSeReenviaSinEmpeorarYReapareceSiEmpeora() {
        val previo = evento("A", GravedadDiagnostico.MEDIO)
            .copy(enviadoMs = 5_000L)
        // Mismo fallo ya enviado: anti-duplicados, no se informa.
        assertTrue(
            LogicaHistorialDiagnostico.eventosParaInformar(
                listOf(previo), listOf(evento("A", GravedadDiagnostico.MEDIO))
            ).isEmpty()
        )
        // Si empeora, se informa de nuevo y vuelve al historial.
        val peor = evento("A", GravedadDiagnostico.CRITICO)
        assertEquals(
            1,
            LogicaHistorialDiagnostico.eventosParaInformar(
                listOf(previo), listOf(peor)
            ).size
        )
        val fusion = LogicaHistorialDiagnostico.fusionar(
            listOf(previo), listOf(peor), 10_000L
        )
        assertEquals(0L, fusion.single().enviadoMs)
        // Sin empeorar, la marca de enviado se conserva en la fusión.
        val fusionIgual = LogicaHistorialDiagnostico.fusionar(
            listOf(previo),
            listOf(evento("A", GravedadDiagnostico.MEDIO)),
            10_000L
        )
        assertEquals(5_000L, fusionIgual.single().enviadoMs)
    }

    @Test
    fun ordenPorGravedadYFiltros() {
        val eventos = listOf(
            evento("BAJO1", GravedadDiagnostico.BAJO),
            evento("CRIT1", GravedadDiagnostico.CRITICO,
                TipoHallazgo.VULNERABILIDAD_CONFIRMADA, "integridad-app"),
            evento("ALTO1", GravedadDiagnostico.ALTO, TipoHallazgo.SOSPECHA)
        )
        val ordenados = LogicaHistorialDiagnostico.filtrar(eventos)
        assertEquals(listOf("CRIT1", "ALTO1", "BAJO1"), ordenados.map { it.codigo })
        assertEquals(
            listOf("CRIT1"),
            LogicaHistorialDiagnostico.filtrar(
                eventos, tipo = TipoHallazgo.VULNERABILIDAD_CONFIRMADA
            ).map { it.codigo }
        )
        assertEquals(
            listOf("ALTO1"),
            LogicaHistorialDiagnostico.filtrar(eventos, busqueda = "alto1")
                .map { it.codigo }
        )
    }

    @Test
    fun paginacionAcotaPagina() {
        val eventos = (1..25).map { evento("E$it") }
        val pagina = LogicaHistorialDiagnostico.paginar(eventos, 99, 10)
        assertEquals(2, pagina.pagina)
        assertEquals(3, pagina.totalPaginas)
        assertEquals(5, pagina.elementos.size)
        assertEquals(25, pagina.total)
    }

    @Test
    fun dobleRepresentacionYResumenFiel() {
        val e = evento("X", GravedadDiagnostico.ALTO)
        assertTrue(e.resumen().contains("Problema X"))
        assertTrue(e.informeComprensible().contains("Causa probable (hipótesis)"))
        assertTrue(e.informeComprensible().contains("Recomendación"))
        assertTrue(e.registroTecnico().contains("Código: X"))
        assertTrue(e.registroTecnico().contains("Evidencia: evidencia X"))
    }
}
