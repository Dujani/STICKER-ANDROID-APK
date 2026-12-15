package com.dujani.soundsticker

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ajustes 2.65.81: interlineado normal en texto justificado, filtros
 * en rejilla de tres columnas y reconfiguración automática solo con
 * el bot tras cancelar el destino rechazado (403).
 */
class Ajustes26581Test {

    @Test
    fun interlineadoNormalProporcionalAlTamanoReal() {
        // Texto pequeño que heredaba lineHeight global de 20 sp.
        val estilo = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
        val r = interlineadoNormal(
            textoLargo = true, fontSize = 8.5.sp,
            pedido = TextUnit.Unspecified, style = estilo
        )
        assertEquals(8.5f * 1.25f, r.value, 0.001f)
        // Interlineado explícito razonable: se respeta.
        assertEquals(
            11f,
            interlineadoNormal(true, 8.5.sp, 11.sp, estilo).value,
            0.001f
        )
        // Desproporcionado en párrafo largo: se recorta a 1,3x.
        assertEquals(
            8.5f * 1.3f,
            interlineadoNormal(true, 8.5.sp, 20.sp, estilo).value,
            0.001f
        )
    }

    @Test
    fun parrafosSinLineasEnBlanco() {
        val largo = "Primera parte del texto largo de la interfaz " +
            "que ocupa varias lineas completas.\n\n\nSegunda parte " +
            "tambien larga para superar el minimo de parrafo."
        val r = compactarParrafos(largo)
        assertFalse(r.contains("\n\n"))
        assertTrue(r.contains("completas.\nSegunda"))
        // Texto corto: intacto.
        assertEquals("CORTO\n\nCORTO", compactarParrafos("CORTO\n\nCORTO"))
    }

    @Test
    fun filtrosEnTresColumnasUniformes() {
        val gravedad = listOf("TODAS") +
            GravedadDiagnostico.entries.map { it.etiqueta }
        val filasG = filasDeTres(gravedad)
        assertEquals(2, filasG.size)
        assertTrue(filasG.all { it.size == 3 })
        assertTrue(gravedad.contains("INFORMATIVO"))
        val tipo = listOf("TODOS") +
            TipoHallazgo.entries.map { it.etiqueta }
        val filasT = filasDeTres(tipo)
        assertEquals(2, filasT.size)
        assertTrue(filasT.all { it.size == 3 })
        assertTrue(tipo.contains("ANOMALÍA"))
        assertTrue(tipo.contains("VULNERABILIDAD CONFIRMADA"))
    }

    @Test
    fun destinoRechazado403SeDetectaYEnviadoNo() {
        assertTrue(
            TelegramBot.destinoRechazado(
                "FALLO: EL BOT YA NO ESTÁ EN ESE GRUPO O CANAL " +
                    "(403): VUELVE A AGREGARLO COMO ADMINISTRADOR. " +
                    "NO SE GUARDÓ NADA."
            )
        )
        assertFalse(
            TelegramBot.destinoRechazado(
                "ENVIADO AL BOT · 3 INFORME(S) · 2026-12-15 02:30"
            )
        )
        assertFalse(TelegramBot.destinoRechazado("SIN RED"))
    }

    @Test
    fun candidatosExcluyenElChatViejoYPriorizanElPrivado() {
        val chats = listOf(
            TelegramBot.ChatInfo(-100, "LABORATORIO DE STICKERS", "channel"),
            TelegramBot.ChatInfo(-200, "GRUPO", "supergroup"),
            TelegramBot.ChatInfo(777, "DUJANI", "private")
        )
        val r = ReconfiguracionAutomatica.candidatos(chats, -100)
        assertEquals(listOf(777L, -200L), r.map { it.id })
    }

    @Test
    fun configuradoConBotSinChatTrasCancelarDestino() {
        val config = ConfigTelegram(
            botId = 123, botUsername = "LaboratoriodestickersBot",
            chatId = 0, chatTitulo = "",
            tokenIv = "iv", tokenCifrado = "cifrado",
            rutaPrincipalServicio = true,
            ultimoEstado = "ENVIADO AL BOT · 1 INFORME(S)"
        )
        assertTrue(config.hayToken)
        assertTrue(config.configurado)
        assertFalse(config.directoVigente)
        assertFalse(ReconfiguracionAutomatica.necesaria(config))
        // Con el fallo viejo guardado sí hace falta reconfigurar.
        assertTrue(
            ReconfiguracionAutomatica.necesaria(
                config.copy(
                    chatId = -100, rutaPrincipalServicio = false,
                    ultimoEstado = "FALLO: (403) NO SE GUARDÓ NADA"
                )
            )
        )
    }

    @Test
    fun textoUltimoEnvioFormatoExacto() {
        val r = TelegramBot.textoUltimoEnvio(7, 1_700_000_000_000L)
        assertTrue(r.startsWith("ENVIADO · INFORMES: "))
        assertTrue(r.endsWith(" · CONFIGURACIÓN: ENVIADO"))
    }
}
