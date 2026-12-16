/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/**
 * Decisión pura de ahorro: el trabajo pesado en segundo plano
 * (diagnóstico completo horario) se difiere si el ahorro de batería
 * está activo o la batería está baja y no se está cargando. El
 * segundo plano de WhatsApp y los informes urgentes no se difieren:
 * solo se recorta lo que puede esperar sin perder funciones.
 */
object LogicaBateria {

    const val UMBRAL_BATERIA_BAJA = 15

    fun diferirTrabajoPesado(
        ahorroActivo: Boolean,
        nivelPorcentaje: Int,
        cargando: Boolean
    ): Boolean {
        if (cargando) return false
        if (ahorroActivo) return true
        return nivelPorcentaje in 0..UMBRAL_BATERIA_BAJA
    }

    fun diferirTrabajoPesado(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE)
            as? PowerManager
        val ahorro = pm?.isPowerSaveMode == true
        val estado = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val nivel = estado?.let {
            val actual = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val escala = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (actual >= 0 && escala > 0) actual * 100 / escala else -1
        } ?: -1
        val enchufado = estado?.getIntExtra(
            BatteryManager.EXTRA_PLUGGED, 0
        ) ?: 0
        val estadoCarga = estado?.getIntExtra(
            BatteryManager.EXTRA_STATUS, -1
        ) ?: -1
        val cargando = enchufado != 0 ||
            estadoCarga == BatteryManager.BATTERY_STATUS_CHARGING ||
            estadoCarga == BatteryManager.BATTERY_STATUS_FULL
        return diferirTrabajoPesado(ahorro, nivel, cargando)
    }
}
