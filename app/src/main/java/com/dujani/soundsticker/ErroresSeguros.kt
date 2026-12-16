/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * B1: errores tipados y captura segura.
 *
 * `runCatching` a secas traga también la cancelación de corrutinas y
 * errores fatales de la JVM (OOM): la cancelación dejaba de propagarse
 * (trabajo zombi tras cerrar una pantalla) y un OOM se convertía en un
 * «fallo genérico» que ocultaba la causa. [runCatchingSeguro] relanza
 * siempre lo fatal y solo captura lo demás.
 */
sealed class ErrorApp(mensaje: String, causa: Throwable? = null) :
    Exception(mensaje, causa) {

    /** La red o el servicio remoto fallaron (reintentable según el caso). */
    class Red(mensaje: String, causa: Throwable? = null) :
        ErrorApp(mensaje, causa)

    /** Datos locales ilegibles o corruptos. */
    class Datos(mensaje: String, causa: Throwable? = null) :
        ErrorApp(mensaje, causa)

    /** Se superó un límite de tamaño/cuota; no se leyó ni se guardó. */
    class LimiteExcedido(mensaje: String) : ErrorApp(mensaje)

    /** El llamante no está autorizado para esta operación. */
    class NoAutorizado(mensaje: String) : ErrorApp(mensaje)
}

/** True si jamás debe tragarse: cancelación o fallo fatal de la JVM. */
fun Throwable.esFatal(): Boolean =
    this is CancellationException ||
        this is VirtualMachineError || // incluye OutOfMemoryError
        this is ThreadDeath

inline fun <T> runCatchingSeguro(bloque: () -> T): Result<T> = try {
    Result.success(bloque())
} catch (t: Throwable) {
    if (t.esFatal()) throw t
    Result.failure(t)
}

/**
 * Manejador para alcances de vida larga (singletons): sin él, una
 * excepción en un `launch` de un alcance propio mataba el proceso sin
 * dejar rastro del origen. Queda registrada con su nombre de alcance.
 */
fun manejadorErroresAlcance(nombre: String): CoroutineExceptionHandler =
    CoroutineExceptionHandler { _, t ->
        Log.e("SoundSticker", "Error en alcance $nombre", t)
    }
