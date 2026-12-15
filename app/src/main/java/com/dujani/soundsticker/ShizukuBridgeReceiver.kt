package com.dujani.soundsticker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Puente para la terminal integrada. El proceso de la terminal corre con el
 * UID de la app, y `content` no puede acceder a proveedores externos con ese
 * UID (Android exige ACCESS_CONTENT_PROVIDERS_EXTERNALLY). Un broadcast
 * explícito al propio paquete sí está permitido y no queda expuesto a terceros.
 */
class ShizukuBridgeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // exported=false: solo el propio UID (o el sistema al entregar el
        // broadcast explícito) puede llegar aquí. No se acepta un paquete
        // externo ni se confía en extras de identidad.
        val metodo = intent.getStringExtra("metodo") ?: return
        val arg = intent.getStringExtra("arg")
        val nonce = intent.getStringExtra("nonce")
        Log.i("ShizukuBridge", "onReceive metodo=$metodo")
        val pendiente = goAsync()
        Thread {
            try {
                ShizukuBridge.ejecutar(context, metodo, arg, nonce)
            } catch (_: Throwable) {
                // El archivo de salida no se pudo escribir; la terminal agota
                // su espera y muestra un error explícito.
            } finally {
                pendiente.finish()
            }
        }.start()
    }
}
