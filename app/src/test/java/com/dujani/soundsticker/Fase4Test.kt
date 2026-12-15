package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

/**
 * Fase 4 sin token real: formato, cifrado/manipulación JVM, cola/dedupe,
 * filtrado de secretos y errores SIMULADOS de la lógica (no prueban
 * recepción real en Telegram; eso queda NO EJECUTADO hasta que Dujani
 * introduzca su token en la app).
 */
class Fase4Test {

    @Test
    fun formatoToken() {
        assertTrue(
            TelegramBot.formatoTokenValido(
                "123456789:AAEabcdefghijklmnopqrstuvwxyz0123"
            )
        )
        assertFalse(TelegramBot.formatoTokenValido("sin-formato"))
        assertFalse(TelegramBot.formatoTokenValido("123:corto"))
        assertFalse(TelegramBot.formatoTokenValido(""))
    }

    @Test
    fun cifradoGcmYManipulacion() {
        val clave = KeyGenerator.getInstance("AES").apply { init(256) }
            .generateKey()
        val plano = "secreto-de-prueba".toByteArray()
        val cifrado = BovedaSegura.cifrarConClave(clave, plano)
        val cifrado2 = BovedaSegura.cifrarConClave(clave, plano)
        // IV único por cifrado.
        assertTrue(cifrado.ivBase64 != cifrado2.ivBase64)
        assertEquals(
            "secreto-de-prueba",
            String(BovedaSegura.descifrarConClave(clave, cifrado)!!)
        )
        // Manipulación: un byte cambiado invalida la etiqueta GCM.
        val datos = java.util.Base64.getDecoder().decode(cifrado.datosBase64)
        datos[0] = (datos[0].toInt() xor 1).toByte()
        val manipulado = cifrado.copy(
            datosBase64 = java.util.Base64.getEncoder().encodeToString(datos)
        )
        assertNull(BovedaSegura.descifrarConClave(clave, manipulado))
        // Otra clave tampoco descifra.
        val otra = KeyGenerator.getInstance("AES").apply { init(256) }
            .generateKey()
        assertNull(BovedaSegura.descifrarConClave(otra, cifrado))
        assertNotNull(cifrado.datosBase64)
    }

    @Test
    fun filtradoSecretos() {
        val texto = "fallo con 123456789:AAEabcdefghijklmnopqrstuvwxyz0123 dentro"
        val limpio = TelegramBot.filtrarSecretos(texto)
        assertFalse(limpio.contains("AAEabc"))
        assertTrue(limpio.contains("[TOKEN OCULTO]"))
    }

    private fun informe(
        clave: String, gravedad: GravedadDiagnostico, creado: Long = 0
    ) = ColaInformes.InformeEncolado(
        clave, gravedad, "resumen $clave", "informe $clave",
        "tecnico $clave", creado
    )

    @Test
    fun colaDedupePrioridadYAgrupacion() {
        var cola = emptyList<ColaInformes.InformeEncolado>()
        cola = ColaInformes.encolarEn(
            cola, informe("a|1", GravedadDiagnostico.BAJO)
        )
        cola = ColaInformes.encolarEn(
            cola, informe("a|1", GravedadDiagnostico.BAJO)
        )
        cola = ColaInformes.encolarEn(
            cola, informe("b|2", GravedadDiagnostico.CRITICO)
        )
        assertEquals(2, cola.size)
        assertEquals(2, cola.first { it.clave == "a|1" }.ocurrencias)
        // Prioridad: el crítico primero.
        assertEquals("b|2", cola.first().clave)
        val listos = ColaInformes.listosParaEnviar(cola, 10_000)
        assertEquals(2, listos.size)
        // Dentro de ventana solo sale el crítico.
        val (mensajesVentana, selVentana) = ColaInformes.agrupar(
            listos, true, 15, ultimoEnvioMs = 9_000, ahoraMs = 10_000
        )
        assertEquals(1, selVentana.size)
        assertTrue(mensajesVentana.first().contains("resumen b|2"))
        // Fuera de ventana: resumen por informe + registros (doble).
        val (mensajes, seleccionados) = ColaInformes.agrupar(
            listos, true, 15, ultimoEnvioMs = 0, ahoraMs = 10_000_000
        )
        assertEquals(2, seleccionados.size)
        assertEquals(4, mensajes.size)
        assertTrue(mensajes[0].contains("<blockquote>"))
        assertTrue(mensajes[2].startsWith("REGISTRO TÉCNICO"))
        // Fallo: reintento con espera, no marcado enviado.
        val trasFallo = ColaInformes.marcarFallo(
            cola, setOf("b|2"), "sin red", 10_000
        )
        val fallido = trasFallo.first { it.clave == "b|2" }
        assertEquals(1, fallido.intentos)
        assertTrue(fallido.proximoIntentoMs > 10_000)
        assertTrue(
            ColaInformes.listosParaEnviar(trasFallo, 10_000)
                .none { it.clave == "b|2" }
        )
    }

    @Test
    fun erroresSimuladosClasificacion() {
        // Simulación de lógica: no es recepción real.
        assertEquals("TOKEN_INVALIDO", TelegramBot.clasificar(401, "Unauthorized"))
        assertEquals(
            "BOT_BLOQUEADO_O_SIN_PERMISO",
            TelegramBot.clasificar(403, "bot was blocked")
        )
        assertEquals("LIMITE_FRECUENCIA", TelegramBot.clasificar(429, "Too Many"))
        assertEquals(
            "CHAT_NO_ENCONTRADO",
            TelegramBot.clasificar(400, "Bad Request: chat not found")
        )
        assertEquals("SIN_RED", TelegramBot.clasificar(0, "UnknownHost"))
        assertEquals(
            "ERROR_SERVIDOR_TELEGRAM", TelegramBot.clasificar(502, "Bad Gateway")
        )
    }
}
