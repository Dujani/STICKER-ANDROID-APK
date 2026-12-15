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
        OrdenesTerminalFondo.iniciar(this)
        TelegramWorker.programar(this)
    }
}
