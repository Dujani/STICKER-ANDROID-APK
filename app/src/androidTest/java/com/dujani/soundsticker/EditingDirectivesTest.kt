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
        instrumentation.runOnMainSync {
            val frames = frames()
            frames.clear()
            frames.add(FrameExtractor.Frame(1_000L,
                    Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)))
            call("populateFrames")
            val row = field("framesRow") as ViewGroup
            val first = row.getChildAt(0) as View
            first.performLongClick()
        }
        instrumentation.waitForIdleSync()
        val labels = windowRoots().flatMap { root ->
            collect(root) { it is TextView }
                .map { (it as TextView).text.toString() }
        }
        assertEquals("«Centrar imagen» debe aparecer una sola vez",
            1, labels.count { it == "Centrar imagen" })
        assertTrue(labels.any { it.contains("Elegir imagen") })
        assertTrue(labels.any { it.contains("Eliminar imagen") })
    }

    @Test
    fun editor512GuardaClavesYLasPuedeDeshacer() {
        instrumentation.runOnMainSync {
            setField("selectedVideo", android.net.Uri.parse("file:///tmp/demo.mp4"))
            setField("sourceDurationMs", 10_000L)
            val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            val method = MainActivity::class.java.getDeclaredMethod(
                "showCropEditorDialog", Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType,
                Bitmap::class.java, CropSettings::class.java)
            method.isAccessible = true
            method.invoke(activity, true, -1, 1_000L, bitmap, CropSettings.center())
        }
        instrumentation.waitForIdleSync()

        val roots = windowRoots()
        val labels = roots.flatMap { root ->
            collect(root) { it is TextView }.map { (it as TextView).text.toString() }
        }
        assertTrue("El editor debe identificarse como 512×512",
            labels.any { it.contains("CENTRAR VÍDEO · 512×512") })

        val editors = roots.flatMap { root -> collect(root) { it is CropEditorView } }
            .map { it as CropEditorView }
        assertFalse("El editor debe mostrar el fotograma completo", editors.isEmpty())
        val editor = editors.last()
        val box = editor.stickerRect()
        assertTrue("El recuadro de referencia debe medir algo", box.width() > 0)
        assertEquals("El recuadro de referencia debe ser 512×512",
            box.width(), box.height())

        val addKey = roots.flatMap { root -> collect(root) { it is Button } }
            .map { it as Button }
            .firstOrNull { it.text.toString() == "+ CLAVE" }
        assertNotNull("El editor de vídeo debe ofrecer claves", addKey)
        instrumentation.runOnMainSync { addKey!!.performClick() }
        instrumentation.waitForIdleSync()
        assertEquals("Añadir clave debe registrarla en el vídeo",
            1, (field("videoTrack") as MotionTrack).size())

        instrumentation.runOnMainSync { call("undoEdit") }
        instrumentation.waitForIdleSync()
        assertTrue("Deshacer debe eliminar la clave añadida",
            (field("videoTrack") as MotionTrack).isEmpty)

        assertFalse("Tras deshacer la clave la pila vuelve a estar vacía",
            (field("editHistory") as EditHistory).canUndo())
    }

    @Test
    fun cadaOpcionDeEnvioTieneContornoPropioYTipografiaUnica() {
        val original = ThemeManager.optionStyle(activity, "send")
        ThemeManager.setOptionMode(activity, "send", ThemeManager.OPTION_TRANSPARENT)
        ThemeManager.setOptionOutline(activity, "send", false)
        try {
            val controller = PackSendController(activity)
            val method = PackSendController::class.java.getDeclaredMethod(
                "option", String::class.java, Int::class.javaPrimitiveType, Runnable::class.java)
            method.isAccessible = true
            val button = method.invoke(controller, "OPCIÓN DE PRUEBA",
                android.graphics.Color.RED, Runnable { }) as Button
            val ripple = button.background
            assertTrue("La opción debe tener estado pulsado",
                ripple is android.graphics.drawable.RippleDrawable)
            val content = (ripple as android.graphics.drawable.RippleDrawable).getDrawable(0)
            assertTrue("Debe haber estados normal/seleccionado/deshabilitado",
                content is android.graphics.drawable.StateListDrawable)
            val states = content as android.graphics.drawable.StateListDrawable
            assertEquals("Debe haber estados normal, pulsado, seleccionado y deshabilitado",
                4, states.stateCount)
            val normal = states.getStateDrawable(states.stateCount - 1)
            assertTrue("El contorno normal debe existir",
                normal is android.graphics.drawable.GradientDrawable)
            val shape = normal as android.graphics.drawable.GradientDrawable
            assertTrue("El contorno debe ser redondeado", shape.cornerRadius > 0f)

            // Se dibuja el estado normal: con fondo transparente el centro debe
            // quedar sin pintar y el borde debe tener píxeles visibles.
            val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
            shape.setBounds(0, 0, 120, 80)
            shape.draw(android.graphics.Canvas(bitmap))
            assertEquals("El fondo transparente no debe pintarse",
                0, android.graphics.Color.alpha(bitmap.getPixel(60, 40)))
            var borderVisible = false
            for (x in 0 until 120) {
                if (android.graphics.Color.alpha(bitmap.getPixel(x, 1)) > 0) {
                    borderVisible = true
                    break
                }
            }
            assertTrue("El contorno debe ser visible en modo transparente", borderVisible)

            val expected = UiText.FUNCTION_SP * activity.resources.displayMetrics.scaledDensity
            assertEquals("Todas las opciones comparten tamaño funcional",
                expected, button.textSize, 0.5f)
        } finally {
            ThemeManager.setOptionMode(activity, "send", original.mode)
            ThemeManager.setOptionOutline(activity, "send", original.outline)
        }
    }

    @Test
    fun editor512DibujaUnCuadroDeReferenciaCuadrado() {
        val editor = CropEditorView(instrumentation.targetContext)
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
        val editor = CropEditorView(instrumentation.targetContext)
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
        val bars = collect(activity.window.decorView) {
            it.javaClass == android.widget.ProgressBar::class.java
        }.map { it as android.widget.ProgressBar }
        assertEquals("Debe existir una sola barra de progreso", 1, bars.size)
        val bar = bars[0]
        assertFalse("La barra no puede ser indeterminada", bar.isIndeterminate)
        assertEquals("La barra debe medir 0–100", 100, bar.max)
        try {
            instrumentation.runOnMainSync {
                val id = callReturn("beginProgress", "Prueba de progreso") as String
                StickerProgress.reportar(id, 42, "Etapa real")
            }
            instrumentation.waitForIdleSync()
            assertEquals("La barra debe mostrar el valor real", 42, bar.progress)
            assertEquals("El porcentaje numérico debe coincidir",
                "42%", textView("42%")?.text.toString())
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
        val f = MainActivity::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(activity)
    }

    private fun crop(): CropSettings = field("videoCrop") as CropSettings

    private fun setField(name: String, value: Any?) {
        val f = MainActivity::class.java.getDeclaredField(name)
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
        val method = MainActivity::class.java.getDeclaredMethod(name, *types)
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
                MainActivity::class.java.getDeclaredField(nombre)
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
        // Sin cambios, ambas opciones existen y están deshabilitadas.
        instrumentation.runOnMainSync { call("showVideoMenu") }
        instrumentation.waitForIdleSync()
        val deshacer = filaDe("Deshacer cambios")
        val rehacer = filaDe("Rehacer cambios")
        assertNotNull("El menú debe ofrecer «Deshacer cambios»", deshacer)
        assertNotNull("El menú debe ofrecer «Rehacer cambios»", rehacer)
        assertFalse("Sin cambios no se puede deshacer", deshacer!!.isEnabled)
        assertFalse("Sin cambios no se puede rehacer", rehacer!!.isEnabled)
        assertTrue("La opción deshabilitada se atenúa", deshacer.alpha < 0.6f)
    }

    private fun filaDe(texto: String): View? {
        for (root in windowRoots()) {
            for (vista in collect(root) { it is TextView }) {
                if ((vista as TextView).text.toString() != texto) continue
                var actual: android.view.ViewParent? = vista.parent
                while (actual is View) {
                    if (actual.isClickable) return actual
                    actual = actual.parent
                }
            }
        }
        return null
    }
}
