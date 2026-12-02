package com.dujani.soundsticker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Sesión de WhatsApp en segundo plano.
 *
 * WhatsApp ya conserva la vinculación en el almacén privado, pero una sesión
 * de Baileys solo recibe mensajes mientras hay un proceso conectado. Este
 * servicio en primer plano mantiene ese proceso vivo aunque se cierre la
 * pantalla o la tarea reciente. No puede sobrevivir a «Forzar detención».
 */
object WhatsAppFondo {

    private const val PREFS = "whatsapp_fondo"
    private const val CLAVE_HABILITADO = "habilitado"

    @JvmStatic
    fun almacen(context: Context): File = File(context.filesDir, "terminal/whatsapp")

    @JvmStatic
    fun credenciales(context: Context): File = File(almacen(context), "auth/creds.json")

    /** Solo una sesión confirmada por WhatsApp cuenta como vinculada. */
    @JvmStatic
    fun vinculado(context: Context): Boolean {
        val archivo = credenciales(context)
        if (!archivo.isFile) return false
        return runCatching {
            JSONObject(archivo.readText()).optBoolean("registered", false)
        }.getOrDefault(false)
    }

    @JvmStatic
    fun habilitado(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(CLAVE_HABILITADO, true)

    private fun definirHabilitado(context: Context, valor: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(CLAVE_HABILITADO, valor).apply()
    }

    /** PID real del proceso Node que mantiene la conexión. */
    @JvmStatic
    fun pid(context: Context): Long? {
        val archivo = File(almacen(context), "daemon.pid")
        if (!archivo.isFile) return null
        val numero = archivo.readText().trim().toLongOrNull() ?: return null
        if (numero <= 0) return null
        return if (File("/proc/$numero").exists()) numero else null
    }

    @JvmStatic
    fun activo(context: Context): Boolean = pid(context) != null

    @JvmStatic
    fun iniciar(context: Context) {
        definirHabilitado(context, true)
        val intent = Intent(context, WhatsAppFondoService::class.java)
            .setAction(WhatsAppFondoService.ACCION_INICIAR)
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (t: Throwable) {
            // Android 12+ puede impedir el inicio si la app no está visible.
            Log.w("WhatsAppFondo", "No se pudo iniciar el servicio: ${t.message}")
        }
    }

    @JvmStatic
    fun detener(context: Context) {
        definirHabilitado(context, false)
        // No se usa stopService a secas: si hay un startForegroundService
        // recién pedido, Android exige que el servicio llame a
        // startForeground antes de morir o mata el proceso. Con la acción
        // DETENER el servicio siempre alcanza a subir a primer plano y
        // después se detiene solo.
        val intent = Intent(context, WhatsAppFondoService::class.java)
            .setAction(WhatsAppFondoService.ACCION_DETENER)
        try {
            context.startService(intent)
        } catch (_: Throwable) {
            // Sin servicio en ejecución y en segundo plano, startService no
            // está permitido: ahí stopService es seguro porque no hay ningún
            // arranque pendiente.
            context.stopService(Intent(context, WhatsAppFondoService::class.java))
        }
    }

    /**
     * Se llama al abrir la app. Respeta la decisión del usuario: si desactivó
     * el segundo plano, no se vuelve a iniciar solo.
     */
    @JvmStatic
    fun autoIniciar(context: Context) {
        if (!habilitado(context)) return
        if (!vinculado(context)) return
        if (activo(context)) return
        iniciar(context)
    }
}

class WhatsAppFondoService : Service() {

    companion object {
        const val ACCION_INICIAR = "com.dujani.soundsticker.WHATSAPP_FONDO_INICIAR"
        const val ACCION_DETENER = "com.dujani.soundsticker.WHATSAPP_FONDO_DETENER"
        private const val CANAL = "whatsapp_fondo"
        private const val ID = 4201
        private const val TAG = "WhatsAppFondo"
        private const val SALIDA_SIN_SESION = 3
        private const val SALIDA_SESION_CERRADA = 4
    }

    private val handler = Handler(Looper.getMainLooper())
    private val arrancando = AtomicBoolean(false)
    private var proceso: Process? = null
    private var hilo: Thread? = null
    private var detenido = false
    private var reintentos = 0
    private var ultimoTexto = ""

    override fun onCreate() {
        super.onCreate()
        crearCanal()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACCION_DETENER) {
            // Si esta orden llegara desde startForegroundService, Android
            // exige startForeground antes de parar; hacerlo evita el
            // ForegroundServiceDidNotStartInTimeException.
            subirPrimerPlano("Deteniendo…")
            detenerTodo()
            return START_NOT_STICKY
        }

        detenido = false
        subirPrimerPlano("Preparando la sesión…")

        if (!WhatsAppFondo.vinculado(this)) {
            actualizar("Sin sesión vinculada")
            detenerTodo()
            return START_NOT_STICKY
        }

        asegurarProceso()
        handler.removeCallbacks(refresco)
        handler.postDelayed(refresco, 1200)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Cerrar la tarea reciente no debe cortar la sesión vinculada.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        detenido = true
        handler.removeCallbacksAndMessages(null)
        matarProceso(esperar = false)
        super.onDestroy()
    }

    // ------------------------------------------------------------- arranque

    private fun asegurarProceso() {
        if (detenido) return
        val actual = proceso
        if (actual != null && actual.isAlive) return
        if (hilo?.isAlive == true) return
        // El proceso pudo sobrevivir a una recreación del servicio: no se
        // duplica la conexión, solo se retoma su notificación.
        if (WhatsAppFondo.pid(this) != null) {
            handler.post { actualizar(leerEstado()) }
            return
        }
        if (!arrancando.compareAndSet(false, true)) return

        hilo = Thread({
            try {
                arrancarNodo()
            } finally {
                arrancando.set(false)
            }
        }, "whatsapp-fondo-arranque").also { it.start() }
    }

    private fun arrancarNodo() {
        val spec = try {
            TerminalEnvironment.prepare(applicationContext)
        } catch (t: Throwable) {
            aviso("No se pudo preparar el entorno: ${t.message}")
            reintentar()
            return
        }
        if (detenido) return
        if (!WhatsAppFondo.vinculado(this)) {
            handler.post {
                actualizar("Sin sesión vinculada")
                detenerTodo()
            }
            return
        }

        val nodo = File(spec.nativeLib, "libnode.so")
        val motor = File(spec.home, "node/whatsapp.mjs")
        if (!nodo.isFile || !motor.isFile) {
            aviso("Falta el motor de WhatsApp en el APK.")
            reintentar()
            return
        }

        val carpeta = File(spec.home, "whatsapp")
        carpeta.mkdirs()
        val registro = File(carpeta, "fondo.log")
        if (registro.length() > 2_000_000L) {
            val anterior = File(carpeta, "fondo.anterior.log")
            anterior.delete()
            registro.renameTo(anterior)
        }

        val constructor = ProcessBuilder(nodo.absolutePath, motor.absolutePath, "fondo")
        constructor.directory(File(spec.home))
        constructor.redirectErrorStream(true)
        constructor.redirectOutput(ProcessBuilder.Redirect.appendTo(registro))
        val entorno = constructor.environment()
        entorno.clear()
        for (entrada in spec.env) {
            val corte = entrada.indexOf('=')
            if (corte > 0) {
                entorno[entrada.substring(0, corte)] = entrada.substring(corte + 1)
            }
        }

        try {
            val iniciado = constructor.start()
            proceso = iniciado
            reintentos = 0
            handler.post { actualizar("Conectando…") }
            val codigo = iniciado.waitFor()
            proceso = null
            if (detenido) return

            when (codigo) {
                SALIDA_SESION_CERRADA -> {
                    handler.post {
                        actualizar("Sesión cerrada desde el teléfono")
                        detenerTodo()
                    }
                }
                SALIDA_SIN_SESION -> {
                    handler.post {
                        actualizar("Sin sesión vinculada")
                        detenerTodo()
                    }
                }
                else -> reintentar()
            }
        } catch (t: Throwable) {
            proceso = null
            aviso("No se pudo iniciar el motor: ${t.message}")
            reintentar()
        }
    }

    private fun reintentar() {
        if (detenido) return
        reintentos = (reintentos + 1).coerceAtMost(8)
        val espera = (2000L shl (reintentos - 1)).coerceAtMost(60000L)
        handler.post {
            actualizar("Reintentando en ${espera / 1000} s…")
            handler.postDelayed({ asegurarProceso() }, espera)
        }
    }

    private fun matarProceso(esperar: Boolean = true) {
        val registrado = WhatsAppFondo.pid(this)
        val actual = proceso
        proceso = null
        try {
            actual?.destroy()
        } catch (_: Throwable) {
            /* el proceso ya había terminado */
        }
        if (registrado != null) {
            try {
                android.os.Process.sendSignal(registrado.toInt(), 15)
            } catch (_: Throwable) {
                /* sin permiso o ya terminó */
            }
        }
        if (actual == null || !esperar) return
        try {
            val hiloEspera = Thread {
                try {
                    if (!actual.waitFor(2500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        actual.destroyForcibly()
                    }
                } catch (_: Throwable) {
                    actual.destroyForcibly()
                }
            }
            hiloEspera.start()
            hiloEspera.join(3000)
        } catch (_: Throwable) {
            try {
                actual.destroyForcibly()
            } catch (_: Throwable) {
                /* ya había terminado */
            }
        }
    }

    private fun detenerTodo() {
        detenido = true
        handler.removeCallbacksAndMessages(null)
        Thread({
            matarProceso()
            handler.post {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }, "whatsapp-fondo-parada").start()
    }

    // ------------------------------------------------------- notificación

    private fun crearCanal() {
        val gestor = getSystemService(NotificationManager::class.java) ?: return
        val canal = NotificationChannel(
            CANAL,
            "Sesión de WhatsApp",
            NotificationManager.IMPORTANCE_LOW
        )
        canal.description = "Mantiene la sesión vinculada activa en segundo plano"
        canal.setShowBadge(false)
        gestor.createNotificationChannel(canal)
    }

    private fun construir(texto: String): android.app.Notification {
        val abrir = PendingIntent.getActivity(
            this,
            91,
            Intent(this, TerminalActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val parar = PendingIntent.getService(
            this,
            92,
            Intent(this, WhatsAppFondoService::class.java).setAction(ACCION_DETENER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_whatsapp_fondo)
            .setContentTitle("Sesión de WhatsApp")
            .setContentText(texto)
            .setContentIntent(abrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "DETENER", parar)
            .build()
    }

    private fun subirPrimerPlano(texto: String) {
        val notificacion = construir(texto)
        ultimoTexto = texto
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                startForeground(
                    ID,
                    notificacion,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
                )
            } catch (t: Throwable) {
                Log.w(TAG, "remoteMessaging no disponible: ${t.message}")
                startForeground(
                    ID,
                    notificacion,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            }
        } else {
            startForeground(ID, notificacion)
        }
    }

    private fun actualizar(texto: String) {
        if (texto == ultimoTexto) return
        // Se actualiza con startForeground, no con notify(): así Android
        // mantiene el servicio en primer plano y la notificación no pierde
        // el flag FOREGROUND_SERVICE al cambiar el texto.
        subirPrimerPlano(texto)
    }

    private fun aviso(texto: String) {
        Log.w(TAG, texto)
        handler.post { actualizar(texto) }
    }

    private val refresco = object : Runnable {
        override fun run() {
            if (detenido) return
            val vivo = WhatsAppFondo.activo(this@WhatsAppFondoService) ||
                proceso?.isAlive == true
            val texto = if (vivo) leerEstado() else "Detenido"
            actualizar(texto)

            if (texto.contains("SESIÓN CERRADA", ignoreCase = true) ||
                !WhatsAppFondo.vinculado(this@WhatsAppFondoService)
            ) {
                detenerTodo()
                return
            }
            if (!vivo) asegurarProceso()
            handler.postDelayed(this, 2500)
        }
    }

    private fun leerEstado(): String {
        val archivo = File(WhatsAppFondo.almacen(this), "conexion.json")
        if (!archivo.isFile) return "Conectando…"
        val datos = runCatching { JSONObject(archivo.readText()) }.getOrNull()
            ?: return "Conectando…"
        return when (datos.optString("estado")) {
            "conectado" -> {
                val mensajes = datos.optInt("mensajes", 0)
                "Conectado · $mensajes ${if (mensajes == 1) "mensaje" else "mensajes"}"
            }
            "iniciando" -> "Conectando…"
            "reconectando" -> "Reconectando…"
            "pausado" -> "En pausa (operación de la terminal)"
            "sesion-cerrada" -> "SESIÓN CERRADA DESDE EL TELÉFONO"
            "sin-sesion" -> "Sin sesión vinculada"
            else -> "Conectando…"
        }
    }
}
