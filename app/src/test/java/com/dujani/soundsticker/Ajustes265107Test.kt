package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Test

class Ajustes265107Test {

    @Test
    fun iconoWearOsSustituyeElNombreEnLaVistaPrevia() {
        // Comprobado en el teléfono: «HOLA SOY TU RELOJ» con icono
        // Reloj Wear OS se vio como «Wear OS» en Dispositivos
        // vinculados; la vista previa debe decir el nombre real.
        val identidad = IdentidadWhatsApp(
            id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = "HOLA SOY TU RELOJ", sistema = "", version = "",
            icono = "WEAR_OS"
        )
        assertEquals("Wear OS", WhatsAppIdentidad.vistaPrevia(identidad))
    }

    @Test
    fun iconoComputadoraConservaElNombrePersonalizado() {
        val identidad = IdentidadWhatsApp(
            id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = "HOLA SOY TU RELOJ", sistema = "", version = "",
            icono = "DESKTOP"
        )
        assertEquals(
            "HOLA SOY TU RELOJ", WhatsAppIdentidad.vistaPrevia(identidad)
        )
    }
}
