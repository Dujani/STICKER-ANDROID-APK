package com.dujani.soundsticker

import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Puente único con Shizuku.
 *
 * Shizuku se inicia con ADB (UID 2000) o con root (UID 0). Con ADB se pueden
 * leer propiedades, `logcat`, `dumpsys`, `settings` y `appops`; con root
 * además se pueden leer las preferencias privadas de otras apps. Este objeto
 * no simula privilegios: informa del UID real y falla con un mensaje claro
 * cuando el permiso o el servicio no están disponibles.
 */
object ShizukuEngine {

    const val PAQUETE = "moe.shizuku.privileged.api"
    const val CODIGO_PERMISO = 4201

    data class Resultado(val codigo: Int, val salida: String)

    /** Paquete instalado, aunque el servicio esté detenido. */
    fun instalado(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PAQUETE, 0)
        true
    } catch (_: Throwable) {
        false
    }

    fun disponible(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun permisoConcedido(): Boolean = try {
        disponible() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    /** Espera breve a que el proveedor de Shizuku entregue el binder. */
    fun esperarBinder(esperaMs: Long = 2000): Boolean {
        if (disponible()) return true
        val pestillo = CountDownLatch(1)
        val escucha = Shizuku.OnBinderReceivedListener { pestillo.countDown() }
        return try {
            Shizuku.addBinderReceivedListenerSticky(escucha)
            pestillo.await(esperaMs, TimeUnit.MILLISECONDS)
            disponible()
        } catch (_: Throwable) {
            false
        } finally {
            try {
                Shizuku.removeBinderReceivedListener(escucha)
            } catch (_: Throwable) {
                // Sin binder no hay nada que quitar.
            }
        }
    }

    /**
     * Lanza la solicitud real de permiso. Shizuku muestra su propio diálogo;
     * el resultado llega a [Shizuku.OnRequestPermissionResultListener].
     */
    fun solicitarPermiso(codigo: Int = CODIGO_PERMISO) {
        if (!disponible()) {
            throw IllegalStateException(
                "El servicio de Shizuku no está iniciado. Abre Shizuku y pulsa Iniciar."
            )
        }
        Shizuku.requestPermission(codigo)
    }

    fun estado(context: Context): String {
        esperarBinder()
        val sb = StringBuilder()
        sb.appendLine("SHIZUKU")
        sb.appendLine("────────────────────────────────────────")
        sb.appendLine("Paquete:        ${if (instalado(context)) "instalado" else "no instalado"}")
        sb.appendLine("Servicio:       ${if (disponible()) "activo" else "detenido"}")
        if (disponible()) {
            val uid = try {
                Shizuku.getUid()
            } catch (_: Throwable) {
                -1
            }
            val version = try {
                Shizuku.getVersion()
            } catch (_: Throwable) {
                -1
            }
            sb.appendLine("Privilegio:     ${when (uid) {
                0 -> "ROOT (UID 0)"
                2000 -> "ADB (UID 2000)"
                else -> "UID $uid"
            }}")
            sb.appendLine("Versión API:    $version")
            sb.appendLine("Permiso app:    ${if (permisoConcedido()) "CONCEDIDO" else "DENEGADO"}")
            if (permisoConcedido()) {
                sb.appendLine("Puede leer:     getprop, logcat, dumpsys, settings, appops")
                if (uid == 0) {
                    sb.appendLine("Puede leer:     /data/data de otras apps (root)")
                } else {
                    sb.appendLine("No puede leer:  /data/data de otras apps (Shizuku con ADB)")
                }
            }
        } else {
            sb.appendLine("Permiso app:    sin servicio")
            sb.appendLine("Acción:         abre Shizuku y pulsa Iniciar, o ejecuta")
            sb.appendLine("                adb shell /data/local/tmp/shizuku")
        }
        return sb.toString()
    }

    fun ejecutar(comando: String, timeoutMs: Long = 25_000): Resultado {
        if (!esperarBinder()) {
            return Resultado(2, "ERROR: Shizuku no está iniciado.")
        }
        if (!permisoConcedido()) {
            return Resultado(3, "ERROR: la app no tiene permiso de Shizuku.")
        }
        val binder = try {
            Shizuku.getBinder()
        } catch (_: Throwable) {
            null
        } ?: return Resultado(2, "ERROR: Shizuku no entregó el binder.")

        return try {
            val servicio = IShizukuService.Stub.asInterface(binder)
            // Se captura stderr dentro de stdout para no bloquear la tubería.
            val remoto = servicio.newProcess(
                arrayOf("/system/bin/sh", "-c", "{ $comando\n} 2>&1"),
                null,
                "/"
            )
            val vigilante = Thread {
                try {
                    Thread.sleep(timeoutMs)
                    if (remoto.alive()) remoto.destroy()
                } catch (_: Throwable) {
                    // El proceso ya terminó.
                }
            }
            vigilante.isDaemon = true
            vigilante.start()

            // Salida con tope (91): al superarlo se corta el proceso en
            // vez de cargar megabytes en memoria.
            val maxBytes = 512 * 1024
            val bufer = java.io.ByteArrayOutputStream()
            var truncada = false
            ParcelFileDescriptor.AutoCloseInputStream(remoto.inputStream)
                .use { entrada ->
                    val trozo = ByteArray(8192)
                    while (true) {
                        val n = entrada.read(trozo)
                        if (n < 0) break
                        if (bufer.size() + n > maxBytes) {
                            truncada = true
                            runCatching { remoto.destroy() }
                            break
                        }
                        bufer.write(trozo, 0, n)
                    }
                }
            val texto = bufer.toString(Charsets.UTF_8.name()) +
                if (truncada) "\n… salida truncada a 512 KB.\n" else ""
            val codigo = try {
                remoto.waitFor()
            } catch (_: Throwable) {
                -1
            } finally {
                vigilante.interrupt()
            }
            Resultado(codigo, redactar(texto.ifBlank { "(sin salida)" }))
        } catch (t: Throwable) {
            Resultado(1, "ERROR: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun filtroPorDefecto(): String =
        "ro\\.product|ro\\.build|ro\\.boot|ro\\.vendor|ro\\.system|ro\\.apex|" +
            "ro\\.treble|ro\\.hardware|ro\\.board|ro\\.virtual|ro\\.debuggable"

    fun props(filtro: String? = null): String {
        // El filtro se aplica en Kotlin sobre la salida de getprop: nunca se
        // interpola en un shell, así una comilla no puede inyectar comandos.
        val patron = filtro?.takeIf { it.isNotBlank() } ?: filtroPorDefecto()
        val regex = try {
            Regex(patron, RegexOption.IGNORE_CASE)
        } catch (_: Throwable) {
            return "ERROR: filtro de propiedades no válido."
        }
        val principal = ejecutar("getprop").salida.lineSequence()
            .filter { regex.containsMatchIn(it) }
            .sorted()
            .joinToString("\n")
        val ab = listOf(
            "ro.boot.slot_suffix", "ro.build.ab_update", "ro.product.name"
        ).joinToString("\n") { clave ->
            "$clave=" + ejecutar("getprop $clave").salida.trim()
        }
        return buildString {
            appendLine("PROPIEDADES (filtro: $patron)")
            appendLine("────────────────────────────────────────")
            appendLine(principal.ifBlank { "(sin coincidencias)" })
            appendLine()
            appendLine("A/B Y PRODUCTO")
            appendLine("────────────────────────────────────────")
            appendLine(ab)
        }
    }

    fun logcatWhatsApp(lineas: Int = 500): String {
        val n = lineas.coerceIn(50, 5000)
        val pids = ejecutar("pidof com.whatsapp; pidof com.whatsapp.w4b").salida
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it.all(Char::isDigit) }
        // `logcat -v time` incluye el PID entre paréntesis; se busca por
        // nombre, paquete y PID para no perder líneas con etiquetas genéricas.
        val porPid = pids.joinToString("|") { "\\([[:space:]]*$it\\)" }
        val extra = if (porPid.isNotBlank()) "|$porPid" else ""
        // Sin -t: se busca en todo el búfer, no solo en las últimas N
        // líneas, porque WhatsApp puede llevar horas sin escribir.
        val comando = "logcat -b all -d -v time | " +
            "grep -i -E 'whatsapp|com\\.whatsapp$extra' | tail -n $n"
        val r = ejecutar(comando)
        return buildString {
            appendLine("LOGCAT DE WHATSAPP (últimas $n líneas del búfer)")
            appendLine("────────────────────────────────────────")
            appendLine("PID(s): ${pids.joinToString(" ").ifBlank { "sin proceso activo" }}")
            appendLine()
            if (r.salida.isBlank() || r.salida == "(sin salida)") {
                appendLine("Sin líneas de WhatsApp en el búfer actual.")
                appendLine("Abre WhatsApp, reproduce un sticker y vuelve a intentarlo.")
            } else {
                appendLine(r.salida.trimEnd())
            }
        }
    }

    fun prefs(context: Context): String {
        val uid = try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            -1
        }
        val global = ejecutar("settings list global").salida
        val secure = ejecutar("settings list secure").salida
        val system = ejecutar("settings list system").salida
        val paquete = ejecutar("dumpsys package com.whatsapp | head -160").salida

        return buildString {
            appendLine("PREFERENCIAS Y AJUSTES")
            appendLine("────────────────────────────────────────")
            appendLine("Privilegio actual: UID $uid")
            appendLine()
            appendLine("Los valores de claves sensibles se ocultan con (oculto).")
            appendLine("== Ajustes globales ==")
            appendLine(redactar(global.lineSequence().take(80).joinToString("\n")).trimEnd())
            appendLine()
            appendLine("== Ajustes seguros ==")
            appendLine(redactar(secure.lineSequence().take(80).joinToString("\n")).trimEnd())
            appendLine()
            appendLine("== Ajustes del sistema ==")
            appendLine(redactar(system.lineSequence().take(80).joinToString("\n")).trimEnd())
            appendLine()
            appendLine("== Metadatos de WhatsApp ==")
            appendLine(paquete.trimEnd())
            appendLine()
            if (uid == 0) {
                appendLine("== Preferencias internas de WhatsApp (solo nombres de clave) ==")
                appendLine(
                    ejecutar(
                        "for f in /data/data/com.whatsapp/shared_prefs/*.xml; do " +
                            "[ -f \"\$f\" ] || continue; echo \"--- \$f\"; " +
                            "grep -o 'name=\"[^\"]*\"' \"\$f\" | head -80; done"
                    ).salida.trimEnd()
                )
            } else {
                appendLine("== Preferencias internas de WhatsApp ==")
                appendLine("No accesibles con Shizuku iniciado por ADB: el proceso corre")
                appendLine("como UID 2000 y Android no le permite leer /data/data/com.whatsapp.")
                appendLine("Con Shizuku iniciado con root (UID 0) esta sección mostraría los")
                appendLine("nombres de clave de shared_prefs. No se inventan valores.")
            }
        }
    }

    /**
     * Redacción general (91) para toda salida de Shizuku: pares
     * clave=valor sensibles, cabeceras de autorización y correos.
     */
    private fun redactar(texto: String): String {
        val sensibles = listOf(
            "number", "phone", "imei", "meid", "serial", "android_id", "mac",
            "ssid", "bluetooth", "account", "token", "secret", "password",
            "passwd", "pin", "auth", "cookie", "credential", "session"
        )
        val conLineas = texto.lineSequence().joinToString("\n") { linea ->
            val corte = linea.indexOf('=')
            if (corte > 0) {
                val clave = linea.substring(0, corte)
                if (sensibles.any { clave.contains(it, ignoreCase = true) }) {
                    "$clave=(oculto)"
                } else {
                    linea
                }
            } else {
                linea
            }
        }
        return conLineas
            .replace(
                Regex("(?i)(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}"),
                "$1 (oculto)"
            )
            .replace(
                Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
                "(correo oculto)"
            )
    }

    fun diagnostico(context: Context): String {
        val bateria = ejecutar("dumpsys battery | head -40").salida
        val termica = ejecutar("dumpsys thermalservice | head -60").salida
        val almacenamiento = ejecutar("df -h /data /storage/emulated/0 | head -10").salida
        val uptime = ejecutar("uptime").salida
        val whatsapp = ejecutar(
            "dumpsys package com.whatsapp | grep -E 'versionName|versionCode|" +
                "firstInstallTime|lastUpdateTime' | head -12"
        ).salida
        return buildString {
            appendLine(estado(context))
            appendLine()
            appendLine(props())
            appendLine()
            appendLine(logcatWhatsApp(300))
            appendLine()
            appendLine(prefs(context))
            appendLine()
            appendLine("ESTADO DEL DISPOSITIVO")
            appendLine("────────────────────────────────────────")
            appendLine("== WhatsApp ==")
            appendLine(whatsapp.trimEnd())
            appendLine("== Batería ==")
            appendLine(bateria.trimEnd())
            appendLine("== Térmica ==")
            appendLine(termica.trimEnd())
            appendLine("== Almacenamiento ==")
            appendLine(almacenamiento.trimEnd())
            appendLine("== Uptime ==")
            appendLine(uptime.trimEnd())
        }
    }

    /**
     * Comandos de solo lectura permitidos desde la terminal. Se rechaza
     * cualquier cosa que pueda modificar el dispositivo.
     */
    fun shellSeguro(comando: String): String {
        val limpio = comando.trim()
        if (limpio.isEmpty()) return "ERROR: falta el comando."
        // Sin metacaracteres de shell en absoluto: nada de ; & | $ ` < >
        // comillas, paréntesis, saltos ni sustituciones. Cada token se
        // valida contra una lista blanca y el comando se reconstruye con
        // tokens citados, así «getprop; rm …» o «$(…)» no pueden colarse.
        if (limpio.any { it in ";|&$`<>(){}\\\"'\n\r*?~#!" }) {
            return "ERROR: comando no permitido (metacaracteres de shell). " +
                "Solo lectura, un comando simple sin tuberías ni redirecciones."
        }
        val tokens = limpio.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val tokenSeguro = Regex("^[A-Za-z0-9._/:=@%+,-]+$")
        if (tokens.isEmpty() || tokens.any { !tokenSeguro.matches(it) }) {
            return "ERROR: argumentos no permitidos."
        }
        val permitidos = listOf(
            "getprop", "logcat", "dumpsys", "settings list", "settings get",
            "pm list", "pm path", "appops get", "ps", "top", "df", "du",
            "ls", "cat /proc", "cat /sys", "wm size", "wm density",
            "ip addr", "ifconfig", "uptime", "date", "id", "whoami", "uname"
        )
        val base = permitidos.firstOrNull {
            limpio == it || limpio.startsWith("$it ")
        } ?: return "ERROR: comando no permitido. Solo lectura: " +
            permitidos.joinToString(", ")
        val resto = tokens.drop(base.split(" ").size)
        // Validación por comando de los argumentos que quedan.
        val errorArgumentos: String? = when (base) {
            "cat /proc", "cat /sys" ->
                if (resto.size != 1 || resto[0].contains("..")) {
                    "cat solo acepta una ruta bajo /proc o /sys sin «..»."
                } else null
            "ls", "du" ->
                if (resto.any {
                        it.contains("..") ||
                            (it.startsWith("/") &&
                                !listOf("/sdcard", "/storage", "/proc", "/sys",
                                    "/system", "/data/local/tmp")
                                    .any { raiz -> it == raiz || it.startsWith("$raiz/") })
                    }) {
                    "$base solo acepta rutas públicas del sistema."
                } else null
            "settings list" ->
                if (resto.size != 1 ||
                    resto[0] !in listOf("global", "secure", "system")) {
                    "settings list exige global, secure o system."
                } else null
            "settings get" ->
                if (resto.size != 2 ||
                    resto[0] !in listOf("global", "secure", "system") ||
                    !Regex("^[A-Za-z0-9_.-]+$").matches(resto[1])) {
                    "settings get exige espacio y clave válidos."
                } else null
            "pm list", "pm path", "appops get" ->
                if (resto.any { !Regex("^[A-Za-z0-9_.-]+$").matches(it) }) {
                    "Solo nombres de paquete/clave válidos."
                } else null
            "dumpsys" ->
                if (resto.size > 2 ||
                    resto.any { !Regex("^[A-Za-z0-9_.-]+$").matches(it) }) {
                    "dumpsys solo acepta el nombre del servicio."
                } else null
            "getprop" ->
                if (resto.size > 1 ||
                    resto.any { !Regex("^[A-Za-z0-9_.-]+$").matches(it) }) {
                    "getprop solo acepta una clave."
                } else null
            else -> null
        }
        if (errorArgumentos != null) return "ERROR: $errorArgumentos"
        // Reconstruido solo con tokens validados y citados.
        val reconstruido = tokens.joinToString(" ") { "'$it'" }
        val resultado = ejecutar(reconstruido)
        // 123: el código real no se pierde; un fallo no se presenta
        // como salida buena.
        return if (resultado.codigo != 0 &&
            !resultado.salida.startsWith("ERROR:")
        ) {
            "ERROR: el comando terminó con código ${resultado.codigo}.\n" +
                resultado.salida
        } else {
            resultado.salida
        }
    }

    fun guardarDiagnostico(context: Context): File {
        val destino = File(context.filesDir, "terminal/registros/diagnostico-shizuku.txt")
        destino.parentFile?.mkdirs()
        destino.writeText(diagnostico(context))
        return destino
    }
}
