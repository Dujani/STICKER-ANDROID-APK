package com.dujani.soundsticker

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner

/**
 * Runner de las pruebas instrumentadas.
 *
 * El fondo animado global mantiene un bucle de fotogramas infinito, igual que
 * un vídeo en reproducción. Compose lo considera «ocupado» y `waitForIdle`
 * termina agotando el tiempo de espera. El runner activa un interruptor en el
 * mismo proceso (el de la app bajo prueba) para dibujar un fotograma fijo
 * mientras dura la suite.
 *
 * No cambia ajustes del sistema ni afecta a la app instalada.
 */
class SoundStickerTestRunner : AndroidJUnitRunner() {

    override fun onCreate(arguments: Bundle) {
        AnimacionesUi.reducirForzado = true
        super.onCreate(arguments)
    }

    override fun onDestroy() {
        AnimacionesUi.reducirForzado = false
        super.onDestroy()
    }
}
