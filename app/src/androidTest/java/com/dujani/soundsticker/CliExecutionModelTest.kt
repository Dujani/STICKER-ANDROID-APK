package com.dujani.soundsticker

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Determina cómo invocar la CLI `sticker` desde la terminal cuando los archivos
 * de `filesDir` no se pueden ejecutar (W^X de Android 16).
 */
@RunWith(AndroidJUnit4::class)
class CliExecutionModelTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private val home = File(context.filesDir, "cli-probe")

    @After
    fun cleanup() {
        home.deleteRecursively()
    }

    private fun write(name: String, content: String): File {
        val file = File(home, name)
        file.parentFile?.mkdirs()
        file.writeText(content)
        file.setExecutable(true, true)
        return file
    }

    @Test
    fun invocaScriptConInterpreteExplicito() {
        val script = write("sticker.sh", "#!/system/bin/sh\necho CLI_OK \"$@\"\n")
        val process = ProcessBuilder("/system/bin/sh", script.absolutePath, "ayuda")
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        assertTrue("salida: $output", process.waitFor() == 0)
        assertTrue("salida: $output", output.contains("CLI_OK ayuda"))
    }

    @Test
    fun funcionDeShellViaEnvEnSesionInteractiva() {
        val script = write("bin/sticker.sh", "#!/system/bin/sh\necho CLI_FN_OK \"$@\"\n")
        val profile = write(
            "profile.sh",
            "sticker() { /system/bin/sh '${script.absolutePath}' \"$@\"; }\n"
        )
        val process = ProcessBuilder("/system/bin/sh", "-i")
            .apply {
                environment()["ENV"] = profile.absolutePath
                environment()["PS1"] = "$ "
            }
            .redirectErrorStream(true)
            .start()
        process.outputStream.write("sticker prueba\n".toByteArray())
        process.outputStream.write("exit\n".toByteArray())
        process.outputStream.flush()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        assertTrue("salida: $output", output.contains("CLI_FN_OK prueba"))
    }
}
