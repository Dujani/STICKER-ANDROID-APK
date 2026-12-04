package com.dujani.soundsticker

import android.app.job.JobScheduler
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Comprueba que la recuperación tras un reinicio no dependa de un broadcast
 * que el ROM pueda filtrar: queda un trabajo persistente sin latencia (para
 * que no lo aplace el control de flexibilidad) y el vigilante periódico.
 */
@RunWith(AndroidJUnit4::class)
class ArranqueJobTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun restaurarVigilante() {
        ArranqueJob.cancelar(context)
        ArranqueJob.programar(context)
    }

    @Test
    fun elArranqueQuedaProgramadoConLatenciaCortaYPersistente() {
        ArranqueJob.cancelar(context)
        ArranqueJob.programarInmediato(context)

        val gestor = context.getSystemService(JobScheduler::class.java)
        assertNotNull("Falta el JobScheduler", gestor)
        val pendientes = gestor!!.allPendingJobs

        val inmediato = pendientes.firstOrNull { it.id == ArranqueJob.ID_INMEDIATO }
        assertNotNull("Falta el trabajo inmediato de arranque", inmediato)
        assertTrue(
            "El trabajo inmediato debe sobrevivir al reinicio",
            inmediato!!.isPersisted
        )
        assertTrue(
            "La latencia corta evita consumirlo durante el apagado",
            inmediato.minLatencyMillis in 1L..120_000L
        )
        assertNull(
            "Ya no se usa un trabajo expedito que se consume al apagar",
            pendientes.firstOrNull { it.id == 4212 }
        )
    }

    @Test
    fun elLatidoMantieneUnTrabajoPendiente() {
        ArranqueJob.cancelar(context)
        ArranqueJob.programarInmediato(context, ArranqueJob.LATENCIA_CORAZON_MS)

        val gestor = context.getSystemService(JobScheduler::class.java)
        assertNotNull("Falta el JobScheduler", gestor)
        val latido = gestor!!.allPendingJobs
            .firstOrNull { it.id == ArranqueJob.ID_INMEDIATO }
        assertNotNull("El latido debe dejar un trabajo pendiente", latido)
        assertTrue("El latido debe sobrevivir al reinicio", latido!!.isPersisted)
        assertTrue(
            "El latido espera 5 minutos antes de volver a ejecutarse",
            latido.minLatencyMillis >= ArranqueJob.LATENCIA_CORAZON_MS - 1_000L
        )
    }

    @Test
    fun laHuellaDelArranqueSePuedeLeer() {
        assertTrue(
            "Debe existir una huella del arranque o un respaldo por reloj",
            ArranqueJob.bootId().isNotEmpty() || ArranqueJob.bootWall() > 0L
        )
    }
}
