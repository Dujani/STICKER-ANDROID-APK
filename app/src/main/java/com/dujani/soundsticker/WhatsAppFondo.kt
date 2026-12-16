/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Sesión de WhatsApp en segundo plano.
 *
 * La decisión del usuario y el último estado real viven en DataStore. Este
 * objeto solo conserva los ayudantes de bajo nivel (credenciales, PID y
 * arranque) para no romper a los consumidores existentes; la lógica de
 * estados y verificación está en [WhatsAppFondoManager].
 */
object WhatsAppFondo {

    @JvmStatic
    fun almacen(context: Context): File = File(context.filesDir, "terminal/whatsapp")

    @JvmStatic
    fun credenciales(context: Context): File = File(almacen(context), "auth/creds.json")

    /** Solo una sesión confirmada por WhatsApp cuenta como vinculada. */
    @JvmStatic
    fun vinculado(context: Context): Boolean {
        val archivo = credenciales(context)
        if (!archivo.isFile || archivo.length() == 0L) return false
        return runCatchingSeguro {
            JSONObject(archivo.leerTextoConTope(65_536) ?: return@runCatchingSeguro false)
                .optBoolean("registered", false)
        }.getOrDefault(false)
    }

    @JvmStatic
    fun deseado(context: Context): Boolean = WhatsAppFondoStore.deseado(context)

    @JvmStatic
    fun habilitado(context: Context): Boolean = WhatsAppFondoStore.deseado(context)

    /** PID real del proceso Node que mantiene la conexión. */
    @JvmStatic
    fun pid(context: Context): Long? {
        val archivo = File(almacen(context), "daemon.pid")
        if (!archivo.isFile) return null
        val numero = archivo.leerTextoConTope(4096)?.trim()?.toLongOrNull()
            ?: return null
        if (numero <= 0) return null
        if (!File("/proc/$numero").exists()) return null
        // Tras un reinicio el PID guardado puede pertenecer a otro proceso.
        // Se comprueba la línea de comandos real, igual que hace el motor.
        val linea = runCatchingSeguro {
            File("/proc/$numero/cmdline").readText()
                .replace('\u0000', ' ')
                .trim()
        }.getOrNull() ?: return null
        if (linea.isEmpty()) return null
        if (!linea.contains("whatsapp.mjs") || !linea.contains("fondo")) return null
        return numero
    }

    @JvmStatic
    fun activo(context: Context): Boolean = pid(context) != null

    /**
     * Arranque síncrono para la interfaz y las pruebas existentes. La
     * verificación de «ACTIVADO» no ocurre aquí: la hace el servicio y el
     * administrador cuando el PID y la conexión existen de verdad.
     */
    @JvmStatic
    fun iniciar(context: Context) {
        WhatsAppFondoStore.iniciar(context)
        WhatsAppFondoStore.guardarAsync(context) {
            it.copy(
                deseado = true,
                recuperacion = true,
                ultimoEstado = EstadoSegundoPlano.INICIANDO.name,
                ultimoError = "",
                ultimaComprobacion = System.currentTimeMillis(),
                ultimoIntento = System.currentTimeMillis()
            )
        }
        if (!vinculado(context)) {
            WhatsAppFondoManager.publicar(
                context,
                forzarEstado = EstadoSegundoPlano.DETENIDO,
                detalle = "Sin sesión vinculada: no se inicia el segundo plano.",
                error = ""
            )
            return
        }
        ArranqueJob.programar(context)
        if (!PermisosApp.notificaciones(context)) {
            WhatsAppFondoManager.publicar(
                context,
                forzarEstado = EstadoSegundoPlano.PENDIENTE_PERMISOS,
                detalle = "Falta el permiso de notificaciones (Android 13+).",
                error = "Permiso de notificaciones no concedido."
            )
            return
        }
        WhatsAppFondoManager.publicar(
            context,
            forzarEstado = EstadoSegundoPlano.INICIANDO,
            detalle = "Iniciando el servicio en primer plano…",
            error = ""
        )
        val intent = WhatsAppFondoService.intentPara(
            context, WhatsAppFondoService.ACCION_INICIAR
        )
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            Log.w("WhatsAppFondo", "No se pudo iniciar el servicio: ${t.message}", t)
            WhatsAppFondoManager.marcarError(
                context,
                "No se pudo iniciar el servicio: ${t.message}"
            )
        }
    }

    /**
     * Detención síncrona. Desactiva primero la recuperación, para que ni el
     * arranque ni una recreación del servicio lo vuelvan a iniciar.
     */
    @JvmStatic
    fun detener(context: Context) {
        WhatsAppFondoStore.iniciar(context)
        ArranqueJob.cancelar(context)
        WhatsAppFondoStore.guardarAsync(context) {
            it.copy(
                deseado = false,
                eleccionExpresa = true,
                recuperacion = false,
                ultimoEstado = EstadoSegundoPlano.DETENIENDO.name,
                ultimaComprobacion = System.currentTimeMillis()
            )
        }
        val intent = WhatsAppFondoService.intentPara(
            context, WhatsAppFondoService.ACCION_DETENER
        )
        try {
            context.startService(intent)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            runCatchingSeguro {
                context.stopService(WhatsAppFondoService.intentPara(context))
            }
        }
        pid(context)?.let { numero ->
            runCatchingSeguro { android.os.Process.sendSignal(numero.toInt(), 15) }
        }
        runCatchingSeguro {
            val gestor = context.getSystemService(NotificationManager::class.java)
            gestor?.cancel(WhatsAppFondoService.ID)
        }
    }

    /**
     * Se llama al abrir la app. Respeta la decisión del usuario: si desactivó
     * el segundo plano, no se vuelve a iniciar solo.
     */
    @JvmStatic
    fun autoIniciar(context: Context) {
        WhatsAppFondoStore.iniciar(context)
        // Exento del modo OFFLINE: si el usuario activó el segundo
        // plano, se recupera también en OFFLINE.
        if (!habilitado(context)) return
        if (!vinculado(context)) return
        if (!PermisosApp.notificaciones(context)) {
            WhatsAppFondoManager.publicar(
                context,
                forzarEstado = EstadoSegundoPlano.PENDIENTE_PERMISOS,
                detalle = "Falta el permiso de notificaciones (Android 13+).",
                error = "Permiso de notificaciones no concedido."
            )
            return
        }
        if (WhatsAppFondoManager.servicioActivo(context) && activo(context)) return
        iniciar(context)
    }
}

class WhatsAppFondoService : Service() {

    companion object {
        val ACCION_INICIAR = BuildConfig.APPLICATION_ID + ".WHATSAPP_FONDO_INICIAR"
        val ACCION_DETENER = BuildConfig.APPLICATION_ID + ".WHATSAPP_FONDO_DETENER"
        const val CANAL = "whatsapp_fondo"
        const val ID = 4201
        private const val TAG = "WhatsAppFondo"
        private const val SALIDA_SIN_SESION = 6
        private const val SALIDA_SESION_CERRADA = 7

        @Volatile
        var activa: Boolean = false
            private set

        /**
         * Único intent del servicio: explícito, con componente exacto.
         * Arrancar y detener usan siempre esta factoría, de modo que
         * stopService recibe el mismo componente que se arrancó (nunca
         * una instancia suelta que no coincida con nada).
         */
        fun intentPara(context: Context, accion: String? = null): Intent =
            Intent(context, WhatsAppFondoService::class.java).apply {
                if (accion != null) setAction(accion)
            }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val arrancando = AtomicBoolean(false)
    private val persistencia = CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErroresAlcance("fondo-persistencia"))
    private var proceso: Process? = null
    private var hilo: Thread? = null
    private var detenido = false
    private var reintentos = 0
    // Backoff real (86): instante del próximo reintento permitido e
    // inicio del proceso actual para medir cuánto vivió.
    @Volatile private var proximoReintento = 0L
    @Volatile private var inicioProceso = 0L
    private var ultimoTexto = ""
    private var ultimoEstadoPublicado = ""
    private var receptorApagado: BroadcastReceiver? = null
    // Generación de arranque: cada iniciar/detener la incrementa; un
    // hilo de arranque de una generación vieja no lanza proceso ni
    // publica estados tras una detención posterior.
    private val generacion = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var ultimoStartId = 0
    private val candadoCicloVida = Any()

    override fun onCreate() {
        super.onCreate()
        activa = true
        WhatsAppFondoStore.iniciar(this)
        OrdenesTerminalFondo.iniciar(this)
        crearCanal()
        // El trabajo inmediato queda pendiente antes de apagar y el sistema
        // lo ejecuta al arrancar, sin depender de BOOT_COMPLETED.
        receptorApagado = object : BroadcastReceiver() {
            override fun onReceive(contexto: Context?, intencion: Intent?) {
                val accion = intencion?.action ?: return
                val apagado = accion == Intent.ACTION_SHUTDOWN
                val prueba = BuildConfig.DEBUG &&
                    accion == BuildConfig.APPLICATION_ID + ".PRUEBA_APAGADO"
                if (!apagado && !prueba) return
                // 60 s: suficiente para que el apagado termine antes de que
                // el trabajo se ejecute y se consuma.
                ArranqueJob.programarInmediato(this@WhatsAppFondoService, 60_000L)
                WhatsAppFondoManager.registrarArranque(
                    this@WhatsAppFondoService,
                    "APAGADO: recibido $accion."
                )
            }
        }
        runCatchingSeguro {
            ContextCompat.registerReceiver(
                this,
                receptorApagado,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SHUTDOWN)
                    if (BuildConfig.DEBUG) {
                        addAction(BuildConfig.APPLICATION_ID + ".PRUEBA_APAGADO")
                    }
                },
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        // Latido: mientras el servicio vive queda siempre un trabajo
        // persistente pendiente, aunque el ROM no entregue ACTION_SHUTDOWN.
        ArranqueJob.programarInmediato(this, ArranqueJob.LATENCIA_CORAZON_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ultimoStartId = startId
        WhatsAppFondoStore.iniciar(this)
        if (intent?.action == ACCION_DETENER) {
            // Si esta orden llegara desde startForegroundService, Android
            // exige startForeground antes de parar.
            subirPrimerPlano("Deteniendo…")
            // El botón DETENER de la notificación debe desactivar también la
            // recuperación. Se persiste antes de terminar el servicio para
            // que un reinicio no vuelva a conectar la sesión.
            persistencia.launch {
                ArranqueJob.cancelar(this@WhatsAppFondoService)
                val actual = WhatsAppFondoStore.preparar(this@WhatsAppFondoService)
                WhatsAppFondoStore.guardar(
                    this@WhatsAppFondoService,
                    actual.copy(
                        deseado = false,
                        eleccionExpresa = true,
                        recuperacion = false,
                        ultimoEstado = EstadoSegundoPlano.DETENIENDO.name,
                        ultimoError = "",
                        ultimaComprobacion = System.currentTimeMillis()
                    )
                )
                handler.post { detenerTodo() }
            }
            return START_NOT_STICKY
        }

        detenido = false
        generacion.incrementAndGet()
        // Si no sobrevive ningún motor, la conexión anterior ya no es válida.
        // Se evita mostrar «pausado» o «conectado» de la sesión que acaba de
        // terminar mientras el nuevo proceso arranca.
        if (!WhatsAppFondo.activo(this)) {
            WhatsAppFondoManager.marcarConexionIniciando(this)
        }
        subirPrimerPlano("Preparando la sesión…")

        if (!WhatsAppFondo.deseado(this)) {
            publicar(EstadoSegundoPlano.DETENIDO, "Desactivado por el usuario.")
            detenerTodo()
            return START_NOT_STICKY
        }
        if (!PermisosApp.notificaciones(this)) {
            publicar(
                EstadoSegundoPlano.PENDIENTE_PERMISOS,
                "Falta el permiso de notificaciones (Android 13+)."
            )
            detenerTodo()
            return START_NOT_STICKY
        }
        if (!WhatsAppFondo.vinculado(this)) {
            publicar(EstadoSegundoPlano.DETENIDO, "Sin sesión vinculada.")
            detenerTodo()
            return START_NOT_STICKY
        }

        publicar(EstadoSegundoPlano.INICIANDO, "Servicio en primer plano; preparando el motor.")
        // Arranque expreso: reintentos y backoff desde cero.
        reintentos = 0
        proximoReintento = 0L
        asegurarProceso(forzar = true)
        handler.removeCallbacks(refresco)
        handler.postDelayed(refresco, 1200)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Android 15+ avisa cuando el servicio en primer plano agota su
     * tiempo: parada ordenada (proceso y notificación fuera) con
     * estado honesto, en vez de que el sistema lo mate sin más.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        publicar(
            EstadoSegundoPlano.RECUPERANDO,
            "Android agotó el tiempo del servicio en primer plano; " +
                "se detiene de forma ordenada y se recuperará al " +
                "abrir la app o con el trabajo de arranque."
        )
        detenerTodo(publicarEstado = false)
        super.onTimeout(startId, fgsType)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Cerrar la tarea reciente no debe cortar la sesión vinculada.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        activa = false
        receptorApagado?.let { runCatchingSeguro { unregisterReceiver(it) } }
        receptorApagado = null
        persistencia.cancel()
        val deseado = WhatsAppFondo.deseado(this)
        detenido = true
        handler.removeCallbacksAndMessages(null)
        matarProceso(esperar = false)
        if (deseado) {
            publicar(
                EstadoSegundoPlano.RECUPERANDO,
                "El servicio fue detenido por el sistema; se intentará recuperar."
            )
        } else {
            publicar(EstadoSegundoPlano.DETENIDO, "Servicio detenido por el usuario.")
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------- arranque

    private fun asegurarProceso(forzar: Boolean = false) {
        if (detenido) return
        // El refresco periódico no salta el backoff (86).
        if (!forzar && System.currentTimeMillis() < proximoReintento) return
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

        val gen = generacion.get()
        hilo = Thread({
            try {
                arrancarNodo(gen)
            } finally {
                arrancando.set(false)
            }
        }, "whatsapp-fondo-arranque").also { it.start() }
    }

    private fun arrancarNodo(gen: Int) {
        fun vigente(): Boolean = !detenido && gen == generacion.get()
        val spec = try {
            TerminalEnvironment.prepare(applicationContext)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            aviso("No se pudo preparar el entorno: ${t.message}")
            reintentar()
            return
        }
        if (!vigente()) return
        if (!WhatsAppFondo.deseado(this)) {
            handler.post { detenerTodo() }
            return
        }
        if (!WhatsAppFondo.vinculado(this)) {
            handler.post {
                publicar(EstadoSegundoPlano.DETENIDO, "Sin sesión vinculada.")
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
            handler.post {
                publicar(
                    EstadoSegundoPlano.INICIANDO,
                    "Lanzando el proceso de WhatsApp (Baileys)…"
                )
            }
            if (!vigente()) return
            val iniciado = constructor.start()
            synchronized(candadoCicloVida) {
                if (!vigente()) {
                    // Detención durante el lanzamiento: no queda
                    // proceso huérfano de una generación vieja.
                    runCatchingSeguro { iniciado.destroy() }
                    return
                }
                proceso = iniciado
            }
            inicioProceso = System.currentTimeMillis()
            // reintentos NO se resetea al arrancar: solo si el proceso
            // vive lo bastante (ver tras waitFor).
            handler.post {
                actualizar("Conectando…")
                publicar(
                    EstadoSegundoPlano.INICIANDO,
                    "Proceso vivo; esperando la conexión con WhatsApp…"
                )
            }
            val codigo = iniciado.waitFor()
            synchronized(candadoCicloVida) {
                if (proceso === iniciado) proceso = null
            }
            if (!vigente()) return
            if (System.currentTimeMillis() - inicioProceso > 60_000L) {
                reintentos = 0
            }
            if (detenido) return

            when (codigo) {
                SALIDA_SESION_CERRADA -> {
                    WhatsAppFondoStore.guardarAsync(this) {
                        it.copy(deseado = false, recuperacion = false)
                    }
                    handler.post {
                        publicar(
                            EstadoSegundoPlano.ERROR,
                            "La sesión se cerró desde el teléfono. Vuelve a vincular."
                        )
                        detenerTodo(publicarEstado = false)
                    }
                }
                SALIDA_SIN_SESION -> {
                    WhatsAppFondoStore.guardarAsync(this) {
                        it.copy(deseado = false, recuperacion = false)
                    }
                    handler.post {
                        publicar(EstadoSegundoPlano.DETENIDO, "Sin sesión vinculada.")
                        detenerTodo(publicarEstado = false)
                    }
                }
                else -> reintentar()
            }
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            proceso = null
            aviso("No se pudo iniciar el motor: ${t.message}")
            reintentar()
        }
    }

    private fun reintentar() {
        if (detenido) return
        reintentos += 1
        if (reintentos > 10) {
            // Tope (86): no un bucle cada 2 s para siempre. Queda en
            // ERROR; reactivar manualmente o el trabajo de arranque
            // pueden volver a intentarlo.
            handler.post {
                publicar(
                    EstadoSegundoPlano.ERROR,
                    "El motor falló 10 veces seguidas; se detienen los " +
                        "reintentos automáticos. Revisa el registro y " +
                        "reactiva el segundo plano."
                )
                detenerTodo(publicarEstado = false)
            }
            return
        }
        val espera = (2000L shl (reintentos - 1).coerceAtMost(5))
            .coerceAtMost(60000L)
        proximoReintento = System.currentTimeMillis() + espera
        handler.post {
            publicar(
                EstadoSegundoPlano.RECUPERANDO,
                "Reintentando en ${espera / 1000} s…"
            )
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
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            /* el proceso ya había terminado */
        }
        if (registrado != null) {
            try {
                android.os.Process.sendSignal(registrado.toInt(), 15)
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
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
                } catch (t: Throwable) {
                    if (t.esFatal()) throw t
                    actual.destroyForcibly()
                }
            }
            hiloEspera.start()
            hiloEspera.join(3000)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            try {
                actual.destroyForcibly()
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                /* ya había terminado */
            }
        }
    }

    private fun detenerTodo(publicarEstado: Boolean = true) {
        detenido = true
        val genParada = generacion.incrementAndGet()
        handler.removeCallbacksAndMessages(null)
        Thread({
            matarProceso()
            // Si el PID registrado sigue vivo (Node puede ignorar SIGTERM),
            // se escala para que el botón DETENER no deje un proceso huérfano.
            WhatsAppFondo.pid(this@WhatsAppFondoService)?.let { restante ->
                runCatchingSeguro {
                    android.os.Process.sendSignal(restante.toInt(), 9)
                }
            }
            if (publicarEstado) {
                publicar(EstadoSegundoPlano.DETENIDO, "Servicio y proceso terminados.")
            }
            handler.post {
                // Solo se para si nadie volvió a iniciar el servicio
                // mientras se mataba el proceso (stopSelf con el
                // startId de esta generación de parada).
                if (genParada == generacion.get() && detenido) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    runCatchingSeguro {
                        getSystemService(NotificationManager::class.java)
                            ?.cancel(ID)
                    }
                    stopSelf(ultimoStartId)
                }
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
        canal.setSound(null, null)
        canal.enableVibration(false)
        canal.lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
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
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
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
                return
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                Log.w(TAG, "remoteMessaging no disponible: ${t.message}")
            }
        } else {
            startForeground(ID, notificacion)
            return
        }
        // Sin un tipo válido no se puede mantener el primer plano. Se
        // registra el error real y se detiene el servicio; no se muestra
        // «ACTIVADO».
        publicar(
            EstadoSegundoPlano.ERROR,
            "Android rechazó el servicio en primer plano: ${ultimoTexto}"
        )
        stopSelf()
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
        handler.post {
            actualizar(texto)
            publicar(EstadoSegundoPlano.RECUPERANDO, texto)
        }
    }

    private fun publicar(estado: EstadoSegundoPlano, detalle: String) {
        val clave = "${estado.name}|$detalle"
        if (clave == ultimoEstadoPublicado) return
        ultimoEstadoPublicado = clave
        WhatsAppFondoManager.publicar(
            this,
            forzarEstado = estado,
            detalle = detalle,
            error = if (estado == EstadoSegundoPlano.ERROR) detalle else ""
        )
    }

    private val refresco = object : Runnable {
        override fun run() {
            if (detenido) return
            val vivo = WhatsAppFondo.activo(this@WhatsAppFondoService) ||
                proceso?.isAlive == true
            val conexion = WhatsAppFondoManager.leerConexion(this@WhatsAppFondoService)
            val texto = if (vivo) leerEstado() else "Detenido"
            actualizar(texto)

            if (!WhatsAppFondo.deseado(this@WhatsAppFondoService)) {
                publicar(EstadoSegundoPlano.DETENIDO, "Desactivado por el usuario.")
                detenerTodo(publicarEstado = false)
                return
            }
            if (!WhatsAppFondo.vinculado(this@WhatsAppFondoService)) {
                WhatsAppFondoStore.guardarAsync(this@WhatsAppFondoService) {
                    it.copy(deseado = false, recuperacion = false)
                }
                publicar(EstadoSegundoPlano.DETENIDO, "Sin sesión vinculada.")
                detenerTodo(publicarEstado = false)
                return
            }

            when {
                vivo && conexion == "conectado" -> publicar(
                    EstadoSegundoPlano.ACTIVADO,
                    "Servicio en primer plano y sesión conectada."
                )
                vivo -> publicar(
                    EstadoSegundoPlano.INICIANDO,
                    "Proceso vivo; esperando confirmación de conexión…"
                )
                else -> publicar(
                    EstadoSegundoPlano.RECUPERANDO,
                    "Proceso no disponible; reintentando."
                )
            }

            // Watchdog de latido: proceso vivo pero sin latido
            // reciente y estado «conectado/iniciando» = motor
            // colgado; se mata (identidad ya verificada por pid())
            // y el reintento con backoff lo relanza.
            if (vivo) {
                val latido = latidoConexionMs()
                val estadoMotor = WhatsAppFondoManager
                    .leerConexion(this@WhatsAppFondoService)
                if (latido > 0 &&
                    System.currentTimeMillis() - latido > 180_000L &&
                    estadoMotor in setOf("conectado", "iniciando")
                ) {
                    publicar(
                        EstadoSegundoPlano.RECUPERANDO,
                        "Motor sin latido desde hace más de 3 min; " +
                            "se reinicia."
                    )
                    Thread({
                        matarProceso()
                        handler.post { asegurarProceso(forzar = true) }
                    }, "whatsapp-fondo-watchdog").start()
                    handler.postDelayed(this, 5000)
                    return
                }
            }
            if (!vivo) asegurarProceso()
            handler.postDelayed(this, 5000)
        }
    }

    private fun latidoConexionMs(): Long {
        val archivo = File(WhatsAppFondo.almacen(this), "conexion.json")
        if (!archivo.isFile) return 0L
        val datos = runCatchingSeguro {
            JSONObject(archivo.leerTextoConTope(262_144) ?: "")
        }.getOrNull() ?: return 0L
        return datos.optLong("latido", datos.optLong("tiempo", 0L))
    }

    private fun leerEstado(): String {
        val archivo = File(WhatsAppFondo.almacen(this), "conexion.json")
        if (!archivo.isFile) return "Conectando…"
        val datos = runCatchingSeguro {
            JSONObject(archivo.leerTextoConTope(262_144) ?: "")
        }.getOrNull()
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
