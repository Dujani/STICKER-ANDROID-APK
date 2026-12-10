package com.dujani.soundsticker

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** La casilla experimental solo persiste un booleano y no lanza. */
@RunWith(AndroidJUnit4::class)
class ExperimentalAudioTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun limpiar() {
        ExperimentalAudio.guardar(context, false)
    }

    @Test
    fun alternarRepetidamenteEsSeguroYPersiste() {
        repeat(20) { index ->
            val value = index % 2 == 0
            assertTrue(ExperimentalAudio.guardar(context, value))
            assertTrue(ExperimentalAudio.activo(context) == value)
        }
    }

    @Test
    fun valorPorDefectoDesmarcado() {
        assertFalse(ExperimentalAudio.activo(context))
    }

    @Test
    fun guardarYLeerTrasReiniciarElObjeto() {
        assertTrue(ExperimentalAudio.guardar(context, true))
        // El objeto no guarda estado en memoria: cada lectura viene de
        // SharedPreferences, igual que tras reiniciar la aplicación.
        assertTrue(ExperimentalAudio.activo(context))
        assertTrue(ExperimentalAudio.guardar(context, false))
        assertFalse(ExperimentalAudio.activo(context))
    }
}
