package com.dujani.soundsticker

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

/** Arranque básico: detecta excepciones de construcción de la interfaz. */
@RunWith(AndroidJUnit4::class)
class UiSmokeTest {

    @Test
    fun mainActivityArranca() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                check(!activity.isFinishing) { "La actividad terminó al arrancar" }
            }
        }
    }
}
