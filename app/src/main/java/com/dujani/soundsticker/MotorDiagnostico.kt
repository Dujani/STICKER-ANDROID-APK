/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.graphics.createBitmap
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.StatFs
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Motor central de diagnóstico: detectores reales por apartado.
 *
 * Rápido = comprobaciones locales baratas. Completo = además ejecución
 * de binarios (versiones), hashes, prueba WebP real y comprobación de
 * actualización por red. Ningún detector declara una vulnerabilidad
 * confirmada sin evidencia directa; lo demás es sospecha, anomalía o
 * error operativo. No lee credenciales ni sesiones.
 */
object MotorDiagnostico {

    fun evento(
        context: Context,
        apartadoId: String,
        codigo: String,
        tipo: TipoHallazgo,
        gravedad: GravedadDiagnostico,
        problema: String,
        descripcion: String,
        causaProbable: String,
        consecuencias: String,
        componente: String,
        recomendacion: String,
        evidencia: String = "",
        verificaciones: String = "",
        excepcion: String = "",
        stack: String = ""
    ): EventoDiagnostico {
        val ahora = System.currentTimeMillis()
        return EventoDiagnostico(
            id = UUID.randomUUID().toString(),
            codigo = codigo,
            apartadoId = apartadoId,
            tipo = tipo,
            gravedad = gravedad,
            problema = problema,
            descripcion = descripcion,
            causaProbable = causaProbable,
            consecuencias = consecuencias,
            componente = componente,
            fechaMs = ahora,
            recomendacion = recomendacion,
            excepcion = excepcion,
            stack = stack,
            modulo = componente,
            versionApp = Actualizaciones.versionInstalada(context),
            dispositivo = "${Build.MODEL} · Android ${Build.VERSION.RELEASE} " +
                "(API ${Build.VERSION.SDK_INT})",
            evidencia = evidencia,
            verificaciones = verificaciones
        )
    }

    private fun resultado(
        apartadoId: String,
        estado: EstadoApartado,
        detalle: String,
        evidencia: String,
        eventos: List<EventoDiagnostico> = emptyList()
    ) = ResultadoApartado(apartadoId, estado, detalle, evidencia, eventos)

    suspend fun ejecutar(
        context: Context,
        completo: Boolean,
        progreso: (hechos: Int, total: Int, apartado: String) -> Unit = { _, _, _ -> }
    ): List<ResultadoApartado> = withContext(Dispatchers.IO) {
        val detectores = detectores()
        val resultados = ArrayList<ResultadoApartado>(detectores.size)
        for ((indice, detector) in detectores.withIndex()) {
            progreso(indice, detectores.size, detector.first.nombre)
            val inicio = System.currentTimeMillis()
            val parcial = try {
                detector.second(context, completo)
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                resultado(
                    detector.first.id, EstadoApartado.ERROR,
                    "El detector falló: ${t.message ?: t.javaClass.simpleName}",
                    t.javaClass.name,
                    listOf(
                        evento(
                            context, detector.first.id, "DETECTOR_FALLO",
                            TipoHallazgo.ERROR_OPERATIVO, GravedadDiagnostico.MEDIO,
                            "El detector de ${detector.first.nombre} falló",
                            "La comprobación no pudo completarse: " +
                                (t.message ?: t.javaClass.simpleName),
                            "Hipótesis: un recurso esperado no estaba disponible.",
                            "Este apartado queda sin verificar en esta ejecución.",
                            detector.first.nombre,
                            "Repite el diagnóstico; si persiste, revisa el registro técnico.",
                            evidencia = t.javaClass.name,
                            verificaciones = "Detector aislado: el resto de apartados continúa.",
                            excepcion = t.javaClass.name,
                            stack = t.stackTrace.take(8).joinToString("\n") { "  at $it" }
                        )
                    )
                )
            }
            resultados.add(
                parcial.copy(duracionMs = System.currentTimeMillis() - inicio)
            )
            progreso(indice + 1, detectores.size, detector.first.nombre)
        }
        // Tras diagnosticar (la evidencia ya quedó registrada), la
        // recuperación segura se invoca automáticamente: temporales
        // propios y latido obsoleto, con respaldo y anti-ciclos.
        runCatchingSeguro {
            RecuperacionAutonoma.ejecutarSeguras(context, incluirLatido = true)
        }
        resultados
    }

    private fun detectores():
        List<Pair<ApartadoDiagnostico, suspend (Context, Boolean) -> ResultadoApartado>> {
        val porId = ApartadosDiagnostico.TODOS.associateBy { it.id }
        fun d(
            id: String,
            f: suspend (Context, Boolean) -> ResultadoApartado
        ) = porId.getValue(id) to f
        return listOf(
            d("excepciones") { c, _ -> excepciones(c) },
            d("salidas-proceso") { c, _ -> salidasProceso(c) },
            d("watchdog") { c, _ -> watchdog(c) },
            d("memoria") { c, _ -> memoria(c) },
            d("almacenamiento") { c, completo -> almacenamiento(c, completo) },
            d("multimedia") { c, _ -> multimedia(c) },
            d("ffmpeg") { c, completo -> ffmpeg(c, completo) },
            d("webp") { c, completo -> webp(c, completo) },
            d("opus") { c, completo -> opus(c, completo) },
            d("node") { c, completo -> node(c, completo) },
            d("baileys") { c, _ -> baileys(c) },
            d("red") { c, _ -> red(c) },
            d("integridad-app") { c, _ -> integridadApp(c) },
            d("integridad-archivos") { c, completo -> integridadArchivos(c, completo) },
            d("permisos") { c, _ -> permisos(c) },
            d("componentes") { c, _ -> componentes(c) },
            d("dependencias") { c, _ -> dependencias(c) },
            d("recursos") { c, _ -> recursos(c) },
            d("compatibilidad") { c, _ -> compatibilidad(c) },
            d("actualizacion") { c, completo -> actualizacion(c, completo) },
            d("migracion") { c, _ -> migracion(c) },
            d("modificaciones") { c, completo -> modificaciones(c, completo) },
            d("configuracion") { c, _ -> configuracion(c) },
            d("privacidad") { c, _ -> privacidad(c) }
        )
    }

    /**
     * Eventos informables de una ejecución: los de cada detector más uno
     * sintetizado por apartado en ADVERTENCIA/PENDIENTE/ERROR/
     * NO_VERIFICABLE sin evento propio, para que ningún estado no
     * correcto quede sin informar. CORRECTO no genera nada.
     */
    fun eventosDeResultados(
        context: Context,
        resultados: List<ResultadoApartado>
    ): List<EventoDiagnostico> {
        val eventos = resultados.flatMap { it.eventos }.toMutableList()
        // Un mismo corte de red no genera varios avisos: si el apartado
        // de red está en ADVERTENCIA sin red y la comprobación de
        // actualización falló por la misma causa, se emite un único
        // aviso agrupado BAJO con ambos detalles íntegros. Con red
        // validada (DNS/TLS) cada fallo se sigue informando aparte.
        val sinRed = resultados.filter {
            it.estado == EstadoApartado.ADVERTENCIA &&
                it.eventos.isEmpty() &&
                (it.apartadoId == "red" || it.apartadoId == "actualizacion") &&
                IncidenteRed.esTextoSinRed(it.detalle + " " + it.evidencia)
        }
        val agrupados = if (sinRed.size > 1) sinRed.map { it.apartadoId }.toSet()
            else emptySet()
        if (agrupados.isNotEmpty()) {
            eventos.add(
                evento(
                    context, "red", "INCIDENTE_RED_AGRUPADO",
                    TipoHallazgo.ANOMALIA, GravedadDiagnostico.BAJO,
                    "Sin conexión: un solo incidente de red",
                    sinRed.joinToString("\n") {
                        "· ${it.apartado?.nombre ?: it.apartadoId}: ${it.detalle}"
                    },
                    "Corte transitorio de red: sin red activa en ese momento.",
                    "Los informes quedan en cola y salen al recuperar " +
                        "conexión; la comprobación de actualización se reintenta sola.",
                    "Red y conectividad",
                    "Comprueba wifi/datos; no es un fallo de la aplicación.",
                    evidencia = sinRed.joinToString(" | ") { it.evidencia },
                    verificaciones = "Apartados de red y actualización " +
                        "ejecutados en el mismo diagnóstico."
                )
            )
        }
        for (resultado in resultados) {
            if (resultado.apartadoId in agrupados) continue
            if (resultado.estado == EstadoApartado.CORRECTO) continue
            if (resultado.eventos.isNotEmpty()) continue
            val apartado = resultado.apartado
            val (gravedad, tipo) = when {
                resultado.estado == EstadoApartado.ADVERTENCIA &&
                    (resultado.apartadoId == "red" ||
                        resultado.apartadoId == "actualizacion") &&
                    IncidenteRed.esTextoSinRed(
                        resultado.detalle + " " + resultado.evidencia
                    ) -> GravedadDiagnostico.BAJO to TipoHallazgo.ANOMALIA
                resultado.estado == EstadoApartado.ERROR ->
                    GravedadDiagnostico.ALTO to TipoHallazgo.ERROR_OPERATIVO
                resultado.estado == EstadoApartado.ADVERTENCIA ->
                    GravedadDiagnostico.MEDIO to TipoHallazgo.ANOMALIA
                else ->
                    GravedadDiagnostico.BAJO to TipoHallazgo.ANOMALIA
            }
            eventos.add(
                evento(
                    context, resultado.apartadoId,
                    "ESTADO_" + resultado.estado.name,
                    tipo, gravedad,
                    "${apartado?.nombre ?: resultado.apartadoId}: " +
                        resultado.estado.etiqueta,
                    resultado.detalle,
                    "Detectado por el motor de diagnóstico en esta ejecución.",
                    "El apartado no está en estado correcto ahora mismo.",
                    apartado?.nombre ?: resultado.apartadoId,
                    "Revisa el apartado en Diagnóstico del sistema.",
                    evidencia = resultado.evidencia,
                    verificaciones = "Detector del apartado ejecutado ahora."
                )
            )
        }
        return eventos
    }

    // -- Detectores -------------------------------------------------------

    private fun excepciones(context: Context): ResultadoApartado {
        val eventos = AlmacenDiagnostico.leerEventos(context)
            .filter { it.codigo == "EXCEPCION_NO_CONTROLADA" }
        val manejador = Thread.getDefaultUncaughtExceptionHandler() != null
        return if (eventos.isEmpty()) {
            resultado(
                "excepciones", EstadoApartado.CORRECTO,
                "Sin excepciones no controladas registradas; captura instalada.",
                "manejador=${if (manejador) "instalado" else "ausente"}"
            )
        } else {
            val ultimo = eventos.maxByOrNull { it.ultimaVezMs }!!
            val versionActual = Actualizaciones.versionInstalada(context)
            if (ultimo.versionApp.isNotBlank() &&
                ultimo.versionApp != versionActual
            ) {
                // Excepción de una versión anterior: historia, no un fallo
                // vigente de la versión instalada.
                return resultado(
                    "excepciones", EstadoApartado.CORRECTO,
                    "Sin excepciones en la versión actual; la última " +
                        "registrada fue en la versión ${ultimo.versionApp} " +
                        "(histórica).",
                    "manejador=instalado · última histórica=" +
                        "${ultimo.evidencia}"
                )
            }
            resultado(
                "excepciones", EstadoApartado.ADVERTENCIA,
                "Última excepción no controlada registrada en el historial " +
                    "(${ultimo.ocurrencias} vez/veces).",
                ultimo.evidencia
            )
        }
    }

    private fun salidasProceso(context: Context): ResultadoApartado {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE)
            as ActivityManager
        val salidas = am.getHistoricalProcessExitReasons(context.packageName, 0, 20)
        if (salidas.isEmpty()) {
            return resultado(
                "salidas-proceso", EstadoApartado.NO_VERIFICABLE,
                "Sin salidas registradas: no hay evidencia ni de fallo ni de salud.",
                "0 salidas"
            )
        }
        val conteo = salidas.groupingBy { nombreSalida(it.reason) }.eachCount()
        val ultima = salidas.maxByOrNull { it.timestamp }!!
        val graves = salidas.count {
            it.reason == ApplicationExitInfo.REASON_CRASH ||
                it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                it.reason == ApplicationExitInfo.REASON_ANR ||
                it.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
        }
        val eventos = mutableListOf<EventoDiagnostico>()
        if (ultima.reason == ApplicationExitInfo.REASON_CRASH ||
            ultima.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
            ultima.reason == ApplicationExitInfo.REASON_ANR
        ) {
            eventos.add(
                evento(
                    context, "salidas-proceso", "ULTIMA_SALIDA_GRAVE",
                    TipoHallazgo.ERROR_OPERATIVO, GravedadDiagnostico.ALTO,
                    "La última salida del proceso fue ${nombreSalida(ultima.reason)}",
                    "Android registró la última terminación como " +
                        "${nombreSalida(ultima.reason)}" +
                        (ultima.description?.let { ": $it" } ?: "") + ".",
                    "Hipótesis: fallo del código o bloqueo del hilo principal " +
                        "en la sesión anterior.",
                    "La app se cerró sin completar el trabajo en curso.",
                    "proceso principal",
                    "Repite la acción; el apartado de excepciones guarda el stack si fue un crash.",
                    evidencia = conteo.entries.joinToString(" · ") { "${it.key}=${it.value}" },
                    verificaciones = "ApplicationExitInfo, últimas ${salidas.size} salidas."
                )
            )
        }
        val estado = when {
            eventos.isNotEmpty() -> EstadoApartado.ERROR
            graves > 0 -> EstadoApartado.ADVERTENCIA
            else -> EstadoApartado.CORRECTO
        }
        return resultado(
            "salidas-proceso", estado,
            "Última salida: ${nombreSalida(ultima.reason)}. " +
                "${salidas.size} salida(s) revisadas, $graves grave(s) en el historial.",
            conteo.entries.joinToString(" · ") { "${it.key}=${it.value}" },
            eventos
        )
    }

    private fun nombreSalida(razon: Int): String = when (razon) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "SALIDA_PROPIA"
        ApplicationExitInfo.REASON_SIGNALED -> "SEÑAL"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "MEMORIA_BAJA"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVO"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "FALLO_INICIALIZACIÓN"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "CAMBIO_PERMISOS"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "RECURSOS_EXCESIVOS"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "SOLICITADA_USUARIO"
        ApplicationExitInfo.REASON_USER_STOPPED -> "DETENIDA_USUARIO"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCIA_MUERTA"
        ApplicationExitInfo.REASON_OTHER -> "OTRA"
        else -> "CÓDIGO_$razon"
    }

    private suspend fun watchdog(context: Context): ResultadoApartado {
        val latido = AlmacenDiagnostico.leerLatido(context)
        val edadArchivo = latido?.let {
            System.currentTimeMillis() - it.optLong("latido", 0L)
        }
        // Sonda real del hilo principal con límite de 2 s.
        val inicio = System.currentTimeMillis()
        val respondio = withContext(Dispatchers.Main) { true }
        val latencia = System.currentTimeMillis() - inicio
        val edadSonda = VigilanteDiagnostico.latidoPrincipalEdadMs()
        val estado = when {
            !respondio || latencia > 2_000 -> EstadoApartado.ERROR
            edadSonda > 20_000 && VigilanteDiagnostico.enPrimerPlano() ->
                EstadoApartado.ADVERTENCIA
            else -> EstadoApartado.CORRECTO
        }
        return resultado(
            "watchdog", estado,
            "Latido del proceso y sonda del hilo principal medidos ahora.",
            "latido hace ${edadArchivo?.let { "${it / 1000} s" } ?: "sin datos"} · " +
                "sonda principal ${latencia} ms · edad sonda vigilante " +
                "${edadSonda / 1000} s · primer plano=" +
                if (VigilanteDiagnostico.enPrimerPlano()) "sí" else "no"
        )
    }

    private fun memoria(context: Context): ResultadoApartado {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE)
            as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        val montonUsado = (runtime.totalMemory() - runtime.freeMemory()) / 1048576
        val montonMax = runtime.maxMemory() / 1048576
        val pss = Debug.getPss() / 1024
        val eventos = mutableListOf<EventoDiagnostico>()
        if (info.lowMemory) {
            eventos.add(
                evento(
                    context, "memoria", "MEMORIA_BAJA_SISTEMA",
                    TipoHallazgo.ANOMALIA, GravedadDiagnostico.MEDIO,
                    "Android declara memoria baja en el sistema",
                    "ActivityManager marca lowMemory con " +
                        "${info.availMem / 1048576} MB disponibles.",
                    "Hipótesis: muchas apps residentes o una fuga en alguna app.",
                    "Android puede matar procesos en segundo plano, incluido el fondo de WhatsApp.",
                    "sistema",
                    "Cierra apps pesadas y repite la medición.",
                    evidencia = "disponible=${info.availMem / 1048576} MB · " +
                        "umbral=${info.threshold / 1048576} MB",
                    verificaciones = "ActivityManager.MemoryInfo en el momento."
                )
            )
        }
        return resultado(
            "memoria",
            if (info.lowMemory) EstadoApartado.ADVERTENCIA else EstadoApartado.CORRECTO,
            if (info.lowMemory) "Memoria del sistema bajo presión."
            else "Memoria en rango.",
            "RAM libre=${info.availMem / 1048576} MB de ${info.totalMem / 1048576} MB · " +
                "montón app=$montonUsado/$montonMax MB · PSS=$pss MB",
            eventos
        )
    }

    private fun almacenamiento(context: Context, completo: Boolean): ResultadoApartado {
        val stat = StatFs(context.filesDir.absolutePath)
        val libreGb = stat.availableBytes / 1073741824.0
        val cache = tamanoCarpeta(context.cacheDir, limite = 20_000)
        val datos = if (completo) {
            tamanoCarpeta(context.filesDir, limite = 50_000)
        } else {
            -1L
        }
        val eventos = mutableListOf<EventoDiagnostico>()
        if (libreGb < 0.5) {
            eventos.add(
                evento(
                    context, "almacenamiento", "ESPACIO_CRITICO",
                    TipoHallazgo.ERROR_OPERATIVO, GravedadDiagnostico.ALTO,
                    "Queda menos de 0,5 GB libre",
                    "El volumen de datos tiene " +
                        String.format(Locale.US, "%.2f", libreGb) + " GB libres.",
                    "Hipótesis: descargas, vídeos o caché acumulados.",
                    "Crear stickers, descargar actualizaciones o guardar copias puede fallar.",
                    "almacenamiento interno",
                    "Libera espacio y repite el diagnóstico.",
                    evidencia = "libre=${String.format(Locale.US, "%.2f", libreGb)} GB",
                    verificaciones = "StatFs sobre filesDir."
                )
            )
        }
        return resultado(
            "almacenamiento",
            when {
                libreGb < 0.5 -> EstadoApartado.ERROR
                libreGb < 2.0 -> EstadoApartado.ADVERTENCIA
                else -> EstadoApartado.CORRECTO
            },
            "Espacio libre medido en el volumen de la app.",
            "libre=${String.format(Locale.US, "%.1f", libreGb)} GB · " +
                "caché=${cache / 1048576} MB" +
                if (datos >= 0) " · datos=${datos / 1048576} MB" else " · datos no medidos (rápido)",
            eventos
        )
    }

    private fun tamanoCarpeta(carpeta: File, limite: Int): Long {
        var total = 0L
        var vistos = 0
        val pila = ArrayDeque<File>()
        pila.add(carpeta)
        while (pila.isNotEmpty() && vistos < limite) {
            val actual = pila.removeLast()
            vistos++
            if (actual.isDirectory) {
                actual.listFiles()?.forEach { pila.add(it) }
            } else {
                total += actual.length()
            }
        }
        return total
    }

    private fun multimedia(context: Context): ResultadoApartado {
        val lista = MediaCodecList(MediaCodecList.ALL_CODECS)
        val tipos = lista.codecInfos.flatMap { it.supportedTypes.toList() }.toSet()
        val buscados = listOf(
            "video/avc", "video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9",
            "audio/opus", "audio/mp4a-latm", "audio/vorbis"
        )
        val presentes = buscados.filter { it in tipos }
        val ausentes = buscados.filter { it !in tipos }
        return resultado(
            "multimedia",
            if ("video/avc" in tipos) EstadoApartado.CORRECTO
            else EstadoApartado.ADVERTENCIA,
            "Códecs declarados por Android (MediaCodecList).",
            "presentes=${presentes.joinToString(", ").ifBlank { "ninguno" }} · " +
                "ausentes=${ausentes.joinToString(", ").ifBlank { "ninguno" }}"
        )
    }

    private fun binarioNativo(context: Context, nombre: String): File =
        File(context.applicationInfo.nativeLibraryDir ?: "", nombre)

    private fun ejecutarVersion(binario: File, argumentos: List<String>): String? {
        if (!binario.canExecute()) return null
        var proceso: Process? = null
        return try {
            proceso = ProcessBuilder(listOf(binario.absolutePath) + argumentos)
                .redirectErrorStream(true).start()
            val salida = StringBuilder()
            val lector = Thread {
                runCatchingSeguro {
                    proceso!!.inputStream.bufferedReader().useLines { lineas ->
                        for (linea in lineas) {
                            if (salida.length < 8192) salida.appendLine(linea)
                        }
                    }
                }
            }.apply { isDaemon = true; start() }
            if (!proceso.waitFor(10, TimeUnit.SECONDS)) {
                proceso.destroyForcibly()
                return null
            }
            lector.join(1000)
            if (proceso.exitValue() != 0) null
            else salida.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(100)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            runCatchingSeguro { proceso?.destroyForcibly() }
            null
        }
    }

    private fun ejecutarTexto(binario: File, argumentos: List<String>): String? {
        if (!binario.canExecute()) return null
        var proceso: Process? = null
        return try {
            proceso = ProcessBuilder(listOf(binario.absolutePath) + argumentos)
                .redirectErrorStream(true).start()
            val salida = StringBuilder()
            val lector = Thread {
                runCatchingSeguro {
                    proceso!!.inputStream.bufferedReader().useLines { lineas ->
                        for (linea in lineas) {
                            if (salida.length < 262144) salida.appendLine(linea)
                        }
                    }
                }
            }.apply { isDaemon = true; start() }
            if (!proceso.waitFor(15, TimeUnit.SECONDS)) {
                proceso.destroyForcibly()
                return null
            }
            lector.join(1000)
            salida.toString()
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            runCatchingSeguro { proceso?.destroyForcibly() }
            null
        }
    }

    private fun ffmpeg(context: Context, completo: Boolean): ResultadoApartado {
        val ffmpeg = binarioNativo(context, "libffmpeg.so")
        val ffprobe = binarioNativo(context, "libffprobe.so")
        val presentes = ffmpeg.isFile && ffprobe.isFile
        if (!completo) {
            return resultado(
                "ffmpeg",
                if (presentes) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
                if (presentes) "Binarios FFmpeg/FFprobe presentes (versión en completo)."
                else "Falta un binario del motor multimedia.",
                "ffmpeg=${ffmpeg.length()} B · ffprobe=${ffprobe.length()} B"
            )
        }
        val vFfmpeg = ejecutarVersion(ffmpeg, listOf("-version"))
        val vFfprobe = ejecutarVersion(ffprobe, listOf("-version"))
        val ok = vFfmpeg != null && vFfprobe != null
        return resultado(
            "ffmpeg",
            if (ok) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
            if (ok) "FFmpeg y FFprobe se ejecutaron y respondieron su versión."
            else "Un binario no respondió al ejecutarlo.",
            "ffmpeg=${vFfmpeg ?: "sin respuesta"} · ffprobe=${vFfprobe ?: "sin respuesta"}"
        )
    }

    private fun webp(context: Context, completo: Boolean): ResultadoApartado {
        val ffmpeg = binarioNativo(context, "libffmpeg.so")
        if (!completo) {
            return resultado(
                "webp",
                if (ffmpeg.isFile) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
                "Codificador WebP del motor presente (prueba real en completo).",
                "libffmpeg=${ffmpeg.length()} B"
            )
        }
        val codificadores = ejecutarTexto(ffmpeg, listOf("-hide_banner", "-encoders"))
        val tieneLibwebp = codificadores?.contains("libwebp") == true
        // Prueba real: codificar un 512×512 con Android y medir bytes.
        val bitmap = createBitmap(512, 512)
        val salida = ByteArrayOutputStream()
        val formato = Bitmap.CompressFormat.WEBP_LOSSY
        val codificado = runCatchingSeguro {
            bitmap.compress(formato, 80, salida)
        }.getOrDefault(false)
        bitmap.recycle()
        val ok = tieneLibwebp && codificado && salida.size() > 0
        return resultado(
            "webp",
            if (ok) EstadoApartado.CORRECTO else EstadoApartado.ADVERTENCIA,
            if (ok) "libwebp presente y codificación 512×512 real correcta."
            else "No se pudo confirmar la codificación WebP completa.",
            "libwebp=${if (tieneLibwebp) "sí" else "no"} · prueba Android=" +
                "${salida.size()} B"
        )
    }

    private fun opus(context: Context, completo: Boolean): ResultadoApartado {
        val tipos = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
            .flatMap { it.supportedTypes.toList() }.toSet()
        val androidOpus = "audio/opus" in tipos
        if (!completo) {
            return resultado(
                "opus",
                if (androidOpus) EstadoApartado.CORRECTO else EstadoApartado.ADVERTENCIA,
                "Códec Opus de Android " +
                    if (androidOpus) "declarado." else "no declarado (FFmpeg en completo).",
                "audio/opus=${if (androidOpus) "sí" else "no"}"
            )
        }
        val codificadores = ejecutarTexto(
            binarioNativo(context, "libffmpeg.so"),
            listOf("-hide_banner", "-encoders")
        )
        val libopus = codificadores?.contains("libopus") == true
        val ok = libopus || androidOpus
        return resultado(
            "opus",
            if (ok) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
            if (ok) "Codificador Opus disponible para el audio integrado."
            else "Sin codificador Opus comprobable.",
            "libopus=${if (libopus) "sí" else "no"} · Android=" +
                if (androidOpus) "sí" else "no"
        )
    }

    private fun node(context: Context, completo: Boolean): ResultadoApartado {
        val node = binarioNativo(context, "libnode.so")
        fun versionEntorno() = runCatchingSeguro {
            File(context.filesDir, "terminal/node/.version").readText().trim()
        }.getOrNull()
        var entorno = versionEntorno()
        var reparado = false
        if (node.isFile && entorno != TerminalEnvironment.VERSION) {
            // Entorno sin extraer o de otra versión: se repara aquí mismo
            // (misma extracción atómica que al abrir la terminal), en vez
            // de dejar una ADVERTENCIA eterna hasta abrir la terminal.
            reparado = runCatchingSeguro {
                TerminalEnvironment.prepare(context)
                true
            }.getOrDefault(false)
            entorno = versionEntorno()
        }
        val entornoOk = entorno == TerminalEnvironment.VERSION
        if (!node.isFile) {
            return resultado(
                "node", EstadoApartado.ERROR,
                "Falta el motor Node empaquetado (libnode.so).",
                "libnode=ausente · entorno=${entorno ?: "sin datos"}/" +
                    TerminalEnvironment.VERSION,
                listOf(evento(
                    context, "node", "NODE_AUSENTE",
                    TipoHallazgo.ERROR_OPERATIVO, GravedadDiagnostico.ALTO,
                    "Motor Node ausente",
                    "No se encontró libnode.so en las librerías nativas.",
                    "Hipótesis: instalación incompleta o ABI no compatible.",
                    "WhatsApp en segundo plano y la CLI no pueden funcionar.",
                    "Node.js integrado",
                    "Reinstala la versión oficial sin borrar los datos.",
                    evidencia = "nativeLibraryDir sin libnode.so",
                    verificaciones = "Presencia del binario empaquetado."
                ))
            )
        }
        if (!completo) {
            return resultado(
                "node",
                if (entornoOk) EstadoApartado.CORRECTO
                else EstadoApartado.ERROR,
                if (entornoOk) {
                    "Motor Node empaquetado y entorno en la versión " +
                        "esperada" +
                        if (reparado) " (reextraído automáticamente ahora)."
                        else "."
                } else {
                    "El entorno Node no se pudo dejar en la versión " +
                        "esperada ni reextrayéndolo."
                },
                "libnode=${node.length() / 1048576} MB · entorno=" +
                    "${entorno ?: "sin datos"}/${TerminalEnvironment.VERSION}" +
                    if (reparado) " · reparado=sí" else ""
            )
        }
        val version = ejecutarVersion(node, listOf("--version"))
        val ok = version != null && entornoOk
        return resultado(
            "node",
            if (ok) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
            if (ok) "Node se ejecutó y respondió su versión."
            else "Node no respondió o el entorno no coincide.",
            "node=${version ?: "sin respuesta"} · entorno=" +
                "${entorno ?: "sin datos"}/${TerminalEnvironment.VERSION}"
        )
    }

    @Volatile
    private var ultimoRelanzamientoFondoMs = 0L

    /** Relanza el proceso de fondo como mucho cada 5 minutos. */
    private fun relanzarFondoSiToca(context: Context): Boolean {
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoRelanzamientoFondoMs < 5 * 60 * 1000L) {
            return false
        }
        ultimoRelanzamientoFondoMs = ahora
        return runCatchingSeguro {
            WhatsAppFondo.iniciar(context)
            true
        }.getOrDefault(false)
    }

    private fun baileys(context: Context): ResultadoApartado {
        // Estado observable sin leer credenciales: deseo, PID vivo y
        // estado de conexión reconciliado por el administrador.
        val deseado = WhatsAppFondo.deseado(context)
        val pid = WhatsAppFondo.pid(context)
        val conexion = WhatsAppFondoManager.leerConexion(context)
        val eventos = mutableListOf<EventoDiagnostico>()
        val estado: EstadoApartado
        val detalle: String
        when {
            deseado && pid == null -> {
                // Corrección del proceso de fondo: si está deseado y
                // no existe, se relanza automáticamente (con espera
                // entre intentos) en vez de dejar el socket caído y
                // las pruebas sin poder enviarse.
                val relanzado = relanzarFondoSiToca(context)
                estado = EstadoApartado.ADVERTENCIA
                detalle = "El fondo está deseado pero el proceso no existe; " +
                    if (relanzado) {
                        "recuperación automática relanzada ahora."
                    } else {
                        "recuperación automática en curso."
                    }
                eventos.add(
                    evento(
                        context, "baileys", "FONDO_DESEADO_AUSENTE",
                        TipoHallazgo.ERROR_OPERATIVO, GravedadDiagnostico.MEDIO,
                        "Segundo plano deseado sin proceso vivo",
                        "El usuario dejó el fondo activado y no hay proceso Node " +
                            "de fondo observable.",
                        "Hipótesis: Android retiró el proceso o el servicio se detuvo.",
                        "No se reciben mensajes ni acuses hasta que se recupere.",
                        "WhatsApp en segundo plano",
                        "Reactiva el fondo desde el panel WHATSAPP si no se recupera solo.",
                        evidencia = "deseado=sí · pid=ninguno · conexión=$conexion",
                        verificaciones = "PID en /proc y conexion.json reconciliado; " +
                            "sin leer credenciales."
                    )
                )
            }
            pid != null && conexion == "conectado" -> {
                estado = EstadoApartado.CORRECTO
                detalle = "Proceso de fondo vivo y conexión registrada como conectada."
            }
            pid != null -> {
                estado = EstadoApartado.ADVERTENCIA
                detalle = "Proceso vivo con conexión «${conexion.ifBlank { "sin datos" }}»."
            }
            else -> {
                // Detenido por elección del usuario es el estado real y
                // correcto, no un PENDIENTE eterno.
                estado = EstadoApartado.CORRECTO
                detalle = "Fondo detenido por elección del usuario; " +
                    "sin proceso que verificar."
            }
        }
        return resultado(
            "baileys", estado, detalle,
            "deseado=${if (deseado) "sí" else "no"} · pid=${pid ?: "ninguno"} · " +
                "conexión=${conexion.ifBlank { "sin datos" }}",
            eventos
        )
    }

    private fun red(context: Context): ResultadoApartado {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as ConnectivityManager
        val redActiva = cm.activeNetwork
        val capacidades = redActiva?.let { cm.getNetworkCapabilities(it) }
        val internet = capacidades?.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) == true
        val validada = capacidades?.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        ) == true
        val vpn = capacidades?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val wifi = capacidades?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val movil = capacidades?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val offline = ModoOperacion.esOffline(context)
        val transporte = when {
            vpn -> "VPN"
            wifi -> "WiFi"
            movil -> "móvil"
            redActiva != null -> "otra"
            else -> "sin red"
        }
        return resultado(
            "red",
            // Estado real de la red, no del modo: OFFLINE es una
            // elección válida (los informes de diagnóstico quedan
            // exentos y siguen usando internet), no un PENDIENTE.
            when {
                redActiva == null || !internet -> EstadoApartado.ADVERTENCIA
                !validada -> EstadoApartado.ADVERTENCIA
                else -> EstadoApartado.CORRECTO
            },
            when {
                redActiva == null ->
                    "Sin red activa ahora; los informes quedan en cola " +
                        "y salen al recuperar conexión."
                !validada -> "Red presente pero no validada por Android."
                offline -> "Red activa y validada. Modo OFFLINE de la " +
                    "app: los informes de diagnóstico siguen enviándose."
                else -> "Red activa y validada."
            },
            "transporte=$transporte · internet=$internet · validada=$validada · " +
                "modo=${ModoOperacion.etiqueta(ModoOperacion.leer(context))}"
        )
    }

    /** SHA-256 del certificado de firma instalado; null si no se puede leer. */
    fun hashFirma(context: Context): String? = runCatchingSeguro {
        val info = context.packageManager.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
        )
        val firma = info.signingInfo?.apkContentsSigners?.firstOrNull()
            ?: info.signingInfo?.signingCertificateHistory?.firstOrNull()
            ?: return null
        MessageDigest.getInstance("SHA-256").digest(firma.toByteArray())
            .joinToString("") { "%02x".format(java.util.Locale.US, it) }
    }.getOrNull()

    private fun integridadApp(context: Context): ResultadoApartado {
        val flags = context.applicationInfo.flags
        val depurable = flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val respaldo = flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        val claro = flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0
        val firma = hashFirma(context)
        val eventos = mutableListOf<EventoDiagnostico>()
        if (depurable) {
            eventos.add(
                evento(
                    context, "integridad-app", "APP_DEPURABLE",
                    TipoHallazgo.VULNERABILIDAD_CONFIRMADA, GravedadDiagnostico.ALTO,
                    "La app instalada es depurable",
                    "FLAG_DEBUGGABLE está activo: otro proceso con acceso físico " +
                        "o adb podría inspeccionar la memoria de la app.",
                    "Causa confirmada: build depurable instalada.",
                    "Exposición de datos en memoria y del almacén privado.",
                    "aplicación",
                    "Instala la versión de publicación (no depurable).",
                    evidencia = "flags=$flags",
                    verificaciones = "ApplicationInfo.flags en el momento."
                )
            )
        }
        if (claro) {
            eventos.add(
                evento(
                    context, "integridad-app", "TRAFICO_EN_CLARO",
                    TipoHallazgo.VULNERABILIDAD_CONFIRMADA, GravedadDiagnostico.MEDIO,
                    "La app permite tráfico HTTP en claro",
                    "FLAG_USES_CLEARTEXT_TRAFFIC está activo.",
                    "Causa confirmada: configuración del manifiesto.",
                    "Un intermediario de red podría leer o alterar tráfico HTTP.",
                    "aplicación",
                    "Desactiva el tráfico en claro en el manifiesto.",
                    evidencia = "flags=$flags",
                    verificaciones = "ApplicationInfo.flags en el momento."
                )
            )
        }
        if (respaldo) {
            eventos.add(
                evento(
                    context, "integridad-app", "RESPALDO_PERMITIDO",
                    TipoHallazgo.SOSPECHA, GravedadDiagnostico.BAJO,
                    "La copia de seguridad de datos está permitida",
                    "FLAG_ALLOW_BACKUP activo: adb backup podría extraer datos " +
                        "si el dispositivo lo autoriza.",
                    "Hipótesis: configuración heredada del manifiesto.",
                    "Posible extracción de datos con acceso físico autorizado.",
                    "aplicación",
                    "Valora android:allowBackup=false.",
                    evidencia = "flags=$flags",
                    verificaciones = "ApplicationInfo.flags en el momento."
                )
            )
        }
        return resultado(
            "integridad-app",
            when {
                depurable || claro -> EstadoApartado.ERROR
                respaldo || firma == null -> EstadoApartado.ADVERTENCIA
                else -> EstadoApartado.CORRECTO
            },
            "Firma, depurabilidad, respaldo y tráfico en claro comprobados.",
            "firma SHA-256=${firma?.take(16) ?: "sin datos"}… · depurable=$depurable · " +
                "respaldo=$respaldo · claro=$claro",
            eventos
        )
    }

    private fun sha256Archivo(archivo: File): String? = runCatchingSeguro {
        val digest = MessageDigest.getInstance("SHA-256")
        archivo.inputStream().use { entrada ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val leidos = entrada.read(buffer)
                if (leidos <= 0) break
                digest.update(buffer, 0, leidos)
            }
        }
        digest.digest().joinToString("") { "%02x".format(java.util.Locale.US, it) }
    }.getOrNull()

    private fun integridadArchivos(context: Context, completo: Boolean): ResultadoApartado {
        val base = AlmacenDiagnostico.leerLineaBase(context)
        val stickerSh = File(context.filesDir, "terminal/bin/sticker.sh")
        val waAuth = File(context.filesDir, "terminal/node/wa-auth.mjs")
        val whatsappMjs = File(context.filesDir, "terminal/node/whatsapp.mjs")
        val archivos = listOf(stickerSh, waAuth, whatsappMjs)
        var presentes = archivos.count { it.isFile }
        if (presentes < archivos.size) {
            // Reparación automática: reextraer el entorno oficial en vez
            // de dejar un PENDIENTE hasta abrir la terminal.
            runCatchingSeguro { TerminalEnvironment.prepare(context) }
            presentes = archivos.count { it.isFile }
        }
        if (!completo) {
            return resultado(
                "integridad-archivos",
                if (presentes == archivos.size) EstadoApartado.CORRECTO
                else EstadoApartado.ERROR,
                "Archivos críticos del motor $presentes/${archivos.size} presentes " +
                    "(hashes en completo).",
                archivos.joinToString(" · ") {
                    "${it.name}=${if (it.isFile) "${it.length()} B" else "ausente"}"
                }
            )
        }
        val hashes = archivos.associate { it.name to sha256Archivo(it) }
        val previos = base?.optJSONObject("hashesMotor")
        val versionBase = base?.optLong("versionCode", -1L) ?: -1L
        val cambioVersion = versionBase > 0 &&
            versionBase != Actualizaciones.versionCodeInstalado(context)
        val eventos = mutableListOf<EventoDiagnostico>()
        if (previos != null) {
            for ((nombre, hash) in hashes) {
                val previo = previos.optString(nombre)
                if (!cambioVersion && previo.isNotBlank() &&
                    hash != null && previo != hash
                ) {
                    eventos.add(
                        evento(
                            context, "integridad-archivos", "HASH_MOTOR_CAMBIADO",
                            TipoHallazgo.SOSPECHA, GravedadDiagnostico.ALTO,
                            "Cambió el hash de $nombre",
                            "El archivo extraído del motor no coincide con la línea base.",
                            "Hipótesis: actualización de la app (normal) o " +
                                "modificación inesperada del almacén privado.",
                            "El motor podría comportarse distinto de lo publicado.",
                            nombre,
                            "Si no actualizaste la app, reinstálala desde la release oficial.",
                            evidencia = "antes=${previo.take(16)}… ahora=${hash.take(16)}…",
                            verificaciones = "SHA-256 completo del archivo extraído."
                        )
                    )
                }
            }
        }
        return resultado(
            "integridad-archivos",
            when {
                presentes < archivos.size -> EstadoApartado.ERROR
                eventos.isNotEmpty() -> EstadoApartado.ADVERTENCIA
                else -> EstadoApartado.CORRECTO
            },
            when {
                previos == null ->
                    "Hashes calculados; línea base se crea en este diagnóstico completo."
                cambioVersion ->
                    "Hashes de la versión actual; la línea base se " +
                        "renueva tras la actualización legítima."
                else -> "Hashes comparados con la línea base."
            },
            hashes.entries.joinToString(" · ") {
                "${it.key}=${it.value?.take(12) ?: "sin hash"}…"
            },
            eventos
        )
    }

    private fun permisos(context: Context): ResultadoApartado {
        val info = runCatchingSeguro {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_PERMISSIONS
            )
        }.getOrNull()
        val solicitados = info?.requestedPermissions?.toList().orEmpty()
        val concedidos = solicitados.filter {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }
        val sensibles = listOf(
            "android.permission.READ_CONTACTS",
            "android.permission.MANAGE_EXTERNAL_STORAGE",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.READ_MEDIA_VIDEO"
        ).filter { it in concedidos }
        return resultado(
            "permisos", EstadoApartado.CORRECTO,
            "Permisos solicitados y concedidos inventariados; los sensibles " +
                "son los que la app usa para sus funciones.",
            "solicitados=${solicitados.size} · concedidos=${concedidos.size} · " +
                "sensibles concedidos=${sensibles.joinToString(", ") {
                    it.substringAfterLast('.')
                }.ifBlank { "ninguno" }} · notificaciones=" +
                PermisosApp.notificaciones(context) +
                " · contactos=" + PermisosApp.contactos(context)
        )
    }

    /** Componente exportado con su permiso (null = sin permiso). */
    data class ComponenteExportado(
        val clave: String,
        val permiso: String?
    )

    private fun componentesExportadosDetalle(
        context: Context
    ): List<ComponenteExportado> {
        val pm = context.packageManager
        val info = runCatchingSeguro {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
                    PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
            )
        }.getOrNull() ?: return emptyList()
        val exportados = mutableListOf<ComponenteExportado>()
        info.activities?.filter { it.exported }?.forEach {
            exportados.add(
                ComponenteExportado(
                    "actividad:${it.name.substringAfterLast('.')}", it.permission
                )
            )
        }
        info.services?.filter { it.exported }?.forEach {
            exportados.add(
                ComponenteExportado(
                    "servicio:${it.name.substringAfterLast('.')}", it.permission
                )
            )
        }
        info.receivers?.filter { it.exported }?.forEach {
            exportados.add(
                ComponenteExportado(
                    "receptor:${it.name.substringAfterLast('.')}", it.permission
                )
            )
        }
        info.providers?.filter { it.exported }?.forEach {
            exportados.add(
                ComponenteExportado(
                    "proveedor:${it.name.substringAfterLast('.')}",
                    it.readPermission ?: it.writePermission
                )
            )
        }
        return exportados.sortedBy { it.clave }
    }

    private fun componentesExportados(context: Context): List<String> =
        componentesExportadosDetalle(context).map { it.clave }

    /**
     * Exportados inesperados de verdad: fuera del conjunto propio conocido
     * y sin un permiso de sistema que los proteja. SystemJobService
     * (BIND_JOB_SERVICE) y ProfileInstallReceiver (DUMP) son de las
     * librerías, están protegidos por permisos que solo el sistema puede
     * tener y no son una vulnerabilidad: marcarlos era un falso [ALTO].
     */
    fun exportadosInesperados(
        detalle: List<ComponenteExportado>
    ): List<ComponenteExportado> {
        val esperados = setOf(
            "actividad:MainActivity",
            "receptor:BootReceiver",
            "proveedor:StickerPackProvider"
        )
        val permisosSistema = setOf(
            "android.permission.BIND_JOB_SERVICE",
            "android.permission.DUMP",
            "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
            "android.permission.BIND_ACCESSIBILITY_SERVICE"
        )
        return detalle.filter {
            it.clave !in esperados && it.permiso !in permisosSistema
        }
    }

    private fun componentes(context: Context): ResultadoApartado {
        val detalle = componentesExportadosDetalle(context)
        val exportados = detalle.map { it.clave }
        val inesperados = exportadosInesperados(detalle).map { it.clave }
        val eventos = mutableListOf<EventoDiagnostico>()
        if (inesperados.isNotEmpty()) {
            eventos.add(
                evento(
                    context, "componentes", "COMPONENTE_EXPORTADO_INESPERADO",
                    TipoHallazgo.SOSPECHA, GravedadDiagnostico.ALTO,
                    "Componentes exportados no esperados",
                    "Hay componentes accesibles desde otras apps fuera del " +
                        "conjunto conocido: ${inesperados.joinToString(", ")}.",
                    "Hipótesis: cambio de manifiesto en una actualización o " +
                        "modificación de la app instalada.",
                    "Otras apps podrían invocar esos componentes.",
                    "manifiesto",
                    "Verifica que la versión instalada es la release oficial.",
                    evidencia = "exportados=${exportados.joinToString(", ")}",
                    verificaciones = "PackageManager: actividades, servicios, " +
                        "receptores y proveedores exportados."
                )
            )
        }
        return resultado(
            "componentes",
            if (inesperados.isEmpty()) EstadoApartado.CORRECTO
            else EstadoApartado.ADVERTENCIA,
            if (inesperados.isEmpty()) {
                "Superficie exportada conocida; los componentes de " +
                    "librerías están protegidos por permisos de sistema."
            } else {
                "Superficie exportada inventariada contra el conjunto esperado."
            },
            "exportados=" + detalle.joinToString(", ") {
                it.clave + (it.permiso?.let { p ->
                    " [" + p.substringAfterLast('.') + "]"
                } ?: "")
            }.ifBlank { "ninguno" },
            eventos
        )
    }

    private fun dependencias(context: Context): ResultadoApartado {
        val kotlin = KotlinVersion.CURRENT.toString()
        val composePresente = runCatchingSeguro {
            Class.forName("androidx.compose.ui.platform.ComposeView")
        }.isSuccess
        val media3Presente = runCatchingSeguro {
            Class.forName("androidx.media3.exoplayer.ExoPlayer")
        }.isSuccess
        return resultado(
            "dependencias",
            if (composePresente) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
            "Versiones declaradas en la compilación y presencia en tiempo de ejecución.",
            "Kotlin=$kotlin · Compose BOM 2026.03.01 (presente=$composePresente) · " +
                "Media3 1.5.1 (presente=$media3Presente) · DataStore 1.1.7 · " +
                "corrutinas 1.10.1 · MIUIX 0.8.8 · entorno terminal " +
                TerminalEnvironment.VERSION
        )
    }

    private fun recursos(context: Context): ResultadoApartado {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val termico: Int = pm.currentThermalStatus
        val nombreTermico = when (termico) {
            PowerManager.THERMAL_STATUS_NONE -> "sin restricción"
            PowerManager.THERMAL_STATUS_LIGHT -> "leve"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderado"
            PowerManager.THERMAL_STATUS_SEVERE -> "grave"
            PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "emergencia"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "apagado térmico"
            else -> "código $termico"
        }
        val bateriaIntent = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val nivel = bateriaIntent?.let {
            val actual = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val escala = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (actual >= 0 && escala > 0) actual * 100 / escala else null
        }
        val tempBateria = bateriaIntent?.getIntExtra(
            BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE
        )?.takeIf { it != Int.MIN_VALUE }?.div(10.0)
        val carga = runCatchingSeguro {
            File("/proc/loadavg").readText().trim().split(" ").take(3)
                .joinToString(" ")
        }.getOrDefault("no disponible")
        val grave = termico >= PowerManager.THERMAL_STATUS_MODERATE ||
            (tempBateria ?: 0.0) >= 45.0
        return resultado(
            "recursos",
            if (grave) EstadoApartado.ADVERTENCIA else EstadoApartado.CORRECTO,
            "Estado térmico oficial de Android (las zonas internas solas no " +
                "son alarma), batería y carga.",
            "térmico=$nombreTermico · batería=${nivel ?: "N/D"}% · " +
                "temp batería=${tempBateria?.let {
                    String.format(Locale.US, "%.1f °C", it)
                } ?: "N/D"} · carga=$carga · núcleos=" +
                Runtime.getRuntime().availableProcessors()
        )
    }

    private fun compatibilidad(context: Context): ResultadoApartado {
        val abis = Build.SUPPORTED_ABIS.toList()
        val arm64 = "arm64-v8a" in abis
        val whatsapp = listOf("com.whatsapp", "com.whatsapp.w4b").firstNotNullOfOrNull {
            runCatchingSeguro {
                val info = context.packageManager.getPackageInfo(it, 0)
                "$it ${info.versionName}"
            }.getOrNull()
        }
        return resultado(
            "compatibilidad",
            if (arm64) EstadoApartado.CORRECTO else EstadoApartado.ERROR,
            "Android, arquitectura y WhatsApp comprobados.",
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
                "target=${context.applicationInfo.targetSdkVersion} · " +
                "ABIs=${abis.joinToString(",")} · WhatsApp=${whatsapp ?: "no instalado"}"
        )
    }

    private suspend fun actualizacion(
        context: Context,
        completo: Boolean
    ): ResultadoApartado {
        val instalada = Actualizaciones.versionInstalada(context)
        val codigo = Actualizaciones.versionCodeInstalado(context)
        if (!completo) {
            return resultado(
                "actualizacion", EstadoApartado.CORRECTO,
                "Versión instalada leída (comprobación por red en completo).",
                "versión=$instalada · versionCode=$codigo"
            )
        }
        // La detección de actualización queda exenta del modo OFFLINE
        // (igual que los informes): se comprueba de verdad y solo se
        // anuncia; descargar/instalar sigue siendo decisión del usuario.
        val comprobacion = Actualizaciones.comprobar(context)
        return comprobacion.fold(
            onSuccess = { info ->
                if (info == null) {
                    resultado(
                        "actualizacion", EstadoApartado.CORRECTO,
                        "Sin versión nueva publicada para este dispositivo.",
                        "versión=$instalada · versionCode=$codigo"
                    )
                } else {
                    resultado(
                        "actualizacion", EstadoApartado.PENDIENTE,
                        "Hay una versión nueva: ${info.version}. La app solo " +
                            "la anuncia; descarga e instala si aceptas.",
                        "instalada=$instalada · nueva=${info.version}"
                    )
                }
            },
            onFailure = { error ->
                resultado(
                    "actualizacion", EstadoApartado.ADVERTENCIA,
                    "No se pudo comprobar la actualización: " +
                        (error.message ?: error.javaClass.simpleName),
                    "versión=$instalada · versionCode=$codigo"
                )
            }
        )
    }

    private fun migracion(context: Context): ResultadoApartado {
        val codigo = Actualizaciones.versionCodeInstalado(context)
        val anterior = AlmacenDiagnostico.registrarVersionVista(context, codigo)
        val almacenes = listOf(
            "datastore/diagnostico.preferences_pb",
            "datastore/modo_operacion.preferences_pb",
            "datastore/whatsapp_fondo.preferences_pb"
        ).map { ruta ->
            val archivo = File(context.filesDir, ruta)
            "${ruta.substringAfterLast('/')}=${if (archivo.isFile) "${archivo.length()} B" else "ausente"}"
        }
        val eventos = mutableListOf<EventoDiagnostico>()
        if (anterior > 0 && anterior != codigo) {
            eventos.add(
                evento(
                    context, "migracion", "CAMBIO_DE_VERSION",
                    TipoHallazgo.INFORMATIVO, GravedadDiagnostico.INFORMATIVO,
                    "La app cambió de versión (versionCode $anterior → $codigo)",
                    "Primera ejecución del diagnóstico tras actualizar.",
                    "Causa: actualización instalada por el usuario.",
                    "Los almacenes propios se conservan; este diagnóstico los verifica.",
                    "migración",
                    "Ninguna acción necesaria si el resto de apartados está correcto.",
                    evidencia = almacenes.joinToString(" · "),
                    verificaciones = "versionCode guardado contra el instalado."
                )
            )
        }
        return resultado(
            "migracion", EstadoApartado.CORRECTO,
            if (anterior == -1L) {
                "Primera vez que el centro registra la versión."
            } else if (anterior == codigo) {
                "Misma versión que en el diagnóstico anterior."
            } else {
                "Migración de versión detectada y registrada."
            },
            "versionCode=$codigo · anterior=${if (anterior < 0) "sin datos" else anterior} · " +
                almacenes.joinToString(" · "),
            eventos
        )
    }

    private fun modificaciones(context: Context, completo: Boolean): ResultadoApartado {
        val firma = hashFirma(context)
        val detalle = componentesExportadosDetalle(context)
        val exportados = detalle.map { it.clave }
        val inesperados = exportadosInesperados(detalle).map { it.clave }
        val base = AlmacenDiagnostico.leerLineaBase(context)
        if (base == null) {
            // La línea base se crea en el primer diagnóstico, rápido o
            // completo: sin ella no hay PENDIENTE eterno que valga.
            guardarLineaBase(context, firma, exportados)
            return resultado(
                "modificaciones",
                if (inesperados.isEmpty()) EstadoApartado.CORRECTO
                else EstadoApartado.ADVERTENCIA,
                "Línea base creada ahora (firma, componentes y hashes " +
                    "del motor) y comparada con el estado actual.",
                "firma=${firma?.take(16) ?: "sin datos"}… · " +
                    "exportados=${exportados.size}" +
                    if (inesperados.isEmpty()) ""
                    else " · inesperados=${inesperados.joinToString(", ")}"
            )
        }
        val eventos = mutableListOf<EventoDiagnostico>()
        val firmaBase = base.optString("firma")
        if (firmaBase.isNotBlank() && firma != null && firmaBase != firma) {
            eventos.add(
                evento(
                    context, "modificaciones", "FIRMA_DISTINTA",
                    TipoHallazgo.SOSPECHA, GravedadDiagnostico.CRITICO,
                    "La firma de la app no coincide con la línea base",
                    "El certificado de firma cambió respecto al registrado.",
                    "Hipótesis: reinstalación con otra clave o app modificada; " +
                        "una actualización oficial conserva la firma.",
                    "La app instalada podría no ser la oficial.",
                    "aplicación",
                    "Reinstala desde la release oficial del repositorio.",
                    evidencia = "base=${firmaBase.take(16)}… actual=${firma.take(16)}…",
                    verificaciones = "SHA-256 del certificado de firma."
                )
            )
        }
        val exportadosBase = base.optJSONArray("exportados")?.let { arreglo ->
            (0 until arreglo.length()).map { arreglo.optString(it) }.toSet()
        } ?: emptySet()
        // Solo cuentan los inesperados de verdad (sin permiso de sistema);
        // un componente protegido nuevo tras actualizar no es sospecha.
        val nuevosInesperados = inesperados.filter { it !in exportadosBase }
        if (nuevosInesperados.isNotEmpty()) {
            eventos.add(
                evento(
                    context, "modificaciones", "EXPORTADOS_NUEVOS",
                    TipoHallazgo.SOSPECHA, GravedadDiagnostico.ALTO,
                    "Componentes exportados nuevos desde la línea base",
                    "Aparecieron: ${nuevosInesperados.joinToString(", ")}.",
                    "Hipótesis: actualización con cambios de manifiesto o " +
                        "modificación de la app.",
                    "Superficie accesible desde otras apps mayor que la registrada.",
                    "manifiesto",
                    "Si actualizaste, el diagnóstico completo renueva la línea base.",
                    evidencia = "nuevos=${nuevosInesperados.joinToString(", ")}",
                    verificaciones = "PackageManager contra línea base."
                )
            )
        }
        val versionBase = base.optLong("versionCode", -1L)
        val cambioVersion = versionBase > 0 &&
            versionBase != Actualizaciones.versionCodeInstalado(context)
        if (eventos.isEmpty() && (completo || cambioVersion)) {
            // Actualización legítima (misma firma, sin inesperados): la
            // línea base se renueva sola, sin advertencia falsa.
            guardarLineaBase(context, firma, exportados)
        }
        return resultado(
            "modificaciones",
            if (eventos.isEmpty()) EstadoApartado.CORRECTO
            else EstadoApartado.ADVERTENCIA,
            when {
                eventos.isNotEmpty() ->
                    "Diferencias contra la línea base; revisa los eventos."
                cambioVersion ->
                    "Actualización legítima detectada (misma firma); " +
                        "línea base renovada automáticamente."
                else -> "Firma y componentes coinciden con la línea base."
            },
            "firma=${firma?.take(16) ?: "sin datos"}… · exportados=${exportados.size} · " +
                "base=${base.optLong("creadaMs")}",
            eventos
        )
    }

    private fun guardarLineaBase(
        context: Context,
        firma: String?,
        exportados: List<String>
    ) {
        val hashes = JSONObject()
        for (nombre in listOf("sticker.sh", "wa-auth.mjs", "whatsapp.mjs")) {
            val ruta = if (nombre == "sticker.sh") {
                File(context.filesDir, "terminal/bin/sticker.sh")
            } else {
                File(context.filesDir, "terminal/node/$nombre")
            }
            sha256Archivo(ruta)?.let { hashes.put(nombre, it) }
        }
        val datos = JSONObject().apply {
            put("firma", firma ?: "")
            put("exportados", JSONArray(exportados))
            put("hashesMotor", hashes)
            put("versionCode", Actualizaciones.versionCodeInstalado(context))
            put("creadaMs", System.currentTimeMillis())
        }
        AlmacenDiagnostico.guardarLineaBase(context, datos)
    }

    private fun configuracion(context: Context): ResultadoApartado {
        val paleta = runCatchingSeguro { ThemeManager.load(context) }.getOrNull()
        val modo = ModoOperacion.leer(context)
        val idioma = Locale.getDefault().toLanguageTag()
        val ok = paleta != null && paleta.text != 0 && paleta.accent != 0
        return resultado(
            "configuracion",
            if (ok) EstadoApartado.CORRECTO else EstadoApartado.ADVERTENCIA,
            "Tema, modo de operación e idioma leídos de su configuración real.",
            "tema=${if (ok) "legible" else "con valores a cero"} · " +
                "modo=${ModoOperacion.etiqueta(modo)} · idioma=$idioma"
        )
    }

    private fun privacidad(context: Context): ResultadoApartado {
        val flags = context.applicationInfo.flags
        val respaldo = flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        val depurable = flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val proveedor = runCatchingSeguro {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_PROVIDERS
            ).providers?.firstOrNull { it.exported }
        }.getOrNull()
        val eventos = mutableListOf<EventoDiagnostico>()
        if (respaldo && depurable) {
            eventos.add(
                evento(
                    context, "privacidad", "RESPALDO_Y_DEPURABLE",
                    TipoHallazgo.VULNERABILIDAD_CONFIRMADA, GravedadDiagnostico.ALTO,
                    "Respaldo permitido en una app depurable",
                    "Ambas banderas activas facilitan extraer datos del almacén privado.",
                    "Causa confirmada: configuración de la build instalada.",
                    "Exposición de datos privados con acceso físico/adb.",
                    "aplicación",
                    "Instala la versión de publicación.",
                    evidencia = "flags=$flags",
                    verificaciones = "ApplicationInfo.flags."
                )
            )
        }
        return resultado(
            "privacidad",
            if (eventos.isNotEmpty()) EstadoApartado.ERROR else EstadoApartado.CORRECTO,
            "Superficie de datos revisada: respaldo, depurabilidad y proveedor exportado.",
            "respaldo=$respaldo · depurable=$depurable · proveedor=" +
                (proveedor?.let {
                    "${it.name.substringAfterLast('.')} " +
                        "lectura=${it.readPermission ?: "sin permiso"}"
                } ?: "ninguno exportado"),
            eventos
        )
    }
}
