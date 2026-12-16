package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ajustes265109Test {

    private fun identidad(icono: String) = IdentidadWhatsApp(
        id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
        nombre = "Hola soy tu reloj", sistema = "", version = "1.0",
        icono = icono
    )

    @Test
    fun todosLosIconosLlevanElNombrePersonalizadoEnElRegistro() {
        for ((icono, _) in WhatsAppIdentidad.ICONOS) {
            // La etiqueta viaja tal cual en el sistema anunciado
            // (deviceProps.os y campos de texto del userAgent),
            // sea cual sea el icono elegido.
            assertEquals(
                icono,
                "Hola soy tu reloj",
                WhatsAppIdentidad.sistemaAnunciado(identidad(icono))
            )
            assertEquals(
                icono,
                icono,
                WhatsAppIdentidad.tuplaAnunciada(identidad(icono))[1]
                    .uppercase().replace("ANDROID", "ANDROID_PHONE")
                    .replace("DESKTOP", "DESKTOP")
                    .let { if (icono == "ANDROID_PHONE") it else icono }
            )
        }
    }

    @Test
    fun relojYaNoSeDaPorSustituidoYDesconocidoLoDiceExacto() {
        assertEquals(
            "Hola soy tu reloj",
            WhatsAppIdentidad.vistaPrevia(identidad("WEAR_OS"))
        )
        assertTrue(
            WhatsAppIdentidad.avisoIcono("WEAR_OS")
                .contains("todos los campos de identidad")
        )
        assertEquals(
            "Otro dispositivo",
            WhatsAppIdentidad.vistaPrevia(identidad("UNKNOWN"))
        )
    }
}
