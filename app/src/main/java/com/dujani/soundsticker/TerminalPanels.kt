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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
        Accion("CONVERTIR A OPUS", "sticker audio convertir ARCHIVO --formato opus"),
        Accion(
            "CONVERTIR A WEBP",
            "sticker video convertir ARCHIVO --formato webp --duracion 10"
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
    val context = LocalContext.current
    var inspeccion by remember { mutableStateOf(WhatsAppFondoManager.inspeccionar(context)) }
    val alcance = rememberCoroutineScope()
    var identidades by remember { mutableStateOf(WhatsAppIdentidad.leer(context)) }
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
            // E/S fuera del hilo de UI (86).
            val nueva = withContext(Dispatchers.IO) {
                WhatsAppFondoManager.inspeccionar(context) to
                    WhatsAppIdentidad.leer(context)
            }
            inspeccion = nueva.first
            identidades = nueva.second
            delay(3000)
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
            // Reactivo: se relee en cada refresco del panel, no una sola vez.
            val modoOffline = remember(inspeccion.actualizado) {
                ModoOperacion.esOffline(context)
            }
            if (modoOffline) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "MODO OFFLINE: vincular, enviar y comprobar actualizaciones " +
                        "requieren conexión a Internet. El resto de funciones locales " +
                        "sigue disponible sin cambios.",
                    color = Color(palette.amber),
                    fontSize = fsp(9.5f)
                )
            }

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("IDENTIDAD", palette)
            Spacer(Modifier.height(4.dp))
            Text(
                "Elegida: ${identidades.actual.etiqueta} · ${identidades.actual.tipoLegible}",
                color = Color(palette.text),
                fontSize = fsp(11f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (identidades.actual.predeterminada)
                    "Es la identidad predeterminada. Se materializa en perfil.json " +
                        "al abrir este panel y al vincular con QR."
                else
                    "Se materializa en perfil.json al vincular con QR. WhatsApp no " +
                        "permite renombrar un dispositivo ya vinculado.",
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
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "APLICAR AHORA",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    onClick = {
                        runCatching {
                            WhatsAppIdentidad.sincronizar(context)
                            identidades = WhatsAppIdentidad.leer(context)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                LabAction(
                    label = "RESTAURAR",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = {
                        WhatsAppIdentidad.restaurar(context)
                            .onSuccess { identidades = it }
                            .onFailure {
                                identidades = WhatsAppIdentidad.leer(context)
                            }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("VINCULAR", palette)
            Spacer(Modifier.height(6.dp))
            var confirmarVincular by remember { mutableStateOf(false) }
            var confirmarCerrar by remember { mutableStateOf(false) }
            var avisoPanel by remember { mutableStateOf<String?>(null) }
            if (avisoPanel != null) {
                Text(
                    avisoPanel!!,
                    color = Color(palette.red),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(6.dp))
            }
            LabAction(
                label = "VINCULAR CON QR",
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !modoOffline,
                onClick = {
                    // Con sesión/fondo activo, vincular de nuevo se confirma.
                    if (inspeccion.estado == EstadoSegundoPlano.ACTIVADO ||
                        inspeccion.sesion.contains("vinculad", true)
                    ) {
                        confirmarVincular = true
                    } else {
                        runCatching {
                            WhatsAppIdentidad.sincronizar(context)
                            identidades = WhatsAppIdentidad.leer(context)
                        }.onFailure {
                            avisoPanel = "No se pudo sincronizar la identidad: " +
                                (it.message ?: it.javaClass.simpleName)
                        }
                        onComando("sticker whatsapp iniciar")
                    }
                },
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
                enabled = !modoOffline &&
                    telefono.count { it.isDigit() } >= 6,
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
            LabAction(
                label = "CERRAR SESIÓN DE ESTE DISPOSITIVO",
                style = LabActionStyle.OUTLINE_RED,
                palette = palette,
                onClick = { confirmarCerrar = true },
                modifier = Modifier.fillMaxWidth()
            )
            if (confirmarVincular) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Ya hay una sesión o el fondo está activo. Vincular de " +
                        "nuevo puede sustituir la sesión de este dispositivo. " +
                        "¿Continuar?",
                    color = Color(palette.amber),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    LabAction(
                        label = "SÍ, VINCULAR",
                        style = LabActionStyle.OUTLINE_AMBER,
                        palette = palette,
                        onClick = {
                            confirmarVincular = false
                            runCatching {
                                WhatsAppIdentidad.sincronizar(context)
                                identidades = WhatsAppIdentidad.leer(context)
                            }.onFailure {
                                avisoPanel = "No se pudo sincronizar la " +
                                    "identidad: " +
                                    (it.message ?: it.javaClass.simpleName)
                            }
                            onComando("sticker whatsapp iniciar")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    LabAction(
                        label = "CANCELAR",
                        style = LabActionStyle.OUTLINE_WHITE,
                        palette = palette,
                        onClick = { confirmarVincular = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (confirmarCerrar) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Se cerrará la sesión de WhatsApp de ESTE dispositivo" +
                        (if (inspeccion.estado ==
                                EstadoSegundoPlano.ACTIVADO
                        ) {
                            " y el fondo dejará de recibir mensajes"
                        } else {
                            ""
                        }) +
                        ". Habrá que vincular de nuevo. ¿Continuar?",
                    color = Color(palette.red),
                    fontSize = fsp(10f)
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    LabAction(
                        label = "SÍ, CERRAR SESIÓN",
                        style = LabActionStyle.OUTLINE_RED,
                        palette = palette,
                        onClick = {
                            confirmarCerrar = false
                            onComando("sticker whatsapp cerrar")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    LabAction(
                        label = "CANCELAR",
                        style = LabActionStyle.OUTLINE_WHITE,
                        palette = palette,
                        onClick = { confirmarCerrar = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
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
            estadoInicial = identidades,
            onCerrar = {
                panelPerfil = false
                identidades = WhatsAppIdentidad.leer(context)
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
 * Administración de identidades. DataStore es el origen de verdad; cada
 * cambio que afecta a la identidad en uso materializa `perfil.json` para el
 * motor Node. No toca la sesión ya vinculada.
 */
@Composable
private fun PanelPerfil(
    palette: ThemeManager.Palette,
    estadoInicial: EstadoIdentidades,
    onCerrar: () -> Unit
) {
    val context = LocalContext.current
    var estado by remember { mutableStateOf(estadoInicial) }
    var editando by remember { mutableStateOf<IdentidadWhatsApp?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarBorrado by remember { mutableStateOf<String?>(null) }

    fun refrescar() {
        estado = WhatsAppIdentidad.leer(context)
    }

    LabDialog(title = "IDENTIDAD DE WHATSAPP", palette = palette, onDismiss = onCerrar) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "TRES COSAS DISTINTAS\n" +
                    "· Configurada: lo que elige esta pantalla.\n" +
                    "· Enviada al vincular: la tupla real que usó el motor.\n" +
                    "· Confirmada: solo se ve en el teléfono → Dispositivos " +
                    "vinculados. Aquí no se simula.",
                color = Color(palette.muted),
                fontSize = fsp(9f),
                lineHeight = fsp(13f)
            )

            val editor = editando
            if (editor == null) {
                Spacer(Modifier.height(10.dp))
                LabSectionLabel("EN USO", palette)
                Spacer(Modifier.height(4.dp))
                Text(
                    estado.actual.etiqueta,
                    color = Color(palette.accent),
                    fontSize = fsp(13f)
                )
                Text(
                    "${estado.actual.tipoLegible} · perfil.json sincronizado",
                    color = Color(palette.muted),
                    fontSize = fsp(10f)
                )

                Spacer(Modifier.height(12.dp))
                LabSectionLabel("PERFILES (${estado.perfiles.size})", palette)
                Spacer(Modifier.height(6.dp))
                for (perfil in estado.perfiles) {
                    val enUso = perfil.id == estado.actual.id
                    val pendienteBorrar = confirmarBorrado == perfil.id
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                labBorder(
                                    Color(
                                        if (enUso) palette.accent
                                        else palette.stroke
                                    ),
                                    RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
                                )
                            )
                            .padding(10.dp)
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                perfil.etiqueta,
                                color = Color(palette.text),
                                fontSize = fsp(11.5f)
                            )
                            Text(
                                buildString {
                                    append(perfil.tipoLegible)
                                    if (perfil.version.isNotBlank()) {
                                        append(" · v").append(perfil.version)
                                    }
                                    if (enUso) append(" · EN USO")
                                    if (perfil.predeterminada) append(" · PREDETERMINADA")
                                },
                                color = Color(
                                    if (enUso) palette.accent else palette.muted
                                ),
                                fontSize = fsp(9f)
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth()) {
                                LabAction(
                                    label = if (enUso) "EN USO" else "USAR",
                                    style = if (enUso) {
                                        LabActionStyle.OUTLINE_GREEN
                                    } else {
                                        LabActionStyle.OUTLINE_ACCENT
                                    },
                                    palette = palette,
                                    compact = true,
                                    enabled = !enUso,
                                    onClick = {
                                        WhatsAppIdentidad.seleccionar(context, perfil.id)
                                            .onSuccess {
                                                refrescar()
                                                error = null
                                            }
                                            .onFailure { error = it.message }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(4.dp))
                                LabAction(
                                    label = "EDITAR",
                                    style = LabActionStyle.OUTLINE_WHITE,
                                    palette = palette,
                                    compact = true,
                                    onClick = {
                                        editando = perfil
                                        error = null
                                        confirmarBorrado = null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(4.dp))
                                LabAction(
                                    label = "COPIAR",
                                    style = LabActionStyle.OUTLINE_MUTED,
                                    palette = palette,
                                    compact = true,
                                    onClick = {
                                        WhatsAppIdentidad.duplicar(context, perfil.id)
                                            .onSuccess {
                                                refrescar()
                                                error = null
                                            }
                                            .onFailure { error = it.message }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(Modifier.fillMaxWidth()) {
                                LabAction(
                                    label = if (perfil.predeterminada) {
                                        "PREDETERMINADA"
                                    } else {
                                        "HACER PREDETERMINADA"
                                    },
                                    style = LabActionStyle.OUTLINE_AMBER,
                                    palette = palette,
                                    compact = true,
                                    enabled = !perfil.predeterminada,
                                    onClick = {
                                        WhatsAppIdentidad.predeterminar(context, perfil.id)
                                            .onSuccess {
                                                refrescar()
                                                error = null
                                            }
                                            .onFailure { error = it.message }
                                    },
                                    modifier = Modifier.weight(1.35f)
                                )
                                Spacer(Modifier.width(4.dp))
                                LabAction(
                                    label = if (pendienteBorrar) {
                                        "CONFIRMAR BORRAR"
                                    } else {
                                        "ELIMINAR"
                                    },
                                    style = LabActionStyle.OUTLINE_RED,
                                    palette = palette,
                                    compact = true,
                                    enabled = estado.perfiles.size > 1,
                                    onClick = {
                                        if (!pendienteBorrar) {
                                            confirmarBorrado = perfil.id
                                            error = null
                                        } else {
                                            confirmarBorrado = null
                                            WhatsAppIdentidad.eliminar(context, perfil.id)
                                                .onSuccess {
                                                    refrescar()
                                                    error = null
                                                }
                                                .onFailure { error = it.message }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                LabAction(
                    label = "CREAR IDENTIDAD",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    onClick = {
                        val base = IdentidadWhatsApp.POR_DEFECTO
                        editando = base.copy(
                            id = "",
                            nombre = "Chrome",
                            sistema = "Ubuntu",
                            version = IdentidadWhatsApp.VERSION_UBUNTU,
                            predeterminada = false
                        )
                        error = null
                        confirmarBorrado = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                LabAction(
                    label = "RESTAURAR PRESETS DE FÁBRICA",
                    style = LabActionStyle.OUTLINE_AMBER,
                    palette = palette,
                    onClick = {
                        WhatsAppIdentidad.restaurar(context)
                            .onSuccess {
                                estado = it
                                error = null
                                confirmarBorrado = null
                            }
                            .onFailure { error = it.message }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                EditorIdentidad(
                    palette = palette,
                    inicial = editor,
                    esNueva = editor.id.isBlank(),
                    onCancelar = {
                        editando = null
                        error = null
                    },
                    onGuardar = { candidato ->
                        val eraNueva = candidato.id.isBlank()
                        WhatsAppIdentidad.guardar(context, candidato)
                            .onSuccess { guardado ->
                                if (eraNueva) {
                                    WhatsAppIdentidad.seleccionar(
                                        context, guardado.id
                                    ).onFailure { error = it.message }
                                }
                                editando = null
                                error = null
                                refrescar()
                            }
                            .onFailure { error = it.message }
                    }
                )
            }

            error?.let { texto ->
                Spacer(Modifier.height(6.dp))
                Text(texto, color = Color(palette.red), fontSize = fsp(10f))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "WhatsApp combina la aplicación y el sistema a su manera. El " +
                    "nombre solo se fija al vincular y no se puede renombrar " +
                    "después desde este dispositivo.",
                color = Color(palette.muted),
                fontSize = fsp(9f)
            )
        }
    }
}

/** Editor avanzado de una identidad. Valida antes de escribir. */
@Composable
private fun EditorIdentidad(
    palette: ThemeManager.Palette,
    inicial: IdentidadWhatsApp,
    esNueva: Boolean,
    onCancelar: () -> Unit,
    onGuardar: (IdentidadWhatsApp) -> Unit
) {
    var tipo by remember { mutableStateOf(inicial.tipo) }
    var nombre by remember { mutableStateOf(inicial.nombre) }
    var sistema by remember { mutableStateOf(inicial.sistema) }
    var version by remember { mutableStateOf(inicial.version) }

    fun cambiarTipo(nuevo: String) {
        tipo = nuevo
        val base = IdentidadWhatsApp.presets().firstOrNull { it.tipo == nuevo }
        nombre = base?.nombre ?: nombre
        sistema = base?.sistema ?: sistema
        version = base?.version ?: version
    }

    val candidato = inicial.copy(
        tipo = tipo,
        nombre = if (tipo == IdentidadWhatsApp.TIPO_ANDROID) "Android" else nombre,
        sistema = sistema,
        version = version
    )

    Spacer(Modifier.height(10.dp))
    LabSectionLabel(if (esNueva) "NUEVA IDENTIDAD" else "EDITAR IDENTIDAD", palette)
    Spacer(Modifier.height(6.dp))
    Text(
        "Tipo de plataforma (decide el PlatformType que recibe WhatsApp)",
        color = Color(palette.muted),
        fontSize = fsp(9f)
    )
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth()) {
        for (opcion in IdentidadWhatsApp.TIPOS) {
            Box(Modifier.weight(1f)) {
                LabChip(
                    label = opcion.uppercase(),
                    selected = tipo == opcion,
                    palette = palette,
                    color = Color(palette.accent),
                    onClick = { cambiarTipo(opcion) }
                )
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    if (tipo == IdentidadWhatsApp.TIPO_ANDROID) {
        Text(
            "Nombre del teléfono (se verá como «Android (nombre)»)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = sistema,
            onCambio = { sistema = it.take(WhatsAppIdentidad.MAX_TEXTO) },
            pista = "Mi teléfono",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-dispositivo"
        )
    } else {
        Text(
            "Aplicación (Chrome, Edge, Safari, WhatsApp Web…)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = nombre,
            onCambio = { nombre = it.take(WhatsAppIdentidad.MAX_TEXTO) },
            pista = "Chrome",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-aplicacion"
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Sistema mostrado (Ubuntu, Windows, Mac OS…)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = sistema,
            onCambio = { sistema = it.take(WhatsAppIdentidad.MAX_TEXTO) },
            pista = "Ubuntu",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-sistema"
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Versión anunciada (opcional)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = version,
            onCambio = { version = it.take(WhatsAppIdentidad.MAX_VERSION) },
            pista = IdentidadWhatsApp.VERSION_UBUNTU,
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-version"
        )
    }

    Spacer(Modifier.height(10.dp))
    Text(
        "Vista previa: ${WhatsAppIdentidad.vistaPrevia(candidato)}",
        color = Color(palette.accent),
        fontSize = fsp(11f)
    )
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth()) {
        LabAction(
            label = "GUARDAR",
            style = LabActionStyle.OUTLINE_ACCENT,
            palette = palette,
            onClick = { onGuardar(candidato) },
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        LabAction(
            label = "CANCELAR",
            style = LabActionStyle.OUTLINE_WHITE,
            palette = palette,
            onClick = onCancelar,
            modifier = Modifier.weight(1f)
        )
    }
}


/**
 * PERSONALIZAR: nombre que aparece en el prompt de la terminal
 * («<nombre>>»). Vacío o RESTABLECER vuelve a «sticker». El nombre se
 * valida para que el prompt sea seguro en el shell: letras, números,
 * espacios y «. _ -», máximo 24 caracteres.
 */
@Composable
internal fun PanelPersonalizarPrompt(
    palette: ThemeManager.Palette,
    nombreActual: String,
    onCerrar: () -> Unit,
    onGuardar: (String) -> Unit
) {
    var nombre by remember { mutableStateOf(nombreActual) }
    var error by remember { mutableStateOf<String?>(null) }
    val limpio = nombre.trim().replace(Regex("\\s+"), " ")
    LabDialog(title = "PERSONALIZAR", palette = palette, onDismiss = onCerrar) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                "Nombre que aparecerá en la terminal, antes del símbolo >.",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(10.dp))
            CampoTexto(
                valor = nombre,
                onCambio = { nombre = it; error = null },
                pista = "sticker",
                palette = palette,
                tipoTeclado = KeyboardType.Text
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Vista previa: ${limpio.ifEmpty { "sticker" }}> ",
                color = Color(palette.accent),
                fontSize = fsp(11f)
            )
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = Color(palette.red), fontSize = fsp(10f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "GUARDAR",
                    style = LabActionStyle.OUTLINE_ACCENT,
                    palette = palette,
                    onClick = {
                        when {
                            limpio.isEmpty() -> onGuardar("sticker")
                            limpio.length > 24 -> error =
                                "El nombre puede tener hasta 24 caracteres."
                            !limpio.all {
                                it.isLetterOrDigit() || it in " ._-"
                            } -> error =
                                "Usa solo letras, números, espacios y . _ -"
                            else -> onGuardar(limpio)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                LabAction(
                    label = "RESTABLECER",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = { onGuardar("sticker") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                LabAction(
                    label = "CANCELAR",
                    style = LabActionStyle.OUTLINE_WHITE,
                    palette = palette,
                    onClick = onCerrar,
                    modifier = Modifier.weight(1f)
                )
            }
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
    val forma = RoundedCornerShape((10f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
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
    val contactos = remember(version) { PermisosApp.contactos(context) }
    val instalar = remember(version) { PermisosApp.instalar(context) }
    val shizuku = remember(version) {
        ShizukuEngine.instalado(context) && ShizukuEngine.permisoConcedido()
    }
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
            estado("Contactos (destinatarios)", contactos)
            estado("Instalar actualizaciones", instalar)
            estado("Shizuku", shizuku)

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
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (instalar) {
                    "INSTALAR ACTUALIZACIONES CONCEDIDO"
                } else {
                    "PERMITIR INSTALAR ACTUALIZACIONES"
                },
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                enabled = !instalar,
                onClick = { PermisosApp.abrirInstalar(context) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (shizuku) {
                    "SHIZUKU CONCEDIDO"
                } else {
                    "ABRIR SHIZUKU (PERMISO)"
                },
                style = LabActionStyle.OUTLINE_AMBER,
                palette = palette,
                enabled = !shizuku,
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                context, ShizukuActivity::class.java
                            )
                        )
                    }
                },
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
