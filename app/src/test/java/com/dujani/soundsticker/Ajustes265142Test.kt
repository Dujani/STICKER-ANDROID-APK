package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Ajustes265142Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    @Test
    fun organizacionSustituyeSinSuperponerse() {
        val main = fuente("MainSectionsUi.kt")
        // Ya no hay capa de accesos dibujada encima del contenido.
        assertTrue(!main.contains("OrganizacionDiseno(datos)"))
        assertTrue(!main.contains("fillMaxSize().padding(top = 92.dp)"))
        assertTrue(!main.contains("fillMaxSize().padding(top = 86.dp)"))
        assertTrue(!main.contains("fillMaxSize().padding(top = 150.dp)"))
        // Cada organización ocupa espacio real en la disposición.
        assertTrue(main.contains("NavegacionRadialOrbital"))
        assertTrue(main.contains("DockOrganizacion"))
        assertTrue(main.contains("RailOrganizacion"))
        assertTrue(main.contains("NavegacionBento"))
        assertTrue(main.contains("NavegacionHud"))
        assertTrue(main.contains("CarruselSecciones"))
        assertTrue(main.contains("ContenidoPrincipal"))
        // Cabecera y TEMAS/MODO una sola vez en el contenido.
        assertEquals(4, main.split("EntradasTemaModo(").size - 2)
    }

    @Test
    fun disenoPersisteAlCerrarYReiniciar() {
        val app = fuente("SoundStickerApplication.kt")
        assertTrue(app.contains("DisenosFuturistas.cargar(this)"))
        val disenos = fuente("DisenosFuturistas.kt")
        assertTrue(disenos.contains("edit(commit = true)"))
        assertTrue(disenos.contains("DisenosFuturistas.cargar(contexto)"))
        assertTrue(disenos.contains("porId(guardado)"))
    }

    @Test
    fun disenosUnoADieciseisSinOrganizacion() {
        assertEquals(24, DisenosFuturistas.lista.size)
        assertTrue(
            DisenosFuturistas.lista.take(16).all { it.organizacion == 0 }
        )
        assertEquals(
            (1..8).toList(),
            DisenosFuturistas.lista.drop(16).map { it.organizacion }
        )
    }
}
