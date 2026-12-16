/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

enum class EstadoSegundoPlano(val etiqueta: String) {
    ACTIVADO("ACTIVADO"),
    INICIANDO("INICIANDO"),
    DETENIDO("DETENIDO"),
    ERROR("ERROR"),
    PENDIENTE_PERMISOS("PENDIENTE DE PERMISOS"),
    RECUPERANDO("RECUPERANDO"),
    DETENIENDO("DETENIENDO")
}

data class InspeccionFondo(
    val estado: EstadoSegundoPlano,
    val servicio: String,
    val notificacion: String,
    val persistencia: String,
    val recuperacion: String,
    val sesion: String,
    val pid: Long?,
    val conexion: String,
    val deseado: Boolean,
    val detalle: String,
    val error: String,
    val actualizado: Long
)

data class AjustesFondo(
    val deseado: Boolean = false,
    /**
     * Marca de elección expresa del usuario (residual 40): solo vale
     * true si activar/detener lo pidió el usuario ya con esta marca.
     * Un `deseado=true` heredado de versiones anteriores, sin marca,
     * no se distingue de un espejo escrito por la propia app y se
     * migra a desactivado por defecto.
     */
    val eleccionExpresa: Boolean = false,
    val recuperacion: Boolean = true,
    val ultimoEstado: String = EstadoSegundoPlano.DETENIDO.name,
    val ultimoError: String = "",
    val ultimaComprobacion: Long = 0L,
    val ultimoIntento: Long = 0L
)

private val Context.waFondoDataStore by preferencesDataStore(name = "whatsapp_fondo")

private object ClavesWaFondo {
    val DESEADO = booleanPreferencesKey("deseado")
    val ELECCION_EXPRESA = booleanPreferencesKey("eleccion_expresa")
    val RECUPERACION = booleanPreferencesKey("recuperacion")
    val ULTIMO_ESTADO = stringPreferencesKey("ultimo_estado")
    val ULTIMO_ERROR = stringPreferencesKey("ultimo_error")
    val ULTIMA_COMPROBACION = longPreferencesKey("ultima_comprobacion")
    val ULTIMO_INTENTO = longPreferencesKey("ultimo_intento")
}

object WhatsAppFondoStore {

    private const val ESPEJO = "whatsapp_fondo"
    private const val CLAVE_ESPEJO = "habilitado"
    private const val CLAVE_ESPEJO_EXPRESA = "eleccion_expresa"
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErroresAlcance("fondo-manager"))
    private val candado = Mutex()
    private val iniciado = AtomicBoolean(false)

    @Volatile
    private var cache: AjustesFondo? = null

    // Revisiones (85): cada mutación lleva número; una escritura vieja
    // que llega tarde nunca pisa a una nueva en DataStore/espejo.
    private val candadoCache = Any()
    private var revision = 0L
    private var revisionPersistida = 0L

    fun iniciar(context: Context) {
        if (!iniciado.compareAndSet(false, true)) return
        alcance.launch {
            candado.withLock {
                if (cache == null) {
                    cache = leer(context)
                    espejo(context, cache!!)
                }
            }
        }
    }

    suspend fun preparar(context: Context): AjustesFondo = candado.withLock {
        if (cache == null) {
            cache = leer(context)
            espejo(context, cache!!)
        }
        cache!!
    }

    fun actual(): AjustesFondo? = cache

    /**
     * Sin elección expresa registrada, el fondo está desactivado,
     * aunque un espejo de una versión anterior diga `true` (migración
     * del residual 40: ese valor no prueba una elección del usuario).
     */
    fun deseado(context: Context): Boolean {
        cache?.let { return it.deseado && it.eleccionExpresa }
        val espejoPrefs =
            context.getSharedPreferences(ESPEJO, Context.MODE_PRIVATE)
        return espejoPrefs.getBoolean(CLAVE_ESPEJO_EXPRESA, false) &&
            espejoPrefs.getBoolean(CLAVE_ESPEJO, false)
    }

    fun recuperacion(context: Context): Boolean = cache?.recuperacion ?: true

    suspend fun guardar(context: Context, ajustes: AjustesFondo) {
        val miRevision = synchronized(candadoCache) {
            cache = ajustes
            espejo(context, ajustes)
            ++revision
        }
        persistir(context, ajustes, miRevision)
    }

    private suspend fun persistir(
        context: Context,
        ajustes: AjustesFondo,
        miRevision: Long
    ) {
        candado.withLock {
            if (miRevision < revisionPersistida) return@withLock
            context.waFondoDataStore.edit { prefs ->
                prefs[ClavesWaFondo.DESEADO] = ajustes.deseado
                prefs[ClavesWaFondo.ELECCION_EXPRESA] =
                    ajustes.eleccionExpresa
                prefs[ClavesWaFondo.RECUPERACION] = ajustes.recuperacion
                prefs[ClavesWaFondo.ULTIMO_ESTADO] = ajustes.ultimoEstado
                prefs[ClavesWaFondo.ULTIMO_ERROR] = ajustes.ultimoError
                prefs[ClavesWaFondo.ULTIMA_COMPROBACION] = ajustes.ultimaComprobacion
                prefs[ClavesWaFondo.ULTIMO_INTENTO] = ajustes.ultimoIntento
            }
            revisionPersistida = miRevision
        }
    }

    fun guardarAsync(context: Context, transformar: (AjustesFondo) -> AjustesFondo) {
        // Transformación atómica sobre la caché vigente (85): dos
        // guardarAsync seguidos ya no parten de la misma foto vieja.
        val (nuevo, miRevision) = synchronized(candadoCache) {
            val base = cache ?: AjustesFondo(
                deseado = deseado(context),
                eleccionExpresa = context.getSharedPreferences(
                    ESPEJO, Context.MODE_PRIVATE
                ).getBoolean(CLAVE_ESPEJO_EXPRESA, false),
                recuperacion = recuperacion(context)
            )
            val transformado = transformar(base)
            cache = transformado
            espejo(context, transformado)
            transformado to ++revision
        }
        alcance.launch { persistir(context, nuevo, miRevision) }
    }

    private suspend fun leer(context: Context): AjustesFondo {
        val prefs = context.waFondoDataStore.data.first()
        val espejoPrefs = context.getSharedPreferences(ESPEJO, Context.MODE_PRIVATE)
        // Migración (residual 40): sin marca de elección expresa, un
        // `deseado=true` heredado se trata como no elegido y el fondo
        // queda desactivado hasta que el usuario lo active de nuevo.
        val expresa = prefs[ClavesWaFondo.ELECCION_EXPRESA]
            ?: espejoPrefs.getBoolean(CLAVE_ESPEJO_EXPRESA, false)
        val deseadoGuardado = prefs[ClavesWaFondo.DESEADO]
            ?: espejoPrefs.getBoolean(CLAVE_ESPEJO, false)
        return AjustesFondo(
            deseado = deseadoGuardado && expresa,
            eleccionExpresa = expresa,
            recuperacion = prefs[ClavesWaFondo.RECUPERACION] ?: true,
            ultimoEstado = prefs[ClavesWaFondo.ULTIMO_ESTADO]
                ?: EstadoSegundoPlano.DETENIDO.name,
            ultimoError = prefs[ClavesWaFondo.ULTIMO_ERROR] ?: "",
            ultimaComprobacion = prefs[ClavesWaFondo.ULTIMA_COMPROBACION] ?: 0L,
            ultimoIntento = prefs[ClavesWaFondo.ULTIMO_INTENTO] ?: 0L
        )
    }

    private fun espejo(context: Context, ajustes: AjustesFondo) {
        context.getSharedPreferences(ESPEJO, Context.MODE_PRIVATE).edit {
            putBoolean(CLAVE_ESPEJO, ajustes.deseado && ajustes.eleccionExpresa)
            putBoolean(CLAVE_ESPEJO_EXPRESA, ajustes.eleccionExpresa)
        }
    }
}

/**
 * Único administrador del segundo plano. La interfaz, la terminal y el
 * receptor de arranque usan exactamente este objeto; ninguno inventa un
 * estado ni escribe «ACTIVADO» sin comprobar servicio, PID y notificación.
 */
object WhatsAppFondoManager {

    // Orden de terminal en curso (88): el archivo de estado lleva su
    // nonce para que la terminal no lea un estado viejo como éxito.
    @Volatile private var ordenActual: String = ""

    fun registrarOrden(orden: String?) {
        ordenActual = orden?.takeIf {
            it.matches(Regex("[A-Za-z0-9-]{8,64}"))
        } ?: ""
    }

    private const val TAG = "WhatsAppFondo"
    private const val ARCHIVO_ESTADO = "segundo_plano.txt"
    private const val ARCHIVO_DIAGNOSTICO = "segundo_plano_diagnostico.txt"
    private const val ARCHIVO_TOKEN = "control.token"

    fun token(context: Context): String {
        val carpeta = WhatsAppFondo.almacen(context)
        carpeta.mkdirs()
        val archivo = File(carpeta, ARCHIVO_TOKEN)
        synchronized(this) {
            if (archivo.isFile) {
                val existente = runCatchingSeguro {
                archivo.leerTextoConTope(65_536)?.trim().orEmpty()
            }.getOrDefault("")
                if (existente.isNotEmpty()) return existente
            }
            val nuevo = UUID.randomUUID().toString().replace("-", "")
            archivo.writeText(nuevo)
            return nuevo
        }
    }

    fun inspeccionar(context: Context): InspeccionFondo {
        WhatsAppFondoStore.iniciar(context)
        val deseado = WhatsAppFondoStore.deseado(context)
        val recuperacion = WhatsAppFondoStore.recuperacion(context)
        val servicio = servicioActivo(context)
        val pid = WhatsAppFondo.pid(context)
        val notificacion = notificacionVisible(context)
        val permiso = PermisosApp.notificaciones(context)
        val sesion = WhatsAppFondo.vinculado(context)
        val conexion = leerConexion(context)
        val cache = WhatsAppFondoStore.actual()

        val estado: EstadoSegundoPlano
        val detalle: String
        when {
            !sesion && deseado -> {
                estado = EstadoSegundoPlano.DETENIDO
                detalle = "Sin sesión vinculada: vincula WhatsApp antes de activar."
            }
            deseado && !permiso -> {
                estado = EstadoSegundoPlano.PENDIENTE_PERMISOS
                detalle = "Falta permitir las notificaciones de la app."
            }
            !deseado && (servicio || pid != null) -> {
                estado = EstadoSegundoPlano.DETENIENDO
                detalle = "Deteniendo el servicio y el proceso asociado…"
            }
            !sesion -> {
                estado = EstadoSegundoPlano.DETENIDO
                detalle = "Sin sesión vinculada: vincula WhatsApp antes de activar."
            }
            !deseado -> {
                estado = EstadoSegundoPlano.DETENIDO
                detalle = "El usuario desactivó el segundo plano."
            }
            servicio && pid != null && conexion == "conectado" && notificacion -> {
                estado = EstadoSegundoPlano.ACTIVADO
                detalle = "Servicio en primer plano y sesión conectada."
            }
            servicio && pid != null && conexion == "conectado" -> {
                // Sin notificación visible no es ACTIVADO (85).
                estado = EstadoSegundoPlano.PENDIENTE_PERMISOS
                detalle = "Conectado, pero la notificación del servicio " +
                    "no es visible: revisa el permiso/canal de notificaciones."
            }
            servicio -> {
                estado = EstadoSegundoPlano.INICIANDO
                detalle = if (pid == null) {
                    "Servicio iniciado; preparando el proceso de WhatsApp…"
                } else {
                    "Proceso vivo; esperando confirmación de conexión…"
                }
            }
            recuperacion -> {
                estado = EstadoSegundoPlano.RECUPERANDO
                detalle = "El servicio no está activo; se intentará recuperar."
            }
            else -> {
                estado = EstadoSegundoPlano.ERROR
                detalle = cache?.ultimoError?.takeIf { it.isNotBlank() }
                    ?: "El servicio no está en ejecución."
            }
        }

        val inspeccion = InspeccionFondo(
            estado = estado,
            servicio = if (servicio) "Ejecutándose" else "Detenido",
            notificacion = if (notificacion) "Visible" else "No visible",
            persistencia = "DataStore",
            recuperacion = if (recuperacion && deseado) "Habilitada" else "Deshabilitada",
            sesion = if (sesion) "VINCULADA · ACTIVADA" else "DESVINCULADA",
            pid = pid,
            conexion = when (conexion) {
                "conectado" -> "ACTIVA · CONECTADA"
                "iniciando" -> "INICIANDO"
                "reconectando" -> "RECONECTANDO"
                "pausado" -> "EN PAUSA"
                "sesion-cerrada" -> "CERRADA DESDE EL TELÉFONO"
                "sin-sesion" -> "DESVINCULADA"
                "detenido" -> "DETENIDA"
                "" -> "SIN DATOS"
                else -> conexion.uppercase()
            },
            deseado = deseado,
            detalle = detalle,
            error = cache?.ultimoError.orEmpty(),
            actualizado = System.currentTimeMillis()
        )
        // La CLI lee segundo_plano.txt: si nunca se publicó (instalación
        // nueva o sin sesión vinculada, donde nadie llama a publicar),
        // inspeccionar deja el estado real en disco en vez de que el
        // archivo no exista. Solo si falta o está vacío: reescribirlo en
        // cada inspección pisaría el estado forzado de una orden de
        // terminal en curso con un estado intermedio.
        val archivoEstado = File(WhatsAppFondo.almacen(context), ARCHIVO_ESTADO)
        if (!archivoEstado.isFile || archivoEstado.length() == 0L) {
            escribirArchivo(context, inspeccion)
        }
        return inspeccion
    }

    fun publicar(
        context: Context,
        forzarEstado: EstadoSegundoPlano? = null,
        detalle: String? = null,
        error: String? = null
    ): InspeccionFondo {
        val base = inspeccionar(context)
        // Nadie fuerza ACTIVADO sin servicio+conexión+notificación (85).
        val estadoFinal = if (
            forzarEstado == EstadoSegundoPlano.ACTIVADO &&
            base.estado != EstadoSegundoPlano.ACTIVADO
        ) base.estado else forzarEstado ?: base.estado
        val final = base.copy(
            estado = estadoFinal,
            detalle = detalle ?: base.detalle,
            error = error ?: base.error,
            actualizado = System.currentTimeMillis()
        )
        escribirArchivo(context, final)
        WhatsAppFondoStore.guardarAsync(context) {
            it.copy(
                ultimoEstado = final.estado.name,
                ultimoError = final.error,
                ultimaComprobacion = final.actualizado
            )
        }
        return final
    }

    fun marcarError(context: Context, texto: String) {
        Log.w(TAG, texto)
        registrar(context, "ERROR $texto")
        publicar(
            context,
            forzarEstado = EstadoSegundoPlano.ERROR,
            detalle = texto,
            error = texto
        )
    }

    /** Registro público para dejar evidencia de decisiones de arranque. */
    fun registrarArranque(context: Context, linea: String) = registrar(context, linea)

    private fun registrar(context: Context, linea: String) {
        runCatchingSeguro {
            val carpeta = WhatsAppFondo.almacen(context)
            carpeta.mkdirs()
            val archivo = File(carpeta, "segundo_plano.log")
            if (archivo.length() > 1_000_000L) {
                val anterior = File(carpeta, "segundo_plano.anterior.log")
                anterior.delete()
                archivo.renameTo(anterior)
            }
            archivo.appendText("${fecha(System.currentTimeMillis())}  $linea\n")
        }
    }

    suspend fun activar(context: Context): InspeccionFondo {
        // El segundo plano queda exento del modo OFFLINE (igual que
        // informes/diagnóstico): ACTIVAR lo activa de verdad en
        // OFFLINE y ONLINE para mantener la sesión conectada y
        // recibir mensajes. OFFLINE solo bloquea vincular/enviar.
        if (!WhatsAppFondo.vinculado(context)) {
            val mensaje = "Sin sesión vinculada: no se inicia el segundo plano."
            registrar(context, "ACTIVAR: $mensaje")
            WhatsAppFondoStore.guardar(
                context,
                (WhatsAppFondoStore.preparar(context)).copy(
                    ultimoEstado = EstadoSegundoPlano.DETENIDO.name,
                    ultimoError = mensaje,
                    ultimaComprobacion = System.currentTimeMillis()
                )
            )
            return publicar(
                context,
                forzarEstado = EstadoSegundoPlano.DETENIDO,
                detalle = mensaje,
                error = mensaje
            )
        }
        if (!PermisosApp.notificaciones(context)) {
            val mensaje = "Falta el permiso de notificaciones (Android 13+)."
            registrar(context, "ACTIVAR: $mensaje")
            WhatsAppFondoStore.guardar(
                context,
                (WhatsAppFondoStore.preparar(context)).copy(
                    deseado = true,
                    eleccionExpresa = true,
                    recuperacion = true,
                    ultimoEstado = EstadoSegundoPlano.PENDIENTE_PERMISOS.name,
                    ultimoError = mensaje,
                    ultimaComprobacion = System.currentTimeMillis()
                )
            )
            return publicar(
                context,
                forzarEstado = EstadoSegundoPlano.PENDIENTE_PERMISOS,
                detalle = mensaje,
                error = mensaje
            )
        }

        val ahora = System.currentTimeMillis()
        WhatsAppFondoStore.guardar(
            context,
            (WhatsAppFondoStore.preparar(context)).copy(
                deseado = true,
                    eleccionExpresa = true,
                recuperacion = true,
                ultimoEstado = EstadoSegundoPlano.INICIANDO.name,
                ultimoError = "",
                ultimaComprobacion = ahora,
                ultimoIntento = ahora
            )
        )
        ArranqueJob.programar(context)
        val inicial = publicar(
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
            val mensaje = "No se pudo iniciar el servicio: ${t.message}"
            Log.w(TAG, mensaje, t)
            registrar(context, "ACTIVAR: $mensaje")
            WhatsAppFondoStore.guardar(
                context,
                (WhatsAppFondoStore.preparar(context)).copy(
                    ultimoEstado = EstadoSegundoPlano.ERROR.name,
                    ultimoError = mensaje,
                    ultimaComprobacion = System.currentTimeMillis()
                )
            )
            return publicar(
                context,
                forzarEstado = EstadoSegundoPlano.ERROR,
                detalle = mensaje,
                error = mensaje
            )
        }
        return inicial
    }

    suspend fun detener(context: Context): InspeccionFondo {
        ArranqueJob.cancelar(context)
        val ahora = System.currentTimeMillis()
        WhatsAppFondoStore.guardar(
            context,
            (WhatsAppFondoStore.preparar(context)).copy(
                deseado = false,
                    eleccionExpresa = true,
                recuperacion = false,
                ultimoEstado = EstadoSegundoPlano.DETENIENDO.name,
                ultimoError = "",
                ultimaComprobacion = ahora
            )
        )
        publicar(
            context,
            forzarEstado = EstadoSegundoPlano.DETENIENDO,
            detalle = "Deteniendo servicio, proceso y notificación…",
            error = ""
        )

        val intent = WhatsAppFondoService.intentPara(
            context, WhatsAppFondoService.ACCION_DETENER
        )
        try {
            context.startService(intent)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            runCatchingSeguro { context.stopService(WhatsAppFondoService.intentPara(context)) }
        }

        // Si el servicio ya no existe, el PID puede quedar huérfano. Se
        // termina explícitamente y se confirma con /proc.
        val pid = WhatsAppFondo.pid(context)
        if (pid != null) {
            runCatchingSeguro { android.os.Process.sendSignal(pid.toInt(), 15) }
        }
        val fin = System.currentTimeMillis() + 8_000L
        while (System.currentTimeMillis() < fin) {
            if (!servicioActivo(context) && WhatsAppFondo.pid(context) == null) break
            delay(180)
        }
        if (servicioActivo(context)) {
            runCatchingSeguro { context.stopService(WhatsAppFondoService.intentPara(context)) }
            val fin2 = System.currentTimeMillis() + 4_000L
            while (System.currentTimeMillis() < fin2 && servicioActivo(context)) delay(150)
        }
        WhatsAppFondo.pid(context)?.let { restante ->
            runCatchingSeguro { android.os.Process.sendSignal(restante.toInt(), 9) }
        }
        runCatchingSeguro {
            val gestor = context.getSystemService(NotificationManager::class.java)
            gestor?.cancel(WhatsAppFondoService.ID)
        }

        val confirmado = !servicioActivo(context) && WhatsAppFondo.pid(context) == null
        val estado = if (confirmado) {
            EstadoSegundoPlano.DETENIDO
        } else {
            EstadoSegundoPlano.ERROR
        }
        val mensaje = if (confirmado) {
            "Servicio detenido y proceso terminado."
        } else {
            "No se pudo confirmar la detención completa del servicio."
        }
        if (!confirmado) registrar(context, "DETENER: $mensaje")
        WhatsAppFondoStore.guardar(
            context,
            (WhatsAppFondoStore.preparar(context)).copy(
                deseado = false,
                    eleccionExpresa = true,
                recuperacion = false,
                ultimoEstado = estado.name,
                ultimoError = if (confirmado) "" else mensaje,
                ultimaComprobacion = System.currentTimeMillis()
            )
        )
        return publicar(
            context,
            forzarEstado = estado,
            detalle = mensaje,
            error = if (confirmado) "" else mensaje
        )
    }

    suspend fun reiniciar(context: Context): InspeccionFondo {
        val parada = detener(context)
        if (parada.estado != EstadoSegundoPlano.DETENIDO) {
            registrar(context, "REINICIAR: la detención previa no se confirmó.")
            return publicar(
                context,
                forzarEstado = EstadoSegundoPlano.ERROR,
                detalle = "No se reinició: la detención no se confirmó.",
                error = parada.error.ifBlank { "Detención no confirmada." }
            )
        }
        return activar(context)
    }

    fun escribirArchivo(context: Context, inspeccion: InspeccionFondo) {
        val carpeta = WhatsAppFondo.almacen(context)
        carpeta.mkdirs()
        val archivo = File(carpeta, ARCHIVO_ESTADO)
        val temporal = File(carpeta, "$ARCHIVO_ESTADO.tmp")
        val texto = buildString {
            appendLine("estado=${inspeccion.estado.etiqueta}")
            appendLine("servicio=${inspeccion.servicio}")
            appendLine("notificacion=${inspeccion.notificacion}")
            appendLine("persistencia=${inspeccion.persistencia}")
            appendLine("recuperacion=${inspeccion.recuperacion}")
            appendLine("sesion=${inspeccion.sesion}")
            appendLine("pid=${inspeccion.pid ?: ""}")
            appendLine("conexion=${inspeccion.conexion}")
            appendLine("deseado=${if (inspeccion.deseado) "sí" else "no"}")
            appendLine("actualizado=${fecha(inspeccion.actualizado)}")
            appendLine("actualizado_ms=${inspeccion.actualizado}")
            appendLine("orden=$ordenActual")
            appendLine("detalle=${inspeccion.detalle.replace('\n', ' ')}")
            appendLine("error=${inspeccion.error.replace('\n', ' ')}")
        }
        runCatchingSeguro {
            // Sustitución atómica (88): nunca un archivo a medias ni
            // ventana sin estado entre borrar y renombrar.
            temporal.writeText(texto)
            try {
                java.nio.file.Files.move(
                    temporal.toPath(), archivo.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                java.nio.file.Files.move(
                    temporal.toPath(), archivo.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    fun diagnostico(context: Context): String {
        val i = publicar(context)
        val texto = buildString {
            appendLine("DIAGNÓSTICO DEL SEGUNDO PLANO")
            appendLine("Estado: ${i.estado.etiqueta}")
            appendLine("Servicio: ${i.servicio}")
            appendLine("Notificación: ${i.notificacion}")
            appendLine("Persistencia: ${i.persistencia}")
            appendLine("Recuperación tras reinicio: ${i.recuperacion}")
            appendLine("Sesión de WhatsApp: ${i.sesion}")
            appendLine("PID del proceso: ${i.pid ?: "ninguno"}")
            appendLine("Conexión: ${i.conexion}")
            appendLine("Última comprobación: ${fecha(i.actualizado)}")
            appendLine("Detalle: ${i.detalle}")
            if (i.error.isNotBlank()) appendLine("Último error: ${i.error}")
            appendLine()
            appendLine("Permisos")
            appendLine("  Notificaciones: ${if (PermisosApp.notificaciones(context)) "concedido" else "faltante"}")
            appendLine("  Batería sin restricciones: ${if (PermisosApp.bateria(context)) "sí" else "no"}")
            appendLine("  Servicio en primer plano: declarado")
            appendLine()
            appendLine("Archivos")
            appendLine("  Estado: ${File(WhatsAppFondo.almacen(context), ARCHIVO_ESTADO).absolutePath}")
            appendLine("  Credenciales: ${WhatsAppFondo.credenciales(context).absolutePath}")
            appendLine("  Registro: ${File(WhatsAppFondo.almacen(context), "fondo.log").absolutePath}")
            appendLine("  Registro de estados: ${File(WhatsAppFondo.almacen(context), "segundo_plano.log").absolutePath}")
        }
        runCatchingSeguro {
            val destino = File(WhatsAppFondo.almacen(context), ARCHIVO_DIAGNOSTICO)
            val temporal = File(destino.parentFile, "$ARCHIVO_DIAGNOSTICO.tmp")
            temporal.writeText(texto)
            java.nio.file.Files.move(
                temporal.toPath(), destino.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        }
        return texto
    }

    fun servicioActivo(context: Context): Boolean {
        if (WhatsAppFondoService.activa) return true
        @Suppress("DEPRECATION")
        val gestor = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        return runCatchingSeguro {
            gestor.getRunningServices(Int.MAX_VALUE)
                .any { it.service.className == WhatsAppFondoService::class.java.name }
        }.getOrDefault(false)
    }

    fun notificacionVisible(context: Context): Boolean {
        if (!PermisosApp.notificaciones(context)) return false
        val gestor = context.getSystemService(NotificationManager::class.java) ?: return false
        val canal = gestor.getNotificationChannel(WhatsAppFondoService.CANAL) ?: return false
        if (canal.importance == NotificationManager.IMPORTANCE_NONE) return false
        return runCatchingSeguro {
            gestor.activeNotifications.any { it.id == WhatsAppFondoService.ID }
        }.getOrDefault(false)
    }

    fun leerConexion(context: Context): String {
        val archivo = File(WhatsAppFondo.almacen(context), "conexion.json")
        if (!archivo.isFile) return ""
        val datos = runCatchingSeguro {
            JSONObject(archivo.leerTextoConTope(262_144) ?: "")
        }.getOrNull() ?: return ""
        val estado = datos.optString("estado")
        val latido = datos.optLong("latido", 0L)
        val edad = if (latido > 0L) {
            System.currentTimeMillis() - latido
        } else {
            System.currentTimeMillis() - archivo.lastModified()
        }
        // Reconciliación del estado obsoleto: si el proceso de fondo murió
        // sin poder escribir (SIGKILL/OOM), conexion.json quedaba en
        // «conectado» para siempre y el diagnóstico mostraba una
        // advertencia eterna. Sin PID vivo y con el latido caducado (el
        // latido es cada 15 s; 45 s da margen a un arranque), el estado
        // real es «detenido» y se escribe así, conservando el último
        // latido y los mensajes como evidencia histórica.
        val activos = setOf(
            "conectado", "iniciando", "reconectando", "esperando-sesion"
        )
        if (estado in activos && edad >= 45_000L &&
            WhatsAppFondo.pid(context) == null
        ) {
            runCatchingSeguro {
                val reconciliado = JSONObject(datos.toString()).apply {
                    put("estado", "detenido")
                    put("pid", 0)
                    put("reconciliado", true)
                    put("motivo", "proceso_fondo_ausente")
                    put("estadoAnterior", estado)
                    put("tiempo", System.currentTimeMillis())
                }
                val temporal = File(archivo.parentFile, "conexion.json.tmp")
                temporal.writeText(reconciliado.toString())
                if (!temporal.renameTo(archivo)) {
                    archivo.writeText(reconciliado.toString())
                    temporal.delete()
                }
            }
            return "detenido"
        }
        return if (estado == "conectado" && edad >= 90_000L) {
            "conectado-sin-latido"
        } else {
            estado
        }
    }

    /**
     * Marca la conexión como «iniciando» cuando el motor anterior ya no
     * existe. Así la notificación no muestra una pausa o una conexión vieja
     * mientras se levanta el proceso real. También retira una petición de
     * pausa huérfana que pudo quedar al apagar el teléfono.
     */
    fun marcarConexionIniciando(context: Context) {
        runCatchingSeguro {
            val carpeta = WhatsAppFondo.almacen(context)
            carpeta.mkdirs()
            val archivo = File(carpeta, "conexion.json")
            val temporal = File(carpeta, "conexion.json.tmp")
            val datos = JSONObject().apply {
                put("estado", "iniciando")
                put("latido", 0L)
                put("mensajes", 0)
                put("actualizado", System.currentTimeMillis())
            }
            temporal.writeText(datos.toString())
            if (!temporal.renameTo(archivo)) {
                archivo.writeText(datos.toString())
                temporal.delete()
            }
            File(carpeta, "pausa.req").delete()
        }
    }

    fun ejecutarBloqueante(context: Context, accion: String): InspeccionFondo = runBlocking {
        WhatsAppFondoStore.preparar(context)
        when (accion) {
            "activar" -> activar(context)
            "detener" -> detener(context)
            "reiniciar" -> reiniciar(context)
            "estado" -> publicar(context)
            "diagnostico" -> {
                publicar(context)
                diagnostico(context)
                inspeccionar(context)
            }
            else -> publicar(context)
        }
    }

    private fun fecha(ms: Long): String {
        if (ms <= 0L) return "nunca"
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(Date(ms))
    }
}
