package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Verifica la pila completa dentro de la app: JNI libtermux → PTY → shell →
 * perfil ENV → función `sticker` → guion en español, leyendo el búfer del
 * emulador real de Termux.
 */
@RunWith(AndroidJUnit4::class)
class TerminalSessionPtyTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val client = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) = Unit
        override fun onTitleChanged(changedSession: TerminalSession) = Unit
        override fun onSessionFinished(finishedSession: TerminalSession) = Unit
        override fun onCopyTextToClipboard(session: TerminalSession, text: String) = Unit
        override fun onPasteTextFromClipboard(session: TerminalSession) = Unit
        override fun onBell(session: TerminalSession) = Unit
        override fun onColorsChanged(session: TerminalSession) = Unit
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun getTerminalCursorStyle(): Int = 0
        override fun logError(tag: String, message: String) = Unit
        override fun logWarn(tag: String, message: String) = Unit
        override fun logInfo(tag: String, message: String) = Unit
        override fun logDebug(tag: String, message: String) = Unit
        override fun logVerbose(tag: String, message: String) = Unit
        override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) = Unit
        override fun logStackTrace(tag: String, e: Exception) = Unit
    }

    private fun texto(session: TerminalSession): String =
        session.emulator?.screen?.transcriptText ?: ""

    private fun esperar(session: TerminalSession, textoEsperado: String, limiteMs: Long = 20_000): String {
        val inicio = System.currentTimeMillis()
        var actual = ""
        while (System.currentTimeMillis() - inicio < limiteMs) {
            actual = texto(session)
            if (actual.contains(textoEsperado)) return actual
            Thread.sleep(150)
        }
        return actual
    }

    @Test
    fun elPtyEjecutaLaCliEnEspanolDentroDeLaApp() {
        val context: Context =
            InstrumentationRegistry.getInstrumentation().targetContext
        // Las pruebas anteriores dejan tareas completadas: se limpian para que
        // la salida de «estado» sea determinista.
        File(context.filesDir, "terminal/tareas").listFiles()?.forEach { it.deleteRecursively() }
        val spec = TerminalEnvironment.prepare(context)
        val sesion = AtomicReference<TerminalSession?>()

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val session = TerminalSession(
                spec.shell,
                spec.cwd,
                arrayOf("-i"),
                spec.env,
                4000,
                client
            )
            session.updateSize(80, 24, 8, 16)
            sesion.set(session)
        }

        val session = requireNotNull(sesion.get()) { "No se creó la sesión" }
        try {
            val banner = esperar(session, "sticker>")
            assertTrue("El intérprete no arrancó:\n$banner", banner.contains("sticker>"))
            assertTrue(
                "El perfil no se cargó:\n$banner",
                banner.contains("LABORATORIO")
            )

            session.write("sticker ayuda\r")
            val ayuda = esperar(session, "CÓDIGOS DE SALIDA")
            assertTrue("La CLI no respondió:\n$ayuda", ayuda.contains("sticker audio analizar"))
            assertTrue("Falta la ayuda en español:\n$ayuda", ayuda.contains("PARÁMETROS"))

            session.write("sticker audio estado\r")
            val estado = esperar(session, "No hay tareas registradas.")
            assertTrue("Estado de audio ausente:\n$estado", estado.contains("TAREAS DEL MOTOR DE AUDIO"))
            assertTrue("Estado de audio ausente:\n$estado", estado.contains("No hay tareas registradas."))

            session.write("echo PTY_REAL_OK\r")
            val eco = esperar(session, "PTY_REAL_OK")
            assertTrue("Sin eco del PTY:\n$eco", eco.contains("PTY_REAL_OK"))
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                session.finishIfRunning()
            }
        }
    }
}
