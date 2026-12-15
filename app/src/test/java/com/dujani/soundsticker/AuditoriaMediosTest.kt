package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Medios M3: nombre de subida seguro. */
class AuditoriaMediosTest {

    @Test
    fun nombreSubidaSinCrLfNiRutas() {
        assertEquals(
            "pack.wastickers",
            PackUploader.nombreSeguro("../../pack.wastickers")
        )
        val limpio = PackUploader.nombreSeguro(
            "malo\r\nContent-Type: x\".wastickers"
        )
        assertFalse(limpio.contains("\r"))
        assertFalse(limpio.contains("\n"))
        assertFalse(limpio.contains("\""))
        assertEquals("pack.wastickers", PackUploader.nombreSeguro(""))
        assertEquals(120, PackUploader.nombreSeguro("x".repeat(200)).length)
    }
}
