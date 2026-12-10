package com.dujani.soundsticker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
                fontSize = fsp(10f)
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
    val context = LocalContext.current
    var inspeccion by remember { mutableStateOf(WhatsAppFondoManager.inspeccionar(context)) }
    val alcance = rememberCoroutineScope()
    var perfil by remember { mutableStateOf(WhatsAppPerfil.leer(context)) }
    var panelPerfil by remember { mutableStateOf(false) }
    var pais by remember { mutableStateOf(WhatsAppPaises.detectar(context)) }
    var panelPais by remember { mutableStateOf(false) }
    val pedirNotificaciones = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(panelPerfil, panelPais) {
        WhatsAppFondoStore.iniciar(context)
        // Mientras hay un subpanel abierto (por ejemplo, el teclado del
        // perfil), no se refresca el estado: cada actualización recompone
        // este diálogo y produce un parpadeo visible al escribir.
        if (panelPerfil || panelPais) return@LaunchedEffect
        while (true) {
            inspeccion = WhatsAppFondoManager.inspeccionar(context)
            delay(1500)
        }
    }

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
                fontSize = fsp(10f)
            )

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("PERFIL", palette)
            Spacer(Modifier.height(4.dp))
            Text(
                "Nombre en WhatsApp → Dispositivos vinculados: ${perfil.etiqueta}",
                color = Color(palette.text),
                fontSize = fsp(11f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Se aplica la próxima vez que vincules. WhatsApp no permite " +
                    "renombrar un dispositivo que ya está vinculado.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "ELEGIR PERFIL",
                style = LabActionStyle.OUTLINE_WHITE,
                palette = palette,
                onClick = { panelPerfil = true },
                modifier = Modifier.fillMaxWidth()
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
                    "con − antes de vincular: necesita unas 65 columnas.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Si no puedes escanear tu propia pantalla, genera un código de " +
                    "8 caracteres e introdúcelo en WhatsApp → Dispositivos " +
                    "vinculados → Vincular con número de teléfono. Usa el " +
                    "número de la CUENTA PRINCIPAL. Puedes escribirlo completo " +
                    "(+52…) o elegir el país y escribir solo el número local. " +
                    "No cierres esta pantalla mientras introduces el código.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Con código, el dispositivo se identifica como Chrome (Ubuntu): " +
                    "WhatsApp rechaza los códigos de perfiles no estándar. El " +
                    "perfil elegido se usa al vincular con QR.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "PAÍS: ${pais.etiqueta}",
                style = LabActionStyle.OUTLINE_WHITE,
                palette = palette,
                onClick = { panelPais = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            CampoTexto(
                valor = telefono,
                onCambio = { telefono = it.filter { c -> c.isDigit() || c == '+' } },
                pista = "Número local o internacional (+52…)",
                palette = palette,
                tipoTeclado = KeyboardType.Phone
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Se usará ${vistaPreviaNumero(telefono, pais)}. " +
                    "La CLI confirma el E.164 exacto antes de conectar.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "GENERAR CÓDIGO",
                style = LabActionStyle.OUTLINE_GREEN,
                palette = palette,
                enabled = telefono.count { it.isDigit() } >= 6,
                onClick = {
                    val digitos = telefono.filter { it.isDigit() }
                    val comando = if (telefono.trim().startsWith("+")) {
                        "sticker whatsapp iniciar --codigo +$digitos"
                    } else {
                        "sticker whatsapp iniciar --codigo $digitos --pais ${pais.iso}"
                    }
                    onComando(comando)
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
            LabSectionLabel("SEGUNDO PLANO", palette)
            Spacer(Modifier.height(6.dp))
            Text(
                "Mantiene la sesión conectada y recibe mensajes aunque cierres " +
                    "esta app. Android exige permitir las notificaciones y " +
                    "muestra una notificación fija con el estado y un botón " +
                    "DETENER. Para máxima continuidad, concede también la " +
                    "excepción de batería en PERMISOS. Si fuerzas la detención " +
                    "desde Ajustes, el sistema la cerrará.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Estado: " + inspeccion.estado.etiqueta,
                color = Color(
                    when (inspeccion.estado) {
                        EstadoSegundoPlano.ACTIVADO -> palette.green
                        EstadoSegundoPlano.ERROR -> palette.red
                        EstadoSegundoPlano.PENDIENTE_PERMISOS -> palette.amber
                        EstadoSegundoPlano.DETENIDO -> palette.muted
                        else -> palette.accent
                    }
                ),
                fontSize = fsp(11f)
            )
            Text(
                inspeccion.detalle,
                color = Color(palette.muted),
                fontSize = fsp(9f)
            )
            Text(
                "Servicio: ${inspeccion.servicio} · Notificación: ${inspeccion.notificacion}\n" +
                    "Sesión: ${inspeccion.sesion} · Conexión: ${inspeccion.conexion}",
                color = Color(palette.muted),
                fontSize = fsp(8f),
                lineHeight = fsp(11f)
            )
            val autoarranque = remember(inspeccion.actualizado) {
                PermisosApp.autoarranqueRecibido(context)
            }
            if (inspeccion.estado == EstadoSegundoPlano.RECUPERANDO && !autoarranque) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "El sistema no ha entregado el aviso de reinicio. Si la " +
                        "conexión no vuelve sola, activa el autoarranque de la " +
                        "app en PERMISOS.",
                    color = Color(palette.amber),
                    fontSize = fsp(9f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "ACTIVAR",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    enabled = inspeccion.estado == EstadoSegundoPlano.DETENIDO ||
                        inspeccion.estado == EstadoSegundoPlano.ERROR,
                    onClick = {
                        if (
                            Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            pedirNotificaciones.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        }
                        if (!PermisosApp.bateria(context)) {
                            PermisosApp.pedirBateria(context)
                        }
                        alcance.launch {
                            inspeccion = WhatsAppFondoManager.activar(context)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                LabAction(
                    label = "DETENER",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    enabled = inspeccion.estado != EstadoSegundoPlano.DETENIDO &&
                        inspeccion.estado != EstadoSegundoPlano.DETENIENDO,
                    onClick = {
                        alcance.launch {
                            inspeccion = WhatsAppFondoManager.detener(context)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "REINICIAR",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    enabled = inspeccion.estado != EstadoSegundoPlano.DETENIENDO,
                    onClick = {
                        alcance.launch {
                            inspeccion = WhatsAppFondoManager.reiniciar(context)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                LabAction(
                    label = "DIAGNÓSTICO",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = {
                        onComando("sticker whatsapp segundo-plano diagnostico")
                    },
                    modifier = Modifier.weight(1f)
                )
            }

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
                fontSize = fsp(10f)
            )
        }
    }

    if (panelPerfil) {
        PanelPerfil(
            palette = palette,
            actual = perfil,
            onCerrar = {
                panelPerfil = false
                perfil = WhatsAppPerfil.leer(context)
            },
            onGuardado = { nuevo ->
                perfil = nuevo
                panelPerfil = false
            }
        )
    }

    if (panelPais) {
        PanelPais(
            palette = palette,
            actual = pais,
            onCerrar = { panelPais = false },
            onElegido = { elegido ->
                pais = elegido
                panelPais = false
            }
        )
    }
}

/**
 * Vista previa local del número. No sustituye a la validación real de la CLI:
 * solo enseña qué se va a enviar. México y Argentina aplican la misma regla
 * móvil que el motor Node.
 */
private fun vistaPreviaNumero(telefono: String, pais: WhatsAppPaises.Pais): String {
    val digitos = telefono.filter { it.isDigit() }
    if (digitos.isEmpty()) return "+${pais.codigo}…"
    var numero = if (telefono.trim().startsWith("+")) {
        digitos
    } else {
        val local = digitos.trimStart('0')
        pais.codigo + local
    }
    if (numero.startsWith("52") && numero.length == 12) {
        numero = "521" + numero.drop(2)
    }
    if (numero.startsWith("54") && numero.length == 12 && !numero.startsWith("549")) {
        numero = "549" + numero.drop(2)
    }
    return "+$numero"
}

/**
 * Selector de país con búsqueda. Se alimenta de assets/terminal/paises.json,
 * el mismo catálogo que usa la CLI; no hay listas duplicadas ni incompletas.
 */
@Composable
private fun PanelPais(
    palette: ThemeManager.Palette,
    actual: WhatsAppPaises.Pais,
    onCerrar: () -> Unit,
    onElegido: (WhatsAppPaises.Pais) -> Unit
) {
    val context = LocalContext.current
    val paises = remember { WhatsAppPaises.leer(context) }
    var filtro by remember { mutableStateOf("") }
    val visibles = remember(filtro, paises) {
        val texto = filtro.trim().lowercase()
        if (texto.isEmpty()) paises else paises.filter { p ->
            p.nombre.lowercase().contains(texto) ||
                p.iso.lowercase().contains(texto) ||
                p.codigo.contains(texto)
        }
    }

    LabDialog(title = "PAÍS DEL NÚMERO", palette = palette, onDismiss = onCerrar) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                "Elige el país de la cuenta principal. Se usarán +${actual.codigo} " +
                    "y el número local que escribas. También puedes cerrar esto " +
                    "y escribir el número completo con +.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(8.dp))
            CampoTexto(
                valor = filtro,
                onCambio = { filtro = it },
                pista = "Buscar país, ISO o código",
                palette = palette,
                tipoTeclado = KeyboardType.Text
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${visibles.size} países o territorios",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(4.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(visibles, key = { it.iso }) { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onElegido(p) }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            (if (p.iso == actual.iso) "● " else "○ ") + p.emoji,
                            color = Color(
                                if (p.iso == actual.iso) palette.accent else palette.muted
                            ),
                            fontSize = fsp(12f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            p.nombre,
                            color = Color(
                                if (p.iso == actual.iso) palette.accent else palette.text
                            ),
                            fontSize = fsp(12f),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "+${p.codigo}",
                            color = Color(palette.accent),
                            fontSize = fsp(12f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "CANCELAR",
                style = LabActionStyle.OUTLINE_MUTED,
                palette = palette,
                onClick = onCerrar,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Selector del nombre visible en Dispositivos vinculados. Escribe el mismo
 * perfil.json que lee el motor Node; no modifica la sesión ya vinculada.
 */
@Composable
private fun PanelPerfil(
    palette: ThemeManager.Palette,
    actual: WhatsAppPerfil.Perfil,
    onCerrar: () -> Unit,
    onGuardado: (WhatsAppPerfil.Perfil) -> Unit
) {
    val context = LocalContext.current
    var personalizar by remember { mutableStateOf(false) }
    var nombre by remember { mutableStateOf(actual.nombre) }
    var sistema by remember { mutableStateOf(actual.sistema) }
    var error by remember { mutableStateOf<String?>(null) }

    LabDialog(title = "PERFIL DEL DISPOSITIVO", palette = palette, onDismiss = onCerrar) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Elige cómo debe aparecer este dispositivo en WhatsApp → " +
                    "Dispositivos vinculados. El cambio se usa en la próxima " +
                    "vinculación.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Actual: ${actual.etiqueta}",
                color = Color(palette.text),
                fontSize = fsp(11f)
            )

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("OPCIONES", palette)
            Spacer(Modifier.height(6.dp))
            for (preset in WhatsAppPerfil.PRESETS) {
                LabAction(
                    label = preset.nombre.uppercase(),
                    style = if (
                        preset.nombre == actual.nombre &&
                        preset.sistema == actual.sistema
                    ) {
                        LabActionStyle.OUTLINE_ACCENT
                    } else {
                        LabActionStyle.OUTLINE_WHITE
                    },
                    palette = palette,
                    onClick = {
                        WhatsAppPerfil.guardar(context, preset)
                            .onSuccess(onGuardado)
                            .onFailure { error = it.message }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
            }

            Spacer(Modifier.height(8.dp))
            LabAction(
                label = if (personalizar) "OCULTAR PERSONALIZAR" else "PERSONALIZAR",
                style = LabActionStyle.OUTLINE_GREEN,
                palette = palette,
                onClick = {
                    personalizar = !personalizar
                    error = null
                    if (personalizar) {
                        nombre = actual.nombre
                        sistema = actual.sistema
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (personalizar) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nombre visible (1–40 caracteres)",
                    color = Color(palette.muted),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(4.dp))
                CampoTexto(
                    valor = nombre,
                    onCambio = { nombre = it.take(40) },
                    pista = "Mi equipo",
                    palette = palette,
                    tipoTeclado = KeyboardType.Text,
                    etiquetaPrueba = "perfil-nombre"
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Sistema que se anuncia (opcional)",
                    color = Color(palette.muted),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(4.dp))
                CampoTexto(
                    valor = sistema,
                    onCambio = { sistema = it.take(40) },
                    pista = "Ubuntu",
                    palette = palette,
                    tipoTeclado = KeyboardType.Text,
                    etiquetaPrueba = "perfil-sistema"
                )
                Spacer(Modifier.height(8.dp))
                LabAction(
                    label = "GUARDAR PERFIL",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette,
                    enabled = nombre.isNotBlank(),
                    onClick = {
                        val nuevo = WhatsAppPerfil.Perfil(
                            nombre = nombre,
                            sistema = sistema.ifBlank { nombre }
                        )
                        WhatsAppPerfil.guardar(context, nuevo)
                            .onSuccess(onGuardado)
                            .onFailure { error = it.message }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            error?.let { texto ->
                Spacer(Modifier.height(6.dp))
                Text(
                    texto,
                    color = Color(palette.red),
                    fontSize = fsp(10f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "WhatsApp combina el nombre y el sistema a su manera; el " +
                    "resultado exacto solo se ve en la lista de dispositivos " +
                    "del teléfono. No se simula ni se afirma otra cosa.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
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
    tipoTeclado: KeyboardType,
    etiquetaPrueba: String? = null
) {
    val forma = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .background(Color(palette.bg), forma)
            .then(labBorder(Color(palette.stroke), forma))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (valor.isEmpty()) {
            Text(pista, color = Color(palette.muted), fontSize = fsp(12f))
        }
        BasicTextField(
            value = valor,
            onValueChange = onCambio,
            singleLine = true,
            // Hereda familia, peso, estilo y ancho del proveedor global; el
            // campo de texto no es una excepción tipográfica.
            textStyle = androidx.compose.material3.LocalTextStyle.current.merge(
                TextStyle(
                    color = Color(palette.text),
                    fontSize = fsp(13f)
                )
            ),
            cursorBrush = SolidColor(Color(palette.accent)),
            keyboardOptions = KeyboardOptions(keyboardType = tipoTeclado),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (etiquetaPrueba != null) {
                        Modifier.testTag(etiquetaPrueba)
                    } else {
                        Modifier
                    }
                )
        )
    }
}

/**
 * Estado y solicitud de todos los permisos que usa la app. No simula nada:
 * cada botón abre el diálogo o la pantalla real del sistema y el estado se
 * vuelve a leer al regresar.
 */
@Composable
internal fun PanelPermisos(
    palette: ThemeManager.Palette,
    onCerrar: () -> Unit
) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val lanzador = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { version += 1 }

    val notificaciones = remember(version) { PermisosApp.notificaciones(context) }
    val medios = remember(version) { PermisosApp.medios(context) }
    val archivos = remember(version) { PermisosApp.todosArchivos(context) }
    val bateria = remember(version) { PermisosApp.bateria(context) }
    val autoarranque = remember(version) { PermisosApp.autoarranqueRecibido(context) }
    val faltantes = remember(version) { PermisosApp.faltantesRuntime(context) }

    LaunchedEffect(Unit) {
        while (true) {
            version += 1
            delay(1500)
        }
    }

    @Composable
    fun estado(nombre: String, concedido: Boolean) {
        Text(
            "$nombre: ${if (concedido) "CONCEDIDO" else "PENDIENTE"}",
            color = Color(if (concedido) palette.green else palette.amber),
            fontSize = fsp(10f),
            modifier = Modifier.padding(vertical = 3.dp)
        )
    }

    LabDialog(title = "PERMISOS", palette = palette, onDismiss = onCerrar) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "La app no concede permisos en silencio. Aquí se piden con " +
                    "los diálogos de Android y se muestra el estado real.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(12.dp))
            LabSectionLabel("ESTADO REAL", palette)
            Spacer(Modifier.height(4.dp))
            estado("Notificaciones", notificaciones)
            estado("Vídeos", medios)
            estado("Todos los archivos", archivos)
            estado("Batería sin restricciones", bateria)
            estado("Autoarranque del sistema", autoarranque)

            Spacer(Modifier.height(12.dp))
            LabAction(
                label = if (faltantes.isEmpty()) {
                    "PERMISOS BÁSICOS CONCEDIDOS"
                } else {
                    "PEDIR PERMISOS BÁSICOS (${faltantes.size})"
                },
                style = LabActionStyle.OUTLINE_GREEN,
                palette = palette,
                enabled = faltantes.isNotEmpty(),
                onClick = { lanzador.launch(faltantes) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (archivos) {
                    "TODOS LOS ARCHIVOS CONCEDIDOS"
                } else {
                    "CONCEDER TODOS LOS ARCHIVOS"
                },
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !archivos,
                onClick = { PermisosApp.abrirTodosArchivos(context) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (bateria) {
                    "BATERÍA SIN RESTRICCIONES"
                } else {
                    "QUITAR RESTRICCIÓN DE BATERÍA"
                },
                style = LabActionStyle.OUTLINE_AMBER,
                palette = palette,
                enabled = !bateria,
                onClick = { PermisosApp.pedirBateria(context) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (autoarranque) {
                    "AUTOARRANQUE DETECTADO"
                } else {
                    "ABRIR AJUSTES DE AUTOARRANQUE"
                },
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !autoarranque,
                onClick = { PermisosApp.abrirAutoarranque(context) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "El acceso a todos los archivos es necesario para que la " +
                    "terminal lea y escriba en /sdcard. La batería sin " +
                    "restricciones evita que Android suspenda la sesión de " +
                    "WhatsApp en segundo plano. Algunos fabricantes (Nubia/ZTE) " +
                    "solo entregan el aviso de reinicio a las apps autorizadas " +
                    "para iniciarse automáticamente: si el autoarranque sigue " +
                    "pendiente, actívalo en los ajustes del fabricante.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
        }
    }
}
