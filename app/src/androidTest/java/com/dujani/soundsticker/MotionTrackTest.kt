package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Seguimiento manual por fotogramas clave: interpolación y edición. */
@RunWith(AndroidJUnit4::class)
class MotionTrackTest {

    @Test
    fun sinClavesDevuelveCentro() {
        val track = MotionTrack()
        assertTrue(track.isEmpty)
        assertEquals(0.5f, track.cropAt(5_000).centerX, 0.0001f)
        assertEquals(1f, track.cropAt(5_000).zoom, 0.0001f)
    }

    @Test
    fun interpolaLinealmenteEntreClaves() {
        val track = MotionTrack()
        track.put(0, CropSettings(0f, 0.5f, 1f))
        track.put(1_000, CropSettings(1f, 0.5f, 2f))
        val middle = track.cropAt(500)
        assertEquals(0.5f, middle.centerX, 0.01f)
        assertEquals(1.5f, middle.zoom, 0.01f)
        // Antes y después se mantiene la clave extrema.
        assertEquals(0f, track.cropAt(-100).centerX, 0.0001f)
        assertEquals(1f, track.cropAt(9_000).centerX, 0.0001f)
    }

    @Test
    fun insertarActualizaLaMismaClave() {
        val track = MotionTrack()
        track.put(1_000, CropSettings(0.2f, 0.5f, 1f))
        track.put(1_000, CropSettings(0.8f, 0.5f, 2f))
        assertEquals(1, track.size())
        assertEquals(0.8f, track.keyframes()[0].crop.centerX, 0.0001f)
    }

    @Test
    fun eliminarYLimpiar() {
        val track = MotionTrack()
        track.put(0, CropSettings(0f, 0.5f, 1f))
        track.put(2_000, CropSettings(1f, 0.5f, 1f))
        assertTrue(track.remove(2_000))
        assertFalse(track.remove(9_000))
        assertEquals(1, track.size())
        track.clear()
        assertTrue(track.isEmpty)
    }

    @Test
    fun variosEncuadresSiguenAlSujetoYQuitarDelSegundoActual() {
        // Encuadres guardados en distintos segundos: el recorte se
        // mueve interpolando entre ellos (sigue al sujeto).
        val track = MotionTrack()
        track.put(0, CropSettings(0.25f, 0.5f, 1f))
        track.put(5_000, CropSettings(0.5f, 0.4f, 1.5f))
        track.put(10_000, CropSettings(0.75f, 0.6f, 2f))
        assertEquals(3, track.size())
        val a2s5 = track.cropAt(2_500)
        assertEquals(0.375f, a2s5.centerX, 0.001f)
        assertEquals(0.45f, a2s5.centerY, 0.001f)
        assertEquals(1.25f, a2s5.zoom, 0.001f)
        val a7s5 = track.cropAt(7_500)
        assertEquals(0.625f, a7s5.centerX, 0.001f)
        assertEquals(1.75f, a7s5.zoom, 0.001f)
        // − ENCUADRE en el segundo actual (posición no exacta al ms):
        // quita el encuadre de ese segundo y la interpolación pasa
        // a unir 0 s con 10 s.
        assertTrue(track.tieneClave(5_400))
        assertTrue(track.remove(5_400))
        assertEquals(2, track.size())
        assertEquals(0.5f, track.cropAt(5_000).centerX, 0.001f)
        assertFalse(track.remove(20_000))
    }

    @Test
    fun copiaIndependienteYResumen() {
        val original = MotionTrack()
        original.put(1_500, CropSettings(0.3f, 0.6f, 1.2f))
        val copy = MotionTrack(original)
        copy.put(1_500, CropSettings(0.9f, 0.1f, 2f))
        assertEquals(0.3f, original.cropAt(1_500).centerX, 0.0001f)
        assertTrue(original.summary().contains("1 clave"))
    }
}
