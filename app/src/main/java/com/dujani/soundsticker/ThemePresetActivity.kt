/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope

/**
 * Pantalla global de temas y fondos. Ya no existe una lista de temas
 * predefinidos: la única acción de tema es ALEATORIO, que combina colores,
 * fondo, estilo de interfaz, contornos y opacidad en una combinación nueva
 * cada vez. También permite fijar el fondo animado y el idioma.
 */
class ThemePresetActivity : ComponentActivity() {
    /** Fuerza a releer estilo y ajustes MIUIX al volver de su pantalla. */
    private var refreshTick by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        // Ventana de actualización compartida también en esta pantalla.
        VigilanteActualizacionGlobal.alReanudar(this)
        refreshTick += 1
        // Las barras del sistema también siguen el estilo activo.
        StyleConfigStore.aplicarBarrasDeEstilo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        val activity = this
        val currentLanguage = LocaleManager.current(activity)
        val followSystem = LocaleManager.isSystem(activity)
        setContent {
            AppTypographyScope {
            var generation by remember { mutableIntStateOf(0) }
            // Paleta derivada en la misma recomposición del cambio: recargarla
            // en un LaunchedEffect dejaba un fotograma con los colores
            // anteriores y parpadeaba toda la pantalla al aplicar un tema.
            val versionTema by ThemeManager.cambio
                .collectAsStateWithLifecycle()
            val palette = remember(versionTema, generation) {
                ThemeManager.load(activity)
            }
            val ajustes by BackgroundStore.estado.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                BackgroundStore.iniciar(activity)
                BackgroundStore.preparar(activity)
            }
            val tick = refreshTick
            var corners by remember { mutableIntStateOf(ThemeManager.getCornerPercent(activity)) }
            var uiStyle by remember(tick) {
                mutableIntStateOf(ThemeManager.getUiStyle(activity))
            }
            var miuix by remember(tick) { mutableStateOf(MiuixStore.load(activity)) }
            var message by remember { mutableStateOf<String?>(null) }
            var messageIsError by remember { mutableStateOf(false) }
            var confirmReset by remember { mutableStateOf(false) }
            var styleVisuals by remember(tick) { mutableStateOf(StyleConfigStore.current(activity)) }
            var editingStyle by remember(tick) {
                mutableIntStateOf(ThemeManager.getUiStyle(activity))
            }
            var labState by remember { mutableStateOf(InfiniteThemeLab.load(activity)) }
            var combinacion by remember { mutableStateOf(labState.last) }
            var autoActiva by remember { mutableStateOf(false) }
            var autoPausada by remember { mutableStateOf(false) }
            val combinacionActual by rememberUpdatedState(combinacion)
            // 117: ajustes siempre frescos para el ciclo automático.
            val labStateActual by rememberUpdatedState(labState)
            // 118: cursor del historial para «ANTERIOR» (sin alternar).
            var indiceAnterior by remember { mutableIntStateOf(0) }
            // 119/120: combinación a exportar y trabajo ZIP en IO.
            var combinacionAExportar by remember {
                mutableStateOf<ThemeCombination?>(null)
            }
            val alcanceZip = rememberCoroutineScope()
            // La posición de la lista se recuerda FUERA del wrapper de tema:
            // al pasar de Material a MIUIX el subárbol cambia de rama y, si el
            // estado viviera dentro, la sección volvería al principio.
            val listState = rememberLazyListState()

            fun recargarTema() {
                generation += 1
                corners = ThemeManager.getCornerPercent(activity)
                uiStyle = ThemeManager.getUiStyle(activity)
                miuix = MiuixStore.load(activity)
                AppearanceStore.guardarTema(activity)
                generation += 1
            }

            /**
             * Aplica un estilo de verdad: escribe la fuente de verdad
             * (InterfaceStyleStore/DataStore), materializa los ajustes MIUIX
             * que correspondan y pide a MainActivity que reconstruya su
             * interfaz al volver. No cierra esta pantalla ni la navegación.
             */
            fun aplicarEstilo(estilo: Int) {
                val anterior = ThemeManager.getUiStyle(activity)
                val actual = MiuixStore.load(activity)
                val nuevo = actual.copy(
                    enabled = estilo == ThemeManager.STYLE_MIUIX,
                    previousStyle = if (anterior != ThemeManager.STYLE_MIUIX) {
                        anterior
                    } else {
                        actual.previousStyle
                    }
                )
                MiuixStore.save(activity, nuevo, applied = estilo == ThemeManager.STYLE_MIUIX)
                // Una sola selección global: DataStore + configuración propia
                // del estilo. No hay dos valores ni dos pantallas.
                InterfaceStyleStore.set(activity, estilo)
                StyleConfigStore.aplicar(activity, estilo)
                miuix = MiuixStore.load(activity)
                uiStyle = estilo
                editingStyle = estilo
                styleVisuals = StyleConfigStore.current(activity)
                corners = ThemeManager.getCornerPercent(activity)
                generation += 1
                activity.setResult(RESULT_OK)
            }

            fun registrar(combinacionNueva: ThemeCombination) {
                combinacion = combinacionNueva
                indiceAnterior = 0
                labState = InfiniteThemeLab.record(activity, combinacionNueva)
                generation += 1
            }

            fun aplicarCombinacion(
                combinacionNueva: ThemeCombination,
                registrarEnHistorial: Boolean = true
            ) {
                InfiniteThemeLab.apply(activity, combinacionNueva)
                combinacion = combinacionNueva
                labState = if (registrarEnHistorial) {
                    InfiniteThemeLab.record(activity, combinacionNueva)
                } else {
                    InfiniteThemeLab.load(activity).copy(last = combinacionNueva)
                }
                generation += 1
                miuix = MiuixStore.load(activity)
                styleVisuals = StyleConfigStore.current(activity)
                corners = ThemeManager.getCornerPercent(activity)
                generation += 1
                activity.setResult(RESULT_OK)
            }

            fun generarCombinacion(semilla: Long) {
                val nueva = InfiniteThemeLab.generate(
                    semilla, labState.settings, combinacion, combinacion
                )
                registrar(nueva)
                if (labState.settings.autoApply) {
                    aplicarCombinacion(nueva, registrarEnHistorial = false)
                }
            }

            fun regenerarCombinacion(parte: String) {
                val actualCombinacion = combinacion ?: InfiniteThemeLab.fromCurrent(activity)
                val nueva = InfiniteThemeLab.generate(
                    System.nanoTime(), labState.settings,
                    actualCombinacion, actualCombinacion
                )
                val ajustada = when (parte) {
                    "colores" -> actualCombinacion.copy(
                        bg = nueva.bg, card = nueva.card, stroke = nueva.stroke,
                        text = nueva.text, muted = nueva.muted,
                        accent = nueva.accent, green = nueva.green,
                        amber = nueva.amber, red = nueva.red,
                        sec1 = nueva.sec1, sec2 = nueva.sec2,
                        sec3 = nueva.sec3, sec4 = nueva.sec4,
                        harmony = nueva.harmony
                    )
                    "fondos" -> {
                        // Recorre el catálogo completo (28 fondos) y conserva
                        // el índice legado para los temas antiguos.
                        val posicion = BackgroundCatalog.themes
                            .indexOfFirst { it.id == actualCombinacion.bgEffect }
                        val siguiente = BackgroundCatalog.themes[
                            ((if (posicion < 0) 0 else posicion) + 1 +
                                (System.nanoTime() % 5).toInt()) %
                                BackgroundCatalog.themes.size
                        ]
                        actualCombinacion.copy(
                            bgEffect = siguiente.id,
                            bgStyle = BackgroundCatalog.indiceLegado(siguiente.id)
                                ?: actualCombinacion.bgStyle
                        )
                    }
                    "contornos" -> actualCombinacion.copy(
                        cornerPercent = nueva.cornerPercent,
                        outlineIntensity = nueva.outlineIntensity
                    )
                    "gradientes" -> actualCombinacion.copy(
                        optionMode = nueva.optionMode
                    )
                    else -> actualCombinacion.copy(
                        blur = nueva.blur, cardOpacity = nueva.cardOpacity,
                        navBar = nueva.navBar, toolbar = nueva.toolbar,
                        progress = nueva.progress, controls = nueva.controls,
                        menus = nueva.menus, dialogs = nueva.dialogs,
                        surfaces = nueva.surfaces
                    )
                }
                registrar(ajustada)
                if (labState.settings.autoApply) {
                    aplicarCombinacion(ajustada, registrarEnHistorial = false)
                }
            }

            // Generación automática real: se detiene al desactivarla o al
            // salir de la pantalla; en pausa no ejecuta ningún ciclo.
            LaunchedEffect(autoActiva, autoPausada) {
                if (!autoActiva || autoPausada) return@LaunchedEffect
                while (true) {
                    // 117: cada ciclo lee los ajustes vigentes (intervalo,
                    // bloqueos, armonía, auto-aplicar…), no los del inicio.
                    val ajustesVigentes = labStateActual.settings
                    delay((ajustesVigentes.intervalSec * 1000L).coerceAtLeast(500L))
                    if (!autoActiva || autoPausada) break
                    val base = combinacionActual
                    val nueva = InfiniteThemeLab.generate(
                        System.nanoTime(), labStateActual.settings, base, base
                    )
                    combinacion = nueva
                    indiceAnterior = 0
                    labState = InfiniteThemeLab.record(activity, nueva)
                    if (labStateActual.settings.autoApply) {
                        InfiniteThemeLab.apply(activity, nueva)
                        generation += 1
                        miuix = MiuixStore.load(activity)
                        styleVisuals = StyleConfigStore.current(activity)
                        corners = ThemeManager.getCornerPercent(activity)
                        generation += 1
                        activity.setResult(RESULT_OK)
                    }
                }
            }

            // 120: importar/exportar ZIP en IO con aviso de progreso;
            // nunca en el hilo principal. Cancelar el selector no toca
            // nada (119: ya no se aplica la combinación antes).
            val guardar = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument(ThemeArchive.MIME)
            ) { uri ->
                val aExportar = combinacionAExportar
                combinacionAExportar = null
                if (uri != null) {
                    messageIsError = false
                    message = "Guardando el tema en el ZIP…"
                    alcanceZip.launch {
                        val resultado = withContext(Dispatchers.IO) {
                            if (aExportar != null) {
                                ThemeArchive.guardarCombinacion(
                                    activity, uri, aExportar
                                )
                            } else {
                                ThemeArchive.guardar(activity, uri)
                            }
                        }
                        messageIsError = !resultado.ok
                        message = if (resultado.ok) {
                            if (aExportar != null) {
                                "Combinación exportada en el ZIP " +
                                    "(sin aplicarla)."
                            } else {
                                activity.getString(R.string.theme_save_ok)
                            }
                        } else {
                            activity.getString(
                                R.string.theme_archive_error, resultado.mensaje
                            )
                        }
                    }
                }
            }

            val restaurar = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    messageIsError = false
                    message = "Importando el tema desde el ZIP…"
                    alcanceZip.launch {
                        val resultado = withContext(Dispatchers.IO) {
                            ThemeArchive.restaurar(activity, uri)
                        }
                        messageIsError = !resultado.ok
                        message = if (resultado.ok) {
                            recargarTema()
                            // MainActivity aplica el tema al volver.
                            activity.setResult(RESULT_OK)
                            activity.getString(R.string.theme_restore_ok)
                        } else {
                            activity.getString(
                                R.string.theme_archive_error, resultado.mensaje
                            )
                        }
                    }
                }
            }

            MiuixAppTheme(palette = palette) {
            ThemePresetScreen(
                palette = palette,
                ajustes = ajustes,
                generation = generation,
                corners = corners,
                uiStyle = uiStyle,
                miuix = miuix,
                listState = listState,
                labState = labState,
                combinacion = combinacion,
                autoActiva = autoActiva,
                autoPausada = autoPausada,
                styleVisuals = styleVisuals,
                editingStyle = editingStyle,
                onEditingStyle = { editingStyle = it },
                onVisuals = { estilo, visuales ->
                    StyleConfigStore.save(activity, estilo, visuales)
                    styleVisuals = StyleConfigStore.current(activity)
                    miuix = MiuixStore.load(activity)
                    corners = ThemeManager.getCornerPercent(activity)
                    generation += 1
                    activity.setResult(RESULT_OK)
                },
                currentLanguage = currentLanguage,
                followSystem = followSystem,
                message = message,
                messageIsError = messageIsError,
                onDismissMessage = { message = null },
                onAjustes = { transformar ->
                    BackgroundStore.actualizar(activity, transformar)
                    val elegido = BackgroundStore.estado.value.effect
                    BackgroundCatalog.indiceLegado(elegido)?.let { indice ->
                        ThemeManager.setBackgroundStyle(activity, indice)
                    }
                },
                onLabGenerar = { generarCombinacion(System.nanoTime()) },
                onLabMultiples = {
                    var ultima: ThemeCombination? = null
                    repeat(labState.settings.multiCount) { indice ->
                        val nueva = InfiniteThemeLab.generate(
                            System.nanoTime() + indice, labState.settings,
                            combinacion, combinacion
                        )
                        registrar(nueva)
                        ultima = nueva
                    }
                    // 118: «múltiples» respeta auto-aplicar con la última.
                    val aAplicar = ultima
                    if (aAplicar != null && labState.settings.autoApply) {
                        aplicarCombinacion(aAplicar, registrarEnHistorial = false)
                    }
                },
                onLabAplicar = { c ->
                    indiceAnterior = 0
                    aplicarCombinacion(c)
                },
                onLabAutoIniciar = {
                    autoActiva = true
                    autoPausada = false
                    generarCombinacion(System.nanoTime())
                },
                onLabAutoPausar = { autoPausada = true },
                onLabAutoReanudar = { autoPausada = false },
                onLabAutoDetener = {
                    autoActiva = false
                    autoPausada = false
                },
                onLabRegenerar = { parte -> regenerarCombinacion(parte) },
                onLabBloqueo = { clave ->
                    labState = InfiniteThemeLab.actualizarAjustes(activity) { s ->
                        s.copy(
                            locks = if (clave in s.locks) {
                                s.locks - clave
                            } else {
                                s.locks + clave
                            }
                        )
                    }
                },
                onLabAjustes = { transformar ->
                    labState = InfiniteThemeLab.actualizarAjustes(activity, transformar)
                },
                onLabFavorito = { c ->
                    labState = InfiniteThemeLab.favorito(activity, c)
                },
                onLabQuitarFavorito = { semilla ->
                    labState = InfiniteThemeLab.quitarFavorito(activity, semilla)
                },
                onLabAnterior = {
                    // 118: cursor sobre el historial sin re-registrar:
                    // cada pulsación retrocede una combinación más en
                    // vez de alternar entre las dos últimas.
                    val siguiente = indiceAnterior + 1
                    val previa = labState.history.getOrNull(siguiente)
                    if (previa != null) {
                        indiceAnterior = siguiente
                        aplicarCombinacion(previa, registrarEnHistorial = false)
                    } else {
                        messageIsError = false
                        message = "No hay combinaciones anteriores en " +
                            "el historial."
                    }
                },
                onLabDuplicar = {
                    combinacion?.let { c ->
                        val copia = c.copyWith(
                            seed = System.nanoTime(),
                            name = c.name + " · COPIA"
                        )
                        // Una copia es una combinación independiente: entra
                        // en el historial y queda disponible como favorita.
                        labState = InfiniteThemeLab.record(activity, copia)
                        labState = InfiniteThemeLab.favorito(activity, copia)
                        combinacion = copia
                        generation += 1
                    }
                },
                onLabEditar = { c ->
                    aplicarCombinacion(c, registrarEnHistorial = false)
                },
                onLabGuardar = {
                    // 119: guardar = conservarla en la app como favorita,
                    // SIN aplicarla y sin abrir el selector de archivos.
                    val actual = combinacion
                    if (actual != null) {
                        labState = InfiniteThemeLab.favorito(activity, actual)
                        messageIsError = false
                        message = "Combinación guardada como tema " +
                            "favorito (sin aplicarla)."
                    }
                },
                onLabExportar = {
                    // 119: exportar = ZIP de esa combinación, sin
                    // aplicarla; cancelar el selector no cambia nada.
                    combinacionAExportar = combinacion
                    guardar.launch(ThemeArchive.nombreSugerido())
                },
                onLabImportar = {
                    restaurar.launch(
                        arrayOf(
                            ThemeArchive.MIME,
                            "application/x-zip-compressed",
                            "application/octet-stream"
                        )
                    )
                },
                onSave = {
                    combinacionAExportar = null
                    guardar.launch(ThemeArchive.nombreSugerido())
                },
                onRestore = {
                    restaurar.launch(
                        arrayOf(
                            ThemeArchive.MIME,
                            "application/x-zip-compressed",
                            "application/octet-stream"
                        )
                    )
                },
                onReset = { confirmReset = true },
                onUiStyle = { estilo -> aplicarEstilo(estilo) },
                onDisenoFuturista = { diseno ->
                    // Solo apariencia: estilo visual + combinación fija +
                    // relieve. Ninguna función ni acción cambia.
                    aplicarEstilo(diseno.estiloInterfaz)
                    DisenosFuturistas.aplicar(activity, diseno)
                    combinacion = diseno.combinacion
                    labState = InfiniteThemeLab.record(activity, diseno.combinacion)
                    styleVisuals = StyleConfigStore.current(activity)
                    corners = ThemeManager.getCornerPercent(activity)
                    generation += 1
                    messageIsError = false
                    message = "Diseño aplicado: " + diseno.nombre
                    activity.setResult(RESULT_OK)
                },
                onMiuixCambio = { transformar ->
                    val nuevo = transformar(MiuixStore.load(activity))
                    MiuixStore.save(activity, nuevo)
                    // La copia por estilo conserva estos valores al cambiar a
                    // Material 3 y volver a MIUIX.
                    StyleConfigStore.saveFromMiuix(activity, nuevo)
                    if (nuevo.enabled) {
                        ThemeManager.setCornerPercent(activity, nuevo.cornerPercent)
                        ThemeManager.setCardOpacity(activity, nuevo.cardOpacity)
                        ThemeManager.setGlassBlur(activity, nuevo.blur)
                        ThemeManager.setBottomStyle(activity, nuevo.bottomStyle)
                    }
                    miuix = nuevo
                    styleVisuals = StyleConfigStore.current(activity)
                    corners = ThemeManager.getCornerPercent(activity)
                    generation += 1
                },
                onMiuixAplicar = { aplicarEstilo(ThemeManager.STYLE_MIUIX) },
                onMiuixDesactivar = {
                    val previo = MiuixStore.load(activity).previousStyle
                    aplicarEstilo(
                        if (previo == ThemeManager.STYLE_MIUIX) {
                            ThemeManager.STYLE_M3
                        } else {
                            previo
                        }
                    )
                },
                onLanguage = { language ->
                    LocaleManager.set(activity, language)
                    activity.recreate()
                },
                onBack = {
                    activity.setResult(RESULT_OK)
                    activity.finish()
                }
            )

            if (confirmReset) {
                LabDialog(
                    title = activity.getString(R.string.theme_reset),
                    palette = palette,
                    onDismiss = { confirmReset = false }
                ) {
                    Text(
                        activity.getString(R.string.theme_reset_confirm),
                        color = Color(palette.muted),
                        fontSize = fsp(10f),
                        lineHeight = fsp(15f)
                    )
                    Spacer(Modifier.height(16.dp))
                    LabActionsRow {
                        TemaAction(
                            activity.getString(R.string.theme_cancel),
                            LabActionStyle.OUTLINE_MUTED,
                            palette,
                            { confirmReset = false },
                            modifier = Modifier.weight(1f)
                        )
                        TemaAction(
                            activity.getString(R.string.theme_reset_do),
                            LabActionStyle.FILLED_RED,
                            palette,
                            {
                                confirmReset = false
                                messageIsError = false
                                message = "Restableciendo el tema…"
                                alcanceZip.launch {
                                    val resultado = withContext(Dispatchers.IO) {
                                        ThemeArchive.resetear(activity)
                                    }
                                    messageIsError = !resultado.ok
                                    message = if (resultado.ok) {
                                        recargarTema()
                                        activity.setResult(RESULT_OK)
                                        activity.getString(R.string.theme_reset_ok)
                                    } else {
                                        activity.getString(
                                            R.string.theme_archive_error,
                                            resultado.mensaje
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            }
            }
        }
    }
    override fun onPause() {
        // Cualquier cambio de tipografía o contorno debe reconstruir la
        // pantalla principal al volver, igual que un cambio de tema.
        setResult(RESULT_OK)
        // 111: vaciar las escrituras coalescidas pendientes al salir de
        // Temas para no perder el último valor del slider.
        StyleConfigStore.esperarPersistencia()
        MiuixStore.esperarPersistencia()
        InfiniteThemeLab.esperarPersistencia()
        super.onPause()
    }
}

@Composable
private fun ThemePresetScreen(
    palette: ThemeManager.Palette,
    ajustes: BackgroundSettings,
    generation: Int,
    corners: Int,
    uiStyle: Int,
    miuix: MiuixSettings,
    listState: androidx.compose.foundation.lazy.LazyListState,
    labState: ThemeLabState,
    combinacion: ThemeCombination?,
    autoActiva: Boolean,
    autoPausada: Boolean,
    styleVisuals: Map<Int, StyleVisuals>,
    editingStyle: Int,
    onEditingStyle: (Int) -> Unit,
    onVisuals: (Int, StyleVisuals) -> Unit,
    currentLanguage: AppLanguage,
    followSystem: Boolean,
    message: String?,
    messageIsError: Boolean,
    onDismissMessage: () -> Unit,
    onAjustes: ((BackgroundSettings) -> BackgroundSettings) -> Unit,
    onLabGenerar: () -> Unit,
    onLabMultiples: () -> Unit,
    onLabAplicar: (ThemeCombination) -> Unit,
    onLabAutoIniciar: () -> Unit,
    onLabAutoPausar: () -> Unit,
    onLabAutoReanudar: () -> Unit,
    onLabAutoDetener: () -> Unit,
    onLabRegenerar: (String) -> Unit,
    onLabBloqueo: (String) -> Unit,
    onLabAjustes: ((ThemeLabSettings) -> ThemeLabSettings) -> Unit,
    onLabFavorito: (ThemeCombination) -> Unit,
    onLabQuitarFavorito: (Long) -> Unit,
    onLabAnterior: () -> Unit,
    onLabDuplicar: () -> Unit,
    onLabEditar: (ThemeCombination) -> Unit,
    onLabGuardar: () -> Unit,
    onLabExportar: () -> Unit,
    onLabImportar: () -> Unit,
    onSave: () -> Unit,
    onRestore: () -> Unit,
    onReset: () -> Unit,
    onUiStyle: (Int) -> Unit,
    onDisenoFuturista: (DisenoFuturista) -> Unit,
    onMiuixCambio: ((MiuixSettings) -> MiuixSettings) -> Unit,
    onMiuixAplicar: () -> Unit,
    onMiuixDesactivar: () -> Unit,
    onLanguage: (AppLanguage?) -> Unit,
    onBack: () -> Unit
) {
    val uiNames = arrayOf("MATERIAL 3", "LIQUID GLASS", "MIUIX")
    // La posición llega ya recordada desde la Activity para sobrevivir al
    // cambio de estilo sin volver al inicio de Temas.
    Box(Modifier.fillMaxSize()) {
        GlobalAnimatedBackground(palette)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("theme_list"),
            contentPadding = LabScreenPadding,
            verticalArrangement = Arrangement.spacedBy(LabCardSpacing)
        ) {
            item {
                LabHeader(
                    palette = palette,
                    title = stringResource(R.string.theme_title),
                    subtitle = stringResource(R.string.theme_subtitle),
                    onBack = onBack
                )
            }

            item {
                LabCard(
                    palette = palette,
                    number = "",
                    title = "DISEÑOS FUTURISTAS",
                    sectionColor = Color(palette.accent),
                    centerTitle = true
                ) {
                    TemaHelp(
                        "SEIS DISEÑOS COMPLETOS: PALETA, FONDO, CONTORNOS, " +
                            "SUPERFICIES Y RELIEVE EN TODA LA APLICACIÓN. " +
                            "SOLO CAMBIA LA APARIENCIA; NINGUNA FUNCIÓN " +
                            "NI BOTÓN CAMBIA DE COMPORTAMIENTO.",
                        palette
                    )
                    Spacer(Modifier.height(10.dp))
                    val activo = disenoFuturistaActivo()
                    TemaGrid2(DisenosFuturistas.lista.size) { indice ->
                        val diseno = DisenosFuturistas.lista[indice]
                        VistaPreviaDiseno(
                            diseno = diseno,
                            palette = palette,
                            activo = activo?.id == diseno.id,
                            onAplicar = { onDisenoFuturista(diseno) }
                        )
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "",
                    title = stringResource(R.string.theme_card_random),
                    sectionColor = Color(palette.accent),
                    centerTitle = true
                ) {
                    TemaHelp(stringResource(R.string.theme_global_help), palette)
                    Spacer(Modifier.height(10.dp))
                    InfiniteThemePanel(
                        palette = palette,
                        estado = labState,
                        combinacion = combinacion,
                        autoActiva = autoActiva,
                        autoPausada = autoPausada,
                        onGenerar = onLabGenerar,
                        onGenerarMultiples = onLabMultiples,
                        onAplicar = onLabAplicar,
                        onAutoIniciar = onLabAutoIniciar,
                        onAutoPausar = onLabAutoPausar,
                        onAutoReanudar = onLabAutoReanudar,
                        onAutoDetener = onLabAutoDetener,
                        onRegenerar = onLabRegenerar,
                        onBloqueo = onLabBloqueo,
                        onAjustes = onLabAjustes,
                        onFavorito = onLabFavorito,
                        onQuitarFavorito = onLabQuitarFavorito,
                        onAnterior = onLabAnterior,
                        onDuplicar = onLabDuplicar,
                        onEditar = onLabEditar,
                        onGuardarTema = onLabGuardar,
                        onExportar = onLabExportar,
                        onImportar = onLabImportar
                    )
                    Spacer(Modifier.height(8.dp))
                    TemaHelp(
                        "FONDO ${BackgroundCatalog.etiqueta(ajustes.effect)} · " +
                            "CONTORNOS $corners% · ESTILO " +
                            uiNames.getOrElse(uiStyle) { "?" } + " · " +
                            "BG ${hex(palette.bg)} · ACENTO ${hex(palette.accent)}",
                        palette
                    )
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "",
                    title = stringResource(R.string.theme_card_bg),
                    sectionColor = Color(palette.green),
                    centerTitle = true
                ) {
                    TemaHelp(stringResource(R.string.theme_bg_help), palette)
                    Spacer(Modifier.height(8.dp))
                    TemaTile(palette, accent = Color(palette.green)) {
                        // Solo el encabezado numerado «02 FONDO ANIMADO»
                        // nombra la sección; la activación es una única
                        // opción de estado sin repetir el nombre.
                        TemaOption(
                            if (ajustes.enabled) "ACTIVADO" else "DESACTIVADO",
                            ajustes.enabled,
                            palette,
                            accent = Color(palette.green)
                        ) {
                            onAjustes { it.copy(enabled = !it.enabled) }
                        }
                        TemaHelp(
                            "EFECTIVO: " + SeasonCalendar.etiquetaEfectivo(ajustes),
                            palette,
                            Color(palette.accent)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    val categoriasFondo = BackgroundCatalog.porCategoria.entries.toList()
                    TemaGrid2(categoriasFondo.size) { indice ->
                        val (categoria, temas) = categoriasFondo[indice]
                        TemaTile(palette, accent = Color(palette.green)) {
                            TemaTileTitle(categoria, palette, Color(palette.green))
                            Spacer(Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                temas.forEach { tema ->
                                    TemaOption(
                                        tema.label,
                                        ajustes.effect == tema.id,
                                        palette,
                                        accent = Color(palette.green)
                                    ) {
                                        // Elegir un fondo a mano desactiva la temporada
                                        // automática y conserva la selección manual.
                                        onAjustes { it.copy(effect = tema.id, autoSeason = false) }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    TemaTileTitle("CONTROLES DEL EFECTO", palette, Color(palette.green))
                    Spacer(Modifier.height(6.dp))
                    TemaGrid2(6) { indice ->
                        TemaTile(palette, accent = Color(palette.green)) {
                            if (indice == 0) {
                            LabSlider(
                                "INTENSIDAD", ajustes.intensity, 0.2f..2f, palette
                            ) { valor -> onAjustes { it.copy(intensity = valor) } }
                            }
                            if (indice == 1) {
                            LabSlider(
                                "VELOCIDAD", ajustes.speed, 0.1f..3f, palette
                            ) { valor -> onAjustes { it.copy(speed = valor) } }
                            }
                            if (indice == 2) {
                            LabSlider(
                                "DENSIDAD", ajustes.density, 0.2f..2.5f, palette
                            ) { valor -> onAjustes { it.copy(density = valor) } }
                            }
                            if (indice == 3) {
                            LabSlider(
                                "CANTIDAD / TAMAÑO", ajustes.size, 0.4f..2f, palette
                            ) { valor -> onAjustes { it.copy(size = valor) } }
                            }
                            if (indice == 4) {
                            LabSlider(
                                "OPACIDAD", ajustes.opacity, 0.1f..1f, palette
                            ) { valor -> onAjustes { it.copy(opacity = valor) } }
                            }
                            if (indice == 5) {
                            LabSlider(
                                "PROFUNDIDAD", ajustes.depth, 0.2f..2f, palette
                            ) { valor -> onAjustes { it.copy(depth = valor) } }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TemaGrid2(3) { indice ->
                        if (indice == 0) {
                            TemaTile(palette, accent = Color(palette.accent)) {
                                TemaTileTitle(
                                    "DIRECCIÓN DEL MOVIMIENTO", palette,
                                    Color(palette.accent)
                                )
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        BackgroundSettings.DIRECCION_ABAJO to "↓ ABAJO",
                                        BackgroundSettings.DIRECCION_ARRIBA to "↑ ARRIBA",
                                        BackgroundSettings.DIRECCION_DERECHA to "→ DERECHA",
                                        BackgroundSettings.DIRECCION_IZQUIERDA to "← IZQUIERDA"
                                    ).forEach { (valor, etiqueta) ->
                                        TemaOption(
                                            etiqueta,
                                            ajustes.direction == valor,
                                            palette,
                                            accent = Color(palette.accent)
                                        ) { onAjustes { it.copy(direction = valor) } }
                                    }
                                }
                            }
                        } else {
                            val principal = indice == 1
                            TemaTile(palette, accent = Color(palette.green)) {
                                TemaTileTitle(
                                    if (principal) "COLOR PRINCIPAL" else "COLOR SECUNDARIO",
                                    palette, Color(palette.green)
                                )
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        0 to "TEMA",
                                        0xFF22D3EE.toInt() to "CIAN",
                                        0xFF34D399.toInt() to "VERDE",
                                        0xFFFBBF24.toInt() to "ÁMBAR",
                                        0xFFF87171.toInt() to "ROJO",
                                        0xFFF472B6.toInt() to "ROSA",
                                        0xFFA78BFA.toInt() to "VIOLETA",
                                        0xFFFFFFFF.toInt() to "BLANCO"
                                    ).forEach { (valor, etiqueta) ->
                                        TemaOption(
                                            etiqueta,
                                            (if (principal) ajustes.colorPrimary
                                            else ajustes.colorSecondary) == valor,
                                            palette,
                                            accent = Color(
                                                if (valor == 0) {
                                                    if (principal) palette.accent
                                                    else palette.green
                                                } else valor
                                            )
                                        ) {
                                            onAjustes {
                                                if (principal) {
                                                    it.copy(colorPrimary = valor)
                                                } else {
                                                    it.copy(colorSecondary = valor)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    TemaTile(palette, accent = Color(palette.amber)) {
                        TemaTileTitle(
                            "TEMPORADA AUTOMÁTICA", palette, Color(palette.amber)
                        )
                        Spacer(Modifier.height(6.dp))
                        TemaGrid2(5) { indice ->
                            when (indice) {
                                0 -> TemaOption(
                                    if (ajustes.autoSeason) "AUTOMÁTICA: SÍ"
                                    else "AUTOMÁTICA: NO",
                                    ajustes.autoSeason,
                                    palette,
                                    accent = Color(palette.amber)
                                ) { onAjustes { it.copy(autoSeason = !it.autoSeason) } }
                                1 -> TemaOption(
                                    "HEMISFERIO NORTE",
                                    ajustes.region == "MX" ||
                                        ajustes.hemisphere ==
                                        BackgroundSettings.HEMISFERIO_NORTE,
                                    palette,
                                    accent = Color(palette.amber)
                                ) {
                                    onAjustes {
                                        it.copy(
                                            hemisphere =
                                            BackgroundSettings.HEMISFERIO_NORTE
                                        )
                                    }
                                }
                                2 -> TemaOption(
                                    "HEMISFERIO SUR",
                                    ajustes.region != "MX" &&
                                        ajustes.hemisphere ==
                                        BackgroundSettings.HEMISFERIO_SUR,
                                    palette,
                                    accent = Color(palette.amber)
                                ) {
                                    // México está en el hemisferio norte: elegir sur
                                    // cambia la región en lugar de dejar un estado
                                    // contradictorio en la interfaz.
                                    onAjustes {
                                        it.copy(
                                            region = "OTRA",
                                            hemisphere =
                                            BackgroundSettings.HEMISFERIO_SUR
                                        )
                                    }
                                }
                                3 -> TemaOption(
                                    "REGIÓN: MÉXICO",
                                    ajustes.region == "MX",
                                    palette,
                                    accent = Color(palette.amber)
                                ) {
                                    onAjustes {
                                        it.copy(
                                            region = "MX",
                                            hemisphere =
                                            BackgroundSettings.HEMISFERIO_NORTE
                                        )
                                    }
                                }
                                else -> TemaOption(
                                    "OTRA REGIÓN",
                                    ajustes.region != "MX",
                                    palette,
                                    accent = Color(palette.amber)
                                ) { onAjustes { it.copy(region = "OTRA") } }
                            }
                        }
                        if (ajustes.region == "MX") {
                            TemaHelp(
                                "México usa siempre el hemisferio norte " +
                                    "para las estaciones.",
                                palette
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TemaHelp(
                        "Fechas personalizadas (MM-DD). Si se rellenan, dentro de " +
                            "ese rango se usa el efecto del rango elegido abajo; " +
                            "fuera, el calendario.",
                        palette
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LabTextField(
                            ajustes.customStart,
                            { texto ->
                                onAjustes {
                                    it.copy(customStart = texto.take(5))
                                }
                            },
                            "INICIO MM-DD",
                            palette,
                            modifier = Modifier.weight(1f),
                            keyboardType = KeyboardType.Text
                        )
                        LabTextField(
                            ajustes.customEnd,
                            { texto ->
                                onAjustes {
                                    it.copy(customEnd = texto.take(5))
                                }
                            },
                            "FIN MM-DD",
                            palette,
                            modifier = Modifier.weight(1f),
                            keyboardType = KeyboardType.Text
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    // Selector propio del efecto del rango personalizado
                    // (residual 128): antes era el efecto activo al editar
                    // una fecha y cambiarlo exigía reeditarla.
                    TemaTileTitle(
                        "EFECTO DEL RANGO PERSONALIZADO",
                        palette, Color(palette.amber)
                    )
                    Spacer(Modifier.height(6.dp))
                    val efectoRango = ajustes.customEffect
                        .ifBlank { ajustes.effect }
                    TemaGrid2(BackgroundCatalog.themes.size) { indice ->
                        val tema = BackgroundCatalog.themes[indice]
                        TemaOption(
                            tema.label,
                            efectoRango == tema.id,
                            palette,
                            accent = Color(palette.amber)
                        ) {
                            onAjustes { it.copy(customEffect = tema.id) }
                        }
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "",
                    title = stringResource(R.string.language_card),
                    sectionColor = Color(palette.red),
                    centerTitle = true
                ) {
                    TemaHelp(stringResource(R.string.language_help), palette)
                    Spacer(Modifier.height(10.dp))
                    val idiomas = listOf<AppLanguage?>(null) +
                        AppLanguage.values().toList()
                    TemaGrid2(idiomas.size) { indice ->
                        val language = idiomas[indice]
                        if (language == null) {
                            TemaOption(
                                stringResource(R.string.language_system),
                                followSystem,
                                palette,
                                accent = Color(palette.red)
                            ) { onLanguage(null) }
                        } else {
                            TemaOption(
                                language.nativeName,
                                !followSystem && currentLanguage == language,
                                palette,
                                accent = Color(palette.red)
                            ) { onLanguage(language) }
                        }
                    }
                }
            }

            item {
                LabCard(
                    palette = palette,
                    number = "",
                    title = stringResource(R.string.theme_card_archive),
                    sectionColor = Color(palette.amber),
                    centerTitle = true
                ) {
                    TemaHelp(stringResource(R.string.theme_archive_help), palette)
                    Spacer(Modifier.height(12.dp))
                    TemaGrid2(3) { indice ->
                        if (indice == 0) {
                            TemaAction(
                                stringResource(R.string.theme_save),
                                LabActionStyle.FILLED_GREEN,
                                palette,
                                onSave,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (indice == 1) {
                            TemaAction(
                                stringResource(R.string.theme_restore),
                                LabActionStyle.OUTLINE_GREEN,
                                palette,
                                onRestore,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (indice == 2) {
                            TemaAction(
                                stringResource(R.string.theme_reset),
                                LabActionStyle.OUTLINE_RED,
                                palette,
                                onReset,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item { TypographyCard(palette) }

            item { ContourCard(palette) }

            item {
                LabCard(
                    palette = palette,
                    number = "",
                    title = stringResource(R.string.ui_style_card),
                    sectionColor = Color(palette.accent),
                    centerTitle = true
                ) {
                    // Sin estado sombra: el estilo en edición es el mismo que
                    // mantiene la pantalla y sigue al recién aplicado.
                    UnifiedStylePanel(
                        palette = palette,
                        uiStyle = uiStyle,
                        miuix = miuix,
                        visuals = styleVisuals,
                        editingStyle = editingStyle,
                        onEditingStyle = onEditingStyle,
                        onUiStyle = onUiStyle,
                        onVisuals = onVisuals,
                        onMiuixCambio = onMiuixCambio,
                        onMiuixAplicar = onMiuixAplicar,
                        onMiuixDesactivar = onMiuixDesactivar
                    )
                }
            }

            item {
                TemaHelp(stringResource(R.string.theme_footer), palette)
            }
        }

        // El aviso flota sobre la lista: guardar o restaurar ocurre al final
        // de la pantalla y el resultado debe verse sin tener que subir.
        val aviso = message
        if (aviso != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                LabMessage(
                    text = aviso,
                    palette = palette,
                    color = Color(if (messageIsError) palette.red else palette.green),
                    onDismiss = onDismissMessage
                )
            }
        }
    }
}

private fun hex(color: Int): String = String.format(java.util.Locale.US, "#%06X", color and 0xFFFFFF)

/**
 * Vista previa de un diseño futurista: miniatura con su paleta, relieve y
 * secciones, tal como se verá aplicado. Solo visual.
 */
@Composable
private fun VistaPreviaDiseno(
    diseno: DisenoFuturista,
    palette: ThemeManager.Palette,
    activo: Boolean,
    onAplicar: () -> Unit
) {
    val c = diseno.combinacion
    val forma = RoundedCornerShape(
        (c.cornerPercent / 50f * 14f).dp
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(
                Brush.linearGradient(
                    listOf(Color(c.bg), Color(c.card), Color(c.bg))
                )
            )
            .border(
                if (activo) 2.dp else 1.dp,
                Brush.linearGradient(
                    listOf(Color(c.accent), Color(c.sec2), Color(c.accent))
                ),
                forma
            )
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Átomo simplificado: círculo con órbita en el acento del diseño.
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(c.accent).copy(alpha = 0.18f))
                .border(1.5.dp, Color(c.accent), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color(c.accent))
            )
        }
        Spacer(Modifier.height(6.dp))
        androidx.compose.material3.Text(
            diseno.nombre,
            color = Color(c.text),
            fontSize = fsp(11f),
            fontFamily = appFontFamily(),
            fontWeight = pesoGlobal(),
            letterSpacing = fsp(0.8f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2
        )
        androidx.compose.material3.Text(
            diseno.descripcion,
            color = Color(c.muted),
            fontSize = fsp(8.5f),
            fontFamily = appFontFamily(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2
        )
        Spacer(Modifier.height(8.dp))
        // Barras de sección con los cuatro colores del diseño.
        listOf(c.sec1, c.sec2, c.sec3, c.sec4).forEach { colorSeccion ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(13.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(c.card).copy(alpha = 0.85f))
                    .border(
                        1.dp,
                        Color(colorSeccion).copy(alpha = 0.8f),
                        RoundedCornerShape(6.dp)
                    )
            )
            Spacer(Modifier.height(4.dp))
        }
        Spacer(Modifier.height(4.dp))
        TemaAction(
            if (activo) "ACTIVO" else "APLICAR",
            if (activo) LabActionStyle.FILLED_GREEN
            else LabActionStyle.OUTLINE_ACCENT,
            palette,
            onAplicar,
            modifier = Modifier.fillMaxWidth(),
            compact = true
        )
    }
}
