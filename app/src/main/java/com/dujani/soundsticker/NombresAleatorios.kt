package com.dujani.soundsticker

import kotlin.random.Random

/**
 * Nombres aleatorios agradables para stickers sin nombre personalizado.
 *
 * La lógica es pura para poder probarla: solo se rellenan los campos vacíos
 * o los que ya contenían un nombre aleatorio anterior (para poder regenerar
 * pulsando de nuevo). Un nombre escrito por la persona, o el «Nombre para
 * todos», nunca se sobrescribe.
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
     * Aplica nombres aleatorios a [actuales].
     *
     * @param anteriores nombres aleatorios puestos en la pulsación anterior,
     * por índice; esos campos sí se regeneran. Si la persona editó uno, ya
     * no coincide con el anterior y se respeta como personalizado.
     * @param comun «Nombre para todos»: si está escrito, no se toca nada.
     * @return lista nueva y mapa índice→nombre aleatorio aplicado.
     */
    fun aplicar(actuales: List<String>, anteriores: Map<Int, String>,
                comun: String, random: Random = Random.Default):
            Pair<List<String>, Map<Int, String>> {
        if (comun.trim().isNotEmpty()) return actuales to anteriores
        val objetivos = actuales.indices.filter { i ->
            val actual = actuales[i].trim()
            actual.isEmpty() || actual == anteriores[i]?.trim()
        }
        if (objetivos.isEmpty()) return actuales to anteriores
        val evitar = actuales.filterIndexed { i, _ -> i !in objetivos }
        val nuevos = generar(objetivos.size, evitar, random)
        val resultado = actuales.toMutableList()
        val aplicados = anteriores.toMutableMap()
        objetivos.forEachIndexed { posicion, indice ->
            resultado[indice] = nuevos[posicion]
            aplicados[indice] = nuevos[posicion]
        }
        return resultado to aplicados
    }
}
