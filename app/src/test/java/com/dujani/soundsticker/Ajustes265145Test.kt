package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2.65.145: fuera el átomo 3D del icono; vuelve el átomo animado
 * original (2.65.121) en principal y demás interfaces, con enlace
 * al área de Información al presionarlo. Motor 3D fuera de la APK.
 */
class Ajustes265145Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    @Test
    fun iconoOriginalConEnlaceAInformacion() {
        val lab = fuente("LabUi.kt")
        assertFalse(lab.contains("Atomo3D("))
        assertTrue(lab.contains("icono_atomo"))
        assertTrue(lab.contains("DashboardActivity"))
        assertTrue(lab.contains("contentDescription = \"Información\""))
        // Cabina usa el mismo icono original, sin 3D.
        val cabina = fuente("CabinaEspacial.kt")
        assertFalse(cabina.contains("Atomo3D("))
        assertTrue(cabina.contains("IconoLaboratorioAnimado("))
        // La principal mantiene su enlace a Información.
        assertTrue(fuente("MainSectionsUi.kt").contains("alInformacion"))
    }

    @Test
    fun motor3dFueraDeLaApk() {
        val gradle = listOf(
            File("build.gradle.kts"), File("app/build.gradle.kts")
        ).first { it.isFile }.readText()
        assertFalse(gradle.contains("sceneview"))
        assertFalse(
            File("src/main/java/com/dujani/soundsticker/Atomo3D.kt")
                .isFile ||
                File(
                    "app/src/main/java/com/dujani/soundsticker/" +
                        "Atomo3D.kt"
                ).isFile
        )
    }
}
