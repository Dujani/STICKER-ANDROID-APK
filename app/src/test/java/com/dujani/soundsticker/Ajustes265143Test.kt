package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2.65.143: los 24 diseños futuristas se retiran de Temas y del
 * código; el motor 3D del átomo de cabecera se conserva y la
 * migración devuelve el tema original si un diseño estaba activo.
 */
class Ajustes265143Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    private fun existeFuente(nombre: String): Boolean =
        File("src/main/java/com/dujani/soundsticker/$nombre").isFile ||
            File("app/src/main/java/com/dujani/soundsticker/$nombre").isFile

    @Test
    fun disenosRetiradosDeTemasYComponentes() {
        assertFalse(existeFuente("DisenosFuturistas.kt"))
        val temas = fuente("ThemePresetActivity.kt")
        assertFalse(temas.contains("DISEÑOS FUTURISTAS"))
        assertFalse(temas.contains("VistaPreviaDiseno"))
        assertFalse(temas.contains("onDisenoFuturista"))
        for (nombre in listOf(
            "LabUi.kt", "MainSectionsUi.kt", "SendMenuUi.kt",
            "Appearance.kt", "InfiniteThemeLab.kt"
        )) {
            val s = fuente(nombre)
            assertFalse(nombre, s.contains("labRelieveFuturista"))
            assertFalse(nombre, s.contains("labSuperficieFuturista"))
            assertFalse(nombre, s.contains("disenoFuturistaActivo"))
        }
        // Temas originales intactos: combinación infinita y estilos.
        assertTrue(temas.contains("InfiniteThemeLab"))
        assertTrue(temas.contains("aplicarEstilo"))
    }

    @Test
    fun organizacionRetiradaYDisposicionOriginal() {
        val main = fuente("MainSectionsUi.kt")
        for (marca in listOf(
            "NavegacionRadialOrbital", "NavegacionBento", "NavegacionHud",
            "CarruselSecciones", "DockOrganizacion", "RailOrganizacion",
            "ContenidoPrincipal", "accesosOrganizacion"
        )) assertFalse(marca, main.contains(marca))
        // Disposición original completa, una sola vez cada sección.
        for (marca in listOf(
            "Cabecera(", "EntradasTemaModo(", "CREAR STICKERS",
            "ENTREGA", "FOTOGRAMAS", "PREPARAR PACKS",
            "ARCHIVOS Y HERRAMIENTAS", "TarjetaRegistro", "NotaFinal()"
        )) assertTrue(marca, main.contains(marca))
        // Aspecto COMPACTA en cabecera se conserva (141).
        assertTrue(main.contains("toolbarCompact"))
    }

    @Test
    fun motor3dConservadoConRespaldo2d() {
        val atomo = fuente("Atomo3D.kt")
        assertTrue(atomo.contains("SceneView"))
        assertTrue(atomo.contains("Filament"))
        assertTrue(atomo.contains("SphereNode"))
        assertTrue(atomo.contains("TorusNode"))
        val lab = fuente("LabUi.kt")
        assertTrue(lab.contains("Atomo3D(palette, Modifier.size(64.dp))"))
        // Respaldo 2D animado de siempre detrás del 3D.
        assertTrue(lab.contains("icono_atomo"))
        assertTrue(lab.contains("animacionesIcono"))
    }

    @Test
    fun migracionDevuelveTemaOriginalYLimpiaPreferencia() {
        val app = fuente("SoundStickerApplication.kt")
        assertTrue(app.contains("LimpiezaDisenosRetirados.ejecutar(this)"))
        val limpieza = fuente("LimpiezaDisenosRetirados.kt")
        assertTrue(limpieza.contains("\"diseno_futurista_activo\""))
        assertTrue(limpieza.contains("id in 1..24"))
        assertTrue(limpieza.contains("ThemeManager.resetCustom(context)"))
        assertTrue(limpieza.contains("BackgroundCatalog.PREDETERMINADO"))
        assertTrue(limpieza.contains("ThemeManager.STYLE_M3"))
        assertTrue(limpieza.contains("remove(PREF)"))
        // Semillas de diseño purgadas del historial/favoritos.
        assertTrue(limpieza.contains("-61024L..-61001L"))
        // Aspecto (barra inferior) y tamaño de controles se conservan.
        assertTrue(limpieza.contains("visualesActivos.bottomStyle"))
        assertTrue(limpieza.contains("visualesActivos.controlSizePercent"))
        // Sin preferencia no se toca ningún tema elegido.
        assertTrue(limpieza.contains("if (!prefs.contains(PREF)) return false"))
    }

    @Test
    fun manifiestoSinDisenosNiAgslConMotor3d() {
        val rutas = listOf(
            File("src/main/assets/omega300-manifest.json"),
            File("app/src/main/assets/omega300-manifest.json")
        )
        val manifiesto = rutas.first { it.isFile }.readText()
        assertTrue(manifiesto.contains("SceneView 4.81.0"))
        assertTrue(manifiesto.contains("Filament 1.77.3"))
        assertFalse(manifiesto.contains("OMEGA_AGSL"))
        assertFalse(manifiesto.contains("\"disenos\""))
        assertFalse(manifiesto.contains("Haze"))
    }
}
