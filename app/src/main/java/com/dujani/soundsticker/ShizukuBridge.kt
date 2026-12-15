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

    /** Métodos permitidos (91): el nombre nunca llega crudo a un archivo. */
    val METODOS = setOf(
        "estado", "props", "logcat", "prefs", "diagnostico",
        "panel", "pedir", "shell"
    )

    private const val MAX_SALIDA = 512 * 1024
    private const val CADUCIDAD_MS = 24L * 60 * 60 * 1000
    private const val CADUCIDAD_DIAGNOSTICO_MS = 7L * 24 * 60 * 60 * 1000

    fun ejecutar(
        context: Context,
        method: String,
        arg: String?,
        nonce: String? = null
    ): Pair<Int, File> {
        val metodo = method.takeIf { it in METODOS }
        val salida = try {
            when (metodo) {
                "estado" -> ShizukuEngine.estado(context)
                "props" -> ShizukuEngine.props(arg)
                "logcat" -> ShizukuEngine.logcatWhatsApp(arg?.toIntOrNull() ?: 500)
                "prefs" -> ShizukuEngine.prefs(context)
                "diagnostico" -> ShizukuEngine.diagnostico(context)
                "panel" -> abrirPanel(context, solicitar = arg == "true")
                "pedir" -> abrirPanel(context, solicitar = true)
                "shell" -> ShizukuEngine.shellSeguro(arg ?: "")
                else -> "ERROR: método desconocido."
            }
        } catch (t: Throwable) {
            "ERROR: ${t.message ?: t.javaClass.simpleName}"
        }

        val carpeta = File(context.filesDir, "terminal/registros")
        carpeta.mkdirs()
        limpiarRegistros(carpeta)
        // Nonce por orden (88): la terminal espera este archivo exacto;
        // una salida vieja jamás se lee como resultado nuevo.
        val sufijo = nonce?.takeIf { it.matches(Regex("[A-Za-z0-9-]{8,64}")) }
            ?.let { "-$it" } ?: ""
        val archivo = File(carpeta, "shizuku-${metodo ?: "invalido"}$sufijo.txt")
        val texto = if (salida.length > MAX_SALIDA) {
            salida.take(MAX_SALIDA) + "\n… salida truncada a 512 KB.\n"
        } else salida
        // 123: errores internos como éxito, no. Si alguna sección trae
        // «ERROR:» el resultado es PARCIAL explícito (código 2) y se
        // declara en la primera línea; error total = código 1.
        val lineasError = texto.lineSequence()
            .count { it.startsWith("ERROR:") }
        val codigo = when {
            texto.startsWith("ERROR:") -> 1
            lineasError > 0 -> 2
            else -> 0
        }
        val textoFinal = if (codigo == 2) {
            "ESTADO: PARCIAL — $lineasError sección(es) con error " +
                "interno; el resto es válido.\n\n" + texto
        } else {
            texto
        }
        val temporal = File(carpeta, archivo.name + ".tmp")
        temporal.writeText(textoFinal)
        java.nio.file.Files.move(
            temporal.toPath(), archivo.toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING
        )
        return codigo to archivo
    }

    /** Registros sensibles con caducidad (91), no eternos. */
    private fun limpiarRegistros(carpeta: File) {
        val ahora = System.currentTimeMillis()
        carpeta.listFiles()?.forEach { archivo ->
            if (!archivo.isFile) return@forEach
            val edad = ahora - archivo.lastModified()
            val caduca = when {
                archivo.name.startsWith("shizuku-") -> edad > CADUCIDAD_MS
                archivo.name == "diagnostico-shizuku.txt" ->
                    edad > CADUCIDAD_DIAGNOSTICO_MS
                else -> false
            }
            if (caduca) runCatching { archivo.delete() }
        }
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
