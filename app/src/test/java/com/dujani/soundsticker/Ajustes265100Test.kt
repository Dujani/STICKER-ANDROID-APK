package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 2.65.100: el nombre personalizado se anuncia solo, tal como se
 * escribió, sin «Chrome» ni ningún nombre delante. La vía real es
 * platformType DESKTOP con la etiqueta en `os` (WhatsApp muestra
 * solo ese texto); ANDROID_PHONE muestra solo el nombre del
 * teléfono. Con código, companion_hello se valida aparte con la
 * combinación canónica y el registro conserva esta tupla.
 */
class Ajustes265100Test {

    private fun identidad(
        nombre: String,
        sistema: String,
        tipo: String = IdentidadWhatsApp.TIPO_UBUNTU
    ) = IdentidadWhatsApp(
        id = "perfil-propio", tipo = tipo, nombre = nombre,
        sistema = sistema, version = "1.0"
    )

    @Test
    fun personalizadaSeAnunciaSoloComoSeEscribio() {
        // El caso de la captura.
        val oficial = identidad("Sistema", "Oficial")
        assertEquals(
            "Sistema (Oficial)",
            WhatsAppIdentidad.identidadAnunciada(oficial)
        )
        assertEquals(
            listOf("Sistema (Oficial)", "Desktop", "1.0"),
            WhatsAppIdentidad.tuplaAnunciada(oficial)
        )
        // Solo nombre, sistema genérico sin tocar.
        assertEquals(
            listOf("Mi nombre", "Desktop", "1.0"),
            WhatsAppIdentidad.tuplaAnunciada(
                identidad("Mi nombre", "Ubuntu")
            )
        )
        assertEquals(
            "Mi nombre",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Mi nombre", "Ubuntu")
            )
        )
        // Desktop elegido a mano: solo el sistema escrito.
        assertEquals(
            "Mi equipo",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Desktop", "Mi equipo")
            )
        )
        // Android: solo el nombre del teléfono.
        assertEquals(
            "Mi teléfono",
            WhatsAppIdentidad.identidadAnunciada(
                identidad(
                    "Android", "Mi teléfono",
                    IdentidadWhatsApp.TIPO_ANDROID
                )
            )
        )
        // Navegador conocido: como siempre, aplicación (sistema).
        assertEquals(
            "Firefox (Mi equipo)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Firefox", "Mi equipo")
            )
        )
        assertEquals(
            "Google Chrome (Ubuntu)",
            WhatsAppIdentidad.identidadAnunciada(
                IdentidadWhatsApp.POR_DEFECTO
            )
        )
    }
}
