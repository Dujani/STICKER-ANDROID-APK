package com.dujani.soundsticker

import android.content.Intent
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dujani.soundsticker.dashboard.DashboardActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Contrato de la limpieza del laboratorio sobre la pantalla real:
 *
 * 1. Las funciones exclusivas retiradas ya no existen en la jerarquía.
 * 2. «CREAR VÍDEO MP4» y «ESCUCHAR AUDIO» quedan inmediatamente encima de
 *    «REENVIAR ÚLTIMO STICKER» y funcionan de forma independiente.
 * 3. «INFORMACION» usa el mismo constructor que el resto de funciones
 *    principales y se actualiza en vivo con el tema activo.
 */
@RunWith(AndroidJUnit4::class)
class LabCleanupUiTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var activity: MainActivity
    private var modoPrevio = 0

    @Before
    fun abrirPrincipal() {
        modoPrevio = ThemeManager.getMode(context)
        activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After
    fun cerrar() {
        ThemeManager.setMode(context, modoPrevio)
        instrumentation.runOnMainSync {
            if (!activity.isFinishing) activity.finish()
        }
        instrumentation.waitForIdleSync()
    }

    /** Recorre solo lo que pertenece a la pantalla: ignora vistas GONE. */
    private fun visibles(raiz: View): List<View> {
        val lista = ArrayList<View>()
        fun recorrer(vista: View) {
            if (!vista.isShown) return
            lista.add(vista)
            if (vista is ViewGroup) {
                for (i in 0 until vista.childCount) recorrer(vista.getChildAt(i))
            }
        }
        recorrer(raiz)
        return lista
    }

    private fun textosVisibles(raiz: View): List<TextView> =
        visibles(raiz).filterIsInstance<TextView>().filter { it.text.isNotBlank() }

    private fun boton(etiqueta: String): Button? =
        textosVisibles(activity.window.decorView)
            .filterIsInstance<Button>()
            .firstOrNull { it.text.toString().trim().equals(etiqueta, true) }

    @Test
    fun lasFuncionesRetiradasYaNoEstanEnLaPantalla() {
        val textos = textosVisibles(activity.window.decorView)
            .map { it.text.toString().uppercase() }
        val retiradas = listOf(
            "PORTADA DEL STICKER",
            "AÑADIR STICKER",
            "AÑADIR PACK",
            "AÑADIR PACK ANIMADO",
            "MOVIMIENTO WEBP ANIMADO SIN AUDIO",
            "AGREGAR A WHATSAPP"
        )
        for (retirada in retiradas) {
            // Límites de palabra: «AÑADIR STICKER» no debe confundirse con la
            // función compartida «AÑADIR STICKERS SELECCIONADOS».
            val patron = Regex("\\b" + Regex.escape(retirada) + "\\b")
            val resto = textos.filter { patron.containsMatchIn(it) }
            assertTrue(
                "La función retirada «$retirada» sigue en la pantalla: $resto",
                resto.isEmpty()
            )
        }
    }

    @Test
    fun mp4AudioYReenvioQuedanEnElOrdenPedido() {
        val botones = visibles(activity.window.decorView).filterIsInstance<Button>()
        val etiquetas = botones.map { it.text.toString().trim().uppercase() }
        val mp4 = etiquetas.indexOf("CREAR VÍDEO MP4")
        val audio = etiquetas.indexOf("ESCUCHAR AUDIO")
        val reenvio = etiquetas.indexOf("REENVIAR ÚLTIMO STICKER")
        assertTrue("Falta CREAR VÍDEO MP4: $etiquetas", mp4 >= 0)
        assertTrue("Falta ESCUCHAR AUDIO: $etiquetas", audio >= 0)
        assertTrue("Falta REENVIAR ÚLTIMO STICKER: $etiquetas", reenvio >= 0)
        // Inmediatamente consecutivos: el MP4 y el audio son independientes
        // entre sí y el audio está justo encima del reenvío.
        assertEquals("El MP4 debe ir justo antes del audio: $etiquetas", mp4 + 1, audio)
        assertEquals("El audio debe ir justo antes del reenvío: $etiquetas",
            audio + 1, reenvio)
        // Cada función tiene su propio manejador y sigue siendo pulsable.
        for (etiqueta in listOf("CREAR VÍDEO MP4", "ESCUCHAR AUDIO",
            "REENVIAR ÚLTIMO STICKER")) {
            val vista = boton(etiqueta)
            assertNotNull("No existe el botón «$etiqueta»", vista)
            assertTrue("«$etiqueta» no tiene acción propia",
                vista!!.hasOnClickListeners())
        }
    }

    @Test
    fun crearMp4YEscucharAudioNoSeDisparanEntreSi() {
        val exportar = boton("CREAR VÍDEO MP4")!!
        val escuchar = boton("ESCUCHAR AUDIO")!!
        val reenviar = boton("REENVIAR ÚLTIMO STICKER")!!

        // Las tres acciones son independientes: cada una conserva su propio
        // estado y su propio manejador.
        assertTrue("El reenvío debe seguir disponible", reenviar.isEnabled)
        val exportarAntes = exportar.isEnabled
        val audioAntes = escuchar.isEnabled
        val ficheroAntes = campo("exportedFile")

        // Pulsar el audio no dispara la creación ni modifica el MP4 existente.
        instrumentation.runOnMainSync { escuchar.performClick() }
        instrumentation.waitForIdleSync()
        assertEquals("El audio no debe alterar el botón de crear MP4",
            exportarAntes, exportar.isEnabled)
        assertEquals("El audio no debe alterar su propio estado",
            audioAntes, escuchar.isEnabled)
        assertEquals("El audio no debe producir ni borrar un MP4",
            ficheroAntes, campo("exportedFile"))

        // Reenviar tampoco crea archivos ni altera el control del MP4.
        instrumentation.runOnMainSync { reenviar.performClick() }
        instrumentation.waitForIdleSync()
        assertEquals("El reenvío no debe producir ni borrar un MP4",
            ficheroAntes, campo("exportedFile"))
        assertEquals(exportarAntes, exportar.isEnabled)
    }

    @Test
    fun informacionUsaElMismoCaminoGlobalDelTema() {
        val paletaClara = pruebaConModo(ThemeManager.MODE_LIGHT)
        val infoClara = boton("INFORMACION")
        assertNotNull("Falta el botón INFORMACION", infoClara)
        assertEquals("INFORMACION debe ser una función principal",
            UiText.FUNCION, infoClara!!.tag)
        assertTrue("INFORMACION debe compartir el fondo animado/ripple global",
            infoClara.background is RippleDrawable)
        val enviarClaro = boton("ENVIAR")!!
        assertEquals("INFORMACION y ENVIAR deben usar el mismo color de texto",
            enviarClaro.currentTextColor, infoClara.currentTextColor)
        assertEquals("INFORMACION y ENVIAR deben usar el mismo contenedor",
            enviarClaro.background.javaClass, infoClara.background.javaClass)
        // En el estilo por contorno (predeterminado) el color es el acento real.
        if (ThemeManager.optionStyle(context, "action").mode == ThemeManager.OPTION_OUTLINE) {
            assertEquals(paletaClara.accent, infoClara.currentTextColor)
        }

        // Cambio en vivo a otro modo: el botón se reconstruye con la paleta nueva.
        val paletaOscura = pruebaConModo(ThemeManager.MODE_DARK)
        val infoOscura = boton("INFORMACION")
        assertNotNull("INFORMACION desapareció al cambiar el tema", infoOscura)
        assertEquals(UiText.FUNCION, infoOscura!!.tag)
        assertTrue(infoOscura.background is RippleDrawable)
        assertEquals(boton("ENVIAR")!!.currentTextColor, infoOscura.currentTextColor)
        if (ThemeManager.optionStyle(context, "action").mode == ThemeManager.OPTION_OUTLINE) {
            assertEquals(paletaOscura.accent, infoOscura.currentTextColor)
            assertTrue("El tema oscuro debe cambiar el color del botón",
                infoClara.currentTextColor != infoOscura.currentTextColor)
        }
    }

    @Test
    fun informacionSigueAbriendoLaPantallaDeInformacion() {
        assertTrue("La pantalla principal debe estar en primer plano", activity.hasWindowFocus())
        val info = boton("INFORMACION")!!
        var pulsado = false
        instrumentation.runOnMainSync { pulsado = info.performClick() }
        assertTrue("El botón INFORMACION no ejecutó su acción", pulsado)

        var abierta: android.app.Activity? = null
        val limite = System.currentTimeMillis() + 5000
        while (abierta == null && System.currentTimeMillis() < limite) {
            Thread.sleep(100)
            instrumentation.runOnMainSync {
                abierta = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                    .getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .firstOrNull { it is DashboardActivity }
            }
        }
        assertNotNull("INFORMACION no abrió DashboardActivity", abierta)
        instrumentation.runOnMainSync {
            if (!abierta!!.isFinishing) abierta!!.finish()
        }
        instrumentation.waitForIdleSync()
    }

    /** Aplica el modo y reconstruye la interfaz como lo hace TEMAS. */
    private fun pruebaConModo(modo: Int): ThemeManager.Palette {
        instrumentation.runOnMainSync {
            ThemeManager.setMode(activity, modo)
            val metodo = MainActivity::class.java.getDeclaredMethod("applyThemeLive")
            metodo.isAccessible = true
            metodo.invoke(activity)
        }
        instrumentation.waitForIdleSync()
        return ThemeManager.load(context)
    }

    private fun campo(nombre: String): Any? {
        val campo = MainActivity::class.java.getDeclaredField(nombre)
        campo.isAccessible = true
        return campo.get(activity)
    }
}
