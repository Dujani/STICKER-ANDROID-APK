package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Progreso real compartido: monotónico, ponderado y validado al 100 %. */
@RunWith(AndroidJUnit4::class)
class StickerProgressTest {

    @Before
    fun limpiar() {
        StickerProgress.reiniciarTodo()
    }

    @Test
    fun iniciaEnCeroYNoRetrocede() {
        val id = StickerProgress.iniciar("Prueba")
        StickerProgress.reportar(id, 40, "Etapa 1")
        StickerProgress.reportar(id, 15, "Etapa antigua")
        val actual = StickerProgress.actual
        assertNotNull(actual)
        assertEquals(40, actual!!.porcentaje)
        assertTrue(actual.corriendo)
    }

    @Test
    fun etapaPonderadaSumaBaseYPeso() {
        val id = StickerProgress.iniciar("Prueba")
        StickerProgress.etapa(id, 50, 40, 0.5f, "Mitad")
        assertEquals(70, StickerProgress.actual!!.porcentaje)
    }

    @Test
    fun noLlegaACienSinValidacion() {
        val id = StickerProgress.iniciar("Prueba")
        StickerProgress.completar(id, "Casi", false)
        val actual = StickerProgress.actual!!
        assertEquals(99, actual.porcentaje)
        assertFalse(actual.completado)
        assertTrue(actual.etapa.contains("validación pendiente"))
    }

    @Test
    fun soloLlegaACienValidado() {
        val id = StickerProgress.iniciar("Prueba")
        StickerProgress.completar(id, "Listo", true)
        val actual = StickerProgress.actual!!
        assertEquals(100, actual.porcentaje)
        assertTrue(actual.completado)
        assertFalse(actual.corriendo)
    }

    @Test
    fun errorConservaPorcentajeRealYNoMiente() {
        val id = StickerProgress.iniciar("Prueba")
        StickerProgress.reportar(id, 63, "Codificando")
        StickerProgress.fallar(id, "fallo real")
        val actual = StickerProgress.actual!!
        assertEquals(63, actual.porcentaje)
        assertEquals("fallo real", actual.error)
        assertFalse(actual.completado)
        // Un reporte posterior no puede convertir el error en éxito.
        StickerProgress.reportar(id, 99, "intento tardío")
        assertEquals(63, StickerProgress.actual!!.porcentaje)
    }

    @Test
    fun nuevaOperacionReiniciaSoloElla() {
        val first = StickerProgress.iniciar("Primera")
        StickerProgress.reportar(first, 80, "Avanzando")
        val second = StickerProgress.iniciar("Segunda")
        assertEquals("Solo la nueva operación reinicia la barra",
            0, StickerProgress.actual!!.porcentaje)
        StickerProgress.reportar(first, 90, "Primera sigue")
        assertEquals("Un trabajo anterior no debe mover la barra",
            0, StickerProgress.actual!!.porcentaje)
        StickerProgress.reportar(second, 5, "Segunda avanza")
        assertEquals(5, StickerProgress.actual!!.porcentaje)
        assertEquals("Segunda", StickerProgress.actual!!.nombre)
    }

    @Test
    fun trabajoAnteriorNoPublicaEnLaBarraVisible() {
        val first = StickerProgress.iniciar("Primera")
        StickerProgress.reportar(first, 70, "Avanzando")
        val second = StickerProgress.iniciar("Segunda")
        var visible: ProgresoSticker? = null
        StickerProgress.observar { visible = it }
        StickerProgress.reportar(first, 95, "Primera termina")
        assertEquals("La barra visible no cambia por un trabajo anterior",
            "Segunda", visible!!.nombre)
        assertEquals(0, visible.porcentaje)
    }
}
