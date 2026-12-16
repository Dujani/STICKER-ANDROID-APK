package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuAvanzadoPorTipoTest {

    @Test
    fun conAudioUsaBaileysYSinPackSinAudio() {
        val o = MenuAvanzadoPorTipo.opciones(TipoArchivoGuardado.CON_AUDIO)
        assertEquals(MenuAvanzadoPorTipo.REPRODUCIR, o.first())
        assertTrue(MenuAvanzadoPorTipo.BAILEYS in o)
        assertTrue(MenuAvanzadoPorTipo.PACK_CON_AUDIO in o)
        assertFalse(MenuAvanzadoPorTipo.PACK_SIN_AUDIO in o)
        assertFalse(MenuAvanzadoPorTipo.PACK_ESTATICO in o)
        assertEquals(MenuAvanzadoPorTipo.CERRAR, o.last())
    }

    @Test
    fun movimientoSinAudioNativoSinBaileys() {
        val o = MenuAvanzadoPorTipo.opciones(
            TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO
        )
        assertTrue(MenuAvanzadoPorTipo.PACK_SIN_AUDIO in o)
        assertFalse(MenuAvanzadoPorTipo.BAILEYS in o)
        assertFalse(MenuAvanzadoPorTipo.REPRODUCIR in o)
        assertFalse(MenuAvanzadoPorTipo.PACK_CON_AUDIO in o)
    }

    @Test
    fun estaticoNativoSinAnimadoNiBaileys() {
        val o = MenuAvanzadoPorTipo.opciones(TipoArchivoGuardado.ESTATICO)
        assertTrue(MenuAvanzadoPorTipo.PACK_ESTATICO in o)
        assertTrue(MenuAvanzadoPorTipo.WEBP_ESTATICOS in o)
        assertFalse(MenuAvanzadoPorTipo.BAILEYS in o)
        assertFalse(MenuAvanzadoPorTipo.PACK_SIN_AUDIO in o)
        assertFalse(MenuAvanzadoPorTipo.PACK_CON_AUDIO in o)
        assertFalse(MenuAvanzadoPorTipo.WEBP_ANIMADOS in o)
    }

    @Test
    fun tipoDePackSegunParesYAnimacion() {
        assertEquals(
            TipoArchivoGuardado.CON_AUDIO,
            MenuAvanzadoPorTipo.tipoDePack(true, 2)
        )
        assertEquals(
            TipoArchivoGuardado.MOVIMIENTO_SIN_AUDIO,
            MenuAvanzadoPorTipo.tipoDePack(true, 0)
        )
        assertEquals(
            TipoArchivoGuardado.ESTATICO,
            MenuAvanzadoPorTipo.tipoDePack(false, 0)
        )
    }
}
