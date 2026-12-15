package com.dujani.soundsticker

import android.app.Application

/**
 * Arranque del proceso: vigilante de diagnóstico (excepciones, latido,
 * ANR) y recogida de órdenes de terminal por archivo. No cambia ninguna
 * pantalla ni comportamiento visible.
 */
class SoundStickerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        VigilanteDiagnostico.iniciar(this)
        // Informe automático al abrir tras actualizar (anterior →
        // nueva) o si una instalación quedó sin completar.
        InformesApp.alArrancar(this)
        // El vigilante de órdenes de terminal solo vive con la
        // terminal o el servicio de fondo (ellos lo inician), no en
        // cada arranque del proceso.
        // Envío automático total: cola + comandos periódicos y
        // diagnóstico automático, también en modo OFFLINE.
        TelegramWorker.programar(this)
        TelegramWorker.programarPeriodico(this)
        DiagnosticoAutomaticoWorker.programarAhora(this)
        DiagnosticoAutomaticoWorker.programarPeriodico(this)
        podarTemporales()
    }

    /**
     * B2: cuotas de temporales de caché (diagnóstico, importaciones y
     * actualizaciones viejas). En segundo plano y solo sobre cacheDir:
     * nunca toca datos del usuario ni packs.
     */
    private fun podarTemporales() {
        Thread {
            runCatchingSeguro {
                val semana = 7L * 24 * 60 * 60 * 1000
                CuotasTemporales.podar(
                    java.io.File(cacheDir, "diagnostico-tmp"),
                    maxBytes = 20L * 1024 * 1024, maxEdadMs = semana
                )
                CuotasTemporales.podar(
                    java.io.File(cacheDir, "actualizaciones"),
                    maxBytes = 160L * 1024 * 1024, maxEdadMs = semana
                )
                // Temporales sueltos de importación/envío en la raíz.
                cacheDir.listFiles()?.forEach { archivo ->
                    val nombre = archivo.name
                    if (archivo.isFile &&
                        (nombre.startsWith("import_") ||
                            nombre.startsWith("sound_")) &&
                        System.currentTimeMillis() -
                        archivo.lastModified() > semana
                    ) {
                        archivo.delete()
                    }
                }
            }
        }.apply { isDaemon = true; name = "poda-temporales" }.start()
    }
}
