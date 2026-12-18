/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Application
import androidx.work.Configuration

/**
 * Arranque del proceso: vigilante de diagnóstico (excepciones, latido,
 * ANR) y recogida de órdenes de terminal por archivo. No cambia ninguna
 * pantalla ni comportamiento visible.
 */
class SoundStickerApplication : Application(), Configuration.Provider {

    /**
     * Rango de JobScheduler reservado a WorkManager: 100000–101000.
     * Los trabajos propios de ArranqueJob usan 4210/4211, fuera del
     * rango, así nunca colisionan (SpecifyJobSchedulerIdRange). El
     * inicializador por defecto de WorkManager respeta este Provider.
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setJobSchedulerJobIdRange(100_000, 101_000)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Cabina Espacial: restaurar la elección antes del primer
        // frame (original por defecto desde la 2.65.143).
        CabinaStore.cargar(this)
        // Diseños futuristas retirados (2.65.143): si uno estaba
        // activo, volver al tema original antes del primer frame.
        LimpiezaDisenosRetirados.ejecutar(this)
        FileGuard.iniciar(this)
        VigilanteDiagnostico.iniciar(this)
        VigilanteActualizacionGlobal.iniciar(this)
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
