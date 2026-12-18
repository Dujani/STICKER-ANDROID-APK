package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Ajustes265141Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    @Test
    fun fuentesSeUnenReintentanYliberanCandado() {
        val s = fuente("Appearance.kt")
        assertTrue(s.contains("esperasFuente"))
        assertTrue(s.contains("alcanceFuentes"))
        assertTrue(s.contains("limitedParallelism(4)"))
        assertTrue(s.contains("for (intento in 1..3)"))
        // El candado se libera en finally, nunca queda pegado.
        val bloque = s.substring(
            s.indexOf("alcanceFuentes.launch"),
            s.indexOf("private fun descargarFuenteBloqueante")
        )
        assertTrue(bloque.contains("finally"))
        assertTrue(bloque.contains("descargasEnCurso.remove(clave)"))
        assertTrue(!s.contains("Ya hay una descarga en curso"))
    }

    @Test
    fun aspectoBarraInferiorVisible() {
        val s = fuente("StyleConfig.kt")
        assertTrue(s.contains("ThemeManager.BOTTOM_SOLID -> palette.bg"))
        assertTrue(s.contains("0xB3 shl 24"))
        val main = fuente("MainSectionsUi.kt")
        assertTrue(main.contains("toolbarCompact"))
    }

    @Test
    fun veintidosDisenosConOrganizacion() {
        val lista = DisenosFuturistas.lista
        assertEquals(24, lista.size)
        assertEquals((1..24).toList(), lista.map { it.id })
        val nuevos = lista.filter { it.id >= 17 }
        assertEquals(
            listOf("RADIAL", "DOCK FLOTANTE", "COLUMNA LATERAL",
                "BENTO", "HUD TÁCTICO", "CARRUSEL",
                "NÚCLEO ORBITAL", "CABINA ESPACIAL"),
            nuevos.map { it.nombre }
        )
        assertEquals((1..8).toList(), nuevos.map { it.organizacion })
        assertTrue(lista.take(16).all { it.organizacion == 0 })
        val main = fuente("MainSectionsUi.kt")
        assertTrue(main.contains("ContenidoPrincipal"))
        assertTrue(main.contains("animateScrollTo"))
    }
}
