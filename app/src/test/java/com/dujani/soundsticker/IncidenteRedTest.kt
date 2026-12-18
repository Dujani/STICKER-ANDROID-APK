package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class IncidenteRedTest {

    @Test
    fun `sin red validada el fallo de conexion es BAJO nunca ALTO`() {
        assertEquals(
            GravedadDiagnostico.BAJO,
            IncidenteRed.gravedadFalloConexion(
                hayRedValidada = false,
                error = UnknownHostException("api.telegram.org")
            )
        )
    }

    @Test
    fun `con red validada DNS o TLS fallando es MEDIO`() {
        assertEquals(
            GravedadDiagnostico.MEDIO,
            IncidenteRed.gravedadFalloConexion(
                hayRedValidada = true,
                error = UnknownHostException("api.github.com")
            )
        )
        assertEquals(
            GravedadDiagnostico.MEDIO,
            IncidenteRed.gravedadFalloConexion(
                hayRedValidada = true,
                error = SSLHandshakeException("certificado")
            )
        )
    }

    @Test
    fun `reconoce textos de corte de red y no otros fallos`() {
        assertTrue(IncidenteRed.esTextoSinRed("Sin red activa ahora"))
        assertTrue(
            IncidenteRed.esTextoSinRed(
                "Unable to resolve host \"api.github.com\""
            )
        )
        assertFalse(
            IncidenteRed.esTextoSinRed("HTTP 500 del servidor")
        )
        assertTrue(IncidenteRed.esFalloDnsOTls(SSLHandshakeException("x")))
        assertFalse(IncidenteRed.esFalloDnsOTls(UnknownHostException("x")))
    }
}
