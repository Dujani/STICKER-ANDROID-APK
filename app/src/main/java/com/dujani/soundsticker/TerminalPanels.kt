/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

// Sin grupo WHATSAPP: vincular, estado, grupos, enviar y cerrar sesión
// viven solo en el panel WHATSAPP (petición de Dujani, 2026-12-15). Las
// funciones y comandos siguen existiendo; solo salen de este apartado.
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
    onComando: (String) -> Unit
) {
    var telefono by remember { mutableStateOf("") }
    val context = LocalContext.current
    // Estado inicial sin E/S en composición: el primer refresco del
    // LaunchedEffect (Dispatchers.IO) lo rellena enseguida.
    var inspeccion by remember {
        mutableStateOf(
            InspeccionFondo(
                estado = EstadoSegundoPlano.INICIANDO,
                servicio = "", notificacion = "", persistencia = "",
                recuperacion = "", sesion = "", pid = null,
                conexion = "", deseado = false,
                detalle = "Comprobando…", error = "",
                actualizado = 0L
            )
        )
    }
    val alcance = rememberCoroutineScope()
    var identidades by remember {
        mutableStateOf(EstadoIdentidades(emptyList(), ""))
    }
    var panelPerfil by remember { mutableStateOf(false) }
    var codigoVinculacion by remember { mutableStateOf<String?>(null) }
    var codigoCopiado by remember { mutableStateOf(false) }
    // Código de vinculación generado por el motor (whatsapp/codigo.json):
    // al aparecer uno nuevo se copia solo al portapapeles con aviso, y
    // dejándolo presionado se vuelve a copiar.
    LaunchedEffect(Unit) {
        var ultimoTiempo = 0L
        while (true) {
            val leido = withContext(Dispatchers.IO) {
                runCatching {
                    val archivo = java.io.File(
                        context.filesDir, "terminal/whatsapp/codigo.json"
                    )
                    if (!archivo.isFile) return@runCatching null
                    val json = org.json.JSONObject(archivo.readText())
                    if (json.optString("estado") != "pendiente") {
                        return@runCatching null
                    }
                    val tiempo = json.optLong("tiempo")
                    if (System.currentTimeMillis() - tiempo > 120_000L) {
                        return@runCatching null
                    }
                    json.optString("codigo").takeIf { it.isNotBlank() }
                        ?.let { it to tiempo }
                }.getOrNull()
            }
            if (leido != null && leido.second != ultimoTiempo) {
                val primero = ultimoTiempo == 0L
                ultimoTiempo = leido.second
                codigoVinculacion = leido.first
                if (!primero || System.currentTimeMillis() -
                    leido.second < 15_000L
                ) {
                    copiarCodigoVinculacion(context, leido.first)
                    codigoCopiado = true
                }
            } else if (leido == null) {
                codigoVinculacion = null
                codigoCopiado = false
            }
            delay(1000)
        }
    }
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
                    "MODO OFFLINE de la app: no bloquea vincular, el " +
                        "segundo plano ni los informes; solo hace falta " +
                        "conexión real a Internet. El segundo plano se " +
                        "activa también en OFFLINE y mantiene la sesión " +
                        "conectada.",
                    color = Color(palette.amber),
                    fontSize = fsp(9.5f)
                )
            }

            var confirmarVincular by remember { mutableStateOf(false) }
            var confirmarCerrar by remember { mutableStateOf(false) }
            var avisoPanel by remember { mutableStateOf<String?>(null) }
            if (avisoPanel != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    avisoPanel!!,
                    color = Color(palette.red),
                    fontSize = fsp(10f)
                )
            }
            Spacer(Modifier.height(12.dp))
            LabSectionLabel("IDENTIDAD", palette)
            Spacer(Modifier.height(4.dp))
            Text(
                "Elegida: ${identidades.actual.etiqueta} · ${identidades.actual.tipoVisible}",
                color = Color(palette.text),
                fontSize = fsp(11f)
            )
            Text(
                "Se anunciará como: " +
                    WhatsAppIdentidad.identidadAnunciada(identidades.actual),
                color = Color(palette.accent),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Se materializa en perfil.json al vincular, con QR y con " +
                    "código. WhatsApp fija el nombre al vincular y no " +
                    "permite renombrar un dispositivo ya vinculado: la " +
                    "confirmación final solo se ve en el teléfono → " +
                    "Dispositivos vinculados.",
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
                        // sincronizar devuelve Result: antes su fallo se
                        // tragaba y el panel parecía haber aplicado.
                        WhatsAppIdentidad.sincronizar(context)
                            .onSuccess {
                                identidades = WhatsAppIdentidad.leer(context)
                                avisoPanel = null
                            }
                            .onFailure {
                                avisoPanel = "No se pudo aplicar la " +
                                    "identidad: " +
                                    (it.message ?: it.javaClass.simpleName)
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
                            .onSuccess {
                                identidades = it
                                avisoPanel = null
                            }
                            .onFailure {
                                identidades = WhatsAppIdentidad.leer(context)
                                avisoPanel = "No se pudo restaurar: " +
                                    (it.message ?: it.javaClass.simpleName)
                            }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            LabSectionLabel("VINCULAR", palette)
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "VINCULAR CON QR",
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                onClick = {
                    // Con sesión vinculada, «iniciar» no sustituye nada:
                    // el motor responde que ya está vinculada. Se dice
                    // aquí en vez de prometer una sustitución que no
                    // ocurre; para cambiar de identidad hay que cerrar
                    // primero la sesión de este dispositivo.
                    if (inspeccion.sesion.startsWith("VINCULADA", true)
                    ) {
                        avisoPanel = "Ya hay una sesión vinculada en este " +
                            "dispositivo. Para vincular con otra identidad, " +
                            "cierra primero la sesión (abajo) y vuelve a " +
                            "vincular."
                    } else if (inspeccion.estado ==
                        EstadoSegundoPlano.ACTIVADO
                    ) {
                        confirmarVincular = true
                    } else {
                        WhatsAppIdentidad.sincronizar(context)
                            .onSuccess {
                                identidades = WhatsAppIdentidad.leer(context)
                                avisoPanel = null
                                onComando("sticker whatsapp iniciar")
                            }
                            .onFailure {
                                avisoPanel = "No se pudo sincronizar la " +
                                    "identidad: " +
                                    (it.message ?: it.javaClass.simpleName)
                            }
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
                "Con código, la solicitud se valida con la " +
                    "combinación canónica que el servidor acepta " +
                    "(sin rechazo 400) y el registro conserva tu " +
                    "identidad tal cual: el nombre personalizado se " +
                    "anuncia solo, como se escribió, con QR y con " +
                    "código.",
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
                onCambio = { nuevo ->
                    // Solo un + inicial: un + en medio producía una
                    // vista previa distinta del número realmente usado.
                    telefono = nuevo.filterIndexed { indice, c ->
                        c.isDigit() || (c == '+' && indice == 0)
                    }.take(18)
                },
                pista = "Número local o internacional (+52…)",
                palette = palette,
                tipoTeclado = KeyboardType.Phone
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Se usará ${vistaPreviaNumero(telefono, pais)} " +
                    "(exactamente ese número E.164).",
                color = Color(palette.muted),
                fontSize = fsp(10f)
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = "GENERAR CÓDIGO",
                style = LabActionStyle.OUTLINE_GREEN,
                palette = palette,
                // E.164 real: 8-15 dígitos ya con prefijo de país.
                // El modo OFFLINE de la app no lo bloquea (antes el
                // botón quedaba inactivo con el número completo si
                // la app estaba en OFFLINE): vincular solo exige
                // conexión real a Internet y, si no la hay, el motor
                // lo dice con su error.
                enabled = codigoHabilitado(telefono, pais),
                onClick = {
                    if (inspeccion.sesion.startsWith("VINCULADA", true)
                    ) {
                        avisoPanel = "Ya hay una sesión vinculada en este " +
                            "dispositivo; no se genera código. Para " +
                            "vincular de nuevo, cierra primero la sesión " +
                            "(abajo)."
                    } else {
                        // La identidad elegida se materializa en
                        // perfil.json también para el código (antes solo
                        // se sincronizaba al vincular con QR y el motor
                        // podía leer un perfil anterior o el de fábrica).
                        val sincronizada =
                            WhatsAppIdentidad.sincronizar(context)
                        if (sincronizada.isFailure) {
                            avisoPanel = "No se pudo sincronizar la " +
                                "identidad: " +
                                (sincronizada.exceptionOrNull()?.message
                                    ?: "error desconocido")
                        } else {
                            identidades = WhatsAppIdentidad.leer(context)
                            // Se envía el E.164 exacto de la vista previa.
                            // Antes se enviaba el local con --pais y el
                            // motor interpretaba como ya-internacional un
                            // local que empezara por el código del país
                            // (p. ej. un mexicano de 10 dígitos que
                            // empieza por 52): la vista previa decía una
                            // cosa y se usaba otra.
                            val e164 = vistaPreviaNumero(telefono, pais)
                            onComando(
                                "sticker whatsapp iniciar --codigo $e164"
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (codigoVinculacion != null) {
                Spacer(Modifier.height(8.dp))
                @OptIn(ExperimentalFoundationApi::class)
                Box(
                    Modifier.fillMaxWidth()
                        .border(
                            1.dp, Color(palette.green),
                            RoundedCornerShape(8.dp)
                        )
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                copiarCodigoVinculacion(
                                    context, codigoVinculacion!!
                                )
                                codigoCopiado = true
                            }
                        )
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "CÓDIGO DE VINCULACIÓN",
                            color = Color(palette.muted),
                            fontSize = fsp(10f)
                        )
                        Text(
                            codigoVinculacion!!,
                            color = Color(palette.text),
                            fontSize = fsp(22f)
                        )
                        Text(
                            if (codigoCopiado) {
                                "Copiado al portapapeles: pégalo en WhatsApp"
                            } else {
                                "Déjalo presionado para copiarlo"
                            },
                            color = Color(palette.green),
                            fontSize = fsp(10f)
                        )
                    }
                }
            }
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
                fontSize = fsp(10f)
            )
            Text(
                "Servicio: ${inspeccion.servicio} · Notificación: ${inspeccion.notificacion}\n" +
                    "Sesión: ${inspeccion.sesion} · Conexión: ${inspeccion.conexion}",
                color = Color(palette.muted),
                fontSize = fsp(10f),
                lineHeight = fsp(13f)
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
                    fontSize = fsp(10f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                LabAction(
                    label = "ACTIVAR",
                    style = LabActionStyle.OUTLINE_GREEN,
                    palette = palette,
                    // También en PENDIENTE DE PERMISOS y RECUPERANDO:
                    // antes, tras conceder notificaciones, el estado
                    // pasaba a RECUPERANDO y ACTIVAR quedaba deshabilitado
                    // sin salida clara (solo REINICIAR).
                    enabled = inspeccion.estado == EstadoSegundoPlano.DETENIDO ||
                        inspeccion.estado == EstadoSegundoPlano.ERROR ||
                        inspeccion.estado ==
                        EstadoSegundoPlano.PENDIENTE_PERMISOS ||
                        inspeccion.estado == EstadoSegundoPlano.RECUPERANDO,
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
                        // Sin abrir a la vez los ajustes de batería: esa
                        // actividad tapaba el diálogo de notificaciones
                        // recién lanzado. La batería se concede en
                        // PERMISOS, como dice el texto del panel.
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
                    "El segundo plano está activo. Al vincular, la CLI " +
                        "pausa el fondo mientras dura la vinculación. " +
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
                            WhatsAppIdentidad.sincronizar(context)
                                .onSuccess {
                                    identidades =
                                        WhatsAppIdentidad.leer(context)
                                    avisoPanel = null
                                    onComando("sticker whatsapp iniciar")
                                }
                                .onFailure {
                                    avisoPanel = "No se pudo sincronizar " +
                                        "la identidad: " +
                                        (it.message
                                            ?: it.javaClass.simpleName)
                                }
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
 * Número E.164 exacto que se enviará a la CLI (GENERAR CÓDIGO manda
 * este mismo valor, no el local con --pais). Acepta + y 00 como
 * prefijo internacional; sin ellos interpreta el número como local
 * del país elegido y quita el 0 de troncal. México y Argentina
 * aplican la misma regla móvil que el motor Node (52 1…, 54 9…).
 * Antes un «0052…» se previsualizaba como +5252… y un local que
 * empezaba por el código del país se usaba distinto de lo mostrado.
 */
/**
 * GENERAR CÓDIGO se activa en cuanto el número es válido (E.164 de
 * 8-15 dígitos con el país elegido), también en modo OFFLINE de la
 * app: ese modo no bloquea la vinculación, solo hace falta Internet
 * real al generar.
 */
internal fun codigoHabilitado(
    telefono: String,
    pais: WhatsAppPaises.Pais
): Boolean = telefono.any { it.isDigit() } &&
    vistaPreviaNumero(telefono, pais).count { it.isDigit() } in 8..15

internal fun vistaPreviaNumero(
    telefono: String,
    pais: WhatsAppPaises.Pais
): String {
    val digitos = telefono.filter { it.isDigit() }
    if (digitos.isEmpty()) return "+${pais.codigo}…"
    var numero = when {
        telefono.trim().startsWith("+") -> digitos
        digitos.startsWith("00") -> digitos.drop(2)
        else -> pais.codigo + digitos.trimStart('0')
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

    // Al abrir se relee el almacén: USAR y HACER PREDETERMINADA deben
    // verse tal como quedaron guardados, no como venía el panel.
    LaunchedEffect(Unit) { refrescar() }

    LabDialog(title = "IDENTIDAD DE WHATSAPP", palette = palette, onDismiss = onCerrar) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "QUÉ SE VE EN DISPOSITIVOS VINCULADOS\n" +
                    "· El nombre lo decide la tupla que el motor anuncia " +
                    "al vincular: aplicación + sistema entre paréntesis.\n" +
                    "· Navegador/agente: campo propio en el editor " +
                    "(CREAR IDENTIDAD o EDITAR, abajo). Conocido " +
                    "(Chrome, Edge, Firefox, IE, Opera, Safari, " +
                    "Desktop) se anuncia como tal; personalizado " +
                    "se anuncia tal como se escribió: «Mi agente» " +
                    "con sistema «Mi sistema» se ve «Mi agente " +
                    "(Mi sistema)», sin Chrome ni otro nombre " +
                    "delante. «Sistema (Oficial)» se ve «Sistema " +
                    "(Oficial)» y «Mi app» con sistema Ubuntu se " +
                    "ve «Mi app», sin Ubuntu/Linux.\n" +
                    "· Sistema: texto libre; con texto se aplica " +
                    "tal cual y vacío no se envía nada, sin valor " +
                    "aleatorio.\n" +
                    "· Icono: PERSONALIZAR ICONO en el editor, con " +
                    "los presets y todos los iconos que WhatsApp " +
                    "admite; se aplica de verdad al vincular y tu " +
                    "nombre viaja siempre en el registro. " +
                    "Computadora, Teléfono Android y Tableta " +
                    "Android lo conservan tal cual; el navegador " +
                    "antepone su nombre (p. ej. Google Chrome " +
                    "(Prueba (1))); Reloj Wear OS y Desconocido " +
                    "lo sustituyen por el nombre fijo de " +
                    "WhatsApp; en el resto no está confirmado " +
                    "que lo muestre.\n" +
                    "· Versión: se aplica siempre que escribas " +
                    "algo; vacía no se envía ninguna. Mostrarla " +
                    "junto al nombre lo decide WhatsApp.\n" +
                    "· Con código, la solicitud se valida con la " +
                    "combinación canónica que el servidor acepta " +
                    "(sin rechazo 400) y el registro conserva tu " +
                    "identidad personalizada.\n" +
                    "· Confirmada: solo se ve en el teléfono → " +
                    "Dispositivos vinculados. Aquí no se simula.",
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
                    "${estado.actual.tipoVisible} · se anunciará como " +
                        WhatsAppIdentidad.identidadAnunciada(estado.actual),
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
                            .labBorder(
                                Color(
                                    if (enUso) palette.accent
                                    else palette.stroke
                                ),
                                RoundedCornerShape((12f * ThemeManager.cornerScale(androidx.compose.ui.platform.LocalContext.current)).dp)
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
                                    append(perfil.tipoVisible)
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
                            nombre = "",
                            sistema = "",
                            version = "",
                            predeterminada = false,
                            icono = ""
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
                                editando = null
                                error = null
                                if (eraNueva) {
                                    // Antes este fallo se asignaba a
                                    // error y acto seguido error=null lo
                                    // borraba: la identidad quedaba sin
                                    // usar y nadie lo decía.
                                    WhatsAppIdentidad.seleccionar(
                                        context, guardado.id
                                    ).onFailure {
                                        error = "Identidad guardada, pero " +
                                            "no se pudo poner en uso: " +
                                            (it.message
                                                ?: it.javaClass.simpleName)
                                    }
                                }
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
    var icono by remember { mutableStateOf(inicial.icono) }
    var mostrarIconos by remember { mutableStateOf(false) }

    fun cambiarTipo(nuevo: String) {
        // Solo se rellenan los campos que aún llevan el valor por
        // defecto del tipo anterior (o están vacíos): antes tocar un
        // tipo pisaba la aplicación/sistema/versión escritos a mano y
        // al volver al tipo original ya no estaban.
        val anterior = IdentidadWhatsApp.presets()
            .firstOrNull { it.tipo == tipo }
        val base = IdentidadWhatsApp.presets()
            .firstOrNull { it.tipo == nuevo }
        if (nombre.isBlank() || nombre == anterior?.nombre) {
            nombre = base?.nombre ?: nombre
        }
        if (sistema.isBlank() || sistema == anterior?.sistema) {
            sistema = base?.sistema ?: sistema
        }
        if (version.isBlank() || version == anterior?.version) {
            version = base?.version ?: version
        }
        tipo = nuevo
    }

    val candidato = inicial.copy(
        tipo = tipo,
        nombre = if (tipo == IdentidadWhatsApp.TIPO_ANDROID) "Android" else nombre,
        sistema = sistema,
        version = version,
        icono = icono
    )

    Spacer(Modifier.height(10.dp))
    LabSectionLabel(if (esNueva) "NUEVA IDENTIDAD" else "EDITAR IDENTIDAD", palette)
    Spacer(Modifier.height(6.dp))
    LabAction(
        label = "PERSONALIZAR ICONO",
        style = LabActionStyle.OUTLINE_ACCENT,
        palette = palette,
        onClick = { mostrarIconos = !mostrarIconos },
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "Icono elegido: " +
            WhatsAppIdentidad.etiquetaIcono(icono) +
            " · preset " + tipo.uppercase(),
        color = Color(palette.muted),
        fontSize = fsp(9f)
    )
    if (mostrarIconos) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Presets de plataforma",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max)
        ) {
            for (opcion in IdentidadWhatsApp.TIPOS) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    LabChip(
                        label = opcion.uppercase(),
                        selected = tipo == opcion,
                        palette = palette,
                        color = Color(palette.accent),
                        // Letra uniforme en todas las opciones, la
                        // misma de CHROME/FIREFOX/EDGE/SAFARI/OPERA,
                        // sin reducir en nombres largos.
                        tamanoEtiqueta = UiText.FUNCTION_SP,
                        modifier = Modifier.fillMaxHeight(),
                        onClick = { cambiarTipo(opcion) }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Todos los iconos que WhatsApp admite. Se aplica de " +
                "verdad al vincular, en QR y en código, y tu " +
                "nombre viaja siempre en el registro. " +
                "Computadora, Teléfono Android y Tableta Android " +
                "lo conservan tal cual; los navegadores lo " +
                "conservan entre paréntesis tras su nombre; " +
                "Reloj Wear OS y Desconocido lo sustituyen por " +
                "el nombre fijo de WhatsApp; en el resto no " +
                "está confirmado que lo muestre. La vista " +
                "previa lo dice exacto para el icono elegido.",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        // Automático + enum completo, en filas de tres.
        val opcionesIcono = listOf("" to "Automático") +
            WhatsAppIdentidad.ICONOS
        for (fila in opcionesIcono.chunked(3)) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max)
            ) {
                for ((valor, etiqueta) in fila) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        LabChip(
                            label = etiqueta,
                            selected = icono == valor,
                            palette = palette,
                            color = Color(palette.accent),
                            hint = valor.ifEmpty { "AUTO" },
                            // Mismo tamaño de letra que CHROME,
                            // FIREFOX, EDGE, SAFARI y OPERA en todas
                            // sin excepción; los nombres largos se
                            // ajustan en dos líneas (maxLines = 2 en
                            // LabChip) sin reducir la letra ni
                            // recortarse.
                            tamanoEtiqueta = UiText.FUNCTION_SP,
                            modifier = Modifier.fillMaxHeight(),
                            onClick = { icono = valor }
                        )
                    }
                }
                repeat(3 - fila.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (mostrarIconos) {
        // PERSONALIZAR ICONO es solo presets + selector: navegador,
        // sistema, versión, vista previa y GUARDAR/CANCELAR viven en
        // la ventana IDENTIDAD DE WHATSAPP y no se repiten aquí.
        Spacer(Modifier.height(10.dp))
        LabAction(
            label = "VOLVER",
            style = LabActionStyle.OUTLINE_WHITE,
            palette = palette,
            onClick = { mostrarIconos = false },
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    Spacer(Modifier.height(10.dp))
    if (tipo == IdentidadWhatsApp.TIPO_ANDROID) {
        Text(
            "Nombre del teléfono (se verá solo ese nombre)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = sistema,
            onCambio = { sistema = it.take(WhatsAppIdentidad.MAX_TEXTO) },
            pista = "Ejemplo: Mi teléfono",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-dispositivo"
        )
    } else {
        Text(
            "Navegador / agente (conocido o personalizado)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = nombre,
            onCambio = { nombre = it.take(WhatsAppIdentidad.MAX_TEXTO) },
            pista = "Ejemplo: Chrome o Mi agente",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-navegador"
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Conocido (Chrome, Edge, Firefox, IE, Opera, Safari, " +
                "Desktop) se anuncia como tal. Personalizado con " +
                "sistema personalizado se ve tal cual: «Mi agente " +
                "(Mi sistema)», sin Chrome delante.",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Sistema entre paréntesis (con texto se aplica tal cual; vacío no se envía nada)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = sistema,
            onCambio = { sistema = it.take(WhatsAppIdentidad.MAX_TEXTO) },
            pista = "Ejemplo: Mi sistema (opcional)",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-sistema"
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Versión anunciada (con texto se aplica; vacía no se envía ninguna)",
            color = Color(palette.muted),
            fontSize = fsp(9f)
        )
        Spacer(Modifier.height(4.dp))
        CampoTexto(
            valor = version,
            onCambio = { version = it.take(WhatsAppIdentidad.MAX_VERSION) },
            pista = "Ejemplo: 1.0 (opcional)",
            palette = palette,
            tipoTeclado = KeyboardType.Text,
            etiquetaPrueba = "identidad-version"
        )
    }

    Spacer(Modifier.height(10.dp))
    Text(
        if (nombre.isBlank() && tipo != IdentidadWhatsApp.TIPO_ANDROID) {
            "Escribe el navegador/agente para ver cómo se anunciará" +
                " · icono " + WhatsAppIdentidad.etiquetaIcono(icono) +
                if (version.isBlank()) " · sin versión"
                else " · versión " + version.trim()
        } else if (tipo == IdentidadWhatsApp.TIPO_ANDROID &&
            sistema.isBlank()
        ) {
            "Escribe el nombre del teléfono para ver cómo se anunciará" +
                " · icono " + WhatsAppIdentidad.etiquetaIcono(icono)
        } else {
            "Se anunciará como: ${WhatsAppIdentidad.vistaPrevia(candidato)}" +
                " · icono " + WhatsAppIdentidad.etiquetaIcono(icono) +
                if (version.isBlank()) " · sin versión"
                else " · versión " + version.trim()
        } + WhatsAppIdentidad.avisoIcono(icono),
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
            .labBorder(Color(palette.stroke), forma)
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
    var version by remember { mutableIntStateOf(0) }
    val lanzador = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { version += 1 }

    val notificaciones = remember(version) { PermisosApp.notificaciones(context) }
    val medios = remember(version) { PermisosApp.medios(context) }
    val mediosParcial = remember(version) {
        PermisosApp.mediosParcial(context)
    }
    var avisoPermisos by remember { mutableStateOf<String?>(null) }
    val archivos = remember(version) { PermisosApp.todosArchivos(context) }
    val bateria = remember(version) { PermisosApp.bateria(context) }
    val autoarranque = remember(version) { PermisosApp.autoarranqueRecibido(context) }
    val contactos = remember(version) { PermisosApp.contactos(context) }
    val redLocal = remember(version) { PermisosApp.redLocal(context) }
    val instalar = remember(version) { PermisosApp.instalar(context) }
    val faltantes = remember(version) { PermisosApp.faltantesRuntime(context) }

    // Sondeo suave: el estado solo cambia al volver de Ajustes; 5 s
    // basta y no recompone el diálogo cada 1,5 s.
    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            version += 1
        }
    }

    @Composable
    fun EstadoTexto(nombre: String, valor: String, bien: Boolean) {
        Text(
            "$nombre: $valor",
            color = Color(if (bien) palette.green else palette.amber),
            fontSize = fsp(10f),
            modifier = Modifier.padding(vertical = 3.dp)
        )
    }

    @Composable
    fun Estado(nombre: String, concedido: Boolean) {
        EstadoTexto(
            nombre,
            if (concedido) "CONCEDIDO" else "PENDIENTE",
            concedido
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
            Estado("Notificaciones", notificaciones)
            // Acceso parcial (Android 14+): ni concedido completo ni
            // pendiente; antes se leía PENDIENTE con vídeos elegidos.
            EstadoTexto(
                "Vídeos",
                when {
                    medios -> "CONCEDIDO"
                    mediosParcial -> "PARCIAL (solo los elegidos)"
                    else -> "PENDIENTE"
                },
                medios
            )
            Estado("Todos los archivos", archivos)
            Estado("Batería sin restricciones", bateria)
            // No es un permiso concedible aquí: es si el sistema ya
            // entregó el aviso de arranque en este encendido.
            EstadoTexto(
                "Autoarranque del sistema",
                if (autoarranque) {
                    "RECIBIDO EN ESTE ARRANQUE"
                } else {
                    "AÚN NO RECIBIDO EN ESTE ARRANQUE"
                },
                autoarranque
            )
            Estado("Contactos (destinatarios)", contactos)
            // Solo Android 17+: en Android 16 no existe el permiso
            // de red local y mostrarlo sería un pendiente falso.
            if (Build.VERSION.SDK_INT >= 37) {
                Estado("Red local (terminal)", redLocal)
            }
            Estado("Instalar actualizaciones", instalar)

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
                onClick = {
                    if (!PermisosApp.abrirTodosArchivos(context)) {
                        avisoPermisos = "Este sistema no expuso la " +
                            "pantalla de acceso a todos los archivos. " +
                            "Ábrela en Ajustes → Aplicaciones → " +
                            "SoundStickerStudio → Permisos."
                    }
                },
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
                onClick = {
                    if (!PermisosApp.pedirBateria(context)) {
                        avisoPermisos = "Este sistema no expuso la " +
                            "pantalla de batería. Ábrela en Ajustes → " +
                            "Batería → SoundStickerStudio."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            LabAction(
                label = if (autoarranque) {
                    "AUTOARRANQUE RECIBIDO · ABRIR AJUSTES"
                } else {
                    "ABRIR AJUSTES DE AUTOARRANQUE"
                },
                style = LabActionStyle.OUTLINE_ACCENT,
                palette = palette,
                // Siempre abrible: que el aviso llegara en este arranque
                // no impide revisar/cambiar el ajuste del fabricante.
                enabled = true,
                onClick = {
                    if (!PermisosApp.abrirAutoarranque(context)) {
                        avisoPermisos = "Este sistema no expuso los " +
                            "ajustes de autoarranque. Búscalos en Ajustes " +
                            "→ Aplicaciones → SoundStickerStudio."
                    }
                },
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
                onClick = {
                    if (!PermisosApp.abrirInstalar(context)) {
                        avisoPermisos = "Este sistema no expuso la " +
                            "pantalla de instalación. Ábrela en Ajustes " +
                            "→ Aplicaciones → SoundStickerStudio."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            avisoPermisos?.let { texto ->
                Spacer(Modifier.height(8.dp))
                Text(texto, color = Color(palette.red), fontSize = fsp(10f))
            }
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
/** Copia el código de vinculación y avisa en pantalla. */
private fun copiarCodigoVinculacion(context: Context, codigo: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
        as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Código de vinculación", codigo))
    Toast.makeText(
        context,
        "Código de vinculación copiado: pégalo en WhatsApp",
        Toast.LENGTH_LONG
    ).show()
}
