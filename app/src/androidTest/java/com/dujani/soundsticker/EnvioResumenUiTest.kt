package com.dujani.soundsticker

import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Resumen final de una selección múltiple en la pantalla real de la terminal.
 *
 * Usa un resultado JSON con la misma forma que escribe `whatsapp
 * enviar-seleccion` y un comando trivial que termina sin tocar WhatsApp. La
 * prueba comprueba que la app muestra el estado individual de cada
 * destinatario y no lo reduce a un único mensaje.
 */
@RunWith(AndroidJUnit4::class)
class EnvioResumenUiTest {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun elResumenMuestraCadaDestinatarioYSuEstado() {
        val resultado = File(
            context.cacheDir,
            "resumen-multi-${System.nanoTime()}.json"
        )
        resultado.writeText(JSONObject()
            .put("ok", true)
            .put("modo", "separado")
            .put("totalDestinos", 2)
            .put("correctos", 2)
            .put("conFallos", 0)
            .put("totalMensajes", 4)
            .put("fallidos", 0)
            .put("reproduccion", "pendiente_verificacion")
            .put("destinos", JSONArray()
                .put(JSONObject()
                    .put("jid", "5215511112222@s.whatsapp.net")
                    .put("nombre", "Ana")
                    .put("tipo", "individual")
                    .put("ok", true)
                    .put("enviados", 2)
                    .put("fallidos", 0)
                    .put("mensajes", JSONArray()
                        .put(JSONObject()
                            .put("nombre", "Prueba 10 s")
                            .put("messageId", "S1")
                            .put("stickerMessageId", "S1")
                            .put("audioMessageId", "A1")
                            .put("estado", "entregado"))
                        .put(JSONObject()
                            .put("nombre", "Prueba 30 s")
                            .put("messageId", "S2")
                            .put("stickerMessageId", "S2")
                            .put("audioMessageId", "A2")
                            .put("estado", "leido"))))
                .put(JSONObject()
                    .put("jid", "120363000000000000@g.us")
                    .put("nombre", "Familia")
                    .put("tipo", "grupo")
                    .put("ok", true)
                    .put("enviados", 2)
                    .put("fallidos", 0)
                    .put("mensajes", JSONArray()
                        .put(JSONObject()
                            .put("nombre", "Prueba 10 s")
                            .put("messageId", "S3")
                            .put("stickerMessageId", "S3")
                            .put("audioMessageId", "A3")
                            .put("estado", "entregado"))
                        .put(JSONObject()
                            .put("nombre", "Prueba 30 s")
                            .put("messageId", "S4")
                            .put("stickerMessageId", "S4")
                            .put("audioMessageId", "A4")
                            .put("estado", "entregado")))))
            .toString())

        val intent = Intent(context, TerminalActivity::class.java)
            .putExtra(TerminalActivity.EXTRA_COMANDO, "exit 0")
            .putExtra(TerminalActivity.EXTRA_RESULTADO, resultado.absolutePath)
            .putExtra(
                TerminalActivity.EXTRA_TITULO,
                "envío a 2 destinatario(s)"
            )

        ActivityScenario.launch<TerminalActivity>(intent).use {
            val limite = System.currentTimeMillis() + 30_000
            var textos: List<String> = emptyList()
            while (System.currentTimeMillis() < limite) {
                textos = textosDeVentanaActiva()
                if (textos.any { it.contains("Destinatarios: 2", true) }) break
                Thread.sleep(200)
                instrumentation.waitForIdleSync()
            }
            assertTrue(
                "No apareció el resumen por destinatario: $textos",
                textos.any { it.contains("Destinatarios: 2", true) }
            )
            assertTrue(
                "No aparece el conteo de correctos: $textos",
                textos.any {
                    it.contains("correctos: 2", true) &&
                        it.contains("con fallos: 0", true)
                }
            )
            assertTrue("No aparece Ana: $textos",
                textos.any { it.contains("Ana", true) && it.contains("individual", true) })
            assertTrue("No aparece Familia: $textos",
                textos.any { it.contains("Familia", true) && it.contains("grupo", true) })
            assertTrue("No aparece el nombre de 10 s: $textos",
                textos.any { it.contains("Prueba 10 s", true) })
            assertTrue("No aparece el nombre de 30 s: $textos",
                textos.any { it.contains("Prueba 30 s", true) })
            assertTrue("No se distingue entregado de leído: $textos",
                textos.any { it.contains("Entregado por WhatsApp", true) } &&
                    textos.any { it.contains("Leído por WhatsApp", true) })
            assertTrue("No se declara la reproducción pendiente: $textos",
                textos.any { it.contains("Pendiente de verificación", true) })
        }
        resultado.delete()
    }

    private fun textosDeVentanaActiva(): List<String> {
        val lista = ArrayList<String>()
        fun recorrer(nodo: AccessibilityNodeInfo?) {
            if (nodo == null) return
            nodo.text?.toString()?.takeIf { it.isNotBlank() }?.let(lista::add)
            nodo.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(lista::add)
            for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
        }
        recorrer(instrumentation.uiAutomation.rootInActiveWindow)
        return lista
    }
}
