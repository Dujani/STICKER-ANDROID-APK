package com.dujani.soundsticker

import java.io.File
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** B1/B2: captura segura, lecturas con tope y poda de temporales. */
class AuditoriaBTest {

    @Test
    fun runCatchingSeguroCapturaLoNormal() {
        val r = runCatchingSeguro { throw IllegalStateException("x") }
        assertTrue(r.isFailure)
        assertEquals(3, runCatchingSeguro { 3 }.getOrThrow())
    }

    @Test
    fun runCatchingSeguroRelanzaCancelacion() {
        try {
            runCatchingSeguro { throw CancellationException("cancelado") }
            fail("debió relanzar la cancelación")
        } catch (esperada: CancellationException) {
            // correcto: la cancelación nunca se traga
        }
    }

    @Test
    fun esFatalDistingueOomDeErrorNormal() {
        assertTrue(OutOfMemoryError("x").esFatal())
        assertTrue(CancellationException("x").esFatal())
        assertTrue(!IllegalStateException("x").esFatal())
    }

    @Test
    fun lecturaConTopeRechazaExceso() {
        val archivo = File.createTempFile("tope", ".json")
        try {
            archivo.writeText("{\"a\":1}")
            assertEquals("{\"a\":1}", archivo.leerTextoConTope(1024))
            assertNull(archivo.leerTextoConTope(3))
            assertNull(File(archivo.parent, "no-existe-xyz").leerTextoConTope(10))
        } finally {
            archivo.delete()
        }
    }

    @Test
    fun podaRespetaEdadYCuota() {
        val dir = File.createTempFile("poda", "").apply {
            delete(); mkdirs()
        }
        try {
            val ahora = 1_000_000_000L
            val viejo = File(dir, "viejo.bin").apply {
                writeBytes(ByteArray(100)); setLastModified(ahora - 10_000)
            }
            val nuevo = File(dir, "nuevo.bin").apply {
                writeBytes(ByteArray(100)); setLastModified(ahora)
            }
            // Edad máxima 5 s: cae el viejo aunque la cuota sea amplia.
            assertEquals(1, CuotasTemporales.podar(dir, 10_000, 5_000, ahora))
            assertTrue(!viejo.exists() && nuevo.exists())
            // Cuota 50 B: cae también el nuevo (el más viejo restante).
            assertEquals(1, CuotasTemporales.podar(dir, 50, 999_999, ahora))
            assertTrue(!nuevo.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
