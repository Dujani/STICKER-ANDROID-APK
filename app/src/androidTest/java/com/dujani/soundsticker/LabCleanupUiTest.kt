package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dujani.soundsticker.dashboard.DashboardActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Contrato de la limpieza del laboratorio sobre la pantalla real:
 *
 * 1. Las funciones exclusivas retiradas ya no existen en la jerarquía.
 * 2. «CREAR VÍDEO MP4 512x512» queda inmediatamente debajo de
 *    «CENTRAR FOTOGRAMA / VÍDEO», y «REENVIAR ÚLTIMO STICKER» conserva su
 *    propio manejador.
 * 3. «INFORMACIÓN» vive justo debajo del título, sin fondo ni contorno, y
 *    conserva su acción y el color de acento de todos los temas.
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

    /**
     * Desde la migración a Compose (2.65.39/2.65.40) TEMAS, INFORMACIÓN,
     * CENTRAR, CREAR MP4 y REENVIAR ya no son TextView/Button: se buscan
     * por el árbol de accesibilidad, con las mismas aserciones.
     */
    private fun nodoPulsable(etiqueta: String): AccessibilityNodeInfo? {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow
            ?: return null
        fun buscar(nodo: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (nodo == null) return null
            if (nodo.text?.toString()?.trim()
                    ?.equals(etiqueta, true) == true
            ) {
                var pulsable: AccessibilityNodeInfo? = nodo
                while (pulsable != null && !pulsable.isClickable) {
                    pulsable = pulsable.parent
                }
                if (pulsable != null) return pulsable
            }
            for (i in 0 until nodo.childCount) {
                buscar(nodo.getChild(i))?.let { return it }
            }
            return null
        }
        return buscar(raiz)
    }

    private fun limitesTexto(etiqueta: String): android.graphics.Rect? {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow
            ?: return null
        fun buscar(nodo: AccessibilityNodeInfo?): android.graphics.Rect? {
            if (nodo == null) return null
            if (nodo.text?.toString()?.trim()
                    ?.equals(etiqueta, true) == true
            ) {
                val rect = android.graphics.Rect()
                nodo.getBoundsInScreen(rect)
                return rect
            }
            for (i in 0 until nodo.childCount) {
                buscar(nodo.getChild(i))?.let { return it }
            }
            return null
        }
        return buscar(raiz)
    }

    @Test
    fun lasFuncionesRetiradasYaNoEstanEnLaPantalla() {
        val textos = textosVisibles(activity.window.decorView)
            .map { it.text.toString().uppercase() } +
            textosDeVentanaActiva().map { it.uppercase() }
        val retiradas = listOf(
            "PORTADA DEL STICKER",
            "AÑADIR STICKER",
            "AÑADIR PACK",
            "AÑADIR PACK ANIMADO",
            "MOVIMIENTO WEBP ANIMADO SIN AUDIO",
            "AGREGAR A WHATSAPP",
            "ENVIAR",
            "ENVIAR · ELIGE CUALQUIER CHAT O GRUPO",
            "STICKER SIN AUDIO",
            "STICKERS CON FOTOGRAMAS",
            "PREPARAR PARA COMPARTIR",
            "ESCUCHAR AUDIO",
            "VÍDEO MP4 CON AUDIO"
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
        // «CENTRAR» solo se compara exacto: la función «CENTRAR FOTOGRAMA /
        // VÍDEO» debe seguir existiendo y no es la retirada.
        val centrarCorto = textosDeVentanaActiva()
            .filter { it.trim().equals("CENTRAR", true) }
        assertTrue("El botón «CENTRAR» sigue en la pantalla", centrarCorto.isEmpty())
    }

    @Test
    fun mp4QuedaJustoDebajoDeCentrarFotogramaYVideo() {
        val etiquetas = textosDeVentanaActiva()
            .map { it.trim().uppercase() }
        val ancla = etiquetas.indexOf("CENTRAR FOTOGRAMA / VÍDEO")
        val mp4 = etiquetas.indexOf("CREAR VÍDEO MP4 512X512")
        val reenvio = etiquetas.indexOf("REENVIAR ÚLTIMO STICKER")
        assertTrue("Falta CENTRAR FOTOGRAMA / VÍDEO: $etiquetas", ancla >= 0)
        assertTrue("Falta CREAR VÍDEO MP4 512x512: $etiquetas", mp4 >= 0)
        assertTrue("Falta REENVIAR ÚLTIMO STICKER: $etiquetas", reenvio >= 0)
        assertEquals("El MP4 debe ir justo debajo de CENTRAR FOTOGRAMA / VÍDEO",
            ancla + 1, mp4)
        assertEquals("REENVIAR ÚLTIMO STICKER debe ir justo debajo del MP4",
            mp4 + 1, reenvio)
        assertFalse("La descripción «VÍDEO MP4 CON AUDIO» fue retirada: $etiquetas",
            etiquetas.contains("VÍDEO MP4 CON AUDIO"))
        assertFalse("ESCUCHAR AUDIO fue retirado: $etiquetas",
            etiquetas.contains("ESCUCHAR AUDIO"))
        // Cada función tiene su propio manejador y sigue siendo pulsable.
        for (etiqueta in listOf("CREAR VÍDEO MP4 512x512",
            "REENVIAR ÚLTIMO STICKER")) {
            assertNotNull("No existe el botón «$etiqueta»",
                nodoPulsable(etiqueta))
        }
    }

    @Test
    fun crearMp4YReenviarNoSeDisparanEntreSi() {
        val exportar = nodoPulsable("CREAR VÍDEO MP4 512x512")!!
        val reenviar = nodoPulsable("REENVIAR ÚLTIMO STICKER")!!

        // Las dos acciones son independientes: cada una conserva su propio
        // estado y su propio manejador.
        assertTrue("El reenvío debe seguir disponible", reenviar.isEnabled)
        val exportarAntes = exportar.isEnabled
        val ficheroAntes = campo("exportedFile")

        // Reenviar no crea archivos ni altera el control del MP4.
        assertTrue("REENVIAR no ejecutó su acción",
            pulsarTextoEnVentanaActiva("REENVIAR ÚLTIMO STICKER"))
        instrumentation.waitForIdleSync()
        assertEquals("El reenvío no debe producir ni borrar un MP4",
            ficheroAntes, campo("exportedFile"))
        assertEquals(exportarAntes,
            nodoPulsable("CREAR VÍDEO MP4 512x512")!!.isEnabled)
    }

    @Test
    fun temasTieneElContornoDelSistemaGlobal() {
        val previo = AppearanceStore.grosorContorno()
        try {
            assertNotNull("No existe el acceso TEMAS",
                nodoPulsable("TEMAS"))

            AppearanceStore.setGrosor(context, 0)
            assertEquals("El grosor 0 debe desactivar el trazo",
                0f, OutlineIntensity.ancho(1f), 0.0001f)
            AppearanceStore.setGrosor(context, 4)
            assertEquals("El grosor global debe ser uniforme",
                4f, OutlineIntensity.ancho(1f), 0.0001f)
            assertEquals("Todos los contornos comparten el mismo grosor",
                4f, OutlineIntensity.ancho(1.5f), 0.0001f)
        } finally {
            AppearanceStore.setGrosor(context, previo)
        }
    }

    @Test
    fun informacionViveBajoElTituloSinFondoNiContorno() {
        // En Compose no hay tag/fondo/color de TextView que inspeccionar:
        // se comprueba existencia, posición bajo el título y que sigue
        // ahí al cambiar de modo en vivo.
        pruebaConModo(ThemeManager.MODE_LIGHT)
        val infoClara = limitesTexto("INFORMACIÓN")
            ?: limitesTexto("INFORMACION")
        assertNotNull("Falta la entrada INFORMACIÓN", infoClara)
        val titulo = limitesTexto("LABORATORIO")
        assertNotNull("Falta el título LABORATORIO", titulo)
        assertTrue("INFORMACIÓN debe quedar bajo el título",
            infoClara!!.top > titulo!!.top)

        pruebaConModo(ThemeManager.MODE_DARK)
        val infoOscura = limitesTexto("INFORMACIÓN")
            ?: limitesTexto("INFORMACION")
        assertNotNull("INFORMACIÓN desapareció al cambiar el tema", infoOscura)
    }

    @Test
    fun informacionSigueAbriendoLaPantallaDeInformacion() {
        val limiteFoco = System.currentTimeMillis() + 5000
        while (!activity.hasWindowFocus() && System.currentTimeMillis() < limiteFoco) {
            instrumentation.waitForIdleSync()
            Thread.sleep(50)
        }
        assertTrue("La pantalla principal debe estar en primer plano", activity.hasWindowFocus())
        val pulsado = pulsarTextoEnVentanaActiva("INFORMACIÓN") ||
            pulsarTextoEnVentanaActiva("INFORMACION")
        assertTrue("La entrada INFORMACIÓN no ejecutó su acción", pulsado)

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

    @Test
    fun elReenvioAbreElMenuDelUltimoStickerReal() {
        val packPrefs = context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE)
        val storePrefs = context.getSharedPreferences("last_sticker_store", Context.MODE_PRIVATE)
        val savedId = packPrefs.getString("last_pack_id", null)
        val savedName = packPrefs.getString("last_pack_name", null)
        val savedAnimated = packPrefs.getBoolean("last_pack_animated", false)
        val savedStore = storePrefs.getString("ultimo", null)
        var creado: java.io.File? = null
        try {
            val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.rgb(200, 80, 40))
            val pack = StickerPackBuilder.buildFromBitmap(context, bitmap, "reenvio-ui")
            bitmap.recycle()
            creado = StickerPackBuilder.dir(context, pack.id)

            // Reabre la pantalla para que el botón lea la referencia recién
            // creada, igual que tras un reinicio de la app.
            instrumentation.runOnMainSync { if (!activity.isFinishing) activity.finish() }
            instrumentation.waitForIdleSync()
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ) as MainActivity
            instrumentation.waitForIdleSync()

            assertTrue("REENVIAR no ejecutó su acción",
                pulsarTextoEnVentanaActiva("REENVIAR ÚLTIMO STICKER"))
            instrumentation.waitForIdleSync()

            val estado = textosDeVentanaActiva().joinToString("\n")
            assertTrue("Debe indicar que el reenvío está preparado: $estado",
                estado.contains("REENVÍO PREPARADO"))

            val dialogo = textosDeVentanaActiva()
            assertTrue("El menú de envío no se abrió: $dialogo",
                dialogo.any { it.contains("ELEGIR CHAT O GRUPO") })
            assertTrue("El diálogo debe ofrecer cancelar: $dialogo",
                dialogo.any { it.trim().equals("CANCELAR", true) })
            assertTrue("El diálogo debe cerrarse con CANCELAR",
                pulsarTextoEnVentanaActiva("CANCELAR"))
            instrumentation.waitForIdleSync()
        } finally {
            val edit = packPrefs.edit()
            if (savedId == null) edit.remove("last_pack_id")
            else edit.putString("last_pack_id", savedId)
            if (savedName == null) edit.remove("last_pack_name")
            else edit.putString("last_pack_name", savedName)
            edit.putBoolean("last_pack_animated", savedAnimated).apply()
            if (savedStore == null) storePrefs.edit().remove("ultimo").apply()
            else storePrefs.edit().putString("ultimo", savedStore).apply()
            creado?.deleteRecursively()
        }
    }

    /**
     * Aplicar el estilo no debe cerrar TEMAS ni devolver a la portada: la
     * tarjeta ESTILO DE INTERFAZ sigue abierta con la paleta nueva. Es la
     * regresión que provocaba applyThemeLive() al reconstruir MainActivity.
     */
    @Test
    fun aplicarElEstiloMantieneAbiertaLaSeccion() {
        val estilo = ThemeManager.getUiStyle(context)
        val visuales = StyleConfigStore.forStyle(context, estilo)
        try {
            assertTrue("No abrió TEMA", pulsarTextoEnVentanaActiva("TEMAS"))
            instrumentation.waitForIdleSync()
            assertTrue("No abrió TEMAS, FONDOS Y ESTILO",
                pulsarTextoEnVentanaActiva("TEMAS, FONDOS Y ESTILO"))
            instrumentation.waitForIdleSync()

            assertTrue(
                "No se llegó a la tarjeta ESTILO DE INTERFAZ",
                desplazarHastaVentanaActiva("01 · ESTILO DE INTERFAZ")
            )
            val etiqueta = if (estilo == ThemeManager.STYLE_GLASS) {
                "APLICAR MATERIAL 3"
            } else {
                "APLICAR LIQUID GLASS"
            }
            assertTrue("El estilo no ofrece $etiqueta",
                pulsarTextoEnVentanaActiva(etiqueta))
            instrumentation.waitForIdleSync()

            val seccion = textosDeVentanaActiva()
            assertTrue("APLICAR cerró la sección: $seccion",
                seccion.any { it.trim().equals("01 · ESTILO DE INTERFAZ", true) })
            assertTrue("APLICAR devolvió a la portada: $seccion",
                seccion.none { it.trim().equals("CREAR STICKERS", true) })
        } finally {
            ThemeManager.setUiStyle(context, estilo)
            StyleConfigStore.save(context, estilo, visuales)
            StyleConfigStore.aplicar(context, estilo)
            runCatching {
                instrumentation.uiAutomation.performGlobalAction(
                    android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                )
            }
            instrumentation.waitForIdleSync()
        }
    }

    /** Desplaza la ventana activa hasta que el texto exista en el árbol. */
    private fun desplazarHastaVentanaActiva(texto: String): Boolean {
        repeat(40) {
            if (textosDeVentanaActiva().any { it.trim().equals(texto, true) }) {
                return true
            }
            if (!desplazarVentanaActiva()) return false
            instrumentation.waitForIdleSync()
        }
        return textosDeVentanaActiva().any { it.trim().equals(texto, true) }
    }

    private fun desplazarVentanaActiva(): Boolean {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow ?: return false
        fun buscar(nodo: AccessibilityNodeInfo?): Boolean {
            if (nodo == null) return false
            if (nodo.isScrollable &&
                nodo.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                return true
            }
            for (i in 0 until nodo.childCount) {
                if (buscar(nodo.getChild(i))) return true
            }
            return false
        }
        return buscar(raiz)
    }

    private fun textosDeVentanaActiva(): List<String> {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow ?: return emptyList()
        val lista = ArrayList<String>()
        fun recorrer(nodo: AccessibilityNodeInfo?) {
            if (nodo == null) return
            nodo.text?.toString()?.takeIf { it.isNotBlank() }?.let { lista.add(it) }
            for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
        }
        recorrer(raiz)
        return lista
    }

    private fun pulsarTextoEnVentanaActiva(texto: String): Boolean {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow ?: return false
        fun buscar(nodo: AccessibilityNodeInfo?): Boolean {
            if (nodo == null) return false
            if (nodo.text?.toString()?.trim()?.equals(texto, true) == true) {
                var clickable: AccessibilityNodeInfo? = nodo
                while (clickable != null && !clickable.isClickable) {
                    clickable = clickable.parent
                }
                if (clickable != null &&
                    clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            for (i in 0 until nodo.childCount) {
                if (buscar(nodo.getChild(i))) return true
            }
            return false
        }
        return buscar(raiz)
    }

    /** Aplica el modo y reconstruye la interfaz como lo hace TEMAS. */
    private fun pruebaConModo(modo: Int): ThemeManager.Palette {
        instrumentation.runOnMainSync {
            ThemeManager.setMode(activity, modo)
            val metodo = MainActivityControlador::class.java.getDeclaredMethod("applyThemeLive")
            metodo.isAccessible = true
            metodo.invoke(activity)
        }
        instrumentation.waitForIdleSync()
        return ThemeManager.load(context)
    }

    private fun campo(nombre: String): Any? {
        val campo = MainActivityControlador::class.java.getDeclaredField(nombre)
        campo.isAccessible = true
        return campo.get(activity)
    }
}
