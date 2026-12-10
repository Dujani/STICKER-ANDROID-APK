package com.dujani.soundsticker

import android.graphics.Bitmap
import android.graphics.Rect
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Equivalencia funcional de CropSettings tras la migración a Kotlin. */
@RunWith(AndroidJUnit4::class)
class CropSettingsTest {

    @Test
    fun centroPorDefectoYValoresNormales() {
        val crop = CropSettings.center()
        assertEquals(0.5f, crop.centerX, 0.0001f)
        assertEquals(0.5f, crop.centerY, 0.0001f)
        assertEquals(1f, crop.zoom, 0.0001f)
        assertTrue(crop.isDefault())
    }

    @Test
    fun constructorLimitaZoomYCentro() {
        val low = CropSettings(-1f, 2f, 0.4f)
        assertEquals(0f, low.centerX, 0.0001f)
        assertEquals(1f, low.centerY, 0.0001f)
        assertEquals(1f, low.zoom, 0.0001f)

        val high = CropSettings(0.5f, 0.5f, 8f)
        assertEquals(3f, high.zoom, 0.0001f)

        val nan = CropSettings(Float.NaN, Float.NaN, 1f)
        assertEquals(0.5f, nan.centerX, 0.0001f)
        assertEquals(0.5f, nan.centerY, 0.0001f)
    }

    @Test
    fun recorteCuadradoCentradoSinSalirDeLaImagen() {
        val rect: Rect = CropSettings.center().sourceRect(1000, 500)
        assertEquals(500, rect.width())
        assertEquals(500, rect.height())
        assertEquals(250, rect.left)
        assertEquals(750, rect.right)
        assertEquals(0, rect.top)
        assertEquals(500, rect.bottom)

        val zoomed = CropSettings.center().apply { zoom = 2f }.sourceRect(1000, 500)
        assertEquals(250, zoomed.width())
        assertEquals(250, zoomed.height())
        assertEquals(375, zoomed.left)
        assertEquals(625, zoomed.right)
    }

    @Test
    fun recorteVerticalTambienEsCuadrado() {
        val rect = CropSettings.center().sourceRect(500, 1000)
        assertEquals(500, rect.width())
        assertEquals(500, rect.height())
        assertEquals(0, rect.left)
        assertEquals(500, rect.right)
        assertEquals(250, rect.top)
        assertEquals(750, rect.bottom)
    }

    @Test
    fun clampForMantieneElCuadradoDentroDelFotograma() {
        val crop = CropSettings(0.05f, 0.05f, 1f).clampFor(1000, 500)
        assertEquals(0.25f, crop.centerX, 0.0001f)
        assertEquals(0.5f, crop.centerY, 0.0001f)

        val other = CropSettings(0.95f, 0.95f, 2f).clampFor(1000, 500)
        assertTrue(other.centerX <= 0.875f + 0.0001f)
        assertTrue(other.centerY <= 0.875f + 0.0001f)
    }

    @Test
    fun copyEsIndependienteYCambiarDejaDeSerDefecto() {
        val original = CropSettings.center()
        val copy = original.copy()
        assertNotSame(original, copy)
        copy.centerX = 0.7f
        assertEquals(0.5f, original.centerX, 0.0001f)
        assertFalse(copy.isDefault())
    }

    @Test
    fun dimensionesInvalidasNoRompenElRecorte() {
        val crop = CropSettings.center()
        val rect = crop.sourceRect(0, 0)
        assertEquals(0, rect.width())
        assertEquals(0, rect.height())
        crop.clampFor(-10, 0)
        assertEquals(0.5f, crop.centerX, 0.0001f)
    }
    @Test
    fun arrastreEnPantallaCompletaSigueElDedoEnElMismoSentido() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = CropEditorView(instrumentation.targetContext)
            view.setBitmap(Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888))
            view.setFullFramePreview(true)
            view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(500, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(500, android.view.View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, 500, 500)
            view.setCrop(CropSettings(0.5f, 0.5f, 2f))

            val abajo = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 250f, 250f, 0)
            val derecha = MotionEvent.obtain(0, 16, MotionEvent.ACTION_MOVE, 300f, 300f, 0)
            view.onTouchEvent(abajo)
            view.onTouchEvent(derecha)
            val crop = view.getCrop()
            // Dedo a la derecha y abajo → el recuadro se mueve a la derecha y abajo.
            assertTrue("centroX debe aumentar, fue ${crop.centerX}", crop.centerX > 0.5f)
            assertTrue("centroY debe aumentar, fue ${crop.centerY}", crop.centerY > 0.5f)

            val vuelta = MotionEvent.obtain(0, 32, MotionEvent.ACTION_MOVE, 240f, 240f, 0)
            view.onTouchEvent(vuelta)
            val inverso = view.getCrop()
            assertTrue("centroX debe disminuir al arrastrar a la izquierda",
                inverso.centerX < crop.centerX)
            assertTrue("centroY debe disminuir al arrastrar arriba",
                inverso.centerY < crop.centerY)
            abajo.recycle(); derecha.recycle(); vuelta.recycle()
        }
    }

    @Test
    fun arrastreClasicoConservaElSentidoDeLaImagen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = CropEditorView(instrumentation.targetContext)
            view.setBitmap(Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888))
            view.setFullFramePreview(false)
            view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(500, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(500, android.view.View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, 500, 500)
            view.setCrop(CropSettings(0.5f, 0.5f, 2f))
            val abajo = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 250f, 250f, 0)
            val derecha = MotionEvent.obtain(0, 16, MotionEvent.ACTION_MOVE, 300f, 300f, 0)
            view.onTouchEvent(abajo)
            view.onTouchEvent(derecha)
            val crop = view.getCrop()
            // En el modo clásico se arrastra la imagen: el centro se desplaza al lado contrario.
            assertTrue(crop.centerX < 0.5f)
            assertTrue(crop.centerY < 0.5f)
            abajo.recycle(); derecha.recycle()
        }
    }
}
