package com.dujani.soundsticker

import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recuperación automática tras 403, texto largo justificado y
 * mayúsculas también en Información (WhatsApp y descripción).
 */
class RecuperacionColaTest {

    @Test
    fun colaNoSeAbandonaTrasElMaximoDeIntentos() {
        val informe = ColaInformes.InformeEncolado(
            clave = "a|403",
            gravedad = GravedadDiagnostico.ALTO,
            resumen = "resumen",
            informeComprensible = "comprensible",
            registroTecnico = "tecnico",
            creadoMs = 1_000,
            intentos = ColaInformes.MAX_INTENTOS + 3,
            proximoIntentoMs = 5_000,
            estado = ColaInformes.EstadoInforme.FALLIDO,
            ultimoError = "El bot ya no está en ese grupo (403)"
        )
        val listos = ColaInformes.listosParaEnviar(listOf(informe), 10_000)
        assertEquals(1, listos.size)
        assertTrue(listos.first().ultimoError.contains("403"))
    }

    @Test
    fun textoLargoSiempreJustificadoYCortoConservaAlineacion() {
        val largo = "Descripción larga del apartado que ocupa varias " +
            "líneas en la interfaz y debe verse justificada siempre."
        assertEquals(
            TextAlign.Justify,
            alineacionTexto(largo, TextAlign.Center)
        )
        assertEquals(
            TextAlign.Center,
            alineacionTexto("TÍTULO", TextAlign.Center)
        )
    }

    @Test
    fun whatsappYDescripcionEnMayusculas() {
        assertEquals(
            "WHATSAPP BUSINESS · INSTALADA, HABILITADA Y RESPONDE.",
            MayusculasUi.aplicar(
                "WhatsApp Business · Instalada, habilitada y responde."
            ).toString()
        )
    }
}
