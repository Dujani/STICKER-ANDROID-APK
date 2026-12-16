package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Consistencia entre el panel visual «COMANDOS» y la ayuda real de la CLI.
 *
 * Impide que el panel ofrezca botones con comandos inventados o desfasados:
 * cada comando visible debe estar documentado por `sticker ayuda`.
 */
@RunWith(AndroidJUnit4::class)
class TerminalPanelsTest {

    private lateinit var spec: TerminalEnvironment.Spec

    @Before
    fun preparar() {
        // sticker.sh ejecuta el Node ARM64 empaquetado: sin guarda
        // esta clase fallaba en x86_64 en vez de omitirse.
        EntornoPrueba.requiereArm64()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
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
    fun todosLosComandosDelPanelEstanDocumentadosEnLaAyuda() {
        val comandos = comandosDelPanel().map { it.trim() }
        assertTrue("El panel no ofrece ningún comando", comandos.isNotEmpty())

        for (comando in comandos) {
            val partes = comando.split(Regex("\\s+"))
            assertEquals("Comando fuera de la CLI: $comando", "sticker", partes[0])

            val tema = when (partes.getOrNull(1)) {
                "audio" -> "audio"
                "video" -> "video"
                "whatsapp" -> "whatsapp"
                "texto" -> "texto"
                else -> null
            }
            val ayuda = if (tema == null) sticker("ayuda") else sticker("ayuda", tema)
            assertEquals("La ayuda falló para $comando", 0, ayuda.codigo)

            val firma = when {
                partes.getOrNull(1) == "ayuda" -> "sticker ayuda"
                partes.size >= 3 -> "sticker ${partes[1]} ${partes[2]}"
                else -> "sticker ${partes.getOrNull(1) ?: ""}"
            }
            assertTrue(
                "El panel ofrece «$comando» pero la ayuda no documenta «$firma»",
                ayuda.salida.contains(firma)
            )
        }
    }
}
