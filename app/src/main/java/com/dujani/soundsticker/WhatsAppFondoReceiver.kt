/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Puente entre la terminal y la app.
 *
 * La CLI no puede consultar servicios Android, así que envía una orden
 * explícita y lee el archivo de estado real que escribe el administrador.
 * El receptor no está exportado: solo la propia app (misma firma) puede
 * enviarle órdenes. Además exige el token guardado en el almacén privado.
 */
class WhatsAppFondoReceiver : BroadcastReceiver() {

    companion object {
        val ACCION = BuildConfig.APPLICATION_ID + ".WHATSAPP_FONDO_CONTROL"
        const val EXTRA_ACCION = "accion"
        const val EXTRA_TOKEN = "token"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACCION) return
        val orden = intent.getStringExtra(EXTRA_ACCION) ?: "estado"
        if (orden !in setOf(
                "activar", "detener", "estado", "diagnostico", "reiniciar"
            )
        ) {
            Log.w("WhatsAppFondo", "Orden rechazada: acción no válida")
            return
        }
        val esperado = WhatsAppFondoManager.token(context)
        val recibido = intent.getStringExtra(EXTRA_TOKEN).orEmpty()
        if (!OrdenesTerminalFondo.tokenIgual(recibido, esperado)) {
            Log.w("WhatsAppFondo", "Orden rechazada: token inválido ($orden)")
            return
        }

        WhatsAppFondoManager.registrarOrden(intent.getStringExtra("orden_id"))
        val pendiente = goAsync()
        Thread({
            try {
                WhatsAppFondoManager.ejecutarBloqueante(context, orden)
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                Log.w("WhatsAppFondo", "Fallo al ejecutar «$orden»", t)
                WhatsAppFondoManager.marcarError(
                    context,
                    "La orden «$orden» falló: ${t.message}"
                )
            } finally {
                pendiente.finish()
            }
        }, "whatsapp-fondo-control").start()
    }
}
