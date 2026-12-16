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
    private lateinit var home: java.io.File

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
        // Vinculación de prueba en un almacén vacío: la sesión real del
        // usuario no se borra ni se toca.
        home = EntornoPrueba.crear(context, spec, "whatsapp-link")
        limpiar()
    }

    private fun limpiar() {
        File(home, "whatsapp/auth").deleteRecursively()
        File(home, "whatsapp/bloqueo").delete()
    }

    private class Resultado(val codigo: Int, val salida: String)

    private fun archivoCodigo() = File(home, "whatsapp/codigo.json")

    private fun proceso(vararg args: String): ProcessBuilder =
        EntornoPrueba.proceso(spec, home, *args)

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

        // Se interrumpe únicamente el Node hijo de esta prueba. Un pkill
        // global mataría también el servicio real de segundo plano.
        for (pid in nodosDeEstaPrueba()) {
            runCatching { android.os.Process.sendSignal(pid.toInt(), 2) }
        }

        if (!process.waitFor(12, TimeUnit.SECONDS)) process.destroyForcibly()
        hilo.join(3000)
        val salida = synchronized(candado) { buffer.toString().trim() }
        val codigo = if (process.isAlive) -1 else process.exitValue()
        return Resultado(codigo, salida)
    }

    @Test
    fun elNumeroSinPrefijoSeRechazaAntesDeConectar() {
        // 2821325108 es un número local mexicano: sin --pais no se adivina el
        // país, así que la CLI debe detenerse antes de pedir un código.
        val r = sticker("whatsapp", "iniciar", "--codigo", "2821325108")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("código de país"))
        assertFalse(r.salida, r.salida.contains("SESIÓN VINCULADA"))
    }

    @Test
    fun elPaisAceptaIsloCodigoYNormalizaMexico() {
        val porIso = sticker(
            "whatsapp", "validar", "--codigo", "2821325108", "--pais", "MX"
        )
        assertEquals(porIso.salida, 0, porIso.codigo)
        assertTrue(porIso.salida, porIso.salida.contains("+5212821325108"))
        assertTrue(porIso.salida, porIso.salida.contains("México"))

        val porCodigo = sticker(
            "whatsapp", "validar", "--codigo", "2821325108", "--pais", "52"
        )
        assertEquals(porCodigo.salida, 0, porCodigo.codigo)
        assertTrue(porCodigo.salida, porCodigo.salida.contains("+5212821325108"))
    }

    @Test
    fun validaNumerosDeCualquierRegion() {
        // Se recorren países de distintos continentes y longitudes de prefijo.
        val casos = listOf(
            Triple("GB", "07700900123", "+447700900123"),
            Triple("DE", "15123456789", "+4915123456789"),
            Triple("IN", "9912345678", "+919912345678"),
            Triple("AR", "1123456789", "+5491123456789"),
            Triple("BR", "11912345678", "+5511912345678"),
            Triple("JP", "9012345678", "+819012345678"),
            Triple("ZA", "0821234567", "+27821234567"),
            Triple("AU", "0412345678", "+61412345678")
        )
        for ((pais, local, esperado) in casos) {
            val r = sticker(
                "whatsapp", "validar", "--codigo", local, "--pais", pais
            )
            assertEquals("$pais: ${r.salida}", 0, r.codigo)
            assertTrue("$pais: ${r.salida}", r.salida.contains(esperado))
        }
    }

    @Test
    fun elCatalogoListaTodosLosPaisesYCodigos() {
        val r = sticker("whatsapp", "paises")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("PAÍSES Y CÓDIGOS"))
        // La base ISO tiene 250 países y territorios.
        assertTrue(r.salida, r.salida.contains("(250)"))
        for (codigo in listOf("+52 (MX)", "+1 (US)", "+7 (RU)", "+44 (GB)", "+591 (BO)")) {
            assertTrue("Falta $codigo", r.salida.contains(codigo))
        }
    }

    @Test
    fun unPaisInexistenteSeRechazaConAyuda() {
        val r = sticker(
            "whatsapp", "iniciar", "--codigo", "12345678", "--pais", "ZZ"
        )
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("no existe"))
        assertTrue(r.salida, r.salida.contains("whatsapp paises"))
    }

    @Test
    fun elNumeroQueEmpiezaPorCeroSeRechaza() {
        val r = sticker("whatsapp", "iniciar", "--codigo", "0521551234567")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("no debe empezar por 0"))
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
            "CODIGO=",
            45000,
            "whatsapp", "iniciar", "--codigo", "5219999999999"
        )
        File(context.cacheDir, "codigo-salida.txt").writeText(r.salida)
        // Con el navegador canónico WhatsApp no debe rechazar el dispositivo
        // con 400; si lo hace, el código impreso nacería muerto.
        assertFalse(
            "WhatsApp rechazó el dispositivo (400):\n${r.salida}",
            r.salida.contains("400 bad-request")
        )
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
            assertEquals("5219999999999", json.getString("numero"))
        }
        limpiar()
    }

    @Test
    fun elCodigoUsaElNavegadorCanonicoAunqueElPerfilSeaAndroid() {
        // Regresión: con el perfil «Android» el código se generaba, pero el
        // teléfono mostraba «no se pudo vincular» porque WhatsApp rechazaba
        // el identificador no canónico «Android (Android)». El flujo de
        // código debe anunciar siempre Chrome (Ubuntu), como antes de PERFIL.
        val wa = File(home, "whatsapp")
        wa.mkdirs()
        File(wa, "perfil.json").writeText(
            "{\"nombre\":\"Android\",\"sistema\":\"Android\"," +
                "\"version\":\"22.04.4\"}"
        )
        val r = iniciarYCancelar(
            "Código:",
            20000,
            "whatsapp", "iniciar", "--codigo", "5219999999999"
        )
        File(context.cacheDir, "codigo-perfil-salida.txt").writeText(r.salida)
        assertTrue(r.salida, r.salida.contains("Identidad:    Android"))
        assertTrue(
            "El código debe usar el navegador canónico:\n${r.salida}",
            r.salida.contains("Chrome (Android)")
        )
        assertFalse(
            "El código no debe anunciar el perfil no canónico:\n${r.salida}",
            r.salida.contains("Código:       Android (Android)") && !r.salida.contains("Chrome (Android)")
        )
        limpiar()
    }

    @Test
    fun unQrCanceladoNoCuentaComoSesionVinculada() {
        val auth = File(home, "whatsapp/auth")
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
        val auth = File(home, "whatsapp/auth")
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

    /**
     * PIDs Node de esta prueba, identificados por la ruta aislada en su
     * cmdline. Así no se toca el demonio real de segundo plano, que usa la
     * ruta del almacén privado de la app.
     */
    private fun nodosDeEstaPrueba(): List<Long> {
        val marca = File(home, "node/whatsapp.mjs").absolutePath
        val encontrados = mutableListOf<Long>()
        for (dir in File("/proc").listFiles() ?: emptyArray()) {
            val posible = dir.name.toLongOrNull() ?: continue
            val cmdline = runCatching {
                File(dir, "cmdline").readText().replace('\u0000', ' ')
            }.getOrNull() ?: continue
            if (cmdline.contains(marca)) encontrados += posible
        }
        return encontrados
    }
}
