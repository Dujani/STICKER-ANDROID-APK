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

    companion object {
        private val ACCIONES = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_SHUTDOWN,
            "android.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.QUICKBOOT_POWEROFF"
        )

        const val ACCION_PRUEBA = "com.dujani.soundsticker.PRUEBA_ARRANQUE"
        const val ACCION_PRUEBA_TRABAJO = "com.dujani.soundsticker.PRUEBA_TRABAJO"

        fun aplica(accion: String?): Boolean =
            accion != null && (
                accion in ACCIONES ||
                    (BuildConfig.DEBUG &&
                        (accion == ACCION_PRUEBA || accion == ACCION_PRUEBA_TRABAJO))
                )

        /**
         * Trabajo real de recuperación. Es bloqueante y no depende de recibir
         * el broadcast protegido, de modo que puede probarse directamente.
         */
        fun recuperarBloqueante(context: Context) {
            WhatsAppFondoManager.registrarArranque(context, "ARRANQUE: evaluando recuperación.")
            WhatsAppFondoStore.iniciar(context)
            val ajustes = kotlinx.coroutines.runBlocking {
                WhatsAppFondoStore.preparar(context)
            }
            WhatsAppFondoManager.registrarArranque(
                context,
                "ARRANQUE: deseado=${ajustes.deseado} recuperacion=${ajustes.recuperacion} " +
                    "sesion=${WhatsAppFondo.vinculado(context)}"
            )
            // Informes y diagnóstico automático quedan exentos del
            // modo OFFLINE también tras reinicio/actualización.
            TelegramWorker.programarInmediato(context)
            TelegramWorker.programarPeriodico(context)
            DiagnosticoAutomaticoWorker.programarAhora(context)
            DiagnosticoAutomaticoWorker.programarPeriodico(context)
            if (ModoOperacion.esOffline(context)) {
                ArranqueJob.cancelar(context)
                WhatsAppFondoManager.publicar(
                    context,
                    forzarEstado = EstadoSegundoPlano.DETENIDO,
                    detalle = "Modo OFFLINE: no se recupera el segundo plano."
                )
                WhatsAppFondoManager.registrarArranque(
                    context,
                    "ARRANQUE: detenido por modo OFFLINE."
                )
                return
            }
            if (!ajustes.deseado) {
                ArranqueJob.cancelar(context)
                WhatsAppFondoManager.publicar(
                    context,
                    forzarEstado = EstadoSegundoPlano.DETENIDO,
                    detalle = "El usuario desactivó el segundo plano antes del reinicio."
                )
                WhatsAppFondoManager.registrarArranque(
                    context,
                    "ARRANQUE: detenido porque el usuario lo desactivó."
                )
                return
            }
            if (!ajustes.recuperacion) {
                ArranqueJob.cancelar(context)
                WhatsAppFondoManager.registrarArranque(
                    context,
                    "ARRANQUE: recuperación deshabilitada por el usuario."
                )
                return
            }
            if (!WhatsAppFondo.vinculado(context)) {
                ArranqueJob.cancelar(context)
                WhatsAppFondoManager.publicar(
                    context,
                    forzarEstado = EstadoSegundoPlano.DETENIDO,
                    detalle = "Sin sesión vinculada: no se recupera tras el reinicio."
                )
                WhatsAppFondoManager.registrarArranque(
                    context,
                    "ARRANQUE: detenido porque no hay sesión."
                )
                return
            }
            WhatsAppFondoManager.registrarArranque(
                context,
                "ARRANQUE: lanzando el servicio en primer plano."
            )
            if (!WhatsAppFondoManager.servicioActivo(context) &&
                !WhatsAppFondo.activo(context)
            ) {
                // La conexión guardada pertenece al proceso que terminó con
                // el apagado; no debe mostrarse como «pausada» o «conectada».
                WhatsAppFondoManager.marcarConexionIniciando(context)
            }
            WhatsAppFondoManager.publicar(
                context,
                forzarEstado = EstadoSegundoPlano.RECUPERANDO,
                detalle = "Recuperando la sesión tras el reinicio del dispositivo…"
            )
            WhatsAppFondo.iniciar(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!aplica(intent.action)) return
        WhatsAppFondoManager.registrarArranque(
            context,
            "ARRANQUE: broadcast recibido (${intent.action})."
        )
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Marca real de que este ROM sí entrega el aviso de arranque.
            PermisosApp.registrarArranqueRecibido(context)
        }
        if (BuildConfig.DEBUG && intent.action == ACCION_PRUEBA_TRABAJO) {
            ArranqueJob.programarInmediato(context)
            return
        }
        if (intent.action == Intent.ACTION_SHUTDOWN ||
            intent.action == "android.intent.action.QUICKBOOT_POWEROFF"
        ) {
            ArranqueJob.programarInmediato(context)
            WhatsAppFondoManager.registrarArranque(
                context,
                "APAGADO: trabajo inmediato programado desde el receptor."
            )
            return
        }
        val pendiente = goAsync()
        Thread({
            try {
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    // La actualización ya se instaló: el APK temporal
                    // descargado se borra del sistema en este momento.
                    val borrados = Actualizaciones.limpiarApksTemporales(context)
                    WhatsAppFondoManager.registrarArranque(
                        context,
                        "ACTUALIZACIÓN: APK temporal limpiado tras instalar " +
                            "($borrados archivo(s) borrado(s))."
                    )
                }
                recuperarBloqueante(context)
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
