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
 * Ejecuta el Node.js ARM64 real empaquetado en nativeLibraryDir y valida
 * versión, arquitectura, ICU y salida por stdout dentro del sandbox de la app.
 */
@RunWith(AndroidJUnit4::class)
class NodeRuntimeExecTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private fun runNode(script: String): Pair<Int, String> {
        val node = File(context.applicationInfo.nativeLibraryDir, "libnode.so")
        assertTrue("falta libnode.so", node.isFile)
        val process = ProcessBuilder(node.absolutePath, "-e", script)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        return process.waitFor() to output
    }

    @Test
    fun ejecutaNodeYReportaVersionYArquitectura() {
        val (code, output) = runNode(
            "console.log(['NODE_OK', process.version, process.arch, process.platform].join(' '))"
        )
        assertEquals(output, 0, code)
        assertTrue("salida inesperada: $output", output.startsWith("NODE_OK v"))
        assertTrue("ABI incorrecta: $output", output.contains("arm64 android"))
    }

    @Test
    fun ejecutaIntlConDatosIcu() {
        val (code, output) = runNode(
            "console.log('INTL_OK', new Intl.NumberFormat('es-ES').format(1234567.89))"
        )
        assertEquals(output, 0, code)
        assertEquals("INTL_OK 1.234.567,89", output)
    }

    @Test
    fun ejecutaCryptoYSistemaDeArchivos() {
        val (code, output) = runNode(
            "const c=require('crypto');" +
                "const h=c.createHash('sha256').update('sticker').digest('hex').slice(0,16);" +
                "console.log('CRYPTO_OK', h, process.getuid())"
        )
        assertEquals(output, 0, code)
        assertTrue("salida inesperada: $output", output.startsWith("CRYPTO_OK "))
    }
}
