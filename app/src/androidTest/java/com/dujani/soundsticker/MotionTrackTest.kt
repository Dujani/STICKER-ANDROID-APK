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
    fun copiaIndependienteYResumen() {
        val original = MotionTrack()
        original.put(1_500, CropSettings(0.3f, 0.6f, 1.2f))
        val copy = MotionTrack(original)
        copy.put(1_500, CropSettings(0.9f, 0.1f, 2f))
        assertEquals(0.3f, original.cropAt(1_500).centerX, 0.0001f)
        assertTrue(original.summary().contains("1 clave"))
    }
}
