package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Equivalencia funcional de MediaTrace tras la migración a Kotlin. */
@RunWith(AndroidJUnit4::class)
class MediaTraceTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var logFile: File
    private var saved: ByteArray? = null

    @Before
    fun snapshot() {
        logFile = File(MediaTrace.path(context))
        saved = if (logFile.isFile) logFile.readBytes() else null
    }

    @After
    fun restore() {
        val original = saved
        if (original == null) logFile.delete() else logFile.writeBytes(original)
    }

    @Test
    fun escribeLineaConOperacionYMensaje() {
        assertTrue(logFile.delete() || !logFile.exists())
        MediaTrace.log(context, "TEST", "mensaje de prueba 123")
        assertTrue(logFile.isFile)
        val text = logFile.readText()
        assertTrue(text, text.contains("[TEST]"))
        assertTrue(text, text.contains("mensaje de prueba 123"))
    }

    @Test
    fun aceptaContextoNuloSinRomper() {
        logFile.delete()
        MediaTrace.log(null, "TEST", "no debe escribirse")
        assertFalse(logFile.exists())
    }

    @Test
    fun generaIdentificadoresUnicosConPrefijo() {
        val first = MediaTrace.newOperation("TX")
        val second = MediaTrace.newOperation("TX")
        assertTrue(first.startsWith("TX-"))
        assertTrue(second.startsWith("TX-"))
        assertFalse(first == second)
    }
}
