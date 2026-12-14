package com.dujani.soundsticker

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Comprueba que aplicar un tema se hace en vivo: la misma instancia de
 * MainActivity sigue viva, sin recreate() y sin cerrar la aplicación.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityThemeTest {

    @Test
    fun aplicarTemaNoCierraNiRecreaLaActividad() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(
            instrumentation.targetContext,
            MainActivity::class.java
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity =
            instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()

        val original = ThemeManager.getCornerPercent(activity)
        val target = if (original == 45) 60 else 45
        instrumentation.runOnMainSync {
            val method = MainActivityControlador::class.java
                .getDeclaredMethod("onNewIntent", Intent::class.java)
            method.isAccessible = true
            method.invoke(activity, Intent().putExtra("set_corner", target))
        }
        instrumentation.waitForIdleSync()

        assertEquals(
            "El tema debe aplicarse al instante",
            target,
            ThemeManager.getCornerPercent(activity)
        )
        assertFalse("La actividad no debe cerrarse", activity.isFinishing)
        assertFalse("La actividad no debe destruirse", activity.isDestroyed)
        assertTrue(
            "La interfaz debe seguir visible",
            activity.window.decorView.isAttachedToWindow
        )

        instrumentation.runOnMainSync {
            ThemeManager.setCornerPercent(activity, original)
            activity.finish()
        }
        instrumentation.waitForIdleSync()
    }
}
