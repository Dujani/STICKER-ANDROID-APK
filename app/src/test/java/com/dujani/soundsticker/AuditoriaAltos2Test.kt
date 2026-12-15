package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** Altos A8/A9/A10: lógica pura. */
class AuditoriaAltos2Test {

    @Test
    fun muestraPorLadoMayor() {
        assertEquals(1, MediaImporter.muestraPara(512, 512))
        val muestra = MediaImporter.muestraPara(65536, 1024)
        assertTrue(65536 / muestra <= 2048)
        assertTrue(
            (65536 / muestra).toLong() * (1024 / muestra) <=
                8L * 1024 * 1024
        )
        val muestra4k = MediaImporter.muestraPara(3840, 2160)
        assertTrue(3840 / muestra4k <= 2048)
    }

    @Test
    fun ipv6EspecialesNoPublicas() {
        fun publica(ip: String) =
            DireccionesPublicas.esPublica(InetAddress.getByName(ip))
        assertFalse(publica("::ffff:127.0.0.1"))
        assertFalse(publica("::ffff:192.168.1.1"))
        assertTrue(publica("::ffff:8.8.8.8"))
        assertFalse(publica("100::1"))
        assertFalse(publica("2001:2::1"))
        assertFalse(publica("2001:20::1"))
        assertFalse(publica("3fff::1"))
        assertFalse(publica("5f00::1"))
        assertFalse(publica("fec0::1"))
        assertFalse(publica("64:ff9b:1::1"))
        assertTrue(publica("2606:4700:4700::1111"))
    }

    @Test
    fun nombreAssetSeguroDescartaRutas() {
        assertEquals(
            "actualizacion.apk",
            Actualizaciones.nombreAssetSeguro("../../etc/passwd")
        )
        assertEquals(
            "app-release.apk",
            Actualizaciones.nombreAssetSeguro("../app-release.apk")
        )
        assertEquals(
            "actualizacion.apk",
            Actualizaciones.nombreAssetSeguro("sin-extension")
        )
    }

    @Test
    fun urlDescargaSoloGitHub() {
        assertTrue(
            Actualizaciones.urlDescargaValida(
                "https://github.com/Dujani/STICKER-ANDROID-APK/" +
                    "releases/download/v1/app.apk",
                esRedireccion = false
            )
        )
        assertFalse(
            Actualizaciones.urlDescargaValida(
                "https://github.com/Otro/Repo/releases/download/v1/app.apk",
                esRedireccion = false
            )
        )
        assertFalse(
            Actualizaciones.urlDescargaValida(
                "http://github.com/Dujani/STICKER-ANDROID-APK/" +
                    "releases/download/v1/app.apk",
                esRedireccion = false
            )
        )
        assertTrue(
            Actualizaciones.urlDescargaValida(
                "https://release-assets.githubusercontent.com/x?y=1",
                esRedireccion = true
            )
        )
        assertFalse(
            Actualizaciones.urlDescargaValida(
                "https://evil.example.com/app.apk",
                esRedireccion = true
            )
        )
    }

    @Test
    fun enlaceSiguientePaginacion() {
        val link = "<https://api.github.com/repos/Dujani/" +
            "STICKER-ANDROID-APK/releases?per_page=100&page=2>; " +
            "rel=\"next\", <https://api.github.com/repos/Dujani/" +
            "STICKER-ANDROID-APK/releases?per_page=100&page=5>; " +
            "rel=\"last\""
        assertEquals(
            "https://api.github.com/repos/Dujani/" +
                "STICKER-ANDROID-APK/releases?per_page=100&page=2",
            Actualizaciones.enlaceSiguiente(link)
        )
        assertNull(Actualizaciones.enlaceSiguiente(null))
        assertNull(
            Actualizaciones.enlaceSiguiente(
                "<https://evil.example.com/x>; rel=\"next\""
            )
        )
    }

    @Test
    fun versionSinDesbordamiento() {
        assertNull(
            Actualizaciones.compararVersiones(
                "999999999999.1", "2.65.86"
            )
        )
        assertTrue(
            (Actualizaciones.compararVersiones("2.65.86", "2.65.85")
                ?: 0) > 0
        )
    }
}
