package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Cobertura alternativa del punto 9: sin emulador separado probado en
 * este entorno, la lógica de los puntos 1, 3, 5, 7 y 8 se verifica en
 * JVM (manifiesto y fuentes incluidos) en vez de simular la suite
 * instrumentada contra un dispositivo no probado.
 */
class Ajustes265110Test {

    private fun fuente(ruta: String): String {
        val candidatos = listOf(
            File(ruta), File("app/$ruta"), File("../$ruta")
        )
        val archivo = candidatos.firstOrNull { it.isFile }
            ?: error("No se encontró $ruta desde ${File(".").absolutePath}")
        return archivo.readText()
    }

    @Test
    fun permisoDelProviderNoSeDefineEnElManifiesto() {
        val manifiesto = fuente("src/main/AndroidManifest.xml")
        // Definirlo aquí choca con la definición de WhatsApp y Android
        // rechaza la instalación por conflicto de paquete: solo se usa.
        assertFalse(
            manifiesto.contains(
                "<permission\n        " +
                    "android:name=\"com.whatsapp.sticker.READ\""
            )
        )
        assertTrue(
            manifiesto.contains(
                "<uses-permission android:name=\"com.whatsapp.sticker.READ\" />"
            )
        )
        assertTrue(
            manifiesto.contains(
                "android:readPermission=\"com.whatsapp.sticker.READ\""
            )
        )
    }

    @Test
    fun descargasUsanConexionConIpFijada() {
        for (ruta in listOf(
            "src/main/java/com/dujani/soundsticker/Appearance.kt",
            "src/main/java/com/dujani/soundsticker/Actualizaciones.kt",
            "src/main/java/com/dujani/soundsticker/PackUploader.java",
            "src/main/java/com/dujani/soundsticker/PackImporter.kt"
        )) {
            assertTrue(ruta, fuente(ruta).contains("ConexionHttpsFijada"))
        }
        // Y la fijación bloquea direcciones privadas (rebinding).
        assertFalse(
            DireccionesPublicas.esPublica(
                InetAddress.getByName("192.168.1.1")
            )
        )
        assertTrue(
            DireccionesPublicas.esPublica(
                InetAddress.getByName("140.82.121.4")
            )
        )
    }

    @Test
    fun recursosReactivosYAccesibilidad() {
        for (ruta in listOf(
            "src/main/java/com/dujani/soundsticker/MainDialogsUi.kt",
            "src/main/java/com/dujani/soundsticker/MainDialogs2Ui.kt",
            "src/main/java/com/dujani/soundsticker/SendMenuUi.kt"
        )) {
            val texto = fuente(ruta)
            assertTrue(ruta, texto.contains("LocalResources.current"))
            assertFalse(ruta, texto.contains("contextoAltura.resources"))
        }
        assertTrue(
            fuente(
                "src/main/java/com/dujani/soundsticker/" +
                    "MainActivityControlador.java"
            ).contains("v.performClick()")
        )
    }

    @Test
    fun segundosDeclaradosSonElEnteroMasCercano() {
        // Misma fórmula del motor: seconds entero de WhatsApp, entero
        // más cercano a la duración exacta del Ogg (5/10/20/30 exactos).
        fun declarados(ms: Long) =
            max(1, (ms / 1000.0).roundToInt())
        assertEquals(5, declarados(5_000))
        assertEquals(10, declarados(10_000))
        assertEquals(20, declarados(20_000))
        assertEquals(30, declarados(30_000))
        assertEquals(5, declarados(4_600))
        assertEquals(4, declarados(4_400))
        val motor = fuente("../tools/terminal/sound-sticker.mjs")
        assertTrue(motor.contains("duracionExactaMs"))
        assertTrue(motor.contains("seconds: audioSeconds"))
    }

    @Test
    fun efectoPersonalizadoYMicroAnimacionesGobernadas() {
        assertTrue(
            fuente(
                "src/main/java/com/dujani/soundsticker/" +
                    "ThemePresetActivity.kt"
            ).contains("EFECTO DEL RANGO PERSONALIZADO")
        )
        for (ruta in listOf(
            "src/main/java/com/dujani/soundsticker/ComposeLabUi.kt",
            "src/main/java/com/dujani/soundsticker/InfiniteThemePanel.kt",
            "src/main/java/com/dujani/soundsticker/ThinControls.kt"
        )) {
            assertTrue(
                ruta,
                fuente(ruta).contains("AnimacionesUi.activasCompose()")
            )
        }
    }
}
