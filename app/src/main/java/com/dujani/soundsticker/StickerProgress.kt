/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Consumer

/**
 * Estado centralizado del progreso real de creación de stickers.
 *
 * Todos los módulos (MP4, WebP animado, audio, packs y lotes) reportan aquí
 * sus etapas. La única barra visual de la aplicación observa este objeto.
 * El porcentaje nunca retrocede y solo llega a 100 cuando la operación se
 * declara completada y validada; un error deja el último valor real y un
 * mensaje, sin fingir un final correcto.
 */
data class ProgresoSticker(
    val id: String,
    val nombre: String,
    val porcentaje: Int = 0,
    val etapa: String = "",
    val corriendo: Boolean = false,
    val completado: Boolean = false,
    val error: String? = null
)

object StickerProgress {

    private val secuencia = AtomicLong(1)
    private val bloqueo = Any()
    private val operaciones = LinkedHashMap<String, ProgresoSticker>()
    private val oyentes = CopyOnWriteArrayList<Consumer<ProgresoSticker>>()
    private val _estado = MutableStateFlow(
        ProgresoSticker(id = "", nombre = "")
    )

    /** Flujo reactivo para pantallas Compose o código Kotlin. */
    val estado: StateFlow<ProgresoSticker> = _estado

    /** Operación visible en la barra única. */
    @Volatile
    var actual: ProgresoSticker? = null
        private set

    fun iniciar(nombre: String): String {
        val id = "op-" + secuencia.getAndIncrement()
        val inicial = ProgresoSticker(
            id = id,
            nombre = nombre,
            porcentaje = 0,
            etapa = "Preparando",
            corriendo = true
        )
        synchronized(bloqueo) {
            operaciones[id] = inicial
            this.actual = inicial
        }
        publicar(inicial)
        return id
    }

    /**
     * Reporta un avance absoluto (0..99). El valor se conserva monotónico:
     * si llega un valor menor por el orden de los hilos, no retrocede.
     */
    fun reportar(id: String?, porcentaje: Int, etapa: String) {
        if (id == null) return
        var salida: ProgresoSticker? = null
        synchronized(bloqueo) {
            val previo = operaciones[id] ?: return
            if (previo.completado || previo.error != null) return
            val valor = previo.porcentaje.coerceAtLeast(porcentaje.coerceIn(0, 99))
            val nuevo = previo.copy(
                porcentaje = valor,
                etapa = etapa,
                corriendo = true
            )
            operaciones[id] = nuevo
            // La barra sigue solo la última operación iniciada: los trabajos
            // simultáneos anteriores no la hacen retroceder ni parpadear.
            if (this.actual?.id == id) this.actual = nuevo
            salida = nuevo
        }
        salida?.let(::publicar)
    }

    /**
     * Avance por etapa ponderada: [base] es el porcentaje al empezar la etapa,
     * [peso] cuánto ocupa y [fraccion] 0..1 dentro de ella.
     */
    fun etapa(id: String?, base: Int, peso: Int, fraccion: Float, texto: String) {
        val seguro = fraccion.coerceIn(0f, 1f)
        reportar(id, base + Math.round(seguro * peso), texto)
    }

    /** Marca un error real. No se presenta como éxito ni llega a 100. */
    fun fallar(id: String?, mensaje: String) {
        if (id == null) return
        var salida: ProgresoSticker? = null
        synchronized(bloqueo) {
            val previo = operaciones[id] ?: return
            val nuevo = previo.copy(
                corriendo = false,
                completado = false,
                error = mensaje.ifBlank { "Error sin detalle" }
            )
            operaciones[id] = nuevo
            if (this.actual?.id == id) this.actual = nuevo
            salida = nuevo
        }
        salida?.let(::publicar)
    }

    /**
     * Solo declara 100 % cuando el resultado ya fue validado. Si [validado]
     * es false, conserva 99 % y deja constancia de que falta la validación.
     */
    fun completar(id: String?, etapa: String, validado: Boolean) {
        if (id == null) return
        var salida: ProgresoSticker? = null
        synchronized(bloqueo) {
            val previo = operaciones[id] ?: return
            if (previo.error != null) return
            val nuevo = if (validado) {
                previo.copy(
                    porcentaje = 100,
                    etapa = etapa,
                    corriendo = false,
                    completado = true,
                    error = null
                )
            } else {
                previo.copy(
                    porcentaje = previo.porcentaje.coerceAtLeast(99),
                    etapa = etapa + " · validación pendiente",
                    corriendo = false,
                    completado = false
                )
            }
            operaciones[id] = nuevo
            if (this.actual?.id == id) this.actual = nuevo
            salida = nuevo
        }
        salida?.let(::publicar)
    }

    /** Suscribe un oyente y entrega de inmediato el estado visible. */
    fun observar(oyente: Consumer<ProgresoSticker>): AutoCloseable {
        oyentes.add(oyente)
        actual?.let(oyente::accept)
        return AutoCloseable { oyentes.remove(oyente) }
    }

    /** Elimina operaciones terminadas para no acumular memoria. */
    fun limpiarTerminadas() {
        synchronized(bloqueo) {
            val iterador = operaciones.entries.iterator()
            while (iterador.hasNext()) {
                val valor = iterador.next().value
                if (!valor.corriendo) iterador.remove()
            }
        }
    }

    fun reiniciarTodo() {
        synchronized(bloqueo) {
            operaciones.clear()
            actual = null
        }
        publicar(ProgresoSticker(id = "", nombre = ""))
    }

    private fun publicar(nuevo: ProgresoSticker) {
        // Un trabajo anterior a la operación visible no altera la barra.
        if (nuevo.id.isNotEmpty() && nuevo.id != actual?.id) return
        _estado.value = nuevo
        for (oyente in oyentes) {
            try {
                oyente.accept(nuevo)
            } catch (ignored: RuntimeException) {
                // Un oyente roto no debe detener la creación.
            }
        }
    }
}
