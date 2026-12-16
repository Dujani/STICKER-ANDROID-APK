/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import kotlin.random.Random

/**
 * Nombres aleatorios agradables para stickers sin nombre personalizado.
 *
 * La lógica es pura para poder probarla: cada pulsación de NOMBRE
 * ALEATORIO genera un nombre nuevo y distinto para cada sticker.
 */
object NombresAleatorios {

    private val sustantivos = listOf(
        "Brisa", "Luna", "Sol", "Río", "Bosque", "Estrella", "Ola", "Nube",
        "Fuego", "Jardín", "Aurora", "Cometa", "Coral", "Viento", "Lago",
        "Montaña", "Paloma", "Tigre", "Zorro", "Búho", "Mariposa", "Delfín",
        "Águila", "Ciervo", "Girasol", "Lavanda", "Menta", "Canela", "Miel",
        "Cristal", "Perla", "Rubí", "Esmeralda", "Zafiro", "Ópalo", "Ámbar",
        "Trueno", "Relámpago", "Arcoíris", "Neblina", "Rocío", "Alba",
        "Crepúsculo", "Horizonte", "Isla", "Valle", "Cumbre", "Sendero"
    )

    private val adjetivos = listOf(
        "brillante", "sereno", "alegre", "dorado", "azul", "verde", "suave",
        "valiente", "curioso", "mágico", "eterno", "libre", "dulce", "claro",
        "luminoso", "tranquilo", "festivo", "soñador", "radiante", "gentil",
        "audaz", "armonioso", "cristalino", "infinito"
    )

    /** Genera [cantidad] nombres distintos, evitando los de [evitar]. */
    fun generar(cantidad: Int, evitar: Collection<String> = emptyList(),
                random: Random = Random.Default): List<String> {
        if (cantidad <= 0) return emptyList()
        val usados = evitar.map { it.trim().lowercase() }.toMutableSet()
        val combinaciones = sustantivos.flatMap { sustantivo ->
            adjetivos.map { adjetivo -> "$sustantivo $adjetivo" }
        }.shuffled(random)
        val resultado = mutableListOf<String>()
        for (nombre in combinaciones) {
            if (resultado.size >= cantidad) break
            if (usados.add(nombre.lowercase())) resultado.add(nombre)
        }
        // Con 48×24 combinaciones sobra para cualquier pack (máx. 30); este
        // respaldo solo garantiza que nunca se devuelvan menos de los pedidos.
        var extra = 2
        while (resultado.size < cantidad) {
            val nombre = "Estrella ${extra++}"
            if (usados.add(nombre.lowercase())) resultado.add(nombre)
        }
        return resultado
    }

    /**
     * Aplica nombres aleatorios a [actuales]: pulsar NOMBRE ALEATORIO
     * genera nombres nuevos, distintos entre sí y distintos de los que
     * ya había, para **cada** sticker. Antes solo rellenaba vacíos y si
     * los campos ya traían un nombre (p. ej. el mismo en todos) no
     * hacía nada y parecía que el botón no funcionaba.
     *
     * @return lista nueva y mapa índice→nombre aleatorio aplicado.
     */
    fun aplicar(actuales: List<String>, anteriores: Map<Int, String>,
                comun: String, random: Random = Random.Default):
            Pair<List<String>, Map<Int, String>> {
        if (actuales.isEmpty()) return actuales to anteriores
        val evitar = actuales + anteriores.values + listOf(comun)
        val nuevos = generar(actuales.size, evitar, random)
        val aplicados = nuevos.mapIndexed { indice, nombre ->
            indice to nombre
        }.toMap()
        return nuevos to aplicados
    }
}
