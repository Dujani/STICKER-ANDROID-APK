package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.65.98: GENERAR CÓDIGO se activa con el número válido (el modo
 * OFFLINE de la app ya no lo bloquea en la interfaz) y la identidad
 * personalizada se anuncia tal como se escribió, sin Ubuntu/Linux;
 * HACER PREDETERMINADA la deja también elegida.
 */
class Ajustes26598Test {

    private val mexico = WhatsAppPaises.Pais("MX", "México", "52", "")
    private val espana = WhatsAppPaises.Pais("ES", "España", "34", "")

    @Test
    fun generarCodigoSeActivaConNumeroValido() {
        // Local completo con el país elegido (número sintético).
        assertTrue(codigoHabilitado("5512345678", mexico))
        assertTrue(codigoHabilitado("612345678", espana))
        // Internacional completo escrito a mano.
        assertTrue(codigoHabilitado("+5215512345678", mexico))
        // Incompleto o vacío: sigue inactivo.
        assertFalse(codigoHabilitado("", mexico))
        assertFalse(codigoHabilitado("55", mexico))
        assertFalse(codigoHabilitado("+52", mexico))
    }

    private fun identidad(
        nombre: String,
        sistema: String,
        tipo: String = IdentidadWhatsApp.TIPO_UBUNTU,
        id: String = "perfil-propio"
    ) = IdentidadWhatsApp(
        id = id, tipo = tipo, nombre = nombre,
        sistema = sistema, version = "1.0"
    )

    @Test
    fun nombrePersonalizadoSeAnunciaTalCualSinUbuntu() {
        // El caso de la captura: «Sistema (Oficial)».
        val oficial = identidad("Sistema", "Oficial")
        assertEquals(
            "Chrome (Sistema (Oficial))",
            WhatsAppIdentidad.identidadAnunciada(oficial)
        )
        assertEquals(
            listOf("Sistema (Oficial)", "Chrome", "1.0"),
            WhatsAppIdentidad.tuplaAnunciada(oficial)
        )
        assertEquals("Personalizada", oficial.tipoVisible)
        // Solo nombre personalizado, sistema genérico sin tocar.
        assertEquals(
            "Chrome (Mi nombre)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Mi nombre", "Ubuntu")
            )
        )
        // Aplicación conocida + sistema personalizado: tal cual.
        assertEquals(
            "Firefox (Oficial)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Firefox", "Oficial")
            )
        )
        // Preset de fábrica: se sigue presentando como su sistema.
        assertEquals(
            "Ubuntu / Linux",
            IdentidadWhatsApp.POR_DEFECTO.tipoVisible
        )
        assertEquals(
            "Chrome (Ubuntu)",
            WhatsAppIdentidad.identidadAnunciada(
                IdentidadWhatsApp.POR_DEFECTO
            )
        )
    }

    @Test
    fun hacerPredeterminadaTambienDejaElegida() {
        val propia = identidad("Sistema", "Oficial")
        val estado = EstadoIdentidades(
            perfiles = IdentidadWhatsApp.presets() + propia,
            seleccionada = IdentidadWhatsApp.ID_POR_DEFECTO
        )
        val nuevo = WhatsAppIdentidad.aplicarPredeterminada(
            estado, propia.id
        )!!
        assertEquals(propia.id, nuevo.seleccionada)
        assertEquals(propia.id, nuevo.actual.id)
        assertEquals(1, nuevo.perfiles.count { it.predeterminada })
        assertTrue(nuevo.actual.predeterminada)
        // La anunciada tras USAR/HACER PREDETERMINADA es la propia.
        assertEquals(
            "Chrome (Sistema (Oficial))",
            WhatsAppIdentidad.identidadAnunciada(nuevo.actual)
        )
    }
}
