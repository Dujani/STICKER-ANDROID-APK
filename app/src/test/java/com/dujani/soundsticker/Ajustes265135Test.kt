package com.dujani.soundsticker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Ajustes265135Test {

    private fun fuente(nombre: String): String {
        val rutas = listOf(
            File("src/main/java/com/dujani/soundsticker/$nombre"),
            File("app/src/main/java/com/dujani/soundsticker/$nombre")
        )
        return rutas.first { it.isFile }.readText()
    }

    @Test
    fun opcionesDeFiltroSinAutoescaladoPorLongitud() {
        // WASTICKERS y TODOS deben verse al mismo tamaño que PNG/JPG:
        // ningun estilo reduce la letra por longitud de la etiqueta.
        for (nombre in listOf("LabUi.kt", "MiuixLabComponents.kt")) {
            val texto = fuente(nombre)
            assertFalse(nombre, texto.contains("label.length > 10"))
            assertTrue(
                nombre,
                texto.contains("tamanoEtiqueta ?: UiText.FUNCTION_SP")
            )
        }
    }

    @Test
    fun centroDeArchivosBuscaSoloAlEntrarYAlCambiarFiltro() {
        val texto = fuente("FileCenterActivity.kt")
        // Al entrar/volver a primer plano reescanea sin ACTUALIZAR.
        assertTrue(texto.contains("Lifecycle.Event.ON_RESUME) vm.refresh()"))
        // Al elegir formato o TODOS (cambio de filtro) tambien.
        assertTrue(texto.contains("LaunchedEffect(filter) { vm.refresh() }"))
        // Y elegir el mismo formato o TODOS de nuevo reescanea igual:
        // dos llamadas explicitas en el menu de formatos.
        assertTrue(texto.split("menuFormatos = false").size >= 3)
    }
}
