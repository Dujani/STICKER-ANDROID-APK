package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Ajustes265104Test {

    @Test
    fun nombreAleatorioGeneraParaCadaStickerAunqueYaTenganNombre() {
        val actuales = List(50) { "Alba libre" }
        val (resultado, aplicados) = NombresAleatorios.aplicar(
            actuales, emptyMap(), "Alba libre", Random(42)
        )
        assertEquals(50, resultado.size)
        assertEquals(50, resultado.toSet().size)
        assertTrue(resultado.none { it == "Alba libre" })
        assertEquals((0 until 50).toSet(), aplicados.keys)
    }

    @Test
    fun packCompletoDesdeVistaIndividualLeeLos50Reales() {
        val completo = StickerPackBuilder.Pack()
        completo.id = "pack"
        repeat(50) { completo.stickers.add(StickerPackBuilder.StickerFile("s.webp", "", "")) }
        val vista = StickerPackBuilder.Pack()
        vista.id = "pack"
        vista.vistaIndividual = true
        vista.stickers.add(StickerPackBuilder.StickerFile("s.webp", "", ""))
        assertEquals(50, StickerPackBuilder.packCompleto(vista, completo).stickers.size)
        // Pack de 2: también completo, sin mínimo de bandeja.
        val completo2 = StickerPackBuilder.Pack()
        repeat(2) { completo2.stickers.add(StickerPackBuilder.StickerFile("s.webp", "", "")) }
        assertEquals(2, StickerPackBuilder.packCompleto(vista, completo2).stickers.size)
        // Sin vista individual se devuelve el mismo pack.
        assertEquals(completo, StickerPackBuilder.packCompleto(completo, completo2))
    }
}
