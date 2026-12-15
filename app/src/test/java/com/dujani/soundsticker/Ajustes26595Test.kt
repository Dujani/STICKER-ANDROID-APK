package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * 2.65.95: velocidad en 5/10/20/30 s (predictor con semilla, ratio
 * entre duraciones, caché compacta de procesados), COMANDOS sin
 * WhatsApp, número E.164 del panel e identidad. Material sintético
 * etiquetado: fotogramas aleatorios con semilla fija y perfiles de
 * ejemplo; nada de esto toca la sesión real.
 */
class Ajustes26595Test {

    @Test
    fun semillaSeAjustaALaComplejidadDelSegmento() {
        // Misma complejidad: el bitrate ganador no se toca.
        assertEquals(
            200_000,
            WebpOptimizer.ajustarBitrateSemilla(200_000.0, 6.0, 6.0)
        )
        // Segmento mucho más complejo: baja (antes se saltaba la
        // predicción y sobrepasaba, costando un reintento).
        val complejo = WebpOptimizer.ajustarBitrateSemilla(
            200_000.0, 0.0, 12.0
        )
        assertTrue(complejo < 200_000)
        assertTrue(complejo >= 120_000)
        // Segmento más quieto: sube, acotado a 1,40.
        val quieto = WebpOptimizer.ajustarBitrateSemilla(
            200_000.0, 12.0, 0.0
        )
        assertTrue(quieto > 200_000)
        assertTrue(quieto <= 280_000)
        // Sin complejidad de semilla (semillas antiguas): intacto.
        assertEquals(
            200_000,
            WebpOptimizer.ajustarBitrateSemilla(200_000.0, -1.0, 12.0)
        )
    }

    @Test
    fun ratioAprendidoCruzaDuracionesYNiveles() {
        val ratios = mapOf("7|20" to 1.4, "11|30" to 1.2, "2|5" to 1.1)
        // Exacto manda.
        assertEquals(1.4, WebpOptimizer.elegirRatio(ratios, 7, 20.0), 0.001)
        // Mismo nivel en otra duración: lo aprendido en 20 s ayuda a 5 s.
        assertEquals(1.4, WebpOptimizer.elegirRatio(ratios, 7, 5.0), 0.001)
        assertEquals(1.2, WebpOptimizer.elegirRatio(ratios, 11, 10.0), 0.001)
        // Misma duración en otro nivel.
        assertEquals(1.1, WebpOptimizer.elegirRatio(ratios, 3, 5.0), 0.001)
        // Sin datos: 0 (manda la complejidad).
        assertEquals(0.0, WebpOptimizer.elegirRatio(emptyMap(), 1, 5.0), 0.0)
    }

    @Test
    fun procesarCompactoEsIdenticoAlCompleto() {
        val aleatorio = Random(42)
        val crudo = ByteArray(512 * 512 + 256 * 256 * 2)
        aleatorio.nextBytes(crudo)
        for (escala in intArrayOf(448, 384, 320, 256, 192, 160, 128, 96, 64, 48)) {
            val opciones = AnimatedWebpEncoder.EncodeOptions()
            opciones.scale = escala
            opciones.paletteBits = 8
            val completo = AnimatedWebpEncoder.procesar(crudo, opciones)
            val compacto = AnimatedWebpEncoder.reducir(crudo, escala)
            assertEquals(
                AnimatedWebpEncoder.bytesCompactos(escala), compacto.size
            )
            assertTrue(compacto.size < completo.size)
            val reconstruido = AnimatedWebpEncoder.ampliar(compacto, escala)
            assertTrue(
                "escala $escala distinta",
                completo.contentEquals(reconstruido)
            )
            // Con paleta: ampliar+cuantizar también es idéntico.
            opciones.paletteBits = 4
            val conPaleta = AnimatedWebpEncoder.procesar(crudo, opciones)
            val reconstruidoPaleta = AnimatedWebpEncoder.cuantizar(
                AnimatedWebpEncoder.ampliar(compacto, escala), 4
            )
            assertTrue(conPaleta.contentEquals(reconstruidoPaleta))
        }
        // Perfil identidad de 5/10 s (512/8): no-op, mismo array.
        val identidad = AnimatedWebpEncoder.EncodeOptions()
        identidad.scale = 512
        identidad.paletteBits = 8
        assertSame(crudo, AnimatedWebpEncoder.procesar(crudo, identidad))
    }

    @Test
    fun presupuestoCacheAcotadoYClavePorPerfil() {
        val presupuesto = AnimatedWebpEncoder.FrameCache.presupuesto()
        assertTrue(presupuesto >= 128L * 1024 * 1024)
        assertTrue(presupuesto <= 256L * 1024 * 1024)
        val cache = AnimatedWebpEncoder.FrameCache()
        cache.fijarClaveProcesados(15, 75, 512, 6)
        assertTrue(cache.claveProcesados(15, 75, 512, 6))
        assertTrue(!cache.claveProcesados(12, 75, 512, 6))
        assertTrue(!cache.claveProcesados(15, 150, 512, 6))
        cache.liberar()
    }

    @Test
    fun comandosDelPanelSinWhatsapp() {
        val comandos = comandosDelPanel()
        assertTrue(comandos.isNotEmpty())
        assertTrue(
            comandos.none { it.trim().startsWith("sticker whatsapp") }
        )
        // El resto del apartado sigue ahí.
        assertTrue(comandos.any { it.contains("audio estado") })
    }

    @Test
    fun numeroPanelEsElE164Exacto() {
        val mexico = WhatsAppPaises.Pais("MX", "México", "52", "🇲🇽")
        val argentina = WhatsAppPaises.Pais("AR", "Argentina", "54", "🇦🇷")
        // Local mexicano de 10 dígitos: 52 1 + 10.
        assertEquals(
            "+5215512345678",
            vistaPreviaNumero("5512345678", mexico)
        )
        // Local que empieza por el código del país: se trata como local
        // (antes el motor lo tomaba por ya internacional).
        assertEquals(
            "+5215212345678",
            vistaPreviaNumero("5212345678", mexico)
        )
        // Prefijo 00 internacional.
        assertEquals(
            "+5215512345678",
            vistaPreviaNumero("00525512345678", mexico)
        )
        // Internacional con + se respeta tal cual.
        assertEquals(
            "+5215512345678",
            vistaPreviaNumero("+5215512345678", mexico)
        )
        // Argentina: 54 9 + número.
        assertEquals(
            "+5491123456789",
            vistaPreviaNumero("1123456789", argentina)
        )
        // Troncal 0 inicial fuera.
        assertEquals(
            "+5215512345678",
            vistaPreviaNumero("05512345678", mexico)
        )
    }

    @Test
    fun restaurarDejaUnaSolaPredeterminada() {
        val personalizada = IdentidadWhatsApp(
            id = "perfil-propio",
            tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = "Chrome",
            sistema = "Mi equipo",
            version = "22.04.4",
            predeterminada = true
        )
        val estado = EstadoIdentidades(
            perfiles = IdentidadWhatsApp.presets() + personalizada,
            seleccionada = "perfil-propio"
        )
        val fusionado = WhatsAppIdentidad.fusionarPresets(estado)
        assertEquals(
            1, fusionado.perfiles.count { it.predeterminada }
        )
        assertEquals(
            "perfil-propio",
            fusionado.perfiles.first { it.predeterminada }.id
        )
        assertEquals("perfil-propio", fusionado.seleccionada)
        // Los 5 presets de fábrica están reparados y presentes.
        assertEquals(
            5, fusionado.perfiles.count { it.id.startsWith("preset-") }
        )
    }

    @Test
    fun identidadAnunciadaEsLaDelProtocolo() {
        fun identidad(nombre: String, sistema: String, tipo: String =
            IdentidadWhatsApp.TIPO_UBUNTU) = IdentidadWhatsApp(
            id = "", tipo = tipo, nombre = nombre,
            sistema = sistema, version = ""
        )
        // Aplicación conocida + sistema libre: se refleja tal cual.
        assertEquals(
            "Firefox (Mi equipo)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Firefox", "Mi equipo")
            )
        )
        assertEquals(
            "Google Chrome (Ubuntu)",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("chrome", "Ubuntu")
            )
        )
        // Nombre personalizado con sistema genérico sin tocar: se
        // anuncia solo, sin navegador delante ni Ubuntu.
        assertEquals(
            "Mi app",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Mi app", "Ubuntu")
            )
        )
        assertEquals(
            "WhatsApp Web",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("WhatsApp Web", "Baileys",
                    IdentidadWhatsApp.TIPO_BAILEYS)
            )
        )
        // Android: se ve solo el nombre del teléfono.
        assertEquals(
            "Mi teléfono",
            WhatsAppIdentidad.identidadAnunciada(
                identidad("Android", "Mi teléfono",
                    IdentidadWhatsApp.TIPO_ANDROID)
            )
        )
        // Capitalización exacta para el mapa companion de Baileys.
        assertEquals(
            "Firefox",
            WhatsAppIdentidad.normalizar(
                identidad("firefox", "Ubuntu")
            ).getOrThrow().nombre
        )
    }

    @Test
    fun identidadVaciaEsErrorVisible() {
        val sinAplicacion = IdentidadWhatsApp(
            id = "", tipo = IdentidadWhatsApp.TIPO_UBUNTU,
            nombre = "", sistema = "Ubuntu", version = ""
        )
        assertTrue(WhatsAppIdentidad.normalizar(sinAplicacion).isFailure)
        // 2.65.102: sistema vacío es válido y no se envía nada;
        // versión vacía tampoco se rellena con la del tipo.
        val sinSistema = sinAplicacion.copy(nombre = "Chrome", sistema = " ")
        val valida = WhatsAppIdentidad.normalizar(sinSistema).getOrThrow()
        assertEquals("", valida.sistema)
        assertEquals("", valida.version)
        assertEquals(
            "Google Chrome",
            WhatsAppIdentidad.identidadAnunciada(valida)
        )
        // Android: nombre forzado y teléfono obligatorio.
        val android = WhatsAppIdentidad.normalizar(
            IdentidadWhatsApp(
                id = "", tipo = IdentidadWhatsApp.TIPO_ANDROID,
                nombre = "Lo que sea", sistema = "Mi teléfono", version = "9"
            )
        ).getOrThrow()
        assertEquals("Android", android.nombre)
        assertEquals("9", android.version)
        assertEquals("Mi teléfono", android.etiqueta)
    }
}
