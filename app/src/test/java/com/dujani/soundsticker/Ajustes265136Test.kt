package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class Ajustes265136Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    private fun luminancia(color: Int): Double {
        fun canal(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92
            else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * canal((color shr 16) and 0xFF) +
            0.7152 * canal((color shr 8) and 0xFF) +
            0.0722 * canal(color and 0xFF)
    }

    private fun contraste(a: Int, b: Int): Double {
        val la = luminancia(a)
        val lb = luminancia(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    @Test
    fun seisDisenosFuturistasCompletos() {
        val lista = DisenosFuturistas.lista
        assertEquals(24, lista.size)
        assertEquals(
            listOf(
                "CRISTAL ÁTOMO", "NEÓN TERMINAL", "HOLOGRAMA VIOLETA",
                "CARBONO DORADO", "CYBERPUNK MAGENTA / CIAN", "VIDRIO LÍQUIDO",
                "ÓRBITA SOLAR", "ABISMO BIOLUMINISCENTE", "CROMO LÍQUIDO",
                "PLASMA ROJO / NEGRO", "AURORA BOREAL", "MÁRMOL NEGRO / ORO",
                "HIELO ÁRTICO", "LAVA VOLCÁNICA", "ESMERALDA IMPERIAL", "GALAXIA PÚRPURA",
                "RADIAL", "DOCK FLOTANTE", "COLUMNA LATERAL", "BENTO",
                "HUD TÁCTICO", "CARRUSEL", "NÚCLEO ORBITAL",
                "CABINA ESPACIAL"
            ),
            lista.map { it.nombre }
        )
        assertEquals((1..24).toList(), lista.map { it.id })
        for (diseno in lista) {
            val c = diseno.combinacion
            // Fondo real del catálogo y relieve en rango.
            assertTrue(diseno.nombre, BackgroundCatalog.existe(c.bgEffect))
            assertTrue(diseno.resplandor in 0f..1f)
            assertTrue(diseno.bisel in 0f..1f)
            assertTrue(diseno.degradadoSuperficie in 0f..1f)
            // Contraste legible: texto principal y secundario.
            assertTrue(
                diseno.nombre + " texto/fondo " + contraste(c.text, c.bg),
                contraste(c.text, c.bg) >= 7.0
            )
            assertTrue(
                diseno.nombre + " texto/tarjeta",
                contraste(c.text, c.card) >= 7.0
            )
            assertTrue(
                diseno.nombre + " secundario/fondo",
                contraste(c.muted, c.bg) >= 4.5
            )
        }
        // Solo Carbono Dorado lleva textura de fibra.
        assertEquals(
            listOf(4),
            lista.filter { it.carbono }.map { it.id }
        )
    }

    @Test
    fun relieveEnComponentesCompartidosSinTocarAcciones() {
        // El contorno compartido dibuja degradado + resplandor con diseño
        // activo y el borde de siempre sin él.
        val apariencia = fuente("Appearance.kt")
        assertTrue(apariencia.contains("disenoFuturistaActivo()"))
        assertTrue(apariencia.contains("Resplandor acumulado"))
        // Superficie con relieve en tarjetas, botones, chips y diálogos.
        val lab = fuente("LabUi.kt")
        assertTrue(lab.split("labSuperficieFuturista").size >= 8)
        val principal = fuente("MainSectionsUi.kt")
        assertTrue(principal.split("labSuperficieFuturista").size >= 3)
        // 137: textura y relieve visibles por diseño, no alphas tenues.
        val disenos = fuente("DisenosFuturistas.kt")
        for (marca in listOf(
            "labRelieveFuturista", "Halo acumulado", "Cristal: bandas",
            "Metal/terminal", "Holograma: capas", "Carbono: tejido",
            "Cyberpunk: rejilla", "Vidrio líquido: manchas",
            "Bisel luz/sombra"
        )) assertTrue(marca, disenos.contains(marca))
        assertTrue(lab.split("labRelieveFuturista").size >= 8)
        assertTrue(DisenosFuturistas.lista.all { it.resplandor >= 0.8f })
        assertTrue(DisenosFuturistas.lista.all { it.degradadoSuperficie >= 0.9f })
        // Tarjeta de diseños con vista previa y aplicar en Temas.
        val temas = fuente("ThemePresetActivity.kt")
        assertTrue(temas.contains("DISEÑOS FUTURISTAS"))
        assertTrue(temas.contains("VistaPreviaDiseno"))
        assertTrue(temas.contains("DisenosFuturistas.aplicar"))
    }
}
