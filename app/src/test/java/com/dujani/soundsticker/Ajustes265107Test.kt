package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Test

class Ajustes265107Test {

    @Test
    fun iconoWearOsSustituyeElNombreEnLaVistaPrevia() {
        // Comprobado en el teléfono: «HOLA SOY TU RELOJ» con icono
        // Reloj Wear OS se vio como «Wear OS» cuando el registro
        // era incoherente (plataforma WEB, device «Desktop»).
        // Desde 2.65.109 viajan todas las variables coherentes y
        // la vista previa muestra la etiqueta, sin confirmar lo
        // que WhatsApp mostrará al vincular.
        val identidad = IdentidadWhatsApp(
            id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = "HOLA SOY TU RELOJ", sistema = "", version = "",
            icono = "WEAR_OS"
        )
        assertEquals(
            "HOLA SOY TU RELOJ", WhatsAppIdentidad.vistaPrevia(identidad)
        )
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
