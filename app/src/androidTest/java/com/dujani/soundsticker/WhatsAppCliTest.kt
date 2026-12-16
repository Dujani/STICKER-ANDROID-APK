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
    private lateinit var home: java.io.File

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        spec = TerminalEnvironment.prepare(context)
        // La sesión real del usuario no se lee ni se modifica aquí.
        home = EntornoPrueba.crear(context, spec, "whatsapp-cli")
    }

    private class Resultado(val codigo: Int, val salida: String)

    private fun sticker(vararg args: String): Resultado {
        val process = EntornoPrueba.proceso(spec, home, *args).start()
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
            File(home, "whatsapp/auth/creds.json").exists()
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
            File(home, "whatsapp/auth/creds.json").exists()
        )
        val r = sticker("whatsapp", "iniciar", "--codigo", "2821325108")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("código de país"))
    }

    @Test
    fun enviarSinSesionFallaSinDecirQueEnvio() {
        val archivo = File(home, "whatsapp-test.webp")
        archivo.parentFile?.mkdirs()
        archivo.writeBytes("RIFF".toByteArray() + byteArrayOf(24,0,0,0) + "WEBP".toByteArray() + ByteArray(16))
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
            File(home, "whatsapp/auth/creds.json").exists()
        )
        val r = sticker("whatsapp", "cerrar")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("No hay ninguna sesión vinculada."))
    }

    @Test
    fun elPerfilSeGuardaYSeLeeConLaCli() {
        val guardado = sticker(
            "whatsapp", "perfil", "--nombre", "Mi equipo", "--sistema", "Linux"
        )
        assertEquals(guardado.salida, 0, guardado.codigo)
        assertTrue(guardado.salida, guardado.salida.contains("PERFIL GUARDADO"))
        assertTrue(guardado.salida, guardado.salida.contains("Mi equipo"))
        val archivo = File(home, "whatsapp/perfil.json")
        assertTrue("No se escribió perfil.json", archivo.isFile)
        val json = org.json.JSONObject(archivo.readText())
        assertEquals("Mi equipo", json.getString("nombre"))
        assertEquals("Linux", json.getString("sistema"))

        val leido = sticker("whatsapp", "perfil")
        assertEquals(leido.salida, 0, leido.codigo)
        assertTrue(leido.salida, leido.salida.contains("Mi equipo"))
        assertTrue(leido.salida, leido.salida.contains("Linux"))
        assertTrue(leido.salida, leido.salida.contains("WhatsApp Web"))
    }

    @Test
    fun limpiarBorraRestosDeVinculacionesFallidasYConservaDatos() {
        val wa = File(home, "whatsapp")
        wa.mkdirs()
        File(wa, "codigo.json").writeText("{\"codigo\":\"ABCD-EFGH\"}")
        File(wa, "bloqueo").writeText("999999999")
        File(wa, "pausa.req").writeText("1")
        File(wa, "daemon.pid").writeText("999999999")
        File(wa, "conexion.json").writeText("{\"estado\":\"conectado\"}")
        File(wa, "estado.txt").writeText("conectado")
        val auth = File(wa, "auth")
        auth.mkdirs()
        File(auth, "creds.json").writeText(
            "{\"registered\":false,\"me\":{\"id\":\"1@s.whatsapp.net\"}}"
        )
        File(auth, "pre-key-1.json").writeText("{}")
        File(wa, "perfil.json").writeText("{\"nombre\":\"Linux\",\"sistema\":\"Linux\"}")
        File(wa, "ritmo.json").writeText("{\"fecha\":\"2026-01-01\"}")
        File(home, "registros").mkdirs()
        File(home, "registros/actividad.log").writeText("historial")
        File(home, "tareas").mkdirs()
        File(home, "tareas/pendiente.txt").writeText("tarea")
        File(home, "node.tmp-12345").mkdirs()

        val r = sticker("whatsapp", "limpiar")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue(r.salida, r.salida.contains("LIMPIEZA DE RESTOS"))
        assertTrue(r.salida, r.salida.contains("Código de vinculación pendiente"))
        assertTrue(r.salida, r.salida.contains("Credenciales incompletas"))
        assertTrue(r.salida, r.salida.contains("Extracción temporal"))

        assertFalse(File(wa, "codigo.json").exists())
        assertFalse(File(wa, "bloqueo").exists())
        assertFalse(File(wa, "pausa.req").exists())
        assertFalse(File(wa, "daemon.pid").exists())
        assertFalse(File(wa, "conexion.json").exists())
        assertFalse(File(wa, "estado.txt").exists())
        assertFalse(File(home, "node.tmp-12345").exists())
        assertTrue("auth debe quedar vacío, no borrado", auth.isDirectory)
        assertEquals(0, auth.listFiles()?.size ?: 0)

        // Nada de esto es un resto: se conserva tal cual.
        assertTrue(File(wa, "perfil.json").isFile)
        assertTrue(File(wa, "ritmo.json").isFile)
        assertTrue(File(home, "registros/actividad.log").isFile)
        assertTrue(File(home, "tareas/pendiente.txt").isFile)
    }

    @Test
    fun limpiarNuncaBorraUnaSesionConfirmada() {
        val wa = File(home, "whatsapp")
        val auth = File(wa, "auth")
        auth.mkdirs()
        val creds = File(auth, "creds.json")
        creds.writeText(
            "{\"registered\":true,\"me\":{\"id\":\"5212821325108:8@s.whatsapp.net\"}}"
        )
        File(wa, "codigo.json").writeText("{\"codigo\":\"ABCD-EFGH\"}")
        File(wa, "perfil.json").writeText("{\"nombre\":\"Chrome\",\"sistema\":\"Ubuntu\"}")

        val r = sticker("whatsapp", "limpiar")
        assertEquals(r.salida, 0, r.codigo)
        assertTrue("La sesión válida no se debe borrar", creds.isFile)
        assertTrue(creds.readText().contains("registered\":true"))
        assertFalse("El código pendiente sí es un resto", File(wa, "codigo.json").exists())
        assertTrue(File(wa, "perfil.json").isFile)
    }

    @Test
    fun unSubcomandoInexistenteSeRechaza() {
        val r = sticker("whatsapp", "inventado")
        assertEquals(r.salida, 1, r.codigo)
        assertTrue(r.salida, r.salida.contains("El subcomando no existe: whatsapp inventado"))
    }
}
