package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tanda B: diagnóstico manual que encola solo lo nuevo/peor, centrado
 * desde píxeles y etapas que no avanzan sin evidencia.
 */
class TandaBTest {

    private fun evento(
        codigo: String,
        gravedad: GravedadDiagnostico = GravedadDiagnostico.MEDIO,
        evidencia: String = "ev"
    ) = EventoDiagnostico(
        id = codigo, codigo = codigo, apartadoId = "red",
        tipo = TipoHallazgo.ERROR_OPERATIVO, gravedad = gravedad,
        problema = "p $codigo", descripcion = "d", causaProbable = "c",
        consecuencias = "x", componente = "comp", fechaMs = 0L,
        recomendacion = "r", evidencia = evidencia
    )

    @Test
    fun eventosParaInformar_soloNuevosOPeores() {
        val previos = listOf(evento("A"), evento("B"))
        val nuevos = listOf(
            evento("A"), // igual: no se repite
            evento("B", GravedadDiagnostico.CRITICO), // empeora
            evento("C") // nuevo
        )
        val informar = LogicaHistorialDiagnostico.eventosParaInformar(
            previos, nuevos
        )
        assertEquals(listOf("B", "C"), informar.map { it.codigo })
        assertTrue(
            LogicaHistorialDiagnostico.eventosParaInformar(previos, previos)
                .isEmpty()
        )
    }

    @Test
    fun cajaContenido_desdePixeles() {
        val ancho = 512; val alto = 512
        val pixeles = IntArray(ancho * alto)
        // Contenido opaco centrado 100..411 en ambos ejes.
        for (y in 100..411 step 1) {
            for (x in 100..411 step 1) {
                pixeles[y * ancho + x] = 0xFF112233.toInt()
            }
        }
        val caja = ValidacionAutonoma.cajaContenidoDesdePixeles(
            pixeles, ancho, alto
        )!!
        assertEquals(100, caja[0]); assertEquals(100, caja[1])
        assertTrue(caja[2] in 310..313 && caja[3] in 310..313)
        assertEquals(
            EstadoComprobacion.CORRECTO,
            ValidacionAutonoma.centradoContenido(caja).estado
        )
        // Todo transparente: sin caja, no se afirma centrado.
        assertNull(
            ValidacionAutonoma.cajaContenidoDesdePixeles(
                IntArray(ancho * alto), ancho, alto
            )
        )
        // Contenido pegado a una esquina: rechazado.
        val esquina = IntArray(ancho * alto)
        for (y in 0..99) for (x in 0..99) {
            esquina[y * ancho + x] = 0xFF000000.toInt()
        }
        val cajaEsquina = ValidacionAutonoma.cajaContenidoDesdePixeles(
            esquina, ancho, alto
        )
        assertEquals(
            EstadoComprobacion.RECHAZADO,
            ValidacionAutonoma.centradoContenido(cajaEsquina).estado
        )
    }

    @Test
    fun etapas_noAvanzanSinEvidenciaNiConfirmacion() {
        val generado = RegistroEtapas("s.webp")
        assertNull(generado.avanzar(EtapaWhatsApp.VALIDO, ""))
        assertNull(
            generado.avanzar(EtapaWhatsApp.TRANSMITIDO, "salto")
        )
        val valido = generado.avanzar(EtapaWhatsApp.VALIDO, "validó")!!
        val transmitido = valido.avanzar(
            EtapaWhatsApp.TRANSMITIDO, "messageId 1"
        )!!
        // RECIBIDO exige confirmación externa real.
        assertNull(transmitido.avanzar(EtapaWhatsApp.RECIBIDO, "recibo"))
        val recibido = transmitido.avanzar(
            EtapaWhatsApp.RECIBIDO, "recibo", confirmacionExterna = true
        )!!
        assertEquals(EtapaWhatsApp.RECIBIDO, recibido.etapa)
    }
}
