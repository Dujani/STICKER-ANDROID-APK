package com.dujani.soundsticker

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Adaptación a Android 17 (API 37) de la 2.65.112, comprobable en
 * emulador: arranque, permiso de red local solo donde existe y
 * giro sin recrear la actividad. Lo que exige un Android 17 físico
 * (CT/ECH con endpoints reales, dlopen de Node) no se simula aquí.
 */
@RunWith(AndroidJUnit4::class)
class Android17AdaptacionTest {

    @Test
    fun redLocalSoloAplicaDesdeSdk37() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (Build.VERSION.SDK_INT < 37) {
            assertTrue(
                "En SDK < 37 la red local no debe marcarse pendiente",
                PermisosApp.redLocal(context)
            )
        } else {
            val concedido = context.checkSelfPermission(
                Manifest.permission.ACCESS_LOCAL_NETWORK
            ) == PackageManager.PERMISSION_GRANTED
            assertEquals(
                "En SDK >= 37 redLocal refleja el permiso real",
                concedido,
                PermisosApp.redLocal(context)
            )
        }
    }

    @Test
    fun mainActivityArrancaYGiraSinRecrearse() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var instancia: MainActivity? = null
            scenario.onActivity { activity ->
                instancia = activity
                assertFalse(activity.isFinishing)
            }
            scenario.onActivity { activity ->
                activity.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertTrue(
                    "Girar no debe recrear la actividad (configChanges)",
                    activity === instancia
                )
                assertFalse(activity.isDestroyed)
                activity.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    @Test
    fun vistaPreviaSePausaAlDesacoplarse() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        var reproductor: NativeVideoPlayer? = null
        instrumentation.runOnMainSync {
            reproductor = NativeVideoPlayer(context)
            // Sin medio preparado no debe sonar nada ni fallar al
            // desacoplar: onDetachedFromWindow pausa el reproductor.
            val metodo = NativeVideoPlayer::class.java
                .getDeclaredMethod("onDetachedFromWindow")
            metodo.isAccessible = true
            metodo.invoke(reproductor)
        }
        instrumentation.runOnMainSync {
            assertFalse(reproductor!!.isPlaying)
            reproductor!!.release()
        }
    }
}
