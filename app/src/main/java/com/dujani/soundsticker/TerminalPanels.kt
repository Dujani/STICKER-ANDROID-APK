package com.dujani.soundsticker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Paneles visuales de la terminal. Reutilizan LabDialog, LabAction y
 * LabSectionLabel para conservar la identidad visual del panel principal.
 *
 * Cada acción escribe o ejecuta un comando real de la CLI: no hay botones
 * decorativos ni resultados simulados.
 */

private class Accion(
    val etiqueta: String,
    val comando: String,
    val ejecutar: Boolean = false
)

private val GRUPOS_DE_COMANDOS: List<Pair<String, List<Accion>>> = listOf(
    "AYUDA Y ENTORNO" to listOf(
        Accion("AYUDA GENERAL", "sticker ayuda", true),
        Accion("AYUDA DE AUDIO", "sticker ayuda audio", true),
        Accion("AYUDA DE VÍDEO", "sticker ayuda video", true),
        Accion("AYUDA DE ENVÍO", "sticker ayuda enviar", true),
        Accion("AYUDA DE WHATSAPP", "sticker ayuda whatsapp", true),
        Accion("AYUDA DE TEXTOS", "sticker ayuda texto", true),
        Accion("DIAGNÓSTICO", "sticker diagnostico", true)
    ),
    "ANÁLISIS" to listOf(
        Accion("ANALIZAR AUDIO", "sticker audio analizar "),
        Accion("ANALIZAR VÍDEO", "sticker video analizar ")
    ),
    "CONVERSIÓN" to listOf(
        Accion("EXTRAER AUDIO", "sticker audio extraer "),
        Accion("CONVERTIR A OPUS", "sticker audio convertir --formato opus "),
        Accion(
            "CONVERTIR A WEBP",
            "sticker video convertir --formato webp --duracion 10 "
        )
    ),
    "CREACIÓN" to listOf(
        Accion("CREAR DESDE VÍDEO", "sticker audio crear --duracion 10 --video "),
        Accion(
            "CREAR CON AUDIO PROPIO",
            "sticker audio crear --video VIDEO.mp4 --audio AUDIO.mp3 --duracion 10"
        ),
        Accion(
            "LOTE: AUDIO POR STICKER",
            "sticker audio lote --video VIDEO.mp4 --audio-dir CARPETA --duracion 5"
        ),
        Accion("PREVISUALIZAR", "sticker audio previsualizar", true),
        Accion("VALIDAR", "sticker audio validar", true),
        Accion("INFORME DE CALIDAD", "sticker audio informe-calidad", true)
    ),
    "ENVÍO" to listOf(
        Accion("ENVIAR A CHAT", "sticker audio enviar --chat "),
        Accion("ENVIAR A GRUPO", "sticker audio enviar --grupo ")
    ),
    "CONTROL" to listOf(
        Accion("ESTADO DE AUDIO", "sticker audio estado", true),
        Accion("REGISTROS", "sticker audio registros", true),
        Accion("CANCELAR TAREA", "sticker audio cancelar ")
    ),
    "WHATSAPP" to listOf(
        Accion("VINCULAR CON QR", "sticker whatsapp iniciar", true),
        Accion("VINCULAR CON CÓDIGO", "sticker whatsapp iniciar --codigo "),
        Accion("ESTADO DE WHATSAPP", "sticker whatsapp estado", true),
        Accion("GRUPOS DISPONIBLES", "sticker whatsapp grupos", true),
        Accion(
            "ENVIAR ARCHIVO",
            "sticker whatsapp enviar --chat NUMERO --archivo ARCHIVO.webp"
        ),
        Accion(
            "ENVIAR SOUND STICKER",
            "sticker whatsapp enviar-audio --video VIDEO.mp4 --chat NUMERO --duracion 5"
        ),
        Accion(
            "ENVIAR LOTE DE SOUND STICKERS",
            "sticker whatsapp enviar-lote --destino CARPETA --chat NUMERO"
        ),
        Accion("CERRAR SESIÓN", "sticker whatsapp cerrar")
    ),
    "TEXTOS" to listOf(
        Accion("EXTRAER TEXTOS DEL PACK", "sticker texto extraer "),
        Accion("TEXTOS DE UNA CARPETA", "sticker texto lote "),
        Accion("AYUDA DE TEXTOS", "sticker ayuda texto", true)
    )
)

/**
 * Comandos que ofrece el panel, en orden. Se expone para la prueba de
 * consistencia que verifica que todos existen en la ayuda real de la CLI.
 */
fun comandosDelPanel(): List<String> =
    GRUPOS_DE_COMANDOS.flatMap { (_, acciones) -> acciones.map { it.comando } }

@Composable
internal fun PanelComandos(
    palette: ThemeManager.Palette,
    onCerrar: () -> Unit,
    onAccion: (comando: String, ejecutar: Boolean) -> Unit
) {
    LabDialog(title = "COMANDOS", palette = palette, onDismiss = onCerrar) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Cian: se ejecuta al tocar. Blanco: se escribe en la consola " +
                    "para que completes la ruta o el destino antes de pulsar " +
                    "Enter.",
                color = Color(palette.muted),
                fontSize = 10.sp
            )
            for ((titulo, acciones) in GRUPOS_DE_COMANDOS) {
                Spacer(Modifier.height(12.dp))
                LabSectionLabel(titulo, palette)
                Spacer(Modifier.height(6.dp))
                for (accion in acciones) {
                    LabAction(
                        label = accion.etiqueta,
                        style = if (accion.ejecutar) {
                            LabActionStyle.OUTLINE_ACCENT
                        } else {
                            LabActionStyle.OUTLINE_WHITE
                        },
                        palette = palette,
                        onClick = { onAccion(accion.comando, accion.ejecutar) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
internal fun PanelWhatsApp(
    palette: ThemeManager.Palette,
    onCerrar: () -> Unit,
    onComando: (String) -> Unit,
    onCancelar: () -> Unit
) {
    var telefono by remember { mutableStateOf("") }
    var destino by remember { mutableStateOf("") }

    LabDialog(title = "WHATSAPP", palette = palette, onDismiss = onCerrar) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "La vinculación crea un dispositivo secundario, igual que " +
                    "WhatsApp Web. Tu sesión principal del teléfono no se cierra.",
                color = Color(palette.muted),
                fontSize = 10.sp
            )

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("VINCULAR", palette)
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "VINCULAR CON QR",
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                onClick = { onComando("sticker whatsapp iniciar") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "El QR se dibuja en la consola. Si se corta, reduce la letra " +
                    "con A− antes de vincular: necesita unas 65 columnas.",
                color = Color(palette.muted),
                fontSize = 10.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Si no puedes escanear tu propia pantalla, genera un código de " +
                    "8 caracteres e introdúcelo en WhatsApp → Dispositivos " +
                    "vinculados → Vincular con número de teléfono. Usa el " +
                    "número de la cuenta principal (prefijo del país, sin 0). " +
                    "No cierres esta pantalla mientras introduces el código.",
                color = Color(palette.muted),
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))
            CampoTexto(
                valor = telefono,
                onCambio = { telefono = it.filter { c -> c.isDigit() || c == '+' } },
                pista = "Número con prefijo del país",
                palette = palette,
                tipoTeclado = KeyboardType.Phone
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "GENERAR CÓDIGO",
                style = LabActionStyle.OUTLINE_GREEN,
                palette = palette,
                enabled = telefono.count { it.isDigit() } >= 8,
                onClick = {
                    val numero = telefono.filter { it.isDigit() }
                    onComando("sticker whatsapp iniciar --codigo $numero")
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("SESIÓN", palette)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "ESTADO",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = { onComando("sticker whatsapp estado") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                LabAction(
                    label = "GRUPOS",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = { onComando("sticker whatsapp grupos") },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "CANCELAR VINCULACIÓN (CTRL+C)",
                style = LabActionStyle.OUTLINE_AMBER,
                palette = palette,
                onClick = onCancelar,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("ENVIAR EL ÚLTIMO STICKER", palette)
            Spacer(Modifier.height(6.dp))
            CampoTexto(
                valor = destino,
                onCambio = { destino = it },
                pista = "Número, JID o nombre del grupo",
                palette = palette,
                tipoTeclado = KeyboardType.Text
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "A CHAT",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    enabled = destino.isNotBlank(),
                    onClick = {
                        onComando("sticker audio enviar --chat ${destino.trim()}")
                    },
                    modifier = Modifier.weight(1f)
                )
                LabAction(
                    label = "A GRUPO",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    enabled = destino.isNotBlank(),
                    onClick = {
                        onComando("sticker audio enviar --grupo ${destino.trim()}")
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            LabAction(
                label = "CERRAR SESIÓN DE ESTE DISPOSITIVO",
                style = LabActionStyle.OUTLINE_RED,
                palette = palette,
                onClick = { onComando("sticker whatsapp cerrar") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Cerrar la sesión solo afecta a este dispositivo; el teléfono " +
                    "sigue con su sesión principal.",
                color = Color(palette.muted),
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun CampoTexto(
    valor: String,
    onCambio: (String) -> Unit,
    pista: String,
    palette: ThemeManager.Palette,
    tipoTeclado: KeyboardType
) {
    val forma = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .background(Color(palette.bg), forma)
            .border(1.dp, Color(palette.stroke), forma)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (valor.isEmpty()) {
            Text(pista, color = Color(palette.muted), fontSize = 12.sp)
        }
        BasicTextField(
            value = valor,
            onValueChange = onCambio,
            singleLine = true,
            textStyle = TextStyle(color = Color(palette.text), fontSize = 13.sp),
            cursorBrush = SolidColor(Color(palette.accent)),
            keyboardOptions = KeyboardOptions(keyboardType = tipoTeclado),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
