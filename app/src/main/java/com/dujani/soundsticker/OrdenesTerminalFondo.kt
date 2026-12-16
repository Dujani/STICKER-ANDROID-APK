/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Órdenes de la terminal integrada por archivo (sin Binder).
 *
 * La ruta histórica era `am broadcast` al receptor no exportado, pero en
 * Android 16 el servicio activity puede rechazar esa transacción desde el
 * UID de la app («cmd: Failure calling service activity: Failed
 * transaction (2147483646)») aunque los extras sean diminutos, y el comando
 * «sticker whatsapp segundo-plano diagnostico» moría sin contactar con la
 * app. La terminal ahora cae a esta vía: deja `orden_terminal.txt` en el
 * almacén privado con la misma acción, el mismo token y el mismo nonce, y
 * este vigilante —vivo mientras la terminal o el servicio lo estén— la
 * recoge, la valida y ejecuta exactamente el mismo administrador. El
 * estado resultante se escribe con el nonce, igual que por broadcast.
 */
object OrdenesTerminalFondo {

    private const val TAG = "WhatsAppFondo"
    private const val ARCHIVO_ORDEN = "orden_terminal.txt"
    private const val EDAD_MAXIMA_S = 180L
    private const val MAX_BYTES_ORDEN = 4096
    private const val ARCHIVO_VISTAS = "ordenes_vistas.txt"
    private const val MAX_VISTAS = 100
    private val ACCIONES = setOf(
        "activar", "detener", "estado", "diagnostico", "reiniciar"
    )
    private val vigilando = AtomicBoolean(false)

    fun iniciar(context: Context) {
        if (!vigilando.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            while (true) {
                runCatchingSeguro { recoger(app) }
                try {
                    Thread.sleep(700)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
        }, "ordenes-terminal-fondo").apply {
            isDaemon = true
            start()
        }
    }

    private fun recoger(context: Context) {
        val carpeta = WhatsAppFondo.almacen(context)
        val archivo = File(carpeta, ARCHIVO_ORDEN)
        if (!archivo.isFile) return
        // Reclamo atómico por renombrado: quien renombra procesa; una
        // escritura a medias o una segunda recogida no duplican.
        val reclamado = File(
            carpeta,
            ARCHIVO_ORDEN + ".procesando-" +
                (System.nanoTime() and 0xFFFFFFL)
        )
        if (!archivo.renameTo(reclamado)) return
        try {
            procesar(context, carpeta, reclamado)
        } finally {
            reclamado.delete()
        }
    }

    private fun procesar(context: Context, carpeta: File, archivo: File) {
        // Límite de tamaño antes de leer: una orden legítima son
        // unas pocas líneas clave=valor.
        if (archivo.length() > MAX_BYTES_ORDEN) {
            Log.w(TAG, "Orden de terminal rechazada: demasiado grande")
            return
        }
        val texto = runCatchingSeguro {
            archivo.inputStream().use { entrada ->
                val datos = LecturaLimitada.leerHasta(
                    entrada, MAX_BYTES_ORDEN + 1
                )
                if (datos.size > MAX_BYTES_ORDEN) "" else
                    String(datos, Charsets.UTF_8)
            }
        }.getOrDefault("")
        if (texto.isBlank()) return
        val campos = texto.lineSequence()
            .mapNotNull { linea ->
                val corte = linea.indexOf('=')
                if (corte <= 0) null
                else linea.substring(0, corte).trim() to
                    linea.substring(corte + 1).trim()
            }
            .toMap()
        val accion = campos["accion"].orEmpty()
        if (accion !in ACCIONES) {
            Log.w(TAG, "Orden de terminal rechazada: acción no válida")
            return
        }
        if (!tokenIgual(
                campos["token"].orEmpty(),
                WhatsAppFondoManager.token(context)
            )
        ) {
            Log.w(TAG, "Orden de terminal rechazada: token inválido ($accion)")
            return
        }
        val tiempo = campos["tiempo"]?.toLongOrNull() ?: 0L
        val edad = System.currentTimeMillis() / 1000 - tiempo
        if (tiempo <= 0L || edad > EDAD_MAXIMA_S || edad < -60L) {
            Log.w(TAG, "Orden de terminal caducada descartada ($accion)")
            return
        }
        // Nonce de un solo uso: una orden ya ejecutada (replay del
        // mismo archivo) se descarta aunque token y hora valgan.
        val nonce = campos["orden_id"].orEmpty()
        if (nonce.isBlank() || !nonceNuevo(carpeta, nonce)) {
            Log.w(TAG, "Orden de terminal rechazada: nonce repetido")
            return
        }
        WhatsAppFondoManager.registrarOrden(nonce)
        try {
            WhatsAppFondoManager.ejecutarBloqueante(context, accion)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            Log.w(TAG, "Fallo al ejecutar la orden «$accion»", t)
            runCatchingSeguro {
                WhatsAppFondoManager.marcarError(
                    context,
                    "La orden «$accion» falló: ${t.message}"
                )
            }
        }
    }

    /** Comparación de token en tiempo constante. */
    fun tokenIgual(recibido: String, esperado: String): Boolean =
        java.security.MessageDigest.isEqual(
            recibido.toByteArray(Charsets.UTF_8),
            esperado.toByteArray(Charsets.UTF_8)
        )

    /**
     * Registra el hash del nonce y dice si es nuevo. Se guardan los
     * últimos [MAX_VISTAS] hashes (nunca el nonce en claro más allá
     * de su hash) con escritura atómica.
     */
    @Synchronized
    private fun nonceNuevo(carpeta: File, nonce: String): Boolean {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(nonce.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(java.util.Locale.US, it) }
        val archivo = File(carpeta, ARCHIVO_VISTAS)
        val vistas = runCatchingSeguro {
            archivo.readLines().filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
        if (hash in vistas) return false
        val nuevas = (vistas + hash).takeLast(MAX_VISTAS)
        runCatchingSeguro {
            carpeta.mkdirs()
            FileGuard.reemplazarAtomico(
                archivo,
                nuevas.joinToString("\n").toByteArray(Charsets.UTF_8)
            )
        }
        return true
    }
}
