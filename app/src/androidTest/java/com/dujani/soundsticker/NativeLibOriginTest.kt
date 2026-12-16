package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Verifica que el cargador dinámico resuelva librerías hermanas de nativeLibraryDir
 * mediante `$ORIGIN`, requisito para Node.js/FFmpeg con dependencias propias.
 */
@RunWith(AndroidJUnit4::class)
class NativeLibOriginTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun resuelveDependenciaHermanaConOrigin() {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        val probe = File(dir, "libprober.so")
        assertTrue("falta libprober.so", probe.isFile)
        assertTrue("falta libdep.so", File(dir, "libdep.so").isFile)

        val process = ProcessBuilder(probe.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        assertEquals(0, process.waitFor())
        assertEquals("ORIGIN_OK dep=42", output)
    }
}
