package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Ejecuta la CLI real dentro del proceso de la app y comprueba que el canal
 * terminal → receptor → administrador → archivo de estado funciona de punta
 * a punta. No usa `adb shell run-as`: el guion se interpreta en el mismo
 * dominio y UID que la terminal integrada.
 */
@RunWith(AndroidJUnit4::class)
class WhatsAppSegundoPlanoCliTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private var deseadoPrevio = true
    private var recuperacionPrevia = true

    @Before
    fun recordarEstado() {
        val ajustes = runBlocking { WhatsAppFondoStore.preparar(context) }
        deseadoPrevio = ajustes.deseado
        recuperacionPrevia = ajustes.recuperacion
    }

    @After
    fun restaurarEstado() {
        val actual = runBlocking { WhatsAppFondoStore.preparar(context) }
        runBlocking {
            WhatsAppFondoStore.guardar(
                context,
                actual.copy(
                    deseado = deseadoPrevio,
                    recuperacion = recuperacionPrevia
                )
            )
        }
    }

    private fun ejecutar(vararg argumentos: String): String {
        TerminalEnvironment.prepare(context)
        val home = File(context.filesDir, "terminal")
        val guion = File(home, "bin/sticker.sh")
        assertTrue("Falta el guion de la CLI: $guion", guion.isFile)
        val comando = mutableListOf("/system/bin/sh", guion.absolutePath)
        comando += argumentos
        val proceso = ProcessBuilder(comando)
            .directory(home)
            .redirectErrorStream(true)
            .apply {
                environment()["STICKER_HOME"] = home.absolutePath
                environment()["PATH"] = "/system/bin:/system/xbin"
            }
            .start()
        val salida = proceso.inputStream.bufferedReader().readText()
        assertTrue("La CLI no terminó a tiempo", proceso.waitFor(90, TimeUnit.SECONDS))
        return salida
    }

    @Test
    fun estadoImprimeElArchivoRealDeLaAplicacion() {
        val salida = ejecutar("whatsapp", "segundo-plano", "estado")
        assertTrue("Salida inesperada:\n$salida", salida.contains("Estado:"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Persistencia:"))
        val archivo = File(WhatsAppFondo.almacen(context), "segundo_plano.txt")
        assertTrue("La app no escribió el estado", archivo.isFile)
    }

    @Test
    fun diagnosticoMuestraServicioPermisosYArchivos() {
        val salida = ejecutar("whatsapp", "segundo-plano", "diagnostico")
        assertTrue("Salida inesperada:\n$salida", salida.contains("DIAGNÓSTICO"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Servicio:"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Notificaciones:"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Credenciales:"))
    }

    @Test
    fun activarSinSesionNoMienteYDiceDetenido() {
        org.junit.Assume.assumeFalse(
            "Requiere que no haya una sesión vinculada",
            WhatsAppFondo.vinculado(context)
        )
        val salida = ejecutar("whatsapp", "segundo-plano", "activar")
        assertTrue("Salida inesperada:\n$salida", salida.contains("Estado: DETENIDO"))
        assertTrue(
            "Debe explicar por qué no se activó:\n$salida",
            salida.contains("sin sesión", ignoreCase = true) ||
                salida.contains("Sin sesión", ignoreCase = false) ||
                salida.contains("vincula", ignoreCase = true)
        )
    }

    @Test
    fun detenerSinServicioConfirmaDetenido() {
        val salida = ejecutar("whatsapp", "segundo-plano", "detener")
        assertTrue("Salida inesperada:\n$salida", salida.contains("Estado: DETENIDO"))
        val archivo = File(WhatsAppFondo.almacen(context), "segundo_plano.txt")
        assertTrue(archivo.readText().contains("estado=DETENIDO"))
    }
}
