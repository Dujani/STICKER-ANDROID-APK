package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Etapa 4: motor de WhatsApp (Baileys) sobre el Node.js empaquetado.
 *
 * Estas pruebas usan el motor real y el almacén privado real. No vinculan una
 * cuenta: comprueban el estado sin sesión, la validación del número y que el
 * envío sin sesión falla de forma honesta (código 3, sin mensaje de éxito).
 */
@RunWith(AndroidJUnit4::class)
class WhatsAppCliTest {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec

    @Before
    fun preparar() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
    }

    private class Resultado(val codigo: Int, val salida: String)

    private fun sticker(vararg args: String): Resultado {
        val pb = ProcessBuilder(
            "/system/bin/sh",
            File(spec.home, "bin/sticker.sh").absolutePath,
            *args
        )
        pb.redirectErrorStream(true)
        pb.directory(File(spec.home))
        val env = pb.environment()
        env.clear()
        for (entry in spec.env) {
            val i = entry.indexOf('=')
            if (i > 0) env[entry.substring(0, i)] = entry.substring(i + 1)
        }
        val process = pb.start()
        val salida = process.inputStream.bufferedReader().readText().trim()
        return Resultado(process.waitFor(), salida)
    }

    @Test
    fun elMotorBaileysEstaInstaladoYNodeEjecutaLaAyuda() {
        val motor = File(spec.home, "node/whatsapp.mjs")
        assertTrue("Falta el motor de WhatsApp", motor.isFile && motor.length() > 0)
        assertTrue(
            "Faltan dependencias de Baileys",
            File(spec.home, "node/node_modules/@whiskeysockets/baileys").isDirectory
        )
        val r = sticker("ayuda", "whatsapp")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("sticker whatsapp iniciar"))
        assertTrue(r.salida, r.salida.contains("--codigo <telefono>"))
        assertTrue(r.salida, r.salida.contains("dispositivo secundario"))
    }

    @Test
    fun sinSesionElEstadoLoDeclaraSinInventarVinculacion() {
        assumeFalse(
            "Hay una sesión vinculada en este dispositivo",
            File(spec.home, "whatsapp/auth/creds.json").exists()
        )
        val r = sticker("whatsapp", "estado")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("ESTADO DE WHATSAPP"))
        assertTrue(r.salida, r.salida.contains("SIN VINCULAR"))
        assertTrue(r.salida, r.salida.contains("tu sesión principal sigue activa"))
    }

    @Test
    fun elNumeroParaCodigoSeValidaAntesDeConectar() {
        assumeFalse(
            "Hay una sesión vinculada en este dispositivo",
            File(spec.home, "whatsapp/auth/creds.json").exists()
        )
        val r = sticker("whatsapp", "iniciar", "--codigo", "123")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("prefijo del país"))
    }

    @Test
    fun enviarSinSesionFallaSinDecirQueEnvio() {
        val archivo = File(context.filesDir, "terminal/media/whatsapp-test.webp")
        archivo.parentFile?.mkdirs()
        archivo.writeBytes(ByteArray(64))
        try {
            val r = sticker(
                "whatsapp", "enviar",
                "--chat", "5215500000000",
                "--archivo", archivo.absolutePath
            )
            assertEquals(r.salida, 3, r.codigo)
            assertTrue(r.salida, r.salida.contains("No hay una sesión de WhatsApp vinculada."))
            assertFalse(r.salida, r.salida.contains("ENVIADO"))
        } finally {
            archivo.delete()
        }
    }

    @Test
    fun cerrarSinSesionNoEsUnError() {
        assumeFalse(
            "Hay una sesión vinculada en este dispositivo",
            File(spec.home, "whatsapp/auth/creds.json").exists()
        )
        val r = sticker("whatsapp", "cerrar")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("No hay ninguna sesión vinculada."))
    }

    @Test
    fun unSubcomandoInexistenteSeRechaza() {
        val r = sticker("whatsapp", "inventado")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("El subcomando no existe: whatsapp inventado"))
    }
}
