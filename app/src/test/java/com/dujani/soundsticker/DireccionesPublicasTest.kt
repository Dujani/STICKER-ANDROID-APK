package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** Anti DNS-rebinding: solo direcciones realmente públicas pasan. */
class DireccionesPublicasTest {

    private fun ip(texto: String): InetAddress =
        InetAddress.getByName(texto)

    @Test
    fun publicasPasan() {
        assertTrue(DireccionesPublicas.esPublica(ip("8.8.8.8")))
        assertTrue(DireccionesPublicas.esPublica(ip("140.82.121.4")))
        assertTrue(DireccionesPublicas.esPublica(ip("2606:4700:4700::1111")))
    }

    @Test
    fun privadasYReservadasSeBloquean() {
        for (texto in listOf(
            "127.0.0.1", "10.0.0.5", "172.16.0.1", "172.31.255.255",
            "192.168.1.1", "169.254.1.1", "100.64.0.1", "100.127.0.1",
            "0.0.0.0", "192.0.2.1", "198.51.100.1", "203.0.113.1",
            "198.18.0.1", "240.0.0.1", "255.255.255.255",
            "::1", "fe80::1", "fd00::1", "ff02::1", "2001:db8::1",
            "64:ff9b::a00:1", "2002:0a00:0001::1"
        )) {
            assertFalse(texto, DireccionesPublicas.esPublica(ip(texto)))
        }
    }
}
