/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import java.time.LocalDate
import java.time.Month
import java.time.MonthDay
import java.time.temporal.ChronoUnit

/**
 * Calendario de temporadas y festividades para el fondo automático.
 *
 * La selección automática nunca modifica `BackgroundSettings.effect`: calcula
 * un efecto efectivo. Así, al desactivar el modo automático vuelve de
 * inmediato la preferencia manual del usuario.
 *
 * Las estaciones usan el hemisferio configurado (México = norte por defecto)
 * y las festividades con fecha variable (Pascua) se calculan para cada año.
 */
object SeasonCalendar {

    data class Temporada(
        val id: String,
        val etiqueta: String,
        val inicio: MonthDay,
        val fin: MonthDay
    )

    private val estacionesNorte = listOf(
        Temporada("primavera", "PRIMAVERA", MonthDay.of(3, 20), MonthDay.of(6, 20)),
        Temporada("verano", "VERANO", MonthDay.of(6, 21), MonthDay.of(9, 22)),
        Temporada("otono", "OTOÑO", MonthDay.of(9, 23), MonthDay.of(12, 20)),
        Temporada("invierno", "INVIERNO", MonthDay.of(12, 21), MonthDay.of(3, 19))
    )

    private val estacionesSur = listOf(
        Temporada("otono", "OTOÑO", MonthDay.of(3, 20), MonthDay.of(6, 20)),
        Temporada("invierno", "INVIERNO", MonthDay.of(6, 21), MonthDay.of(9, 22)),
        Temporada("primavera", "PRIMAVERA", MonthDay.of(9, 23), MonthDay.of(12, 20)),
        Temporada("verano", "VERANO", MonthDay.of(12, 21), MonthDay.of(3, 19))
    )

    private data class Festividad(
        val id: String,
        val etiqueta: String,
        val inicio: MonthDay,
        val fin: MonthDay,
        val prioridad: Int
    )

    // Las festividades fijas. Halloween termina el 31 de octubre para que el
    // 1 y 2 de noviembre Día de Muertos tenga prioridad.
    private val festividadesFijas = listOf(
        Festividad("ano_nuevo", "AÑO NUEVO", MonthDay.of(12, 27), MonthDay.of(1, 6), 90),
        Festividad("navidad", "NAVIDAD", MonthDay.of(12, 1), MonthDay.of(12, 26), 80),
        Festividad("halloween", "HALLOWEEN", MonthDay.of(10, 15), MonthDay.of(10, 31), 70),
        Festividad("dia_muertos", "DÍA DE MUERTOS", MonthDay.of(11, 1), MonthDay.of(11, 2), 100),
        Festividad("san_valentin", "SAN VALENTÍN", MonthDay.of(2, 7), MonthDay.of(2, 14), 60),
        Festividad("san_patricio", "SAN PATRICIO", MonthDay.of(3, 10), MonthDay.of(3, 17), 55),
        Festividad("independencia_mx", "INDEPENDENCIA DE MÉXICO",
            MonthDay.of(9, 13), MonthDay.of(9, 16), 85)
    )

    private val FESTIVIDADES_MX = setOf("independencia_mx", "dia_muertos")

    /** Domingo de Pascua (calendario gregoriano occidental). */
    fun pascua(anio: Int): LocalDate {
        val a = anio % 19
        val b = anio / 100
        val c = anio % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val mes = (h + l - 7 * m + 114) / 31
        val dia = ((h + l - 7 * m + 114) % 31) + 1
        return LocalDate.of(anio, mes, dia)
    }

    fun efectoEfectivo(
        ajustes: BackgroundSettings,
        fecha: LocalDate = LocalDate.now()
    ): String {
        if (!ajustes.autoSeason) return ajustes.effect
        if (ajustes.region == "MX") {
            // México está en el hemisferio norte; no se aplican estaciones
            // del hemisferio sur aunque el usuario cambie la preferencia.
        }
        val personalizado = rangoPersonalizado(ajustes, fecha)
        if (personalizado != null) {
            return if (personalizado) {
                // Dentro del rango se usa el efecto guardado para el
                // rango (customEffect); si está vacío, el manual.
                ajustes.customEffect.ifBlank { ajustes.effect }
            } else {
                // Fuera del rango personalizado: se sigue el calendario normal.
                calcularCalendario(ajustes, fecha)
            }
        }
        return calcularCalendario(ajustes, fecha)
    }

    fun etiquetaEfectivo(ajustes: BackgroundSettings, fecha: LocalDate = LocalDate.now()): String {
        val id = efectoEfectivo(ajustes, fecha)
        val origen = if (ajustes.autoSeason) "AUTOMÁTICA" else "MANUAL"
        return "${BackgroundCatalog.etiqueta(id)} · $origen"
    }

    private fun calcularCalendario(
        ajustes: BackgroundSettings,
        fecha: LocalDate
    ): String {
        festividad(fecha, ajustes.region == "MX")?.let { return it }
        val hemisferio = if (ajustes.region == "MX") {
            BackgroundSettings.HEMISFERIO_NORTE
        } else {
            ajustes.hemisphere
        }
        val estaciones = if (hemisferio == BackgroundSettings.HEMISFERIO_SUR) {
            estacionesSur
        } else {
            estacionesNorte
        }
        val md = MonthDay.from(fecha)
        val encontrada = estaciones.firstOrNull { dentro(md, it.inicio, it.fin) }
        return encontrada?.id ?: BackgroundCatalog.PREDETERMINADO
    }

    private fun festividad(fecha: LocalDate, esMexico: Boolean): String? {
        val md = MonthDay.from(fecha)
        val candidatas = mutableListOf<Pair<Int, String>>()
        for (f in festividadesFijas) {
            // Las festividades mexicanas no se aplican a OTRA REGIÓN.
            if (!esMexico && f.id in FESTIVIDADES_MX) continue
            if (dentro(md, f.inicio, f.fin)) candidatas += f.prioridad to f.id
        }
        // Pascua: del Domingo de Ramos al domingo siguiente a Pascua.
        val pascua = pascua(fecha.year)
        val desde = pascua.minus(7, ChronoUnit.DAYS)
        val hasta = pascua.plus(7, ChronoUnit.DAYS)
        if (!fecha.isBefore(desde) && !fecha.isAfter(hasta)) {
            candidatas += 75 to "pascua"
        }
        return candidatas.maxByOrNull { it.first }?.second
    }

    /**
     * Rango personalizado MM-DD. Devuelve true/false si hay rango configurado,
     * o null si no hay fechas válidas. Soporta rangos que cruzan el año.
     */
    private fun rangoPersonalizado(
        ajustes: BackgroundSettings,
        fecha: LocalDate
    ): Boolean? {
        val inicio = leerMonthDay(ajustes.customStart) ?: return null
        val fin = leerMonthDay(ajustes.customEnd) ?: return null
        return dentro(MonthDay.from(fecha), inicio, fin)
    }

    fun leerMonthDay(texto: String): MonthDay? {
        val limpio = texto.trim().replace('/', '-')
        val partes = limpio.split('-')
        if (partes.size != 2) return null
        val mes = partes[0].toIntOrNull() ?: return null
        val dia = partes[1].toIntOrNull() ?: return null
        return runCatchingSeguro { MonthDay.of(Month.of(mes), dia) }.getOrNull()
    }

    fun formatear(fecha: MonthDay?): String =
        fecha?.let { "%02d-%02d".format(java.util.Locale.US, it.monthValue, it.dayOfMonth) } ?: ""

    private fun dentro(actual: MonthDay, inicio: MonthDay, fin: MonthDay): Boolean =
        if (inicio <= fin) {
            actual >= inicio && actual <= fin
        } else {
            actual >= inicio || actual <= fin
        }
}
