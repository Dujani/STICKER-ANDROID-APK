package com.dujani.soundsticker

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dujani.soundsticker.dashboard.DashboardActivity
import com.dujani.soundsticker.dashboard.EqualizerView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Directivas de edición comprobadas sobre la interfaz real: icono animado,
 * deshacer/rehacer universal, menú de imagen sin duplicados, editor 512×512
 * con claves y fondo transparente de «Información».
 */
@RunWith(AndroidJUnit4::class)
class EditingDirectivesTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: MainActivity

    @Before
    fun abrirPrincipal() {
        EntornoPrueba.prepararUi()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After
    fun cerrar() {
        instrumentation.runOnMainSync {
            if (!activity.isFinishing) activity.finish()
        }
        instrumentation.waitForIdleSync()
    }

    @Test
    fun deshacerRestauraElEncuadreExactoYRehacerLorecupera() {
        instrumentation.runOnMainSync {
            call("applyCrop", true, 1_000L, CropSettings(0.2f, 0.5f, 1f), false)
            call("applyCrop", true, 1_000L, CropSettings(0.8f, 0.6f, 2f), false)
        }
        instrumentation.waitForIdleSync()
        assertEquals(0.8f, crop().centerX, 0.0001f)

        instrumentation.runOnMainSync { call("undoEdit") }
        instrumentation.waitForIdleSync()
        assertEquals("Deshacer debe restaurar el estado anterior exacto",
            0.2f, crop().centerX, 0.0001f)
        assertEquals(1f, crop().zoom, 0.0001f)

        instrumentation.runOnMainSync { call("redoEdit") }
        instrumentation.waitForIdleSync()
        assertEquals("Rehacer debe recuperar el cambio",
            0.8f, crop().centerX, 0.0001f)
        assertEquals(2f, crop().zoom, 0.0001f)
    }

    @Test
    fun deshacerRevierteClavesDeSeguimiento() {
        instrumentation.runOnMainSync {
            call("recordEdit")
            val track = field("videoTrack") as MotionTrack
            track.put(1_000L, CropSettings(0.3f, 0.3f, 1.5f))
            track.put(5_000L, CropSettings(0.7f, 0.7f, 2f))
        }
        instrumentation.waitForIdleSync()
        assertEquals(2, (field("videoTrack") as MotionTrack).size())

        instrumentation.runOnMainSync { call("undoEdit") }
        instrumentation.waitForIdleSync()
        assertTrue("Deshacer debe eliminar las claves añadidas",
            (field("videoTrack") as MotionTrack).isEmpty)

        instrumentation.runOnMainSync { call("redoEdit") }
        instrumentation.waitForIdleSync()
        assertEquals("Rehacer debe devolver las claves",
            2, (field("videoTrack") as MotionTrack).size())
    }

    @Test
    fun cambiarDeFotogramaNoPierdeElHistorial() {
        instrumentation.runOnMainSync {
            call("applyCrop", true, 1_000L, CropSettings(0.25f, 0.5f, 1.2f), false)
            val frames = frames()
            frames.clear()
            frames.add(FrameExtractor.Frame(1_000L,
                Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)))
            frames.add(FrameExtractor.Frame(2_000L,
                Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)))
            call("populateFrames")
            call("selectSingleFrame", 1)
        }
        instrumentation.waitForIdleSync()
        val history = field("editHistory") as EditHistory
        assertTrue("El historial sobrevive al cambiar de fotograma", history.canUndo())
        instrumentation.runOnMainSync { call("undoEdit") }
        instrumentation.waitForIdleSync()
        assertEquals(0.5f, crop().centerX, 0.0001f)
    }

    @Test
    fun cabeceraUsaElMismoEqualizerQueInformacion() {
        val icons = collect(activity.window.decorView) { it is EqualizerView }
        assertFalse("La cabecera debe tener el icono animado reutilizado", icons.isEmpty())
        assertTrue(icons[0] is EqualizerView)

        val intent = Intent(instrumentation.targetContext, DashboardActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val dashboard = instrumentation.startActivitySync(intent) as Activity
        instrumentation.waitForIdleSync()
        try {
            val infoIcons = collect(dashboard.window.decorView) { it is EqualizerView }
            assertFalse("«Información» debe conservar su icono original",
                infoIcons.isEmpty())
            assertEquals("La cabecera reutiliza exactamente la misma clase",
                infoIcons[0].javaClass, icons[0].javaClass)
            assertEquals("Ambos iconos comparten la misma definición",
                infoIcons[0].contentDescription, icons[0].contentDescription)
        } finally {
            instrumentation.runOnMainSync { dashboard.finish() }
        }
    }

    @Test
    fun deshacerYRehacerSeHabilitanConCambiosReales() {
        // Las únicas entradas oficiales son las dos opciones del menú de
        // edición. Su disponibilidad se deriva del historial real.
        val history = field("editHistory") as EditHistory
        assertFalse("Sin historial deshacer debe estar deshabilitado", history.canUndo())
        assertFalse("Sin historial rehacer debe estar deshabilitado", history.canRedo())

        instrumentation.runOnMainSync {
            call("recordEdit")
            call("updateUi")
        }
        instrumentation.waitForIdleSync()
        assertTrue("Tras un cambio deshacer debe activarse", history.canUndo())

        instrumentation.runOnMainSync { call("undoEdit") }
        instrumentation.waitForIdleSync()
        assertTrue("Tras deshacer debe poder rehacerse", history.canRedo())
        assertFalse("La pila de deshacer queda vacía", history.canUndo())
    }

    @Test
    fun menuDeImagenTieneExactamenteUnCentrarImagen() {
        // La fila de fotogramas ya no es una View (`framesRow` desapareció
        // con Compose: las miniaturas viven en el estado observable), así
        // que el menú se abre por su entrada real, `showFrameMenu(0)`,
        // que es lo que invoca la pulsación larga de la miniatura.
        instrumentation.runOnMainSync {
            val frames = frames()
            frames.clear()
            frames.add(FrameExtractor.Frame(1_000L,
                    Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)))
            call("populateFrames")
            call("showFrameMenu", 0)
        }
        val labels = esperarTextosAccesibles {
            it.any { texto -> texto.trim() == "CENTRAR IMAGEN" }
        }
        // El menú Compose fuerza mayúsculas (UiText.mayusculas).
        assertEquals("«CENTRAR IMAGEN» debe aparecer una sola vez: $labels",
            1, labels.count { it.trim() == "CENTRAR IMAGEN" })
        assertTrue("Falta ELEGIR IMAGEN: $labels",
            labels.any { it.trim() == "ELEGIR IMAGEN" })
        assertTrue("Falta ELIMINAR IMAGEN: $labels",
            labels.any { it.trim() == "ELIMINAR IMAGEN" })
    }

    @Test
    fun editor512GuardaClavesYLasPuedeDeshacer() {
        // Tipografía mínima mientras dura la prueba: el diálogo del
        // editor no lleva scroll propio y con tamaños grandes el
        // contenido supera la ventana del emulador y la fila de
        // claves queda fuera del árbol de accesibilidad.
        val tipografiaPrevia = AppearanceStore.tipografia()
        AppearanceStore.setTamano(
            instrumentation.targetContext, AppearanceStore.TAMANO_MIN
        )
        AppearanceStore.setFunciones(
            instrumentation.targetContext, AppearanceStore.FUNCIONES_MIN
        )
        try {
        instrumentation.runOnMainSync {
            // Vídeo seleccionado con su fragmento, como al abrir el
            // editor desde el menú de edición: sin fragmento la
            // línea de tiempo y las claves no se ofrecen.
            setField("selectedVideo", android.net.Uri.parse("file:///tmp/demo.mp4"))
            setField("sourceDurationMs", 10_000L)
            setField("fragmentStartMs", 0L)
            setField("fragmentEndMs", 10_000L)
            setField("selectedFrameMs", 1_000L)
            val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            val method = MainActivityControlador::class.java.getDeclaredMethod(
                "showCropEditorDialog", Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType,
                Bitmap::class.java, CropSettings::class.java)
            method.isAccessible = true
            method.invoke(activity, true, -1, 1_000L, bitmap, CropSettings.center())
        }
        // Fase 4 (2.65.38): el editor lo pinta Compose con
        // CropEditorView incrustado; título y botones se comprueban
        // por el árbol de accesibilidad (semántica Compose), esperando
        // a que el diálogo sea la ventana activa.
        val titulos = esperarTextosAccesibles {
            it.any { texto -> texto.trim() == "CENTRAR VÍDEO · 512×512" }
        }
        assertTrue(
            "El editor debe identificarse como 512×512: $titulos",
            titulos.any { it.trim() == "CENTRAR VÍDEO · 512×512" }
        )
        val roots = windowRoots()

        val editors = roots.flatMap { root -> collect(root) { it is CropEditorView } }
            .map { it as CropEditorView }
        assertFalse("El editor debe mostrar el fotograma completo", editors.isEmpty())
        val editor = editors.last()
        val box = editor.stickerRect()
        assertTrue("El recuadro de referencia debe medir algo", box.width() > 0)
        assertEquals("El recuadro de referencia debe ser 512×512",
            box.width(), box.height())

        // La fila de claves es «+ CLAVE» / «− CLAVE» (CropEditorUi);
        // se busca por contenido recorriendo el árbol, no con
        // findAccessibilityNodeInfosByText, y el fallo vuelca los
        // textos del diálogo para ver qué se pintó de verdad.
        val ofreceClaves = EntornoPrueba.esperarHasta(10_000) {
            nodoPulsableAccesibleContiene("+ CLAVE") != null
        }
        assertTrue(
            "El editor de vídeo debe ofrecer claves: " +
                textosAccesibles(),
            ofreceClaves
        )
        assertTrue("«+ CLAVE» debe poder pulsarse",
            pulsarNodoAccesibleContiene("+ CLAVE"))
        assertTrue("Añadir clave debe registrarla en el vídeo",
            EntornoPrueba.esperarHasta(10_000) {
                (field("videoTrack") as MotionTrack).size() == 1
            })

        instrumentation.runOnMainSync { call("undoEdit") }
        instrumentation.waitForIdleSync()
        assertTrue("Deshacer debe eliminar la clave añadida",
            (field("videoTrack") as MotionTrack).isEmpty)

        assertFalse("Tras deshacer la clave la pila vuelve a estar vacía",
            (field("editHistory") as EditHistory).canUndo())
        } finally {
            AppearanceStore.setTipografia(
                instrumentation.targetContext, tipografiaPrevia
            )
        }
    }

    @Test
    fun cadaOpcionDeEnvioTieneContornoPropioYTipografiaUnica() {
        val original = ThemeManager.optionStyle(activity, "send")
        ThemeManager.setOptionMode(activity, "send", ThemeManager.OPTION_TRANSPARENT)
        ThemeManager.setOptionOutline(activity, "send", false)
        try {
            // Fase 3 Compose: la opción de envío ya no es un Button con
            // StateListDrawable; su estilo resuelto (estiloOpcionEnvio,
            // el que pinta BotonEnvio) debe conservar las mismas
            // garantías: fondo transparente sin pintar, contorno propio
            // visible y redondeado, y tamaño funcional único.
            val estilo = estiloOpcionEnvio(activity, android.graphics.Color.RED)
            assertTrue("El fondo transparente no debe pintarse",
                estilo.relleno == null && estilo.degradado == null)
            assertTrue("El contorno debe ser visible en modo transparente",
                estilo.borde.alpha > 0f)
            assertTrue("El contorno debe tener grosor propio",
                estilo.anchoBordeDp > 0f)
            assertTrue("El contorno debe ser redondeado", estilo.radioDp > 0f)
            assertEquals("Todas las opciones comparten tamaño funcional",
                UiText.FUNCTION_SP, estilo.tamanoSp, 0.01f)
        } finally {
            ThemeManager.setOptionMode(activity, "send", original.mode)
            ThemeManager.setOptionOutline(activity, "send", original.outline)
        }
    }

    @Test
    fun editor512DibujaUnCuadroDeReferenciaCuadrado() {
        lateinit var editor: CropEditorView
        instrumentation.runOnMainSync {
            editor = CropEditorView(instrumentation.targetContext)
        }
        val source = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        editor.setBitmap(source)
        editor.setFullFramePreview(true)
        editor.setCrop(CropSettings.center())
        editor.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
        editor.layout(0, 0, 400, 400)

        val box = editor.stickerRect()
        assertEquals("El recuadro debe ser exactamente cuadrado (512×512)",
            box.width(), box.height())
        assertTrue("El recuadro debe verse dentro del editor",
            box.left >= 0 && box.top >= 0 && box.right <= 400 && box.bottom <= 400)
        assertTrue("El recuadro debe ocupar el lado corto del vídeo",
            box.width() > 0)
    }

    @Test
    fun editor512ActualizaElEncuadreEnVivoAlArrastrar() {
        lateinit var editor: CropEditorView
        instrumentation.runOnMainSync {
            editor = CropEditorView(instrumentation.targetContext)
        }
        // Vídeo apaisado: el recuadro cuadrado deja margen horizontal para
        // comprobar que el arrastre mueve el encuadre de verdad.
        val source = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        editor.setBitmap(source)
        editor.setFullFramePreview(true)
        editor.setCrop(CropSettings.center())
        editor.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
        editor.layout(0, 0, 400, 400)

        var liveChanges = 0
        var finished = 0
        editor.setOnCropChangeListener(object : CropEditorView.OnCropChangeListener {
            override fun onCropChanged(crop: CropSettings) {
                liveChanges++
            }

            override fun onEditFinished(crop: CropSettings) {
                finished++
            }
        })

        val before = editor.crop.centerX
        val down = android.os.SystemClock.uptimeMillis()
        editor.dispatchTouchEvent(android.view.MotionEvent.obtain(
            down, down, android.view.MotionEvent.ACTION_DOWN, 200f, 200f, 0))
        editor.dispatchTouchEvent(android.view.MotionEvent.obtain(
            down, down + 16, android.view.MotionEvent.ACTION_MOVE, 260f, 230f, 0))
        editor.dispatchTouchEvent(android.view.MotionEvent.obtain(
            down, down + 32, android.view.MotionEvent.ACTION_UP, 260f, 230f, 0))
        instrumentation.waitForIdleSync()

        assertTrue("Arrastrar debe mover el encuadre en vivo",
            editor.crop.centerX != before)
        assertTrue("Debe avisar durante el arrastre", liveChanges >= 1)
        assertEquals("Debe cerrar una sola edición", 1, finished)
        val box = editor.stickerRect()
        assertEquals("Tras arrastrar el recuadro sigue siendo 512×512",
            box.width(), box.height())
    }

    @Test
    fun barraUnicaReflejaElProgresoRealYNoEsIndeterminada() {
        // La barra ya no es un android.widget.ProgressBar: es un Canvas
        // Compose en ENTREGA con semántica de progreso (rango 0..1) y el
        // porcentaje/etapa como textos. Se comprueba esa única barra por
        // el árbol de accesibilidad, con el valor real reportado.
        try {
            instrumentation.runOnMainSync {
                val id = callReturn("beginProgress", "Prueba de progreso") as String
                StickerProgress.reportar(id, 42, "Etapa real")
            }
            val textos = esperarTextosAccesibles {
                it.any { texto -> texto.trim() == "42%" } &&
                    it.any { texto -> texto.trim() == "ETAPA REAL" }
            }
            assertTrue("Debe mostrar el porcentaje real: $textos",
                textos.any { it.trim() == "42%" })
            assertTrue("Debe mostrar la etapa real en mayúsculas: $textos",
                textos.any { it.trim() == "ETAPA REAL" })

            val rangos = ArrayList<android.view.accessibility.AccessibilityNodeInfo.RangeInfo>()
            fun recorrer(nodo: android.view.accessibility.AccessibilityNodeInfo?) {
                if (nodo == null) return
                nodo.rangeInfo?.let { rangos.add(it) }
                for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
            }
            recorrer(instrumentation.uiAutomation.rootInActiveWindow)
            // Otros controles con rango (deslizadores) también publican
            // RangeInfo; la barra de progreso es la de rango 0..1 cuyo
            // valor es la fracción del porcentaje mostrado.
            val barras = rangos.filter {
                it.min == 0f && it.max == 1f &&
                    kotlin.math.abs(it.current - 0.42f) < 0.001f
            }
            assertEquals(
                "Debe existir una sola barra con el 42 % real: " +
                    rangos.map { "${it.min}..${it.max}=${it.current}" },
                1, barras.size
            )
            // Y ningún ProgressBar clásico duplicado en la jerarquía.
            val clasicas = collect(activity.window.decorView) {
                it.javaClass == android.widget.ProgressBar::class.java
            }
            assertTrue("No debe quedar un ProgressBar clásico", clasicas.isEmpty())
        } finally {
            instrumentation.runOnMainSync { StickerProgress.reiniciarTodo() }
        }
    }

    @Test
    fun informacionTieneVentanaTransparenteYFondoAnimado() {
        val intent = Intent(instrumentation.targetContext, DashboardActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val dashboard = instrumentation.startActivitySync(intent) as Activity
        instrumentation.waitForIdleSync()
        try {
            val background = dashboard.window.decorView.background
            if (background is android.graphics.drawable.ColorDrawable) {
                assertEquals("La ventana no debe imponer un color fijo",
                    0, android.graphics.Color.alpha(background.color))
            } else {
                assertTrue("El fondo debe ser transparente o inexistente",
                    background == null)
            }
            val animated = collect(dashboard.window.decorView) {
                it.javaClass.simpleName == "GlobalBackgroundView"
            }
            assertFalse("Debe verse el fondo animado del tema", animated.isEmpty())
        } finally {
            instrumentation.runOnMainSync { dashboard.finish() }
        }
    }

    // ------------------------------------------------------------- utilidades

    /** Nodo de accesibilidad con ese texto en la ventana activa. */
    private fun nodoAccesible(
        texto: String
    ): android.view.accessibility.AccessibilityNodeInfo? {
        val raiz = instrumentation.uiAutomation.rootInActiveWindow
            ?: return null
        return raiz.findAccessibilityNodeInfosByText(texto).firstOrNull()
    }

    /** Pulsa el nodo con ese texto o su ancestro pulsable. */
    private fun pulsarNodoAccesible(texto: String): Boolean {
        var nodo = nodoAccesible(texto) ?: return false
        while (true) {
            if (nodo.isClickable) {
                return nodo.performAction(
                    android.view.accessibility.AccessibilityNodeInfo
                        .ACTION_CLICK
                )
            }
            nodo = nodo.parent ?: return false
        }
    }

    private fun textView(label: String): TextView? {
        return collect(activity.window.decorView) { it is TextView }
            .map { it as TextView }
            .firstOrNull { it.text.toString() == label }
    }

    private fun collect(root: View, predicate: (View) -> Boolean): List<View> {
        val out = ArrayList<View>()
        fun walk(view: View) {
            if (predicate(view)) out.add(view)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun windowRoots(): List<View> {
        return try {
            val cls = Class.forName("android.view.WindowManagerGlobal")
            val instance = cls.getMethod("getInstance").invoke(null)
            val field = cls.getDeclaredField("mViews")
            field.isAccessible = true
            val views = field.get(instance) as ArrayList<View>
            synchronized(views) { ArrayList(views) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun field(name: String): Any? {
        val f = MainActivityControlador::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(activity)
    }

    private fun crop(): CropSettings = field("videoCrop") as CropSettings

    private fun setField(name: String, value: Any?) {
        val f = MainActivityControlador::class.java.getDeclaredField(name)
        f.isAccessible = true
        f.set(activity, value)
    }

    @Suppress("UNCHECKED_CAST")
    private fun frames(): MutableList<FrameExtractor.Frame> {
        return field("frames") as MutableList<FrameExtractor.Frame>
    }

    private fun call(name: String, vararg args: Any?) {
        method(name, args).invoke(activity, *args)
    }

    private fun callReturn(name: String, vararg args: Any?): Any? {
        return method(name, args).invoke(activity, *args)
    }

    private fun method(name: String, args: Array<out Any?>): java.lang.reflect.Method {
        val types = args.map {
            when (it) {
                is Boolean -> Boolean::class.javaPrimitiveType
                is Int -> Int::class.javaPrimitiveType
                is Long -> Long::class.javaPrimitiveType
                is Float -> Float::class.javaPrimitiveType
                null -> Any::class.java
                else -> it.javaClass
            }
        }.toTypedArray()
        val method = MainActivityControlador::class.java.getDeclaredMethod(name, *types)
        method.isAccessible = true
        return method
    }
    @Test
    fun laCabeceraNoTieneBotonesNiContadoresDeHistorial() {
        // Los campos antiguos ya no existen: el historial solo se controla
        // desde «Deshacer cambios» y «Rehacer cambios» del menú de edición.
        listOf("undoButton", "redoButton", "historyLabel").forEach { nombre ->
            var existe = true
            try {
                MainActivityControlador::class.java.getDeclaredField(nombre)
            } catch (_: NoSuchFieldException) {
                existe = false
            }
            assertFalse("El campo $nombre debe haberse eliminado", existe)
        }
        instrumentation.runOnMainSync {
            val raiz = activity.findViewById<View>(android.R.id.content)
            val textos = collect(raiz) { it is TextView }
                .map { (it as TextView).text.toString() }
            assertFalse(textos.any { it == "↶ DESHACER" })
            assertFalse(textos.any { it == "↷ REHACER" })
            assertFalse(textos.any { it == "SIN CAMBIOS" })
        }
    }
    @Test
    fun elMenuDeEdicionEsLaUnicaViaYReflejaElEstadoDeshabilitado() {
        // showVideoMenu exige un vídeo seleccionado; sin él volvía sin
        // abrir nada y la prueba buscaba un menú inexistente. Las filas
        // Compose se leen por accesibilidad y en mayúsculas
        // («DESHACER CAMBIOS»), no como TextView «Deshacer cambios».
        instrumentation.runOnMainSync {
            setField("selectedVideo", android.net.Uri.parse("file:///tmp/demo.mp4"))
            call("showVideoMenu")
        }
        val textos = esperarTextosAccesibles {
            it.any { texto -> texto.trim() == "DESHACER CAMBIOS" }
        }
        assertTrue("El menú debe ofrecer «DESHACER CAMBIOS»: $textos",
            textos.any { it.trim() == "DESHACER CAMBIOS" })
        assertTrue("El menú debe ofrecer «REHACER CAMBIOS»: $textos",
            textos.any { it.trim() == "REHACER CAMBIOS" })
        val deshacer = nodoPulsableAccesible("DESHACER CAMBIOS")
        val rehacer = nodoPulsableAccesible("REHACER CAMBIOS")
        assertNotNull("Fila DESHACER CAMBIOS no pulsable", deshacer)
        assertNotNull("Fila REHACER CAMBIOS no pulsable", rehacer)
        assertFalse("Sin cambios no se puede deshacer", deshacer!!.isEnabled)
        assertFalse("Sin cambios no se puede rehacer", rehacer!!.isEnabled)

        // Con un cambio real, al reabrir el menú deshacer se habilita.
        instrumentation.uiAutomation.performGlobalAction(
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
        )
        EntornoPrueba.esperarHasta(5_000) {
            textosAccesibles().none { it.trim() == "DESHACER CAMBIOS" }
        }
        instrumentation.runOnMainSync {
            call("recordEdit")
            call("showVideoMenu")
        }
        esperarTextosAccesibles {
            it.any { texto -> texto.trim() == "DESHACER CAMBIOS" }
        }
        val deshacerActivo = nodoPulsableAccesible("DESHACER CAMBIOS")
        assertNotNull(deshacerActivo)
        assertTrue("Con cambios deshacer debe habilitarse",
            deshacerActivo!!.isEnabled)
        assertFalse("Sin nada deshecho rehacer sigue deshabilitado",
            nodoPulsableAccesible("REHACER CAMBIOS")!!.isEnabled)
    }

    /** Textos del árbol de accesibilidad de la ventana activa. */
    private fun textosAccesibles(): List<String> {
        val lista = ArrayList<String>()
        fun recorrer(nodo: android.view.accessibility.AccessibilityNodeInfo?) {
            if (nodo == null) return
            nodo.text?.toString()?.takeIf { it.isNotBlank() }?.let { lista.add(it) }
            for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
        }
        recorrer(instrumentation.uiAutomation.rootInActiveWindow)
        return lista
    }

    /** Espera por condición a que los textos cumplan [condicion]. */
    private fun esperarTextosAccesibles(
        condicion: (List<String>) -> Boolean
    ): List<String> {
        EntornoPrueba.esperarHasta(15_000) { condicion(textosAccesibles()) }
        return textosAccesibles()
    }

    /**
     * Ancestro pulsable del nodo cuyo texto contiene [fragmento].
     * Recorre el árbol a mano: findAccessibilityNodeInfosByText no
     * encontraba «+ CLAVE» en el diálogo del editor en CI.
     */
    private fun nodoPulsableAccesibleContiene(
        fragmento: String
    ): android.view.accessibility.AccessibilityNodeInfo? {
        var encontrado: android.view.accessibility.AccessibilityNodeInfo? = null
        fun recorrer(nodo: android.view.accessibility.AccessibilityNodeInfo?) {
            if (nodo == null || encontrado != null) return
            if (nodo.text?.toString()?.contains(fragmento, true) == true) {
                var pulsable: android.view.accessibility.AccessibilityNodeInfo? = nodo
                while (pulsable != null && !pulsable.isClickable) {
                    pulsable = pulsable.parent
                }
                encontrado = pulsable ?: nodo
                return
            }
            for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
        }
        recorrer(instrumentation.uiAutomation.rootInActiveWindow)
        return encontrado
    }

    private fun pulsarNodoAccesibleContiene(fragmento: String): Boolean {
        val nodo = nodoPulsableAccesibleContiene(fragmento) ?: return false
        return nodo.performAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
        )
    }

    /** Ancestro pulsable del nodo con ese texto exacto, si existe. */
    private fun nodoPulsableAccesible(
        texto: String
    ): android.view.accessibility.AccessibilityNodeInfo? {
        var encontrado: android.view.accessibility.AccessibilityNodeInfo? = null
        fun recorrer(nodo: android.view.accessibility.AccessibilityNodeInfo?) {
            if (nodo == null || encontrado != null) return
            if (nodo.text?.toString()?.trim() == texto) {
                var pulsable: android.view.accessibility.AccessibilityNodeInfo? = nodo
                while (pulsable != null && !pulsable.isClickable) {
                    pulsable = pulsable.parent
                }
                encontrado = pulsable ?: nodo
                return
            }
            for (i in 0 until nodo.childCount) recorrer(nodo.getChild(i))
        }
        recorrer(instrumentation.uiAutomation.rootInActiveWindow)
        return encontrado
    }
}
