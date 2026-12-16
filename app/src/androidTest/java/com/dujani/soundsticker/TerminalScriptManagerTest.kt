package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Regresión del error «No such file or directory» / código 127.
 *
 * La terminal integrada llama al JNI con `argv` sin anteponer el shell. Si se
 * pasaba `arrayOf("-c", comando)`, mksh interpretaba el comando como un nombre
 * de archivo y el guion nunca se ejecutaba. Estas pruebas comprueban la
 * escritura atómica, la validación previa y la ejecución real del guion.
 */
@RunWith(AndroidJUnit4::class)
class TerminalScriptManagerTest {

    private lateinit var context: Context
    private lateinit var tmp: File

    @Before
    fun preparar() {
        // Guarda primero: el orden entre varios @Before no está
        // garantizado y preparar() no debe correr en x86_64.
        EntornoPrueba.requiereArm64()
        context = InstrumentationRegistry.getInstrumentation().targetContext
        tmp = TerminalScriptManager.directorio(context)
    }

    @Test
    fun creaGuionCompletoValidadoYSinRestosParciales() {
        val contenido = "#!/system/bin/sh\nprintf 'hola\\n'\n"
        val guion = TerminalScriptManager.crear(context, "prueba-crear", contenido)

        assertTrue(guion.isFile)
        assertTrue(guion.length() > 0L)
        assertEquals(contenido, guion.readText())
        assertNull(TerminalScriptManager.validar(guion))
        // No debe quedar ningún archivo parcial de la escritura atómica.
        val parciales = tmp.listFiles()?.filter { it.name.contains("prueba-crear")
                && it.name.contains(".part") } ?: emptyList()
        assertTrue("Quedaron archivos parciales: $parciales", parciales.isEmpty())
    }

    @Test
    fun generaNombresUnicosAunqueCoincidaElMilisegundo() {
        val a = TerminalScriptManager.crear(context, "prueba-unica", "#!/system/bin/sh\n")
        val b = TerminalScriptManager.crear(context, "prueba-unica", "#!/system/bin/sh\n")
        assertFalse(a.absolutePath == b.absolutePath)
        assertTrue(a.isFile && b.isFile)
    }

    @Test
    fun validaDetectaArchivoInexistenteVacioYSinInterprete() {
        val inexistente = File(tmp, "no-existe-${System.currentTimeMillis()}.sh")
        val errorInexistente = TerminalScriptManager.validar(inexistente)
        assertNotNull(errorInexistente)
        assertTrue(errorInexistente!!.contains("no existe", ignoreCase = true))

        val vacio = File(tmp, "vacio-${System.currentTimeMillis()}.sh")
        FileOutputStream(vacio).use { }
        val errorVacio = TerminalScriptManager.validar(vacio)
        assertNotNull(errorVacio)
        assertTrue(errorVacio!!.contains("vacío", ignoreCase = true))

        val sinInterprete = File(tmp, "sin-int-${System.currentTimeMillis()}.sh")
        sinInterprete.writeText("echo hola\n")
        val errorSin = TerminalScriptManager.validar(sinInterprete)
        assertNotNull(errorSin)
        assertTrue(errorSin!!.contains("intérprete", ignoreCase = true))
    }

    @Test
    fun citarEscapaRutasConEspaciosYComillas() {
        assertEquals("'/ruta con espacios/x.sh'",
            TerminalScriptManager.citar("/ruta con espacios/x.sh"))
        assertEquals("'a'\\''b'", TerminalScriptManager.citar("a'b"))
    }

    @Test
    fun limpiezaRespetaGuionesRecientesYBorraSoloLosAntiguos() {
        val reciente = TerminalScriptManager.crear(context, "prueba-reciente",
            "#!/system/bin/sh\n")
        val antiguo = TerminalScriptManager.crear(context, "prueba-antiguo",
            "#!/system/bin/sh\n")
        antiguo.setLastModified(System.currentTimeMillis() - 7L * 60L * 60L * 1000L)

        TerminalScriptManager.limpiarAntiguos(context, setOf(reciente.absolutePath))

        assertTrue("El guion reciente no debe borrarse", reciente.isFile)
        assertFalse("El guion antiguo debe limpiarse", antiguo.isFile)
    }

    @Test
    fun laTerminalIntegradaEjecutaElGuionAutomaticoDeVerdad() {
        val marca = File(tmp, "terminal-ejecuto-${System.currentTimeMillis()}.out")
        val guion = TerminalScriptManager.crear(
            context, "prueba-terminal",
            "#!/system/bin/sh\nprintf 'TERMINAL-OK\\n' > '${marca.absolutePath}'\n"
        )
        val intent = Intent(context, TerminalActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(TerminalActivity.EXTRA_COMANDO, TerminalScriptManager.comando(guion))
            putExtra(TerminalActivity.EXTRA_SCRIPT, guion.absolutePath)
        }
        val escenario = ActivityScenario.launch<TerminalActivity>(intent)
        try {
            val limite = System.currentTimeMillis() + 45_000L
            while (!marca.isFile && System.currentTimeMillis() < limite) {
                Thread.sleep(250L)
            }
            assertTrue(
                "La terminal no ejecutó el guion (seguiría apareciendo código 127)",
                marca.isFile
            )
            assertEquals("TERMINAL-OK", marca.readText().trim())
            assertTrue("El guion debe seguir existiendo durante la sesión", guion.isFile)
        } finally {
            escenario.close()
            marca.delete()
            guion.delete()
        }
    }

    @Test
    fun reclamaLaEjecucionUnaSolaVezPorGuion() {
        val guion = TerminalScriptManager.crear(context, "prueba-reclamo",
            "#!/system/bin/sh\n")
        assertTrue("La primera ejecución debe reclamarse",
            TerminalScriptManager.reclamarEjecucion(context, guion))
        assertFalse("El mismo guion no debe reclamarse dos veces",
            TerminalScriptManager.reclamarEjecucion(context, guion))
        val otro = TerminalScriptManager.crear(context, "prueba-reclamo-2",
            "#!/system/bin/sh\n")
        assertTrue("Un guion nuevo sí debe reclamarse",
            TerminalScriptManager.reclamarEjecucion(context, otro))
    }

    @Test
    fun recrearLaActividadNoVuelveAEjecutarElMismoGuion() {
        val marca = File(tmp, "recreacion-${System.currentTimeMillis()}.out")
        val guion = TerminalScriptManager.crear(
            context, "prueba-recreacion",
            "#!/system/bin/sh\nprintf 'x\\n' >> '${marca.absolutePath}'\n"
        )
        val intent = Intent(context, TerminalActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(TerminalActivity.EXTRA_COMANDO, TerminalScriptManager.comando(guion))
            putExtra(TerminalActivity.EXTRA_SCRIPT, guion.absolutePath)
        }
        val escenario = ActivityScenario.launch<TerminalActivity>(intent)
        try {
            val limite = System.currentTimeMillis() + 45_000L
            while ((!marca.isFile || marca.readLines().isEmpty())
                && System.currentTimeMillis() < limite) {
                Thread.sleep(250L)
            }
            assertTrue("La primera ejecución no ocurrió", marca.isFile)
            assertEquals(1, marca.readLines().size)

            // Simula rotación / recreación: sin la reclamación, el guion se
            // volvería a lanzar y el mensaje se enviaría dos veces.
            escenario.recreate()
            Thread.sleep(6_000L)
            assertEquals(
                "Recrear la pantalla duplicó la ejecución del guion",
                1, marca.readLines().size
            )
        } finally {
            escenario.close()
            marca.delete()
            guion.delete()
        }
    }

    @Test
    fun laCliFuncionaTambienSinSesionInteractiva() {
        // `profile.sh` (y su función `sticker`) solo se carga con -i. En -c
        // hay que llamar a bin/sticker.sh; antes el botón de vinculación
        // terminaba con «sticker: not found» (127).
        TerminalActivity.sesionPrueba = null
        val intent = Intent(context, TerminalActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(TerminalActivity.EXTRA_COMANDO,
                TerminalScriptManager.comandoSticker("ayuda"))
        }
        val escenario = ActivityScenario.launch<TerminalActivity>(intent)
        try {
            val limite = System.currentTimeMillis() + 45_000L
            var sesion: com.termux.terminal.TerminalSession? = null
            while (System.currentTimeMillis() < limite) {
                sesion = TerminalActivity.sesionPrueba
                if (sesion != null && !sesion.isRunning) break
                Thread.sleep(250L)
            }
            assertNotNull("La terminal no inició la CLI", sesion)
            assertFalse("La CLI no terminó", sesion!!.isRunning)
            assertEquals(
                "La CLI no se encontró en sh -c (sticker: not found)",
                0, sesion.exitStatus
            )
        } finally {
            escenario.close()
        }
    }

    @Test
    fun noEjecutaNadaSiElGuionIndicadoNoExiste() {
        val marca = File(tmp, "no-debe-ejecutarse-${System.currentTimeMillis()}.out")
        val inexistente = File(tmp, "falta-${System.currentTimeMillis()}.sh")
        val intent = Intent(context, TerminalActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // Aunque el comando fuese válido, la validación previa debe
            // detener la ejecución porque el guion declarado no existe.
            putExtra(TerminalActivity.EXTRA_COMANDO,
                "printf 'MAL\\n' > '${marca.absolutePath}'")
            putExtra(TerminalActivity.EXTRA_SCRIPT, inexistente.absolutePath)
        }
        val escenario = ActivityScenario.launch<TerminalActivity>(intent)
        try {
            Thread.sleep(3_000L)
            assertFalse("No debe ejecutarse un comando con guion inexistente",
                marca.isFile)
        } finally {
            escenario.close()
            marca.delete()
        }
    }
}
