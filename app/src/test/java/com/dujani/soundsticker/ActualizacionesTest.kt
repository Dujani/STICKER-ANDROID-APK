package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comparación estricta de versiones (fallas 100 y 138). */
class ActualizacionesTest {

    @Test
    fun comparaVersiones() {
        assertTrue(Actualizaciones.compararVersiones("v2.65.64", "2.65.63")!! > 0)
        assertEquals(0, Actualizaciones.compararVersiones("2.65.64", "v2.65.64"))
        assertTrue(Actualizaciones.compararVersiones("2.65.9", "2.65.10")!! < 0)
    }

    @Test
    fun rechazaVersionesPermisivas() {
        assertNull(Actualizaciones.compararVersiones("2.65.64-beta1", "2.65.63"))
        assertNull(Actualizaciones.compararVersiones("release 64", "2.65.63"))
        assertNull(Actualizaciones.compararVersiones("", "2.65.63"))
    }

    @Test
    fun alAbrirSeCompruebaAunqueHubieraErrorAnterior() {
        val ahora = 1_000_000L
        // Forzada (abrir/volver a primer plano): la espera por error
        // anterior no bloquea la detección.
        assertTrue(
            Actualizaciones.debeComprobar(
                ahora, ahora - 60_000, ahora + 300_000,
                forzar = true, enCurso = false
            )
        )
        // Sin forzar, la espera sí se respeta.
        assertFalse(
            Actualizaciones.debeComprobar(
                ahora, ahora - 60_000, ahora + 300_000,
                forzar = false, enCurso = false
            )
        )
        // Ni duplicar en curso ni repetir al instante (onCreate+onResume).
        assertFalse(
            Actualizaciones.debeComprobar(
                ahora, ahora - 60_000, 0,
                forzar = true, enCurso = true
            )
        )
        assertFalse(
            Actualizaciones.debeComprobar(
                ahora, ahora - 1_000, 0,
                forzar = true, enCurso = false
            )
        )
    }
}
