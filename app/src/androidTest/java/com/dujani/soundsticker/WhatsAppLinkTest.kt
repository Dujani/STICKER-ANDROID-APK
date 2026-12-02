package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Vinculación de WhatsApp: QR, código, restos de una vinculación cancelada y
 * ausencia de falsos positivos.
 *
 * Las pruebas que necesitan red abren una conexión REAL con WhatsApp y la
 * cancelan con SIGINT. No se simula la respuesta del servidor: si la red no
 * está disponible, la prueba acepta el error honesto y nunca un «vinculado».
 */
@RunWith(AndroidJUnit4::class)
class WhatsAppLinkTest {

    private lateinit var context: Context
    private lateinit var spec: TerminalEnvironment.Spec

    @Before
    fun preparar() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
        limpiar()
    }

    private fun limpiar() {
        File(spec.home, "whatsapp/auth").deleteRecursively()
        File(spec.home, "whatsapp/bloqueo").delete()
    }

    private class Resultado(val codigo: Int, val salida: String)

    private fun archivoCodigo() = File(spec.home, "whatsapp/codigo.json")

    private fun proceso(vararg args: String): ProcessBuilder {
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
        return pb
    }

    private fun sticker(vararg args: String): Resultado {
        val process = proceso(*args).start()
        val salida = process.inputStream.bufferedReader().readText().trim()
        return Resultado(process.waitFor(), salida)
    }

    /**
     * Arranca la vinculación, espera a que aparezca una señal y la cancela
     * enviando SIGINT al proceso Node real.
     */
    private fun iniciarYCancelar(
        esperar: String,
        limiteMs: Long,
        vararg args: String
    ): Resultado {
        val process = proceso(*args).start()
        val buffer = StringBuilder()
        val candado = Object()
        val hilo = Thread {
            try {
                process.inputStream.bufferedReader().use { lector ->
                    var linea = lector.readLine()
                    while (linea != null) {
                        synchronized(candado) { buffer.append(linea).append('\n') }
                        linea = lector.readLine()
                    }
                }
            } catch (_: Exception) {
                /* el proceso se cerró */
            }
        }
        hilo.isDaemon = true
        hilo.start()

        val fin = System.currentTimeMillis() + limiteMs
        while (System.currentTimeMillis() < fin) {
            val visto = synchronized(candado) { buffer.contains(esperar) }
            if (visto) break
            Thread.sleep(200)
        }
        // Margen para que el QR o el código terminen de imprimirse.
        Thread.sleep(1200)

        Runtime.getRuntime()
            .exec(
                arrayOf(
                    "/system/bin/sh",
                    "-c",
                    "pkill -INT -f 'libnode.*whatsapp\\.mjs'"
                )
            )
            .waitFor(5, TimeUnit.SECONDS)

        if (!process.waitFor(12, TimeUnit.SECONDS)) process.destroyForcibly()
        hilo.join(3000)
        val salida = synchronized(candado) { buffer.toString().trim() }
        val codigo = if (process.isAlive) -1 else process.exitValue()
        return Resultado(codigo, salida)
    }

    @Test
    fun elNumeroSinPrefijoSeRechazaAntesDeConectar() {
        val r = sticker("whatsapp", "iniciar", "--codigo", "123")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("prefijo del país"))
        assertFalse(r.salida, r.salida.contains("SESIÓN VINCULADA"))
    }

    @Test
    fun elNumeroQueEmpiezaPorCeroSeRechaza() {
        val r = sticker("whatsapp", "iniciar", "--codigo", "0521551234567")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("No empieces con 0"))
        assertFalse(r.salida, r.salida.contains("SESIÓN VINCULADA"))
    }

    @Test
    fun estadoMuestraElCodigoPendienteSiExiste() {
        val archivo = archivoCodigo()
        archivo.parentFile?.mkdirs()
        archivo.writeText(
            "{\"codigo\":\"ABCD-EFGH\",\"numero\":\"5215512345678\"," +
                "\"estado\":\"pendiente\",\"tiempo\":" +
                System.currentTimeMillis() + "}"
        )
        val r = sticker("whatsapp", "estado")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("ABCD-EFGH"))
        archivo.delete()
        limpiar()
    }

    @Test
    fun elQrSeGeneraDeVerdadYLaCancelacionNoVincula() {
        val r = iniciarYCancelar("Escanea este código", 30000, "whatsapp", "iniciar")
        File(context.cacheDir, "qr-salida.txt").writeText(r.salida)
        assertTrue(r.salida, r.salida.contains("VINCULACIÓN DE WHATSAPP"))
        assertTrue(
            r.salida,
            r.salida.contains("AVISO: WhatsApp no autoriza clientes no oficiales")
        )
        assertFalse(r.salida, r.salida.contains("SESIÓN VINCULADA CORRECTAMENTE"))
        val qr = r.salida.contains("Escanea este código")
        val errorHonesto = r.salida.contains("La conexión se cerró") ||
            r.salida.contains("No se pudo conectar")
        assertTrue(
            "Ni QR real ni error honesto:\n${r.salida}",
            qr || errorHonesto
        )
        if (qr) {
            // qrcode-terminal dibuja el QR con bloques; si no hay bloques,
            // no se generó un QR real.
            assertTrue(
                "Se anunció un QR pero no se dibujó:\n${r.salida}",
                r.salida.contains("▄") || r.salida.contains("█") ||
                    r.salida.contains("▀")
            )
        }
        limpiar()
    }

    @Test
    fun elCodigoDeVinculacionSeSolicitaAlServidor() {
        val r = iniciarYCancelar(
            "Solicitando el código",
            30000,
            "whatsapp", "iniciar", "--codigo", "999999999999999"
        )
        File(context.cacheDir, "codigo-salida.txt").writeText(r.salida)
        assertTrue(r.salida, r.salida.contains("VINCULACIÓN DE WHATSAPP"))
        assertTrue(
            r.salida,
            r.salida.contains("AVISO: WhatsApp no autoriza clientes no oficiales")
        )
        assertFalse(r.salida, r.salida.contains("SESIÓN VINCULADA CORRECTAMENTE"))
        val intento = r.salida.contains("Solicitando el código")
        val errorHonesto = r.salida.contains("La conexión se cerró") ||
            r.salida.contains("No se pudo conectar")
        assertTrue(
            "Ni intento de código ni error honesto:\n${r.salida}",
            intento || errorHonesto
        )
        val marca = "CODIGO="
        val inicio = r.salida.indexOf(marca)
        if (inicio >= 0) {
            val visible = r.salida
                .substring(inicio + marca.length)
                .lineSequence()
                .first()
                .trim()
            assertTrue(
                "El código no tiene el formato ABCD-EFGH: $visible",
                Regex("^[A-Z0-9]{4}-[A-Z0-9]{4}$").matches(visible)
            )
            val archivo = archivoCodigo()
            assertTrue("No se guardó el código para la app", archivo.isFile)
            val json = org.json.JSONObject(archivo.readText())
            assertEquals(visible, json.getString("codigo"))
            assertEquals("999999999999999", json.getString("numero"))
        }
        limpiar()
    }

    @Test
    fun unQrCanceladoNoCuentaComoSesionVinculada() {
        val auth = File(spec.home, "whatsapp/auth")
        auth.mkdirs()
        File(auth, "creds.json").writeText(
            """{"registered":false,"me":{"id":"5215500000000@s.whatsapp.net","name":"~"}}"""
        )
        val r = sticker("whatsapp", "estado")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("SIN VINCULAR"))
        assertTrue(
            r.salida,
            r.salida.contains("restos de una vinculación cancelada")
        )
        assertFalse(r.salida, r.salida.contains("Sesión:       VINCULADA"))
        limpiar()
    }

    @Test
    fun cerrarEliminaLosRestosDeUnaVinculacionIncompleta() {
        val auth = File(spec.home, "whatsapp/auth")
        auth.mkdirs()
        File(auth, "creds.json").writeText(
            """{"registered":false,"me":{"id":"5215500000000@s.whatsapp.net"}}"""
        )
        val r = sticker("whatsapp", "cerrar")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(
            r.salida,
            r.salida.contains("restos de una vinculación incompleta")
        )
        assertFalse(File(auth, "creds.json").exists())
        limpiar()
    }
}
