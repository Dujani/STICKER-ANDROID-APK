package com.dujani.soundsticker

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Historial universal: cada herramienta puede deshacerse y rehacerse. */
@RunWith(AndroidJUnit4::class)
class EditHistoryTest {

    private fun state(
        cropX: Float = 0.5f,
        frameCropX: Float = 0.5f,
        duration: Int = 5,
        keyTime: Long = -1,
        modeVideo: Boolean = true
    ): EditHistory.State {
        val track = MotionTrack()
        if (keyTime >= 0) track.put(keyTime, CropSettings(cropX, 0.5f, 1.4f))
        val crops = HashMap<Long, CropSettings>()
        crops[1_000L] = CropSettings(frameCropX, 0.5f, 1f)
        return EditHistory.State(
            Uri.parse("content://video/1"), 10_000, 1_000, 6_000,
            CropSettings(cropX, 0.5f, 1f), track, crops, listOf(1_000L, 2_000L),
            listOf(duration), duration, modeVideo,
            0, 1_000L, listOf(0), false
        )
    }

    @Test
    fun deshacerYRehacerRestauranElEstadoExacto() {
        val history = EditHistory()
        assertFalse(history.canUndo())
        assertFalse(history.canRedo())

        val before = state(cropX = 0.2f)
        history.record(before)
        assertTrue(history.canUndo())
        assertFalse(history.canRedo())

        val current = state(cropX = 0.9f, frameCropX = 0.1f, duration = 20)
        val undone = history.undo(current)
        assertNotNull(undone)
        assertEquals(0.2f, undone!!.videoCrop.centerX, 0.0001f)
        assertTrue(history.canRedo())

        val redone = history.redo(before)
        assertNotNull(redone)
        assertEquals(0.9f, redone!!.videoCrop.centerX, 0.0001f)
        assertEquals(0.1f, redone.frameCrops[1_000L]!!.centerX, 0.0001f)
        assertEquals(listOf(20), redone.motionDurations)
    }

    @Test
    fun instantaneasIgualesNoDuplicanEntradas() {
        val history = EditHistory()
        val one = state()
        history.record(one)
        history.record(state())
        assertEquals(1, history.undoSize())
    }

    @Test
    fun cubreSeguimientoFotogramasYDuraciones() {
        val history = EditHistory()
        val before = state(keyTime = -1, duration = 5)
        val after = state(keyTime = 3_000, duration = 10)
        assertFalse(before.sameAs(after))
        history.record(before)
        val restored = history.undo(after)
        assertTrue(restored!!.videoTrack.isEmpty)
        assertEquals(listOf(5), restored.motionDurations)
    }

    @Test
    fun limiteDescartaLoMasAntiguo() {
        val history = EditHistory(3)
        repeat(6) { index ->
            history.record(state(cropX = index / 10f))
        }
        assertEquals(3, history.undoSize())
        assertEquals(0.5f, history.undo(state())!!.videoCrop.centerX, 0.0001f)
        assertEquals(0.4f, history.undo(state())!!.videoCrop.centerX, 0.0001f)
        assertEquals(0.3f, history.undo(state())!!.videoCrop.centerX, 0.0001f)
        assertFalse(history.canUndo())
    }

    @Test
    fun sinEntradasDeshacerDevuelveNulo() {
        val history = EditHistory()
        assertNull(history.undo(state()))
        history.record(state())
        assertNotNull(history.undo(state()))
        assertFalse(history.canUndo())
    }

    @Test
    fun rehacerSeLimpiaConNuevaEdicion() {
        val history = EditHistory()
        history.record(state(cropX = 0.2f))
        history.undo(state(cropX = 0.8f))
        assertTrue(history.canRedo())
        history.record(state(cropX = 0.4f))
        assertFalse(history.canRedo())
    }
}
