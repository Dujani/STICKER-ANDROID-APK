package com.dujani.soundsticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Formato de informes: titular destacado + bloque citado de puntos
 * clave y log completo TXT adjunto, con filtrado de secretos.
 */
class FormatoInformeTest {

    private fun informe() = ColaInformes.InformeEncolado(
        clave = "node|NODE_FALLO",
        gravedad = GravedadDiagnostico.ALTO,
        resumen = "[ALTO] Node.js integrado: no responde (error operativo)",
        informeComprensible = """
            Apartado: Node.js integrado
            Problema: El motor <Node> no responde
            Descripción: Se detectó un fallo & no arrancó.
            Causa probable (hipótesis): Entorno dañado.
            Gravedad: ALTO · Tipo: ERROR OPERATIVO
            Consecuencias: WhatsApp en segundo plano no puede enviar.
            Componente: motor integrado
            Fecha: 2026-12-15 01:31:00
            Recomendación: Reextraer el entorno desde Diagnóstico.
            Estado: ABIERTO
        """.trimIndent(),
        registroTecnico = "Código: NODE_FALLO\nEvidencia: salida 1",
        creadoMs = 1_000L,
        ocurrencias = 3
    )

    @Test
    fun resumen_titularYBloqueCitadoConPuntos() {
        val html = FormatoInforme.resumenHtml(informe())
        assertTrue(html.startsWith("<b><i>El motor &lt;Node&gt; no responde</i></b>"))
        assertTrue(html.contains("<blockquote>"))
        assertTrue(html.contains("- <b>Detectado:</b> Se detectó un fallo &amp; no arrancó."))
        assertTrue(html.contains("- <b>Apartado:</b> Node.js integrado"))
        assertTrue(html.contains("- <b>Gravedad:</b> ALTO · Tipo: ERROR OPERATIVO"))
        assertTrue(html.contains("- <b>Estado:</b> ABIERTO"))
        assertTrue(html.contains("- <b>Acción:</b> Reextraer el entorno"))
        assertTrue(html.contains("- <b>Ocurrencias agrupadas:</b> 3"))
        assertTrue(html.endsWith("</blockquote>"))
        assertTrue(html.length <= 4096)
    }

    @Test
    fun logTxt_completoYFiltrado() {
        val conSecreto = informe().copy(
            registroTecnico = "token 123456789:AAEabcdefghijklmnopqrstuvwxyz0123"
        )
        val log = FormatoInforme.logTxt(listOf(conSecreto), 1_000L)
        assertTrue(log.contains("Log completo de informes"))
        assertTrue(log.contains("RESUMEN"))
        assertTrue(log.contains("REGISTRO TÉCNICO"))
        assertTrue(log.contains("Problema: El motor <Node> no responde"))
        assertFalse(log.contains("AAEabc"))
        assertTrue(FormatoInforme.nombreDocumento(0L).endsWith(".txt"))
    }

    @Test
    fun lote_resumenesHtmlRegistrosYDocumento() {
        val lote = ColaInformes.agruparLote(
            listOf(informe()), true, 0, ultimoEnvioMs = 0, ahoraMs = 10_000L
        )
        assertEquals(2, lote.mensajes.size)
        assertEquals(listOf(true, false), lote.esHtml)
        assertTrue(lote.mensajes[1].startsWith("REGISTRO TÉCNICO"))
        assertTrue(lote.documentoNombre.endsWith(".txt"))
        assertTrue(lote.documentoTxt.contains("NODE_FALLO"))
    }

    @Test
    fun planV2_conservaHtmlYDocumento() {
        val plan = ColaInformes.PlanEnvio(
            claves = listOf("node|NODE_FALLO"),
            mensajes = listOf("<b><i>titular</i></b>", "REGISTRO TÉCNICO\nx"),
            mensajeActual = 1,
            creadoMs = 42L,
            esHtml = listOf(true, false),
            documentoNombre = "informe-20261215-013100.txt",
            documentoTxt = "log completo\ncon saltos",
            documentoEnviado = false
        )
        val recuperado = ColaInformes.deserializarPlan(
            ColaInformes.serializarPlan(plan)
        )
        assertEquals(plan, recuperado)
        assertFalse(recuperado!!.terminado)
        assertTrue(
            plan.copy(mensajeActual = 2, documentoEnviado = true).terminado
        )
    }
}
