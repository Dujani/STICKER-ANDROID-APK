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
 *
 * Clasificación (CI x86_64 sin sesión):
 * · Sin sesión, se ejecutan siempre: autoIniciarRespetaLaDesactivacion
 *   (la desactivación se registra antes de mirar la sesión) y
 *   elEstadoViejoNoSeMuestraAlEmpezarDeNuevo (solo archivos de estado).
 * · Con sesión real vinculada (creds.json registered) y ARM64, se
 *   omiten con causa exacta en CI: servicioEnPrimerPlanoConNotificacionFija,
 *   elProcesoDelFondoEsUnNodeReal, detenerCierraElProcesoElServicioYLaNotificacion
 *   y pausaCooperativaCedeYRecuperaLaConexion. No se simula una sesión.
 */
@RunWith(AndroidJUnit4::class)
class WhatsAppFondoTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var escenario: ActivityScenario<TerminalActivity>

    /** Solo las pruebas que alteraron el fondo lo reactivan al salir. */
    private var restaurarSesion = false

    /**
     * El segundo plano solo existe con una cuenta real vinculada. Si el
     * almacén está vacío (instalación nueva o desvinculación), las pruebas
     * que exigen sesión se omiten: no se simula una sesión ni se inventa
     * un «conectado». Las que no la necesitan no pasan por aquí.
     */
    private fun haySesion(): Boolean = WhatsAppFondo.vinculado(context)

    private fun prepararConSesion() {
        assumeTrue(
            "Requiere una sesión de WhatsApp vinculada real " +
                "(whatsapp/auth/creds.json con registered=true); " +
                "no se simula sesión",
            haySesion()
        )
        // El proceso de fondo es Node ARM64 y se abre TerminalActivity
        // (PTY/JNI ARM64): guarda antes de lanzar nada.
        EntornoPrueba.requiereArm64()
        restaurarSesion = true
        TerminalEnvironment.prepare(context)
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
        if (this::escenario.isInitialized) runCatching { escenario.close() }
        // La sesión debe quedar activa al terminar, como la deja la app,
        // pero solo si esta prueba la alteró: elEstadoViejo... no debe
        // activar el fondo de un usuario que lo tenía desactivado.
        if (!restaurarSesion || !haySesion()) return
        runCatching { WhatsAppFondo.iniciar(context) }
    }

    // --------------------------------------------------------------- pruebas

    @Test
    fun servicioEnPrimerPlanoConNotificacionFija() {
        prepararConSesion()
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
        prepararConSesion()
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
        prepararConSesion()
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
        // Sin sesión también es comprobable: detener() registra la
        // desactivación expresa de forma síncrona en la caché/espejo y
        // autoIniciar() debe salir por !habilitado antes de mirar la
        // sesión o lanzar Node. Con sesión, además se verifica que el
        // proceso real no revive (y @After lo reactiva).
        restaurarSesion = true
        WhatsAppFondo.detener(context)
        esperar(30_000, "servicio detenido") { !WhatsAppFondo.activo(context) }
        assertFalse(
            "detener() no registró la desactivación expresa",
            WhatsAppFondo.deseado(context)
        )
        WhatsAppFondo.autoIniciar(context)
        Thread.sleep(3_000)
        assertFalse("autoIniciar reactivó el fondo desactivado", WhatsAppFondo.activo(context))
        assertFalse(
            "autoIniciar revirtió la desactivación expresa",
            WhatsAppFondo.deseado(context)
        )
    }

    @Test
    fun elEstadoViejoNoSeMuestraAlEmpezarDeNuevo() {
        // Solo archivos de estado: no necesita sesión ni Node. El
        // almacén puede no existir en una instalación limpia de CI.
        WhatsAppFondo.almacen(context).mkdirs()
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
        prepararConSesion()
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
