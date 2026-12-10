package com.dujani.soundsticker

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Verifica el segundo plano con la sesión real ya vinculada:
 *
 * · el servicio queda en primer plano y muestra su notificación fija;
 * · el proceso que mantiene la conexión es un Node real con whatsapp.mjs;
 * · DETENER termina el proceso, el servicio y la notificación;
 * · la pausa cooperativa cede el socket a la CLI y lo recupera al borrar
 *   la petición;
 * · autoIniciar respeta la decisión del usuario.
 *
 * No simula estados: lee /proc, conexion.json y las APIs reales del sistema.
 */
@RunWith(AndroidJUnit4::class)
class WhatsAppFondoTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var escenario: ActivityScenario<TerminalActivity>

    /**
     * El segundo plano solo existe con una cuenta real vinculada. Si el
     * almacén está vacío (instalación nueva o desvinculación), estas pruebas
     * se omiten: no se simula una sesión ni se inventa un «conectado».
     */
    private fun haySesion(): Boolean = WhatsAppFondo.vinculado(context)

    @Before
    fun preparar() {
        TerminalEnvironment.prepare(context)
        assumeTrue(
            "Requiere una sesión de WhatsApp vinculada (whatsapp/auth/creds.json)",
            haySesion()
        )
        // La notificación del servicio necesita este permiso en Android 13+.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(
                "pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS"
            ).close()

        escenario = ActivityScenario.launch(TerminalActivity::class.java)
        WhatsAppFondo.iniciar(context)
        esperar(120_000, "servicio conectado") {
            WhatsAppFondo.activo(context) && estadoConexion() == "conectado"
        }
    }

    @After
    fun restaurar() {
        // La sesión debe quedar activa al terminar, como la deja la app.
        if (!haySesion()) return
        if (this::escenario.isInitialized) runCatching { escenario.close() }
        runCatching { WhatsAppFondo.iniciar(context) }
    }

    // --------------------------------------------------------------- pruebas

    @Test
    fun servicioEnPrimerPlanoConNotificacionFija() {
        assertTrue("El servicio no aparece en ejecución", servicioEnEjecucion())
        val gestor = context.getSystemService(NotificationManager::class.java)
        val aviso = gestor.activeNotifications.firstOrNull { it.id == ID_NOTIFICACION }
        assertTrue("Falta la notificación fija del servicio", aviso != null)
        assertTrue(
            "La notificación debe ser fija",
            (aviso!!.notification.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0
        )
        val texto = aviso.notification.extras
            .getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: ""
        assertTrue(
            "La notificación debe describir el estado real: $texto",
            texto.contains("Conectado", ignoreCase = true) ||
                texto.contains("Conectando", ignoreCase = true) ||
                texto.contains("Preparando", ignoreCase = true) ||
                texto.contains("pausa", ignoreCase = true)
        )
    }

    @Test
    fun elProcesoDelFondoEsUnNodeReal() {
        val pid = WhatsAppFondo.pid(context)
        assertTrue("No hay PID del proceso de fondo", pid != null)
        val linea = File("/proc/$pid/cmdline").readText().replace('\u0000', ' ')
        assertTrue("El proceso no es whatsapp.mjs: $linea", linea.contains("whatsapp.mjs"))
        assertTrue("El proceso no está en modo fondo: $linea", linea.contains("fondo"))
        // Sin proceso vivo no se podría hablar de «conectado».
        assertTrue("El proceso $pid ya no existe", File("/proc/$pid").exists())
    }

    @Test
    fun detenerCierraElProcesoElServicioYLaNotificacion() {
        WhatsAppFondo.detener(context)
        esperar(30_000, "proceso de fondo detenido") {
            !WhatsAppFondo.activo(context) && !servicioEnEjecucion()
        }
        esperar(10_000, "notificación retirada") {
            val gestor = context.getSystemService(NotificationManager::class.java)
            gestor.activeNotifications.none { it.id == ID_NOTIFICACION }
        }
        assertFalse("autoIniciar no debe reactivarlo tras DETENER",
            run {
                WhatsAppFondo.autoIniciar(context)
                Thread.sleep(2_000)
                WhatsAppFondo.activo(context)
            })
    }

    @Test
    fun autoIniciarRespetaLaDesactivacion() {
        WhatsAppFondo.detener(context)
        esperar(30_000, "servicio detenido") { !WhatsAppFondo.activo(context) }
        WhatsAppFondo.autoIniciar(context)
        Thread.sleep(3_000)
        assertFalse("autoIniciar reactivó el fondo desactivado", WhatsAppFondo.activo(context))
    }

    @Test
    fun elEstadoViejoNoSeMuestraAlEmpezarDeNuevo() {
        val archivo = File(WhatsAppFondo.almacen(context), "conexion.json")
        val previo = if (archivo.isFile) archivo.readText() else null
        val pausa = File(WhatsAppFondo.almacen(context), "pausa.req")
        try {
            archivo.writeText("""{"estado":"pausado","latido":0,"mensajes":9}""")
            pausa.writeText("""{"pid":999999,"tiempo":0}""")
            WhatsAppFondoManager.marcarConexionIniciando(context)
            assertTrue(
                "El estado viejo debe descartarse",
                WhatsAppFondoManager.leerConexion(context) == "iniciando"
            )
            assertFalse("La pausa huérfana debe retirarse", pausa.exists())
        } finally {
            if (previo != null) archivo.writeText(previo) else archivo.delete()
        }
    }

    @Test
    fun pausaCooperativaCedeYRecuperaLaConexion() {
        val pausa = File(WhatsAppFondo.almacen(context), "pausa.req")
        pausa.writeText("""{"pid":${android.os.Process.myPid()},"tiempo":${System.currentTimeMillis()}}""")
        esperar(20_000, "el fondo cede la conexión") {
            estadoConexion() == "pausado" && WhatsAppFondo.activo(context)
        }
        pausa.delete()
        esperar(90_000, "el fondo recupera la conexión") {
            estadoConexion() == "conectado"
        }
        assertTrue("El proceso debe seguir vivo tras la pausa", WhatsAppFondo.activo(context))
    }

    // --------------------------------------------------------------- apoyo

    private fun estadoConexion(): String {
        val archivo = File(WhatsAppFondo.almacen(context), "conexion.json")
        if (!archivo.isFile) return ""
        return runCatching {
            JSONObject(archivo.readText()).optString("estado")
        }.getOrDefault("")
    }

    @Suppress("DEPRECATION")
    private fun servicioEnEjecucion(): Boolean {
        val gestor = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return gestor.getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == WhatsAppFondoService::class.java.name }
    }

    private fun esperar(limiteMs: Long, descripcion: String, condicion: () -> Boolean) {
        val fin = System.currentTimeMillis() + limiteMs
        while (System.currentTimeMillis() < fin) {
            if (condicion()) return
            Thread.sleep(400)
        }
        val estado = estadoConexion().ifEmpty { "sin conexion.json" }
        fail("Tiempo agotado esperando $descripcion (estado: $estado)")
    }

    private companion object {
        const val ID_NOTIFICACION = 4201
    }
}
