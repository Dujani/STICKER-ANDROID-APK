package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Fase 3: lógica ejecutable en JVM con material sintético etiquetado. */
class Fase3Test {

    private fun u24(v: Int) = byteArrayOf(
        (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte()
    )

    private fun chunk(id: String, cuerpo: ByteArray): ByteArray {
        val tam = cuerpo.size
        val cab = id.toByteArray(Charsets.US_ASCII) + byteArrayOf(
            (tam and 0xFF).toByte(), ((tam shr 8) and 0xFF).toByte(),
            ((tam shr 16) and 0xFF).toByte(), ((tam shr 24) and 0xFF).toByte()
        )
        return cab + cuerpo + if (tam % 2 == 1) byteArrayOf(0) else ByteArray(0)
    }

    /** WebP animado sintético 512×512 con duración exacta pedida. */
    fun webpSintetico(duracionMs: Int): ByteArray {
        val vp8x = byteArrayOf(0x02, 0, 0, 0) + u24(511) + u24(511)
        val anim = ByteArray(6)
        val mitad = duracionMs / 2
        fun anmf(dur: Int): ByteArray {
            val cuerpo = u24(0) + u24(0) + u24(511) + u24(511) + u24(dur) +
                byteArrayOf(0) + chunk("VP8 ", ByteArray(10))
            return chunk("ANMF", cuerpo)
        }
        val resto = chunk("VP8X", vp8x) + chunk("ANIM", anim) +
            anmf(mitad) + anmf(duracionMs - mitad)
        val riffTam = 4 + resto.size
        return "RIFF".toByteArray() + byteArrayOf(
            (riffTam and 0xFF).toByte(), ((riffTam shr 8) and 0xFF).toByte(),
            ((riffTam shr 16) and 0xFF).toByte(), ((riffTam shr 24) and 0xFF).toByte()
        ) + "WEBP".toByteArray() + resto
    }

    /** Ogg/Opus sintético con CRC reales y granule exacto. */
    fun oggSintetico(duracionMs: Int): ByteArray {
        fun pagina(granule: Long, cuerpo: ByteArray, secuencia: Int): ByteArray {
            val segmentos = mutableListOf<Int>()
            var resto = cuerpo.size
            while (resto >= 255) { segmentos += 255; resto -= 255 }
            segmentos += resto
            val cab = ByteArray(27 + segmentos.size)
            "OggS".toByteArray().copyInto(cab)
            cab[5] = if (secuencia == 0) 2 else 0
            for (i in 0..7) cab[6 + i] = ((granule shr (8 * i)) and 0xFF).toByte()
            cab[14] = 1
            for (i in 0..3) cab[18 + i] = ((secuencia shr (8 * i)) and 0xFF).toByte()
            cab[26] = segmentos.size.toByte()
            segmentos.forEachIndexed { i, s -> cab[27 + i] = s.toByte() }
            val pagina = cab + cuerpo
            val crc = ValidacionAutonoma.crcOgg(pagina)
            for (i in 0..3) pagina[22 + i] = ((crc shr (8 * i)) and 0xFF).toByte()
            return pagina
        }
        val preSkip = 312
        val cabecera = "OpusHead".toByteArray() + byteArrayOf(1, 1) +
            byteArrayOf((preSkip and 0xFF).toByte(), (preSkip shr 8).toByte()) +
            byteArrayOf(0x80.toByte(), 0xBB.toByte(), 0, 0) + byteArrayOf(0, 0, 0)
        val granule = preSkip + duracionMs.toLong() * 48
        return pagina(0, cabecera, 0) + pagina(granule, ByteArray(20) { 1 }, 1)
    }

    @Test
    fun duracionesExactasValidanYSincronizan() {
        for (segundos in listOf(5, 10, 20, 30)) {
            val r = ValidacionAutonoma.validar(
                "sintetico-$segundos", webpSintetico(segundos * 1000),
                oggSintetico(segundos * 1000), segundos * 1000L,
                intArrayOf(56, 56, 400, 400)
            )
            assertTrue("$segundos s: ${r.motivosRechazo}", r.valido)
            assertEquals(segundos * 1000L, r.duracionWebpMs)
            assertEquals(segundos * 1000L, r.duracionAudioMs)
        }
    }

    @Test
    fun rechazosConMotivo() {
        val corto = ValidacionAutonoma.validar(
            "corto", webpSintetico(4_999), oggSintetico(5_000), 5_000
        )
        assertFalse(corto.valido)
        assertTrue(corto.motivosRechazo.any { it.contains("Duración exacta") })
        val corrupto = oggSintetico(5_000).also { it[it.size - 1] = 9 }
        val r2 = ValidacionAutonoma.validar(
            "crc", webpSintetico(5_000), corrupto, 5_000
        )
        assertFalse(r2.valido)
        val desplazado = ValidacionAutonoma.centradoContenido(
            intArrayOf(0, 0, 100, 100)
        )
        assertEquals(EstadoComprobacion.RECHAZADO, desplazado.estado)
        assertEquals(
            EstadoComprobacion.NO_VERIFICABLE,
            ValidacionAutonoma.centradoContenido(null).estado
        )
    }

    @Test
    fun etapasNoSeInventan() {
        var registro = RegistroEtapas("sticker")
        assertNull(registro.avanzar(EtapaWhatsApp.TRANSMITIDO, "salto"))
        assertNull(registro.avanzar(EtapaWhatsApp.VALIDO, ""))
        registro = registro.avanzar(EtapaWhatsApp.VALIDO, "validación ok")!!
        registro = registro.avanzar(EtapaWhatsApp.TRANSMITIDO, "acuse local")!!
        assertNull(registro.avanzar(EtapaWhatsApp.RECIBIDO, "supuesto"))
        registro = registro.avanzar(
            EtapaWhatsApp.RECIBIDO, "confirmado por destinatario", true
        )!!
        assertNotNull(
            registro.avanzar(
                EtapaWhatsApp.REPRODUCCION_VERIFICADA, "escuchado en destino", true
            )
        )
    }

    @Test
    fun matrizLotesCompletaConGeneradorSintetico() {
        val resultados = MatrizLotes.ejecutar({ caso, _ ->
            webpSintetico(caso.duracionS * 1000) to
                oggSintetico(caso.duracionS * 1000)
        })
        assertEquals(32, resultados.size)
        assertTrue(resultados.all { it.estado == "CORRECTO" })
        val sinGenerador = MatrizLotes.ejecutar(null, "motivo de prueba")
        assertTrue(sinGenerador.all { it.estado == "NO EJECUTADO" })
    }

    @Test
    fun fileGuardAtomicoConCopiaYRechazoHash() {
        val carpeta = Files.createTempDirectory("guard").toFile()
        val destino = File(carpeta, "config.json")
        destino.writeText("original")
        val ok = FileGuard.reemplazarAtomico(destino, "nuevo".toByteArray())
        assertTrue(ok.detalle, ok.ok)
        assertEquals("nuevo", destino.readText())
        assertEquals("original", File(carpeta, "config.json.anterior").readText())
        val rechazo = FileGuard.reemplazarAtomico(
            destino, "otro".toByteArray(), shaEsperado = "00"
        )
        assertFalse(rechazo.ok)
        assertEquals("nuevo", destino.readText())
        assertTrue(FileGuard.esRutaProtegida(File(carpeta, "diagnostico/x.log")))
        assertTrue(FileGuard.esRutaProtegida(File(carpeta, "datos.db")))
    }

    @Test
    fun silencioDetectableEnPcm() {
        assertEquals(0.0, ValidacionAutonoma.nivelPcm(ShortArray(100)), 0.001)
        assertTrue(
            ValidacionAutonoma.nivelPcm(ShortArray(100) { 1000 }) > 0
        )
    }
}
