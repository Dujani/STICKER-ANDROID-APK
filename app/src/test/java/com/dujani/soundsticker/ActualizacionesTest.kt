package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
