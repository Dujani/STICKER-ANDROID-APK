package com.dujani.soundsticker

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner

/**
 * Runner de las pruebas instrumentadas.
 *
 * Causa del cuelgue en el flujo de acceso (residual 138): no era solo el
 * fondo animado global. Al abrir la app convivían varias animaciones
 * infinitas que el interruptor del runner NO detenía —el icono
 * ecualizador (`postInvalidateOnAnimation` en bucle), los bordes
 * animados (`ValueAnimator` infinito), el fondo del laboratorio y el
 * gradiente de Temas (`rememberInfiniteTransition`)—, así que Compose
 * nunca alcanzaba el estado inactivo y `waitForIdle` agotaba el tiempo
 * o la suite quedaba colgada. Desde la Fase 1 todas esas
 * micro-animaciones se gobiernan por `AnimacionesUi.activas()`, que
 * incluye este interruptor: con él activo se dibuja un fotograma fijo
 * y la suite puede llegar a idle. Además cada prueba tiene un timeout
 * (`timeout_msec` en build.gradle.kts) para que un cuelgue futuro
 * falle esa prueba en vez de colgar la suite entera.
 *
 * NO EJECUTADA en esta entrega: no hay emulador separado demostrado y
 * el adb alcanzable es el teléfono de Dujani, prohibido para pruebas.
 * Solo se compila (assembleAndroidTest).
 *
 * No cambia ajustes del sistema ni afecta a la app instalada.
 */
class SoundStickerTestRunner : AndroidJUnitRunner() {

    override fun onCreate(arguments: Bundle) {
        AnimacionesUi.reducirForzado = true
        super.onCreate(arguments)
        // Entorno de prueba determinista: con clearPackageData cada
        // prueba arranca como instalación limpia y los diálogos de
        // primer arranque (modo, notificaciones) tapaban la UI.
        // OJO: el borrado entre pruebas también deshace esto (datos y
        // permisos), así que cada prueba UI lo reaplica justo antes de
        // lanzar su actividad con EntornoPrueba.prepararUi() /
        // ReglaUiDeterminista; aquí queda como primera línea.
        runCatching {
            // Idioma determinista: el emulador de CI está en inglés y
            // LocaleManager seguiría al sistema, pero las pruebas
            // comprueban los textos en español.
            LocaleManager.set(targetContext, AppLanguage.SPANISH)
        }
        runCatching {
            ModoOperacion.guardar(targetContext, ModoOperacion.ONLINE)
        }
        runCatching {
            // Rechazado en pruebas: ni diálogo tapando la UI ni
            // informes saliendo del emulador.
            ServicioInformes.guardarConsentimiento(
                targetContext,
                ServicioInformes.Consentimiento.RECHAZADO
            )
        }
        runCatching {
            uiAutomation.grantRuntimePermission(
                targetContext.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    override fun onDestroy() {
        AnimacionesUi.reducirForzado = false
        super.onDestroy()
    }
}
