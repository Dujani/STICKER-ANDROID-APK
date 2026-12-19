/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

/**
 * Síntesis tipográfica para pesos y estilos que la familia elegida no trae
 * como variante real.
 *
 * Ninguna opción de PESO o ESTILO queda deshabilitada por los metadatos del
 * catálogo: la elección del usuario se guarda tal cual (peso 200–900 y
 * cursiva sí/no) y se aplica siempre. Si la familia no ofrece esa variante
 * real se usa como base la variante real más cercana y el resto lo aporta
 * la síntesis de la plataforma:
 *
 * · Fuente variable (tabla `fvar`): el eje `wght`/`ital` da el peso y la
 *   inclinación exactos pedidos.
 * · Fuente estática más ligera que lo pedido (≥600): negrita sintética
 *   (`fakeBoldText` en vistas Java, `FontSynthesis` en Compose).
 * · Sin cursiva real: inclinación sintética (skew −0,25, el mismo valor
 *   que usa Android para la cursiva sintetizada).
 * · Peso más ligero que la base estática disponible: no existe síntesis de
 *   adelgazamiento en Android; se aplica la base real más cercana (que se
 *   descarga si la familia la ofrece) y la elección queda guardada, de modo
 *   que al cambiar a una familia con ese peso real se aplica sin tocar nada.
 *
 * Este objeto es lógica pura (sin Android) para poder probarlo en JVM.
 */
object SintesisTipografica {

    /** Variante real de una familia: peso y cursiva que el archivo sí trae. */
    data class Variante(val peso: Int, val cursiva: Boolean)

    /** Inclinación de la cursiva sintética, la misma que aplica Android. */
    const val INCLINACION_CURSIVA: Float = -0.25f

    /** A partir de este peso pedido se sintetiza negrita si la base es ligera. */
    const val UMBRAL_NEGRITA_SINTETICA: Int = 600

    /**
     * Peso real más cercano al pedido dentro de los que la familia ofrece.
     * En empate se elige el más ligero: desde él la negrita sintética puede
     * engordar, mientras que una base más pesada no se puede adelgazar.
     */
    fun pesoBase(pesosDisponibles: List<Int>, pesoPedido: Int): Int {
        if (pesosDisponibles.isEmpty()) return 400
        return pesosDisponibles.minWithOrNull(
            compareBy<Int> { kotlin.math.abs(it - pesoPedido) }.thenBy { it }
        ) ?: 400
    }

    /**
     * Variante real que sirve de base para aplicar [pesoPedido]/[cursivaPedida]
     * con una familia que ofrece [pesosDisponibles] y cursiva real solo si
     * [cursivasDisponibles].
     */
    fun varianteBase(
        pesosDisponibles: List<Int>,
        cursivasDisponibles: Boolean,
        pesoPedido: Int,
        cursivaPedida: Boolean
    ): Variante = Variante(
        peso = pesoBase(pesosDisponibles, pesoPedido),
        cursiva = cursivaPedida && cursivasDisponibles
    )

    /**
     * Elige, entre las variantes ya descargadas de una familia, la mejor base
     * para lo pedido: prima la cercanía de peso y penaliza no coincidir en
     * cursiva (la inclinación sintética cubre ese caso). En empate gana la
     * base más ligera, por el mismo motivo que en [pesoBase].
     */
    fun elegirDescargada(
        descargadas: List<Variante>,
        pesoPedido: Int,
        cursivaPedida: Boolean
    ): Variante? {
        if (descargadas.isEmpty()) return null
        fun coste(variante: Variante): Int =
            kotlin.math.abs(variante.peso - pesoPedido) +
                if (variante.cursiva == cursivaPedida) 0 else 250
        return descargadas.minWithOrNull(
            compareBy<Variante> { coste(it) }.thenBy { it.peso }
        )
    }

    /** ¿Hace falta negrita sintética sobre una base estática? */
    fun negritaSintetica(pesoBase: Int, pesoPedido: Int): Boolean =
        pesoPedido >= UMBRAL_NEGRITA_SINTETICA && pesoBase < UMBRAL_NEGRITA_SINTETICA

    /** Inclinación a aplicar: −0,25 si se pide cursiva y la base no la trae. */
    fun inclinacionSintetica(cursivaBase: Boolean, cursivaPedida: Boolean): Float =
        if (cursivaPedida && !cursivaBase) INCLINACION_CURSIVA else 0f

    /**
     * Variantes a intentar al descargar, en orden: la pedida y, si Google
     * Fonts la rechaza (hay familias solo en cursiva, p. ej. Molle, o con
     * pesos que el catálogo anuncia y el CSS no sirve), alternativas reales
     * cercanas. Sin esto una variante inexistente dejaba la familia entera
     * sin descargar y sin aplicar.
     */
    fun candidatosDescarga(
        pesosDisponibles: List<Int>,
        pesoPedido: Int,
        cursivaPedida: Boolean
    ): List<Variante> {
        val pesos = (pesosDisponibles + listOf(pesoPedido, 400, 700, 300))
            .map { (it.coerceIn(100, 900) / 100) * 100 }
            .distinct()
            .sortedWith(compareBy<Int> { kotlin.math.abs(it - pesoPedido) }.thenBy { it })
        val lista = mutableListOf<Variante>()
        for (peso in pesos) {
            lista += Variante(peso, cursivaPedida)
            lista += Variante(peso, !cursivaPedida)
        }
        return lista.distinct()
    }

    /** La base coincide exactamente con lo pedido: no hay síntesis. */
    fun esExacta(base: Variante, pesoPedido: Int, cursivaPedida: Boolean): Boolean =
        base.peso == pesoPedido && base.cursiva == cursivaPedida
}
