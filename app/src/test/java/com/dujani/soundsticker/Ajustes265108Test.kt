package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ajustes265108Test {

    private fun identidad(icono: String) = IdentidadWhatsApp(
        id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
        nombre = "Mi agente", sistema = "Mi sistema", version = "1.0",
        icono = icono
    )

    @Test
    fun iconosQueConservanElNombreTalCual() {
        for (icono in listOf("DESKTOP", "ANDROID_PHONE", "ANDROID_TABLET")) {
            assertEquals(
                "Mi agente (Mi sistema)",
                WhatsAppIdentidad.vistaPrevia(identidad(icono))
            )
            assertTrue(
                WhatsAppIdentidad.avisoIcono(icono)
                    .contains("se conserva tal cual")
            )
        }
    }

    @Test
    fun iconoNavegadorConservaElNombreEntreParentesis() {
        assertEquals(
            "Google Chrome (Mi agente (Mi sistema))",
            WhatsAppIdentidad.vistaPrevia(identidad("CHROME"))
        )
        assertTrue(
            WhatsAppIdentidad.avisoIcono("CHROME")
                .contains("se conserva entre paréntesis")
        )
    }

    @Test
    fun iconosQueSustituyenElNombreLoDicenExacto() {
        // 2.65.109: Wear OS ya no se da por sustituido; con todas
        // las variables coherentes viaja tu etiqueta y la vista
        // previa la muestra, sin confirmar lo que hará WhatsApp.
        assertEquals(
            "Mi agente (Mi sistema)",
            WhatsAppIdentidad.vistaPrevia(identidad("WEAR_OS"))
        )
        assertEquals(
            "Otro dispositivo",
            WhatsAppIdentidad.vistaPrevia(identidad("UNKNOWN"))
        )
        assertTrue(
            WhatsAppIdentidad.avisoIcono("WEAR_OS")
                .contains("no está confirmado")
        )
        assertTrue(
            WhatsAppIdentidad.avisoIcono("UNKNOWN")
                .contains("sustituye el nombre por «Otro dispositivo»")
        )
    }

    @Test
    fun restoDeIconosViajaSinPrometerLoNoConfirmado() {
        val confirmados = WhatsAppIdentidad.ICONOS_CONSERVAN +
            WhatsAppIdentidad.ICONOS_NAVEGADOR +
            WhatsAppIdentidad.NOMBRES_SUSTITUIDOS.keys
        for ((icono, _) in WhatsAppIdentidad.ICONOS) {
            // Tu etiqueta viaja siempre en el registro (os).
            assertEquals(
                "Mi agente (Mi sistema)",
                WhatsAppIdentidad.sistemaAnunciado(identidad(icono))
            )
            if (icono !in confirmados) {
                assertTrue(
                    icono,
                    WhatsAppIdentidad.avisoIcono(icono)
                        .contains("no está confirmado")
                )
            }
        }
    }
}
