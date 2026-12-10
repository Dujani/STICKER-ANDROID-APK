package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import java.io.File

/**
 * Lógica compartida por el proveedor (ADB) y el receptor (terminal, mismo UID).
 * Escribe siempre un archivo para que la terminal pueda leer la salida sin
 * depender del formato de un Bundle.
 */
object ShizukuBridge {

    fun ejecutar(context: Context, method: String, arg: String?): Pair<Int, File> {
        val salida = try {
            when (method) {
                "estado" -> ShizukuEngine.estado(context)
                "props" -> ShizukuEngine.props(arg)
                "logcat" -> ShizukuEngine.logcatWhatsApp(arg?.toIntOrNull() ?: 500)
                "prefs" -> ShizukuEngine.prefs(context)
                "diagnostico" -> ShizukuEngine.diagnostico(context)
                "panel" -> abrirPanel(context, solicitar = arg == "true")
                "pedir" -> abrirPanel(context, solicitar = true)
                "shell" -> ShizukuEngine.shellSeguro(arg ?: "")
                else -> "ERROR: método desconocido: $method"
            }
        } catch (t: Throwable) {
            "ERROR: ${t.message ?: t.javaClass.simpleName}"
        }

        val archivo = File(context.filesDir, "terminal/registros/shizuku-$method.txt")
        archivo.parentFile?.mkdirs()
        archivo.writeText(salida)
        val codigo = if (salida.startsWith("ERROR:")) 1 else 0
        return codigo to archivo
    }

    /**
     * Abre la pantalla de diagnóstico desde el proceso de la app. `am start`
     * no puede abrirla desde la terminal (el comando `am` se identifica como
     * com.android.shell y Android rechaza el paquete), pero el receptor y el
     * proveedor sí corren con el UID de la app.
     */
    private fun abrirPanel(context: Context, solicitar: Boolean): String {
        val intent = Intent(context, ShizukuActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("solicitar", solicitar)
        }
        context.startActivity(intent)
        return "Pantalla de Shizuku abierta." +
            if (solicitar) "\nSe pedirá el permiso si aún no está concedido." else ""
    }
}
