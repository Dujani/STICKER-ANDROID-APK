package com.dujani.soundsticker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verificación real de los botones de la terminal: cada uno debe ejecutar la
 * acción que anuncia, no solo cambiar de color. Se lee el transcript del PTY
 * real (Termux) para comprobar la salida de la CLI.
 */
@RunWith(AndroidJUnit4::class)
class TerminalBotonesTest {

    // Regla vacía a propósito: createAndroidComposeRule lanzaría
    // TerminalActivity (PTY/JNI ARM64) antes de que corriera el
    // @Before con la guarda. La actividad se lanza en preparar(),
    // ya pasada la guarda.
    @get:Rule
    val rule = createEmptyComposeRule()

    private lateinit var escenario: ActivityScenario<TerminalActivity>

    private fun actividadTerminando(): Boolean {
        var terminando = false
        escenario.onActivity { terminando = it.isFinishing }
        return terminando
    }

    @Before
    fun preparar() {
        EntornoPrueba.requiereArm64()
        escenario = ActivityScenario.launch(TerminalActivity::class.java)
    }

    private fun transcript(): String =
        TerminalActivity.sesionPrueba?.emulator?.screen?.transcriptText ?: ""

    /** Texto visible de la pantalla (sin el historial desplazado). */
    private fun pantalla(): String {
        val sesion = TerminalActivity.sesionPrueba ?: return ""
        val screen = sesion.emulator.screen
        return screen.getSelectedText(0, 0, 200, 40)
    }

    private fun esperar(fragmento: String, limiteMs: Long = 30_000) {
        rule.waitUntil(limiteMs) { transcript().contains(fragmento) }
    }

    private fun esperarSesion() {
        rule.waitUntil(60_000) {
            TerminalActivity.sesionPrueba != null && transcript().contains("sticker>")
        }
        // La sesión puede existir unos milisegundos antes de que Compose
        // termine de publicar la jerarquía; se espera al árbol antes de tocar
        // botones para que la prueba no dependa de la carga del emulador.
        rule.waitForIdle()
    }

    @After
    fun limpiar() {
        TerminalActivity.sesionPrueba = null
        if (this::escenario.isInitialized) escenario.close()
    }

    @Test
    fun ayudaEjecutaLaAyudaReal() {
        esperarSesion()
        rule.onNodeWithText("AYUDA").assertIsDisplayed().performClick()
        esperar("COMPATIBILIDAD")
        esperar("EJEMPLOS")
    }

    @Test
    fun diagnosticoEjecutaNodeYFfmpeg() {
        esperarSesion()
        rule.onNodeWithText("DIAGNÓSTICO").performClick()
        esperar("DIAGNÓSTICO DEL ENTORNO", 45_000)
        esperar("Node.js")
        esperar("FFmpeg")
    }

    @Test
    fun estadoAudioListaLasTareasReales() {
        esperarSesion()
        rule.onNodeWithText("ESTADO AUDIO").performClick()
        esperar("TAREAS DEL MOTOR DE AUDIO")
    }

    @Test
    fun estadoMuestraLaConexionConWhatsApp() {
        esperarSesion()
        rule.onNodeWithText("ESTADO").performClick()
        esperar("ESTADO DE WHATSAPP")
        esperar("Fondo:")
        esperar("Conexión:")
    }

    @Test
    fun personalizarEnLaCuadriculaAbreSuPanel() {
        esperarSesion()
        // Sin botón COMANDOS en la cuadrícula; PERSONALIZAR ocupa
        // su lugar con el mismo tamaño y estética.
        rule.onNodeWithText("COMANDOS").assertDoesNotExist()
        rule.onNodeWithText("PERSONALIZAR").performClick()
        rule.onNodeWithText(
            "Nombre que aparecerá en la terminal", substring = true
        ).assertIsDisplayed()
    }

    @Test
    fun whatsappAbreElPanelDeVinculacion() {
        esperarSesion()
        rule.onNodeWithText("WHATSAPP").performClick()
        rule.onNodeWithText("VINCULAR CON QR").assertIsDisplayed()
        rule.onNodeWithText("GENERAR CÓDIGO").assertIsDisplayed()
    }

    @Test
    fun permisosAbreElPanelConElEstadoReal() {
        esperarSesion()
        rule.onNodeWithText("PERMISOS").performClick()
        rule.onNodeWithText("ESTADO REAL").assertIsDisplayed()
        rule.onNodeWithText("Notificaciones:", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Todos los archivos:", substring = true).assertIsDisplayed()
    }

    @Test
    fun limpiarBorraLaPantallaVisible() {
        esperarSesion()
        rule.onNodeWithText("DIAGNÓSTICO").performClick()
        esperar("DIAGNÓSTICO DEL ENTORNO", 45_000)
        assertTrue("La pantalla debería mostrar el diagnóstico", pantalla().contains("DIAGNÓSTICO"))

        rule.onNodeWithText("LIMPIAR").performClick()
        // LIMPIAR borra la pantalla y los restos de vinculaciones; el resumen
        // real de lo limpiado debe quedar visible junto al indicador.
        rule.waitUntil(20_000) { pantalla().contains("LIMPIEZA DE RESTOS") }
        rule.waitUntil(20_000) { pantalla().contains("sticker>") }
        assertFalse(
            "El diagnóstico anterior no debe seguir en pantalla",
            pantalla().contains("DIAGNÓSTICO DEL ENTORNO")
        )
        assertTrue("Debe quedar el indicador", pantalla().contains("sticker>"))
    }

    @Test
    fun ctrlCInterrumpeUnComandoEnCurso() {
        esperarSesion()
        TerminalActivity.sesionPrueba?.write("sleep 30\r")
        Thread.sleep(1_000)
        rule.onNodeWithText("CTRL+C").performClick()
        Thread.sleep(500)
        TerminalActivity.sesionPrueba?.write("echo LISTO_CTRL_C\r")
        esperar("LISTO_CTRL_C", 8_000)
    }

    @Test
    fun nuevaSesionCreaOtroPtyRealSinCerrarElAnterior() {
        esperarSesion()
        val anterior = TerminalActivity.sesionPrueba
        rule.onNodeWithText("NUEVA SESIÓN").performClick()
        rule.waitUntil(60_000) {
            val actual = TerminalActivity.sesionPrueba
            actual != null && actual !== anterior && transcript().contains("sticker>")
        }
        val nueva = TerminalActivity.sesionPrueba
        assertNotSame(anterior, nueva)
        assertTrue("La sesión anterior debe seguir viva", anterior!!.isRunning)
        assertTrue("La sesión nueva debe estar viva", nueva!!.isRunning)
    }

    @Test
    fun lasSesionesSePuedenIntercalarSinPerderSuContenido() {
        esperarSesion()
        val primera = TerminalActivity.sesionPrueba
        rule.onNodeWithText("NUEVA SESIÓN").performClick()
        rule.waitUntil(60_000) {
            val actual = TerminalActivity.sesionPrueba
            actual != null && actual !== primera && transcript().contains("sticker>")
        }
        val segunda = TerminalActivity.sesionPrueba

        // Vuelve a la primera y comprueba que su PTY sigue respondiendo.
        rule.onNodeWithText("S1").performClick()
        rule.waitUntil(10_000) { TerminalActivity.sesionPrueba === primera }
        TerminalActivity.sesionPrueba?.write("echo VUELTA_SESION_UNO\r")
        esperar("VUELTA_SESION_UNO", 10_000)

        // La segunda conserva su propio historial.
        rule.onNodeWithText("S2").performClick()
        rule.waitUntil(10_000) { TerminalActivity.sesionPrueba === segunda }
        assertTrue("La segunda sesión debe seguir viva", segunda!!.isRunning)
        assertTrue("La primera sesión debe seguir viva", primera!!.isRunning)
    }

    @Test
    fun cerrarCierraSoloLaSesionActualSinSalirDeLaApp() {
        esperarSesion()
        val primera = TerminalActivity.sesionPrueba
        rule.onNodeWithText("NUEVA SESIÓN").performClick()
        rule.waitUntil(60_000) {
            val actual = TerminalActivity.sesionPrueba
            actual != null && actual !== primera && transcript().contains("sticker>")
        }
        val segunda = TerminalActivity.sesionPrueba

        rule.onNodeWithText("CERRAR").performClick()
        rule.waitUntil(10_000) { TerminalActivity.sesionPrueba === primera }
        assertFalse("CERRAR no debe salir de la aplicación", actividadTerminando())
        rule.waitUntil(10_000) { !segunda!!.isRunning }
        assertTrue("La otra sesión debe seguir abierta", primera!!.isRunning)
    }

    @Test
    fun salirTerminaLaActividad() {
        esperarSesion()
        rule.onNodeWithText("SALIR").performClick()
        rule.waitUntil(10_000) { actividadTerminando() }
        assertTrue(actividadTerminando())
    }

    @Test
    fun elPaisSeEligeDeLaListaCompletaSinAdivinar() {
        esperarSesion()
        rule.onNodeWithText("WHATSAPP").performClick()
        rule.onNodeWithText("PAÍS:", substring = true)
            .performScrollTo()
            .performClick()
        rule.onNodeWithText("PAÍS DEL NÚMERO").assertIsDisplayed()
        // El catálogo compartido con la CLI incluye los 250 países y territorios.
        rule.onNodeWithText("250 países o territorios").assertIsDisplayed()
        rule.onNodeWithText("México").assertIsDisplayed().performClick()
        rule.onNodeWithText("PAÍS: 🇲🇽 México (+52)").assertIsDisplayed()
    }

    @Test
    fun elPerfilPersonalizadoSeGuardaYSeLeeDeVerdad() {
        esperarSesion()
        rule.onNodeWithText("WHATSAPP").performClick()
        rule.onNodeWithText("ELEGIR PERFIL").assertIsDisplayed().performClick()
        rule.onNodeWithText("PERSONALIZAR").assertIsDisplayed().performClick()
        rule.onNodeWithTag("perfil-nombre").performTextClearance()
        rule.onNodeWithTag("perfil-nombre").performTextInput("Mi equipo")
        rule.onNodeWithTag("perfil-sistema").performTextClearance()
        rule.onNodeWithTag("perfil-sistema").performTextInput("Linux")
        rule.onNodeWithText("GUARDAR PERFIL").performScrollTo()
            .assertIsDisplayed().performClick()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.waitUntil(10_000) {
            WhatsAppPerfil.leer(context).nombre == "Mi equipo"
        }
        val leido = WhatsAppPerfil.leer(context)
        assertEquals("Mi equipo", leido.nombre)
        assertEquals("Linux", leido.sistema)
        assertEquals("Mi equipo (Linux)", leido.etiqueta)
        // El motor Node usa exactamente este JSON en la próxima vinculación.
        val json = org.json.JSONObject(WhatsAppPerfil.archivo(context).readText())
        assertEquals("Mi equipo", json.getString("nombre"))
        assertEquals("Linux", json.getString("sistema"))
        WhatsAppPerfil.guardar(context, WhatsAppPerfil.POR_DEFECTO)
    }

    @Test
    fun perfilOfreceOpcionesYGuardaLaElegida() {
        esperarSesion()
        rule.onNodeWithText("WHATSAPP").performClick()
        rule.onNodeWithText("ELEGIR PERFIL").assertIsDisplayed().performClick()
        rule.onNodeWithText("WHATSAPP WEB").assertIsDisplayed()
        rule.onNodeWithText("ANDROID").assertIsDisplayed()
        rule.onNodeWithText("LINUX").assertIsDisplayed()
        rule.onNodeWithText("CHROME").assertIsDisplayed()
        rule.onNodeWithText("UBUNTU").assertIsDisplayed()
        rule.onNodeWithText("PERSONALIZAR").assertIsDisplayed()

        rule.onNodeWithText("LINUX").performClick()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.waitUntil(10_000) { WhatsAppPerfil.leer(context).nombre == "Linux" }
        // Se restaura el perfil con el que se vinculó la sesión real.
        WhatsAppPerfil.guardar(context, WhatsAppPerfil.POR_DEFECTO)
    }
}
