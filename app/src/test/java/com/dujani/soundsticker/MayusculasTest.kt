package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Puras mayúsculas en la interfaz, conservando exactos URL, paquete,
 * rutas, comandos y valores técnicos.
 */
class MayusculasTest {

    @Test
    fun textosDescripcionesYEstadosEnMayusculas() {
        assertEquals(
            "INFORMACIÓN · DIAGNÓSTICO DEL SISTEMA",
            MayusculasUi.aplicar("Información · Diagnóstico del sistema").toString()
        )
        assertEquals(
            "DE STICKERS",
            MayusculasUi.aplicar("de stickers").toString()
        )
        assertEquals(
            "SOUNDSTICKERSTUDIO · CORRECTO",
            MayusculasUi.aplicar("SoundStickerStudio · Correcto").toString()
        )
    }

    @Test
    fun datosTecnicosSeConservanExactos() {
        assertEquals(
            "SERVICIO: https://informes.laboratoriodestickers.workers.dev/informe",
            MayusculasUi.aplicar(
                "Servicio: https://informes.laboratoriodestickers.workers.dev/informe"
            ).toString()
        )
        assertEquals(
            "PAQUETE com.dujani.soundsticker EN /data/data/com.termux/files",
            MayusculasUi.aplicar(
                "Paquete com.dujani.soundsticker en /data/data/com.termux/files"
            ).toString()
        )
        assertEquals(
            "EJECUTA «sticker whatsapp segundo-plano diagnostico» O /estado",
            MayusculasUi.aplicar(
                "Ejecuta «sticker whatsapp segundo-plano diagnostico» o /estado"
            ).toString()
        )
        assertEquals(
            "ARCHIVO sound_sticker_2.webp LISTO",
            MayusculasUi.aplicar("Archivo sound_sticker_2.webp listo").toString()
        )
    }
}
