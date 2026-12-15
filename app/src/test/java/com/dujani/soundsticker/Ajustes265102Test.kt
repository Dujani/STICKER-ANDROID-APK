package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.65.102: PERSONALIZAR ICONO con los presets y todos los iconos
 * que WhatsApp admite (enum DeviceProps.PlatformType completo),
 * aplicado de verdad al vincular en QR y en código. Sistema y
 * versión con texto se aplican tal cual; vacíos no se envía nada,
 * sin valor aleatorio ni predeterminado inventado. El nombre
 * personalizado se anuncia tal cual sin navegador antepuesto,
 * salvo icono de navegador elegido, donde WhatsApp antepone su
 * nombre y el texto lo dice exacto.
 */
class Ajustes265102Test {

    private fun identidad(
        nombre: String,
        sistema: String,
        version: String = "",
        icono: String = ""
    ) = IdentidadWhatsApp(
        id = "perfil-propio", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
        nombre = nombre, sistema = sistema, version = version,
        icono = icono
    )

    @Test
    fun catalogoCompletoDeIconos() {
        // Enum completo 0..24 de DeviceProps.PlatformType.
        assertEquals(25, WhatsAppIdentidad.ICONOS.size)
        assertEquals(
            setOf(
                "UNKNOWN", "CHROME", "FIREFOX", "IE", "OPERA",
                "SAFARI", "EDGE", "DESKTOP", "IPAD",
                "ANDROID_TABLET", "OHANA", "ALOHA", "CATALINA",
                "TCL_TV", "IOS_PHONE", "IOS_CATALYST",
                "ANDROID_PHONE", "ANDROID_AMBIGUOUS", "WEAR_OS",
                "AR_WRIST", "AR_DEVICE", "UWP", "VR", "CLOUD_API",
                "SMARTGLASSES"
            ),
            WhatsAppIdentidad.ICONOS.map { it.first }.toSet()
        )
        assertEquals("VR", WhatsAppIdentidad.iconoValido("vr"))
        assertEquals("", WhatsAppIdentidad.iconoValido("inventado"))
    }

    @Test
    fun iconoElegidoViajaEnLaTupla() {
        // Icono de dispositivo: etiqueta tal cual, sin navegador.
        val prueba = identidad("Prueba", "1", icono = "IPAD")
        assertEquals(
            listOf("Prueba (1)", "IPAD", ""),
            WhatsAppIdentidad.tuplaAnunciada(prueba)
        )
        assertEquals(
            "Prueba (1)",
            WhatsAppIdentidad.identidadAnunciada(prueba)
        )
        // Icono de navegador: WhatsApp antepone su nombre, exacto.
        val chrome = identidad("Prueba", "1", icono = "CHROME")
        assertEquals(
            listOf("Prueba (1)", "Chrome", ""),
            WhatsAppIdentidad.tuplaAnunciada(chrome)
        )
        assertEquals(
            "Google Chrome (Prueba (1))",
            WhatsAppIdentidad.identidadAnunciada(chrome)
        )
        // Automático: como antes, computadora y etiqueta sola.
        assertEquals(
            listOf("Prueba (1)", "Desktop", ""),
            WhatsAppIdentidad.tuplaAnunciada(identidad("Prueba", "1"))
        )
    }

    @Test
    fun sistemaYVersionVaciosNoSeInventan() {
        val sinNada = identidad("Prueba", "", version = "")
        val normalizada =
            WhatsAppIdentidad.normalizar(sinNada).getOrThrow()
        assertEquals("", normalizada.sistema)
        assertEquals("", normalizada.version)
        assertEquals(
            listOf("Prueba", "Desktop", ""),
            WhatsAppIdentidad.tuplaAnunciada(sinNada)
        )
        assertEquals(
            "Prueba",
            WhatsAppIdentidad.identidadAnunciada(sinNada)
        )
        // Con texto se aplican tal cual.
        val conTexto = identidad(
            "Prueba", "Mi sistema", version = "verificado",
            icono = "VR"
        )
        assertEquals(
            listOf("Prueba (Mi sistema)", "VR", "verificado"),
            WhatsAppIdentidad.tuplaAnunciada(conTexto)
        )
        // Navegador conocido sin sistema: solo su nombre.
        assertEquals(
            "Google Chrome",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Chrome", "")
            )
        )
    }

    @Test
    fun iconoPersisteConUsarYHacerPredeterminada() {
        val propia = identidad("Prueba", "1", icono = "SMARTGLASSES")
        val estado = EstadoIdentidades(
            perfiles = IdentidadWhatsApp.presets() + propia,
            seleccionada = IdentidadWhatsApp.ID_POR_DEFECTO
        )
        val nuevo = WhatsAppIdentidad.aplicarPredeterminada(
            estado, propia.id
        )!!
        assertEquals(propia.id, nuevo.seleccionada)
        assertTrue(nuevo.actual.predeterminada)
        assertEquals("SMARTGLASSES", nuevo.actual.icono)
        assertEquals(
            listOf("Prueba (1)", "SMARTGLASSES", ""),
            WhatsAppIdentidad.tuplaAnunciada(nuevo.actual)
        )
        // El icono viaja en perfil.json (verificado en Node).
    }
}
