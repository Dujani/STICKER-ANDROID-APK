package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 2.65.103: contornos de Diagnóstico del sistema con color fijo
 * por estado (solo el contorno, no el texto), subsecciones en
 * cuadrícula 3×3 y meta del pack contando el audio solo en los
 * stickers de la vista (50/50 al crear, 1/1 en REENVIAR ÚLTIMO).
 */
class Ajustes265103Test {

    @Test
    fun coloresFijosPorEstado() {
        assertEquals(
            0xFF34D399.toInt(), ColoresEstadoDiagnostico.CORRECTO.value
                .shr(32).toInt()
        )
        assertEquals(
            0xFFFBBF24.toInt(), ColoresEstadoDiagnostico.AVISO.value
                .shr(32).toInt()
        )
        assertEquals(
            0xFFF87171.toInt(), ColoresEstadoDiagnostico.ERROR.value
                .shr(32).toInt()
        )
        assertEquals(
            0xFF94A3B8.toInt(), ColoresEstadoDiagnostico.PENDIENTE.value
                .shr(32).toInt()
        )
        val colores = EstadoContorno.entries.map {
            ColoresEstadoDiagnostico.de(it)
        }
        assertEquals(4, colores.toSet().size)
    }

    @Test
    fun apartadoAContorno() {
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoDe(EstadoApartado.CORRECTO)
        )
        assertEquals(
            EstadoContorno.AVISO,
            estadoContornoDe(EstadoApartado.ADVERTENCIA)
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoDe(EstadoApartado.ERROR)
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoDe(EstadoApartado.PENDIENTE)
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoDe(EstadoApartado.NO_VERIFICABLE)
        )
        assertEquals(EstadoContorno.PENDIENTE, estadoContornoDe(null))
    }

    @Test
    fun peorEstadoYEventos() {
        assertEquals(
            EstadoContorno.PENDIENTE, peorEstadoContorno(emptyList())
        )
        assertEquals(
            EstadoContorno.CORRECTO,
            peorEstadoContorno(
                listOf(EstadoContorno.CORRECTO, EstadoContorno.CORRECTO)
            )
        )
        assertEquals(
            EstadoContorno.AVISO,
            peorEstadoContorno(
                listOf(EstadoContorno.CORRECTO, EstadoContorno.AVISO)
            )
        )
        assertEquals(
            EstadoContorno.ERROR,
            peorEstadoContorno(
                listOf(EstadoContorno.AVISO, EstadoContorno.ERROR)
            )
        )
        // Resuelto: color del estado vigente, no de la gravedad vieja.
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoDeEvento(GravedadDiagnostico.CRITICO, "RESUELTO")
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoDeEvento(GravedadDiagnostico.ALTO, "ABIERTO")
        )
        assertEquals(
            EstadoContorno.AVISO,
            estadoContornoDeEvento(GravedadDiagnostico.MEDIO, "ABIERTO")
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoDeEvento(
                GravedadDiagnostico.INFORMATIVO, "ABIERTO"
            )
        )
        assertEquals(
            EstadoContorno.CORRECTO, estadoContornoDeEventos(emptyList())
        )
    }

    @Test
    fun pruebaAnteriorReconciliada() {
        // Histórico/resuelto con estado actual correcto = verde.
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoPruebaAnterior(
                "HISTÓRICO · RESUELTO (medición actual correcta)",
                EstadoApartado.CORRECTO
            )
        )
        // Resuelto pero el apartado actual volvió a fallar: manda hoy.
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoPruebaAnterior(
                "HISTÓRICO · RESUELTO", EstadoApartado.ERROR
            )
        )
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoPruebaAnterior("CORRECTO", null)
        )
        assertEquals(
            EstadoContorno.AVISO,
            estadoContornoPruebaAnterior(
                "HISTÓRICO (ver el estado actual)",
                EstadoApartado.ADVERTENCIA
            )
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoPruebaAnterior("HISTÓRICO", null)
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoPruebaAnterior("PENDIENTE", null)
        )
    }

    @Test
    fun configuracionColaEHistorial() {
        // Activada = verde; desactivada = amarillo; fallo = rojo.
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoConfiguracion(true, "ENVIADO")
        )
        assertEquals(
            EstadoContorno.AVISO,
            estadoContornoConfiguracion(false, "NO CONFIGURADO")
        )
        assertEquals(
            EstadoContorno.AVISO,
            estadoContornoConfiguracion(true, "RECONFIGURANDO")
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoConfiguracion(true, "FALLO DE ENVÍO")
        )
        // Cola vacía con último envío = verde; sin envío = gris.
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoCola("Cola vacía.", 123L)
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoCola("Cola vacía.", 0L)
        )
        assertEquals(
            EstadoContorno.AVISO,
            estadoContornoCola(
                "Cola: 3 informe(s) · 3 pendiente(s) · " +
                    "0 fallido(s) tras 5 intentos.",
                123L
            )
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoCola(
                "Cola: 1 informe(s) · 0 pendiente(s) · " +
                    "1 fallido(s) tras 5 intentos.",
                123L
            )
        )
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoLineaEnvio("2026-12-15 10:00  PRUEBA  mensaje 1")
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoLineaEnvio("2026-12-15 10:00  FALLO  403")
        )
    }

    @Test
    fun autopruebaYMensaje() {
        assertEquals(
            EstadoContorno.PENDIENTE, estadoContornoAutoprueba(null)
        )
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoAutoprueba(
                "File Guard: CORRECTO (atómico + copia anterior)\n" +
                    "Últimas validaciones:\n1\tVÁLIDO a.webp"
            )
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoAutoprueba(
                "File Guard: CORRECTO\n1\tRECHAZADO a.webp"
            )
        )
        assertEquals(
            EstadoContorno.PENDIENTE,
            estadoContornoAutoprueba(
                "File Guard: CORRECTO\nSin validaciones registradas aún."
            )
        )
        assertEquals(
            EstadoContorno.ERROR,
            estadoContornoMensaje("Prueba NO enviada: sin conexión")
        )
        assertEquals(
            EstadoContorno.CORRECTO,
            estadoContornoMensaje("Informe copiado al portapapeles.")
        )
    }

    @Test
    fun subseccionesEnTresColumnas() {
        val filas = filasDeTres((0 until 9).toList())
        assertEquals(3, filas.size)
        assertEquals(listOf(3, 3, 3), filas.map { it.size })
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 6, 7, 8), filas.flatten()
        )
    }

    @Test
    fun metaPackCuentaSoloLaVista() {
        // Creación con 50 stickers y sus 50 audios validados.
        assertEquals(
            "50 stickers · animados con audio en 50 · " +
                "512×512 · Laboratorio de stickers",
            PackPreview.textoMetaPack(
                50, 50, true, "512×512", "Laboratorio de stickers"
            )
        )
        // REENVIAR ÚLTIMO: vista de 1, sin confundir el total del pack.
        assertEquals(
            "1 sticker · animados con audio en 1 · " +
                "512×512 · Laboratorio de stickers",
            PackPreview.textoMetaPack(
                1, 1, true, "512×512", "Laboratorio de stickers"
            )
        )
        assertNotEquals(
            PackPreview.textoMetaPack(1, 1, true, "512×512", "X"),
            PackPreview.textoMetaPack(1, 50, true, "512×512", "X")
        )
        assertEquals(
            "3 stickers · animados sin audio · 512×512 · X",
            PackPreview.textoMetaPack(3, 0, true, "512×512", "X")
        )
    }

    @Test
    fun numeroDeParPorNombre() {
        assertEquals(50, PackPreview.numeroParDeNombre("sticker_50.webp"))
        assertEquals(
            50, PackPreview.numeroParDeNombre("sound_sticker_50.webp")
        )
        assertEquals(1, PackPreview.numeroParDeNombre("sticker_1.webp"))
        assertEquals(null, PackPreview.numeroParDeNombre("portada.webp"))
        assertEquals(null, PackPreview.numeroParDeNombre("foto_3.webp"))
    }
}
