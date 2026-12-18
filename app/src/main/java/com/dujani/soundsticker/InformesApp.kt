/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.content.edit
import android.content.Context
import java.security.MessageDigest

/**
 * Todos los informes que se hacen en la aplicación llegan al bot.
 *
 * Además de los fallos/vulnerabilidades de los 24 apartados, se
 * registran y encolan automáticamente (formatos establecidos: resumen
 * comprensible + registro técnico, anti-duplicados, también en
 * OFFLINE; la cola sale en cuanto hay internet):
 *
 * - actualización detectada al comprobar el repositorio, con la
 *   versión subida, sus cambios/notas y fecha de publicación;
 * - comprobación de actualización fallida (con enfriamiento);
 * - descarga iniciada, completada (con verificación) o fallida/
 *   cancelada;
 * - instalación iniciada, correcta (versión anterior → nueva al abrir
 *   tras actualizar) o fallida/no completada;
 * - resumen de cada diagnóstico (manual o automático horario) cuando
 *   su contenido cambia, sin repetir el mismo cada hora;
 * - informe manual generado (compartir/copiar) y autoprueba local.
 *
 * Anti-duplicados: cada evento de actualización se informa una sola
 * vez por versión y tipo; los resúmenes e informes, una sola vez por
 * contenido (hash), aunque se regeneren.
 */
object InformesApp {

    private const val PREFS = "informes_app"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** true si esta clave ya se informó dentro de la ventana dada. */
    private fun yaInformado(
        context: Context, clave: String, ventanaMs: Long
    ): Boolean {
        val marca = prefs(context).getLong("inf_$clave", 0L)
        return marca > 0L &&
            (ventanaMs <= 0L ||
                System.currentTimeMillis() - marca < ventanaMs)
    }

    private fun marcarInformado(context: Context, clave: String) {
        prefs(context).edit {
            putLong("inf_$clave", System.currentTimeMillis())
        }
    }

    private fun registrar(
        context: Context,
        claveAntiDuplicado: String,
        ventanaMs: Long,
        evento: EventoDiagnostico
    ) {
        if (yaInformado(context, claveAntiDuplicado, ventanaMs)) return
        marcarInformado(context, claveAntiDuplicado)
        runCatchingSeguro { AlmacenDiagnostico.registrarEvento(context, evento) }
    }

    private fun sufijo(version: String): String =
        version.replace(Regex("[^A-Za-z0-9]"), "_")

    // -- Actualizaciones ---------------------------------------------------

    /** Versión subida al repositorio detectada por la app. */
    fun actualizacionDetectada(context: Context, info: Actualizaciones.Info) {
        // Guardar notas para incluirlas al abrir tras actualizar.
        prefs(context).edit {
            putString("notas_${sufijo(info.version)}", info.notas)
            putString("publicada_${sufijo(info.version)}", info.publicada)
        }
        val instalada = Actualizaciones.versionInstalada(context)
        registrar(
            context, "detectada_${sufijo(info.version)}", ventanaMs = 0L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = "ACTUALIZACION_DETECTADA_${sufijo(info.version)}",
                tipo = TipoHallazgo.INFORMATIVO,
                gravedad = GravedadDiagnostico.BAJO,
                problema = "Actualización detectada: $instalada → " +
                    info.version,
                descripcion = "Hay una versión nueva subida al " +
                    "repositorio: ${info.version} (etiqueta " +
                    "${info.etiqueta}, publicada ${info.publicada}). " +
                    "Cambios/notas de la versión: " +
                    info.notas.ifBlank { "(sin notas publicadas)" },
                causaProbable = "Se publicó una versión estable más " +
                    "nueva que la instalada.",
                consecuencias = "La app solo la anuncia con su diálogo; " +
                    "no descarga ni instala nada sin aceptación.",
                componente = "actualizaciones",
                recomendacion = "Acepta el diálogo de actualización " +
                    "cuando quieras instalarla.",
                evidencia = "instalada=$instalada · nueva=${info.version}" +
                    " · archivo=${info.apkNombre} · tamaño=" +
                    Actualizaciones.formatoBytes(info.tamano),
                verificaciones = "Detección por la API pública de " +
                    "releases; solo versiones estables con SHA-256."
            )
        )
    }

    fun comprobacionActualizacionFallida(context: Context, error: Throwable) {
        registrar(
            context, "comprobacion_fallida", ventanaMs = 60 * 60_000L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = "COMPROBACION_ACTUALIZACION_FALLIDA",
                tipo = TipoHallazgo.ERROR_OPERATIVO,
                gravedad = IncidenteRed.gravedadFalloConexion(
                    IncidenteRed.hayRedValidada(context), error
                ),
                problema = "No se pudo comprobar si hay actualización",
                descripcion = error.message ?: error.javaClass.simpleName,
                causaProbable = "Sin red o repositorio inalcanzable en " +
                    "ese momento.",
                consecuencias = "No se afirma que la app esté al día; " +
                    "se reintenta automáticamente.",
                componente = "actualizaciones",
                recomendacion = "Comprueba la conexión; la detección " +
                    "también funciona en modo OFFLINE cuando hay red.",
                evidencia = error.javaClass.simpleName,
                verificaciones = "Comprobación automática al abrir y " +
                    "en el diagnóstico horario."
            )
        )
    }

    fun descargaIniciada(context: Context, info: Actualizaciones.Info) {
        registrar(
            context, "descarga_iniciada_${sufijo(info.version)}",
            ventanaMs = 60 * 60_000L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = "DESCARGA_INICIADA_${sufijo(info.version)}",
                tipo = TipoHallazgo.INFORMATIVO,
                gravedad = GravedadDiagnostico.BAJO,
                problema = "Descarga de actualización iniciada: " +
                    info.version,
                descripcion = "Descargando ${info.apkNombre} (" +
                    Actualizaciones.formatoBytes(info.tamano) +
                    ") tras la aceptación en el diálogo, con progreso " +
                    "0–100.",
                causaProbable = "Aceptación expresa en el diálogo de " +
                    "actualización.",
                consecuencias = "Al terminar se verifica SHA-256, " +
                    "paquete, versión, arquitectura y firma antes de " +
                    "ofrecer el instalador.",
                componente = "actualizaciones",
                recomendacion = "Ninguna; cerrar el diálogo cancela " +
                    "la descarga de verdad.",
                evidencia = "nueva=${info.version} · archivo=" +
                    info.apkNombre,
                verificaciones = "Una sola descarga a la vez, cancelable."
            )
        )
    }

    fun descargaCompletada(context: Context, info: Actualizaciones.Info) {
        registrar(
            context, "descarga_completada_${sufijo(info.version)}",
            ventanaMs = 0L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = "DESCARGA_COMPLETADA_${sufijo(info.version)}",
                tipo = TipoHallazgo.INFORMATIVO,
                gravedad = GravedadDiagnostico.BAJO,
                problema = "Descarga de actualización completada y " +
                    "verificada: ${info.version}",
                descripcion = "El APK ${info.apkNombre} se descargó y " +
                    "superó las verificaciones (SHA-256 publicado, " +
                    "paquete, versión, arquitectura y firma idéntica).",
                causaProbable = "Descarga aceptada y completada.",
                consecuencias = "Se abre el instalador del sistema; " +
                    "los datos se conservan.",
                componente = "actualizaciones",
                recomendacion = "Confirma la instalación en el " +
                    "instalador del sistema.",
                evidencia = "nueva=${info.version} · tamaño=" +
                    Actualizaciones.formatoBytes(info.tamano),
                verificaciones = "SHA-256, paquete, versión, " +
                    "arquitectura y firma comprobados antes de instalar."
            )
        )
    }

    fun descargaFallida(
        context: Context, info: Actualizaciones.Info, error: Throwable
    ) {
        val cancelada = (error.message ?: "").contains(
            "cancelada", ignoreCase = true
        )
        registrar(
            context,
            (if (cancelada) "descarga_cancelada_" else "descarga_fallida_") +
                sufijo(info.version),
            ventanaMs = 60 * 60_000L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = (if (cancelada) "DESCARGA_CANCELADA_"
                else "DESCARGA_FALLIDA_") + sufijo(info.version),
                tipo = TipoHallazgo.ERROR_OPERATIVO,
                gravedad = if (cancelada) GravedadDiagnostico.BAJO
                else GravedadDiagnostico.ALTO,
                problema = if (cancelada) {
                    "Descarga de actualización cancelada: ${info.version}"
                } else {
                    "Descarga de actualización fallida: ${info.version}"
                },
                descripcion = error.message ?: error.javaClass.simpleName,
                causaProbable = if (cancelada) {
                    "Se cerró el diálogo durante la descarga."
                } else {
                    "Red, espacio o verificación del archivo; el " +
                        "detalle indica el motivo real."
                },
                consecuencias = "No se instaló nada; la versión " +
                    "instalada sigue siendo " +
                    Actualizaciones.versionInstalada(context) + ".",
                componente = "actualizaciones",
                recomendacion = "Vuelve a aceptar la actualización " +
                    "cuando haya conexión y espacio.",
                evidencia = error.javaClass.simpleName + ": " +
                    (error.message ?: ""),
                verificaciones = "Ningún archivo sin verificar llega " +
                    "al instalador."
            )
        )
    }

    fun instalacionIniciada(context: Context, versionDestino: String) {
        prefs(context).edit {
            putString("instalacion_pendiente_version", versionDestino)
            putString(
                "instalacion_pendiente_desde",
                Actualizaciones.versionInstalada(context)
            )
            putLong(
                "instalacion_pendiente_ms", System.currentTimeMillis()
            )
        }
        registrar(
            context, "instalacion_iniciada_${sufijo(versionDestino)}",
            ventanaMs = 60 * 60_000L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = "INSTALACION_INICIADA_${sufijo(versionDestino)}",
                tipo = TipoHallazgo.INFORMATIVO,
                gravedad = GravedadDiagnostico.BAJO,
                problema = "Instalación de actualización iniciada: " +
                    Actualizaciones.versionInstalada(context) +
                    " → $versionDestino",
                descripcion = "Se abrió el instalador del sistema con " +
                    "el APK verificado. Al abrir la app tras actualizar " +
                    "se informará el resultado (anterior → nueva).",
                causaProbable = "Descarga completada y verificada.",
                consecuencias = "Android conserva los datos; nunca se " +
                    "desinstala la app.",
                componente = "actualizaciones",
                recomendacion = "Confirma en el instalador del sistema.",
                evidencia = "destino=$versionDestino",
                verificaciones = "Firma idéntica comprobada antes."
            )
        )
    }

    fun instalacionFallida(context: Context, error: Throwable) {
        val destino = prefs(context)
            .getString("instalacion_pendiente_version", "") ?: ""
        registrar(
            context,
            "instalacion_fallida_${sufijo(destino.ifBlank { "desconocida" })}",
            ventanaMs = 60 * 60_000L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "actualizacion",
                codigo = "INSTALACION_FALLIDA_" +
                    sufijo(destino.ifBlank { "desconocida" }),
                tipo = TipoHallazgo.ERROR_OPERATIVO,
                gravedad = GravedadDiagnostico.ALTO,
                problema = "Instalación de actualización fallida" +
                    if (destino.isNotBlank()) ": $destino" else "",
                descripcion = error.message ?: error.javaClass.simpleName,
                causaProbable = "Permiso de instalación o error al " +
                    "abrir el instalador; el detalle indica el motivo.",
                consecuencias = "La versión instalada no cambió: " +
                    Actualizaciones.versionInstalada(context) + ".",
                componente = "actualizaciones",
                recomendacion = "Revisa el permiso «Instalar apps " +
                    "desconocidas» y vuelve a intentarlo.",
                evidencia = error.javaClass.simpleName + ": " +
                    (error.message ?: ""),
                verificaciones = "Fallo real al lanzar el instalador."
            )
        )
    }

    /**
     * Al arrancar el proceso: si la versión cambió desde la última vez
     * (instalación correcta, anterior → nueva, con notas guardadas) o
     * una instalación pendiente lleva demasiado sin completarse
     * (cancelada o fallida), se informa automáticamente.
     */
    fun alArrancar(context: Context) {
        runCatchingSeguro {
            val instalada = Actualizaciones.versionInstalada(context)
            val codigo = Actualizaciones.versionCodeInstalado(context)
            val prefs = prefs(context)
            val anteriorNombre = prefs.getString("ultima_version_nombre", "")
                ?: ""
            val anteriorCodigo = prefs.getLong("ultima_version_codigo", -1L)
            // Primera vez con este registro: aprovechar el versionCode
            // que el centro de diagnóstico ya guardaba, si existe.
            val codigoPrevio = if (anteriorCodigo > 0) anteriorCodigo
            else AlmacenDiagnostico.versionVista(context)
            if (codigoPrevio > 0 && codigoPrevio != codigo) {
                val desde = anteriorNombre.ifBlank {
                    prefs.getString("instalacion_pendiente_desde", "")
                        ?.takeIf { it.isNotBlank() }
                        ?: "versionCode $codigoPrevio"
                }
                val notas = prefs.getString(
                    "notas_${sufijo(instalada)}", ""
                ) ?: ""
                registrar(
                    context,
                    "actualizada_${codigoPrevio}_$codigo",
                    ventanaMs = 0L,
                    MotorDiagnostico.evento(
                        context = context,
                        apartadoId = "actualizacion",
                        codigo = "VERSION_ACTUALIZADA_${sufijo(instalada)}",
                        tipo = TipoHallazgo.INFORMATIVO,
                        gravedad = GravedadDiagnostico.BAJO,
                        problema = "Instalación correcta: $desde → " +
                            instalada,
                        descripcion = "La app se abrió por primera vez " +
                            "tras actualizar: versión anterior $desde, " +
                            "versión nueva $instalada " +
                            "(versionCode $codigoPrevio → $codigo)." +
                            if (notas.isNotBlank()) {
                                " Cambios/notas de la versión: $notas"
                            } else "",
                        causaProbable = "Actualización instalada y " +
                            "confirmada al abrir la nueva versión.",
                        consecuencias = "Datos y configuración " +
                            "conservados por Android.",
                        componente = "actualizaciones",
                        recomendacion = "Ninguna acción necesaria.",
                        evidencia = "anterior=$desde · nueva=$instalada",
                        verificaciones = "Versión instalada leída al " +
                            "arrancar contra la registrada antes."
                    )
                )
                prefs.edit {
                    remove("instalacion_pendiente_version")
                    remove("instalacion_pendiente_desde")
                    remove("instalacion_pendiente_ms")
                }
            } else {
                // Instalación pendiente antigua sin cambio de versión:
                // se canceló o falló en el instalador del sistema.
                val pendiente = prefs.getString(
                    "instalacion_pendiente_version", ""
                ) ?: ""
                val pendienteMs = prefs.getLong(
                    "instalacion_pendiente_ms", 0L
                )
                if (pendiente.isNotBlank() && pendiente != instalada &&
                    pendienteMs > 0 &&
                    System.currentTimeMillis() - pendienteMs >
                    30 * 60_000L
                ) {
                    prefs.edit {
                        remove("instalacion_pendiente_version")
                        remove("instalacion_pendiente_desde")
                        remove("instalacion_pendiente_ms")
                    }
                    registrar(
                        context,
                        "instalacion_no_completada_${sufijo(pendiente)}_" +
                            pendienteMs,
                        ventanaMs = 0L,
                        MotorDiagnostico.evento(
                            context = context,
                            apartadoId = "actualizacion",
                            codigo = "INSTALACION_NO_COMPLETADA_" +
                                sufijo(pendiente),
                            tipo = TipoHallazgo.ERROR_OPERATIVO,
                            gravedad = GravedadDiagnostico.ALTO,
                            problema = "Instalación no completada: " +
                                "$instalada → $pendiente",
                            descripcion = "Se abrió el instalador hace " +
                                "más de 30 minutos y la versión " +
                                "instalada sigue siendo $instalada: la " +
                                "instalación se canceló o falló en el " +
                                "instalador del sistema.",
                            causaProbable = "Cancelación en el " +
                                "instalador o rechazo del sistema.",
                            consecuencias = "La app sigue en la versión " +
                                "anterior; el aviso de actualización " +
                                "volverá a aparecer.",
                            componente = "actualizaciones",
                            recomendacion = "Acepta de nuevo la " +
                                "actualización y confirma la instalación.",
                            evidencia = "instalada=$instalada · " +
                                "destino=$pendiente",
                            verificaciones = "Versión instalada sin " +
                                "cambiar tras abrir el instalador."
                        )
                    )
                }
            }
            prefs.edit {
                putString("ultima_version_nombre", instalada)
                putLong("ultima_version_codigo", codigo)
            }
        }
    }

    // -- Informes generados en la app ---------------------------------------

    private fun hash(texto: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(texto.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(java.util.Locale.US, it) }
            .take(16)

    /**
     * Resumen de un diagnóstico ejecutado (manual o automático
     * horario): se envía al bot solo cuando el contenido cambia, para
     * no repetir el mismo resumen cada hora.
     */
    fun resumenDiagnostico(
        context: Context,
        resultados: List<ResultadoApartado>,
        modo: String
    ) {
        if (resultados.isEmpty()) return
        val lineas = ApartadosDiagnostico.TODOS.map { apartado ->
            val resultado = resultados.firstOrNull {
                it.apartadoId == apartado.id
            }
            "${apartado.nombre}: " +
                (resultado?.estado?.etiqueta ?: "SIN EJECUTAR")
        }
        val contenido = lineas.joinToString("\n")
        val clave = "resumen_diagnostico_${hash(contenido)}"
        val correctos = resultados.count {
            it.estado == EstadoApartado.CORRECTO
        }
        registrar(
            context, clave, ventanaMs = 0L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "diagnostico",
                codigo = "RESUMEN_DIAGNOSTICO",
                tipo = TipoHallazgo.INFORMATIVO,
                gravedad = GravedadDiagnostico.BAJO,
                problema = "Informe de diagnóstico ($modo): " +
                    "$correctos/${resultados.size} apartados correctos",
                descripcion = contenido,
                causaProbable = "Diagnóstico $modo ejecutado en la app.",
                consecuencias = "Los fallos concretos, si los hay, se " +
                    "informan además por separado con su detalle.",
                componente = "centro de diagnóstico",
                recomendacion = "Revisa en Diagnóstico del sistema " +
                    "cualquier apartado no correcto.",
                evidencia = "versión=" +
                    Actualizaciones.versionInstalada(context) +
                    " · modo=$modo",
                verificaciones = "24 apartados ejecutados de verdad."
            )
        )
    }

    /** Informe manual generado (compartir/copiar) o autoprueba local. */
    fun informeGenerado(context: Context, titulo: String, texto: String) {
        val limpio = TelegramBot.filtrarSecretos(texto).take(12_000)
        registrar(
            context, "informe_${hash(titulo + limpio)}", ventanaMs = 0L,
            MotorDiagnostico.evento(
                context = context,
                apartadoId = "diagnostico",
                codigo = "INFORME_GENERADO",
                tipo = TipoHallazgo.INFORMATIVO,
                gravedad = GravedadDiagnostico.BAJO,
                problema = titulo,
                descripcion = limpio,
                causaProbable = "Informe generado en la aplicación.",
                consecuencias = "Copia automática para el bot, además " +
                    "de la acción manual elegida.",
                componente = "centro de diagnóstico",
                recomendacion = "Ninguna acción necesaria.",
                evidencia = "versión=" +
                    Actualizaciones.versionInstalada(context),
                verificaciones = "Texto real generado en la app, " +
                    "filtrado de secretos."
            )
        )
    }
}
