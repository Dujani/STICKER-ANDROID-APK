package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2.65.146: icono de escritorio adaptativo sin fondo (transparente),
 * átomo completo más pequeño dentro de la zona segura, sin recorte
 * en ninguna máscara del lanzador.
 */
class Ajustes265146Test {

    private fun recurso(ruta: String): File = listOf(
        File("src/main/res/$ruta"), File("app/src/main/res/$ruta")
    ).first { it.isFile }

    @Test
    fun iconoAdaptativoSinFondoTransparente() {
        for (nombre in listOf(
            "mipmap-anydpi/ic_launcher.xml",
            "mipmap-anydpi/ic_launcher_round.xml"
        )) {
            val xml = recurso(nombre).readText()
            assertTrue(xml.contains("@android:color/transparent"))
            assertTrue(xml.contains("@drawable/ic_launcher_foreground"))
            assertFalse(xml.contains("ic_launcher_background"))
        }
        assertFalse(
            File("src/main/res/drawable-nodpi/ic_launcher_background.png")
                .isFile ||
                File(
                    "app/src/main/res/drawable-nodpi/" +
                        "ic_launcher_background.png"
                ).isFile
        )
        assertTrue(
            recurso("drawable-nodpi/ic_launcher_foreground.png").length() > 0
        )
    }
}
