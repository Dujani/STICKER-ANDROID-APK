package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ajustes 2.65.82: la cola de informes sale troceada dentro de los
 * límites del servicio (antes 18 informes = hasta 36 mensajes en una
 * petición y el servicio respondía HTTP 400), formato exacto del
 * último envío y nombre de documento válido.
 */
class Ajustes26582Test {

    @Test
    fun colaDe18InformesSeTroceaDentroDeLimites() {
        val mensajes = (1..36).map { "mensaje $it " + "x".repeat(200) }
        val esHtml = mensajes.indices.map { it % 2 == 0 }
        val claves = (1..18).map { "clave-$it" }
        val peticiones = ServicioInformes.prepararPeticiones(
            mensajes, esHtml, claves
        )
        assertTrue(peticiones.size > 1)
        peticiones.forEach { peticion ->
            assertTrue(peticion.mensajes.size <= 12)
            assertTrue(peticion.mensajes.all { it.length <= 4096 })
            assertTrue(peticion.claves.size <= 50)
            assertTrue(peticion.claves.all { it.length <= 128 })
            assertEquals(peticion.mensajes.size, peticion.esHtml.size)
        }
        assertEquals(36, peticiones.sumOf { it.mensajes.size })
    }

    @Test
    fun mensajeLargoSeTroceaSinSuperar4096() {
        val peticiones = ServicioInformes.prepararPeticiones(
            listOf("y".repeat(10_000)), listOf(false), listOf("k")
        )
        assertTrue(
            peticiones.flatMap { it.mensajes }.all { it.length <= 4096 }
        )
        assertEquals(
            10_000,
            peticiones.sumOf { p -> p.mensajes.sumOf { it.length } }
        )
    }

    @Test
    fun nombreDocumentoSiempreValido() {
        assertEquals(
            "informe.txt",
            ServicioInformes.nombreDocumentoValido("")
        )
        assertTrue(
            ServicioInformes.nombreDocumentoValido("log 2026/12.txt")
                .matches(Regex("^[A-Za-z0-9._-]{1,80}\\.txt$"))
        )
    }

    @Test
    fun formatoExactoUltimoEnvio() {
        val texto = TelegramBot.textoUltimoEnvio(0, 1_700_000_000_000L)
        assertTrue(texto.startsWith("ENVIADO · INFORMES: "))
        assertTrue(texto.endsWith(" · CONFIGURACIÓN: ENVIADO"))
        assertTrue(!texto.contains("AL BOT"))
        assertTrue(!texto.contains("0 INFORME"))
    }
}
