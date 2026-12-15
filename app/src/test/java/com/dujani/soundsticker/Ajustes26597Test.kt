package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 2.65.97: vinculación con código sin 400. El registro conserva la
 * identidad personalizada (sistema libre entre paréntesis); la
 * validación companion_hello usa la combinación canónica aceptada
 * en el motor Node (verificado con material sintético).
 */
class Ajustes26597Test {

    @Test
    fun registroConservaSistemaPersonalizado() {
        fun identidad(nombre: String, sistema: String, tipo: String) =
            IdentidadWhatsApp(
                id = "", tipo = tipo, nombre = nombre,
                sistema = sistema, version = "9.9.9"
            )
        // Nombre y sistema personalizados: la etiqueta completa tal
        // como se escribió, dentro del paréntesis libre.
        assertEquals(
            "Chrome (Mi app (Mi equipo))",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Mi app", "Mi equipo", IdentidadWhatsApp.TIPO_UBUNTU)
            )
        )
        assertEquals(
            "Firefox (Mi equipo)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Firefox", "Mi equipo", IdentidadWhatsApp.TIPO_WINDOWS)
            )
        )
        assertEquals(
            "Android (Mi teléfono)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Android", "Mi teléfono", IdentidadWhatsApp.TIPO_ANDROID)
            )
        )
    }
}
