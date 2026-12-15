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
    private val ACCIONES = setOf(
        "activar", "detener", "estado", "diagnostico", "reiniciar"
    )
    private val vigilando = AtomicBoolean(false)

    fun iniciar(context: Context) {
        if (!vigilando.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            while (true) {
                runCatching { recoger(app) }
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
        // Se retira antes de ejecutar: una orden nunca se procesa dos
        // veces ni queda pegada si la ejecución falla.
        val texto = runCatching { archivo.readText() }.getOrDefault("")
        archivo.delete()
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
        if (campos["token"].orEmpty() != WhatsAppFondoManager.token(context)) {
            Log.w(TAG, "Orden de terminal rechazada: token inválido ($accion)")
            return
        }
        val tiempo = campos["tiempo"]?.toLongOrNull() ?: 0L
        val edad = System.currentTimeMillis() / 1000 - tiempo
        if (tiempo <= 0L || edad > EDAD_MAXIMA_S || edad < -60L) {
            Log.w(TAG, "Orden de terminal caducada descartada ($accion)")
            return
        }
        WhatsAppFondoManager.registrarOrden(campos["orden_id"])
        try {
            WhatsAppFondoManager.ejecutarBloqueante(context, accion)
        } catch (t: Throwable) {
            Log.w(TAG, "Fallo al ejecutar la orden «$accion»", t)
            runCatching {
                WhatsAppFondoManager.marcarError(
                    context,
                    "La orden «$accion» falló: ${t.message}"
                )
            }
        }
    }
}
