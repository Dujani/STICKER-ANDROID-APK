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
 * Verifica si Android 16 permite ejecutar un ELF empaquetado como librería nativa
 * (`jniLibs/arm64-v8a/lib*.so`), única ubicación ejecutable para apps con targetSdk 36.
 */
@RunWith(AndroidJUnit4::class)
class NativeLibExecTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun ejecutaElfDesdeNativeLibraryDir() {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        assertTrue("nativeLibraryDir no existe: $dir", dir.isDirectory)
        val probe = File(dir, "libexecprobe.so")
        assertTrue("falta libexecprobe.so en $dir", probe.isFile)
        assertTrue("sin permiso de ejecución: $probe", probe.canExecute())

        val process = ProcessBuilder(probe.absolutePath, "desde-native-lib")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        val code = process.waitFor()
        assertEquals("EXEC_OK uid=${android.os.Process.myUid()} arg=desde-native-lib", output)
        assertEquals(0, code)
    }
}
