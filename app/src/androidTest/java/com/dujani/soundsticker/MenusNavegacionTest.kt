package com.dujani.soundsticker

import android.app.Dialog
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Menús y navegación pedidos por Dujani (2026-12-14):
 * - el menú «PACK COMPLETO DE VÍDEOS» ya no existe como paso;
 * - CANCELAR/Atrás retroceden ventana a ventana hasta la principal,
 *   sin saltar directo a la interfaz principal.
 */
@RunWith(AndroidJUnit4::class)
class MenusNavegacionTest {

    private fun dialogoConCancelar(activity: MainActivity, titulo: String): Pair<Dialog, Button> {
        val dialog = Dialog(activity)
        val panel = LinearLayout(activity)
        panel.orientation = LinearLayout.VERTICAL
        val title = TextView(activity)
        title.text = titulo
        panel.addView(title)
        val cancel = Button(activity)
        cancel.text = "CANCELAR"
        cancel.setOnClickListener { dialog.dismiss() }
        panel.addView(cancel)
        dialog.setContentView(panel)
        DialogNav.preparar(activity, dialog, panel)
        return dialog to cancel
    }

    @Test
    fun cancelarRetrocedeVentanaAVentana() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var padre: Dialog
            lateinit var hijo: Dialog
            lateinit var cancelarHijo: Button
            lateinit var cancelarPadre: Button
            scenario.onActivity { activity ->
                val (a, ca) = dialogoConCancelar(activity, "MENU PADRE")
                val (b, cb) = dialogoConCancelar(activity, "SUBMENU HIJO")
                padre = a; hijo = b; cancelarPadre = ca; cancelarHijo = cb
                a.show(); DialogNav.mostrado(activity, a)
                // Como hacían los submenús: el padre se cierra y abre el hijo.
                a.dismiss()
                b.show(); DialogNav.mostrado(activity, b)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertTrue("El hijo debe estar visible", hijo.isShowing)
            assertFalse("El padre está cerrado bajo el hijo", padre.isShowing)

            scenario.onActivity { cancelarHijo.performClick() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertFalse("El hijo se cerró", hijo.isShowing)
            assertTrue(
                "CANCELAR debe volver a la ventana anterior, no a la principal",
                padre.isShowing
            )

            scenario.onActivity { cancelarPadre.performClick() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertFalse("Sin más ventanas, se llega a la principal", padre.isShowing)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun cancelarComposeRetrocedeVentanaAVentana() {
        // Fase 3: los menús de envío Compose alojados en Dialog conservan
        // el retroceso ventana a ventana (Atrás/tocar fuera/CANCELAR).
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var padre: Dialog
            lateinit var hijo: Dialog
            scenario.onActivity { activity ->
                padre = mostrarDialogoCompose(activity) { atras, _ ->
                    PanelEnvio(rememberLabPalette()) {
                        TituloEnvio("MENU PADRE", rememberLabPalette().accent)
                        BotonEnvio(
                            "CANCELAR",
                            estiloOpcionEnvio(
                                activity, rememberLabPalette().muted
                            ),
                            onClick = atras
                        )
                    }
                }!!
                padre.dismiss()
                hijo = mostrarDialogoCompose(activity) { atras, _ ->
                    PanelEnvio(rememberLabPalette()) {
                        TituloEnvio("SUBMENU HIJO", rememberLabPalette().accent)
                        BotonEnvio(
                            "CANCELAR",
                            estiloOpcionEnvio(
                                activity, rememberLabPalette().muted
                            ),
                            onClick = atras
                        )
                    }
                }!!
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertTrue("El hijo Compose debe estar visible", hijo.isShowing)
            assertFalse("El padre está cerrado bajo el hijo", padre.isShowing)

            // Atrás/tocar fuera llegan como cancelación del diálogo.
            scenario.onActivity { hijo.cancel() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertFalse("El hijo Compose se cerró", hijo.isShowing)
            assertTrue(
                "Cancelar debe volver a la ventana anterior, no a la principal",
                padre.isShowing
            )

            scenario.onActivity { padre.cancel() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertFalse("Sin más ventanas, se llega a la principal", padre.isShowing)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun menuPackCompletoYaNoExiste() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                // Sin pack, la antigua entrada al menú eliminado responde con
                // el aviso del menú de envío que queda, nunca con el menú
                // «PACK COMPLETO DE VÍDEOS/IMÁGENES».
                PackSendController(activity).showFullOptions(null)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(500)
            // La clase ya no contiene los métodos del menú eliminado.
            val metodos = PackSendController::class.java.declaredMethods.map { it.name }
            assertFalse(metodos.contains("showFullVideo"))
            assertFalse(metodos.contains("showFullImage"))
        } finally {
            scenario.close()
        }
    }
}
