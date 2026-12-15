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
    }
}
