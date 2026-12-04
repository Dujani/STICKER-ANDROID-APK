package com.dujani.soundsticker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Recupera el segundo plano después de un reinicio, una actualización del APK
 * o un desbloqueo del dispositivo.
 *
 * No inicia nada si el usuario lo desactivó: la decisión vive en DataStore y
 * se comprueba antes de arrancar. Android 15+ no permite iniciar un servicio
 * `dataSync` desde BOOT_COMPLETED; el servicio declara `remoteMessaging` como
 * tipo principal, que sí está permitido.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val accion = intent.action ?: return
        if (accion != Intent.ACTION_BOOT_COMPLETED &&
            accion != Intent.ACTION_MY_PACKAGE_REPLACED &&
            accion != Intent.ACTION_USER_UNLOCKED &&
            accion != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val pendiente = goAsync()
        Thread({
            try {
                WhatsAppFondoStore.iniciar(context)
                val ajustes = kotlinx.coroutines.runBlocking {
                    WhatsAppFondoStore.preparar(context)
                }
                if (!ajustes.deseado) {
                    WhatsAppFondoManager.publicar(
                        context,
                        forzarEstado = EstadoSegundoPlano.DETENIDO,
                        detalle = "El usuario desactivó el segundo plano antes del reinicio."
                    )
                    return@Thread
                }
                if (!ajustes.recuperacion) return@Thread
                if (!WhatsAppFondo.vinculado(context)) {
                    WhatsAppFondoManager.publicar(
                        context,
                        forzarEstado = EstadoSegundoPlano.DETENIDO,
                        detalle = "Sin sesión vinculada: no se recupera tras el reinicio."
                    )
                    return@Thread
                }
                WhatsAppFondoManager.publicar(
                    context,
                    forzarEstado = EstadoSegundoPlano.RECUPERANDO,
                    detalle = "Recuperando la sesión tras el reinicio del dispositivo…"
                )
                WhatsAppFondo.iniciar(context)
            } catch (t: Throwable) {
                Log.w("WhatsAppFondo", "Fallo al recuperar tras reinicio", t)
                WhatsAppFondoManager.marcarError(
                    context,
                    "No se pudo recuperar tras el reinicio: ${t.message}"
                )
            } finally {
                pendiente.finish()
            }
        }, "whatsapp-fondo-arranque-sistema").start()
    }
}
