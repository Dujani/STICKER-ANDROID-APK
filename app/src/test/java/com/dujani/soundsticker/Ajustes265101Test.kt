package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.65.101: campo navegador/agente personalizable en la identidad y
 * REENVIAR ÚLTIMO STICKER con el mismo menú que STICKER CON AUDIO.
 * Navegador conocido se anuncia como tal; personalizado con sistema
 * personalizado se ve tal cual («Mi agente (Mi sistema)») vía
 * platformType DESKTOP, sin Chrome delante, en QR y en código.
 * La bandeja de WhatsApp exige mínimo 3: desde la vista individual
 * de reenvío se añade el pack completo, como al crear.
 */
class Ajustes265101Test {

    private fun identidad(nombre: String, sistema: String) =
        IdentidadWhatsApp(
            id = "perfil-propio", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = nombre, sistema = sistema, version = "1.0"
        )

    @Test
    fun navegadorPersonalizadoSeAnunciaTalCual() {
        val propia = identidad("Mi agente", "Mi sistema")
        assertEquals(
            "Mi agente (Mi sistema)",
            WhatsAppIdentidad.identidadAnunciada(propia)
        )
        assertEquals(
            listOf("Mi agente (Mi sistema)", "Desktop", "1.0"),
            WhatsAppIdentidad.tuplaAnunciada(propia)
        )
        // La etiqueta visible es exactamente lo anunciado.
        assertEquals("Mi agente (Mi sistema)", propia.etiqueta)
        // Navegador conocido: como tal, con sistema personalizado.
        assertEquals(
            "Firefox (Mi sistema)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Firefox", "Mi sistema")
            )
        )
        assertEquals(
            listOf("Mi sistema", "Firefox", "1.0"),
            WhatsAppIdentidad.tuplaAnunciada(
                identidad("Firefox", "Mi sistema")
            )
        )
        // El campo viaja en perfil.json como navegador/nombre/sistema
        // (verificado en el motor Node con material sintético).
    }

    @Test
    fun predeterminadaDejaLaPersonalizadaElegida() {
        val propia = identidad("Mi agente", "Mi sistema")
        val estado = EstadoIdentidades(
            perfiles = IdentidadWhatsApp.presets() + propia,
            seleccionada = IdentidadWhatsApp.ID_POR_DEFECTO
        )
        val nuevo = WhatsAppIdentidad.aplicarPredeterminada(
            estado, propia.id
        )!!
        assertEquals(propia.id, nuevo.seleccionada)
        assertTrue(nuevo.actual.predeterminada)
        assertEquals(
            "Mi agente (Mi sistema)",
            WhatsAppIdentidad.identidadAnunciada(nuevo.actual)
        )
    }

    @Test
    fun bandejaDesdeReenvioUsaElPackCompleto() {
        val vista = StickerPackBuilder.Pack().apply {
            id = "pack-1"
            vistaIndividual = true
            stickers.add(
                StickerPackBuilder.StickerFile("sticker_50.webp", "🎬", "x")
            )
        }
        val completo = StickerPackBuilder.Pack().apply {
            id = "pack-1"
            repeat(50) {
                stickers.add(
                    StickerPackBuilder.StickerFile(
                        "sticker_${it + 1}.webp", "🎬", "x"
                    )
                )
            }
        }
        assertSame(
            completo,
            StickerPackBuilder.packParaBandeja(vista, completo)
        )
        // Sin pack completo válido se conserva la vista: el validador
        // dirá el mínimo real en vez de inventar stickers.
        assertSame(vista, StickerPackBuilder.packParaBandeja(vista, null))
        // El menú de creación (pack completo) no cambia.
        assertSame(
            completo,
            StickerPackBuilder.packParaBandeja(completo, completo)
        )
    }
}
