package com.dujani.soundsticker.dashboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dujani.soundsticker.Actualizaciones
import com.dujani.soundsticker.AnimacionesUi
import com.dujani.soundsticker.AppearanceStore
import com.dujani.soundsticker.AppTypographyScope
import com.dujani.soundsticker.DiagnosticoActivity
import com.dujani.soundsticker.GlobalBackgroundView
import com.dujani.soundsticker.LocaleManager
import com.dujani.soundsticker.MiuixAppTheme
import com.dujani.soundsticker.OutlineIntensity
import com.dujani.soundsticker.StyleConfigStore
import com.dujani.soundsticker.ThemeManager
import com.dujani.soundsticker.fsp
import com.dujani.soundsticker.rememberLabPalette
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * StickerTech Dashboard integrado en la app existente.
 *
 * Migrada a Kotlin + Jetpack Compose (fase 2) conservando los mismos textos
 * literales, datos, tarjetas, acciones y navegación que la versión de vistas
 * clásicas: fondo animado global e icono ecualizador reutilizados tal cual
 * (AndroidView, la misma clase que la pantalla principal), tarjetas de
 * cristal, pulso e insignia de WhatsApp reimplementados en Compose, y
 * tema, tipografía, contorno y fondo observados en tiempo real sin recrear
 * la actividad. La lógica de datos sigue en DashboardViewModel y en
 * Actualizaciones, sin tocar.
 */
class DashboardActivity : ComponentActivity(), DashboardViewModel.Listener {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    private var viewModel: DashboardViewModel? = null
    private var packageReceiver: BroadcastReceiver? = null
    private var receiverRegistered = false

    /** Estado leído del dispositivo; null mientras se lee o si no hay datos. */
    private var estado by mutableStateOf<DashboardState?>(null)
    private var cargando by mutableStateOf(true)
    private var etiquetaActualizarDatos by mutableStateOf("↻ ACTUALIZAR")
    /** Estado del botón «Actualizar aplicación»; sobrevive a los refrescos. */
    private var comprobandoActualizacion by mutableStateOf(false)
    private var estadoActualizacion by mutableStateOf<String?>(null)
    private var dialogo by mutableStateOf<DialogoActualizacion?>(null)
    /** Fuerza releer el esquema al volver a primer plano o girar. */
    private var relectura by mutableIntStateOf(0)

    // Detección automática también desde Información: antes solo existía
    // en MainActivity y al reabrir la app sobre esta pantalla nunca se
    // comprobaba ni aparecía el aviso.
    private var versionDialogoAutomaticoMostrada: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.iniciar(this)
        configureWindow(DashboardTheme.scheme(this))
        viewModel = DashboardViewModel().also { it.setListener(this) }
        setContent {
            AppTypographyScope {
                MiuixAppTheme {
                    PantallaDashboard()
                }
            }
        }
        viewModel?.refresh(this)
    }

    @Suppress("DEPRECATION")
    private fun configureWindow(scheme: DashboardTheme.Scheme) {
        val window = window
        // La ventana no pinta ningún color fijo: deja ver el fondo animado del
        // tema activo que se dibuja en GlobalBackgroundView.
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        try {
            window.navigationBarDividerColor = Color.TRANSPARENT
        } catch (ignored: RuntimeException) {
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        }
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (DashboardTheme.luminance(scheme.bgTop) > 0.55f) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.decorView.systemUiVisibility = flags
    }

    override fun onState(state: DashboardState?) {
        estado = state
        cargando = false
        // Al reconstruirse el contenido, la etiqueta vuelve a su texto base.
        etiquetaActualizarDatos = "↻ ACTUALIZAR"
    }

    // ------------------------------------------------------------------ UI

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun PantallaDashboard() {
        val context = LocalContext.current
        val palette = rememberLabPalette()
        // Tema, tipografía, contorno y estilo se observan en tiempo real: al
        // cambiarlos en TEMAS esta pantalla se repinta sin recrearse.
        val apariencia by AppearanceStore.estado.collectAsState()
        val estiloActual by StyleConfigStore.estado.collectAsState()
        val cambioTema by ThemeManager.cambio.collectAsState()
        val scheme = remember(
            palette.bg, palette.card, palette.accent, palette.text,
            palette.muted, palette.green, palette.amber, palette.red,
            apariencia, estiloActual, cambioTema, relectura
        ) { DashboardTheme.scheme(context) }
        val animationsEnabled = DashboardTheme.animationsEnabled(context) &&
            !AnimacionesUi.reducirForzado
        val desenfoque = remember(estiloActual, cambioTema, relectura) {
            StyleConfigStore.blurDp(context)
        }

        Box(Modifier.fillMaxSize()) {
            // Mismo motor global que la pantalla principal: la vista se
            // recrea solo si cambia la firma del tema o el desenfoque.
            key(scheme.signature, desenfoque) {
                AndroidView(
                    factory = { contexto ->
                        GlobalBackgroundView(
                            contexto, ThemeManager.load(contexto)
                        ).apply {
                            if (desenfoque > 0) {
                                try {
                                    setRenderEffect(
                                        android.graphics.RenderEffect
                                            .createBlurEffect(
                                                DashboardTheme.dp(
                                                    contexto, desenfoque * 0.8f
                                                ).toFloat(),
                                                DashboardTheme.dp(
                                                    contexto, desenfoque * 0.8f
                                                ).toFloat(),
                                                Shader.TileMode.CLAMP
                                            )
                                    )
                                } catch (ignored: RuntimeException) {
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            val barras = WindowInsets.systemBars
                .only(WindowInsetsSides.Vertical).asPaddingValues()
            // Sin overscroll, como el ScrollView clásico.
            CompositionLocalProvider(
                LocalOverscrollFactory provides null
            ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(barras)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, top = 8.dp, end = 18.dp, bottom = 28.dp)
            ) {
                BarraSuperior(scheme)
                when {
                    cargando -> {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 90.dp, bottom = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // La única barra de progreso de la app vive bajo
                            // «Repetir vídeo corto». Aquí la lectura del
                            // dispositivo se indica solo con texto.
                            TextoDashboard(
                                "LEYENDO EL DISPOSITIVO…", 10f,
                                ComposeColor(scheme.muted),
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .graphicsLayer { alpha = 0.7f }
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        SeccionActualizacion(scheme)
                    }
                    estado == null -> {
                        Spacer(Modifier.height(14.dp))
                        TarjetaInfo(
                            scheme, "Sin datos",
                            "No se pudo leer el estado del dispositivo.",
                            scheme.red
                        )
                        Spacer(Modifier.height(22.dp))
                        SeccionActualizacion(scheme)
                    }
                    else -> ContenidoDashboard(
                        scheme, estado!!, animationsEnabled
                    )
                }
            }
            }
        }
        dialogo?.let { actual ->
            DialogoDeActualizacion(scheme, actual)
        }
    }

    @Composable
    private fun ContenidoDashboard(
        scheme: DashboardTheme.Scheme,
        state: DashboardState,
        animationsEnabled: Boolean
    ) {
        if (state.error != null) {
            Spacer(Modifier.height(14.dp))
            TarjetaInfo(scheme, "ERROR DE LECTURA", state.error, scheme.red)
        }
        val device = state.device
        if (device == null) {
            Spacer(Modifier.height(14.dp))
            TarjetaInfo(
                scheme, "DATOS NO DISPONIBLES",
                "El dispositivo no devolvió información. Vuelve a actualizar.",
                scheme.red
            )
            Spacer(Modifier.height(22.dp))
            SeccionActualizacion(scheme)
            return
        }
        val app = state.app
        val compatibility = state.compatibility

        Spacer(Modifier.height(14.dp))
        Cabecera(scheme, device, animationsEnabled)
        Spacer(Modifier.height(22.dp))
        EtiquetaSeccion(scheme, "WHATSAPP")
        if (state.whatsApps.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            TarjetaInfo(
                scheme, "SIN DATOS DE WHATSAPP",
                "PackageManager no devolvió aplicaciones.", scheme.red
            )
        } else {
            state.whatsApps.forEachIndexed { index, info ->
                Spacer(Modifier.height(10.dp))
                TarjetaWhatsApp(scheme, info, index, state, animationsEnabled)
            }
        }

        Spacer(Modifier.height(22.dp))
        EtiquetaSeccion(scheme, "DIAGNÓSTICO DEL SISTEMA")
        Spacer(Modifier.height(10.dp))
        TarjetaDiagnostico(scheme)

        Spacer(Modifier.height(24.dp))
        EtiquetaSeccion(scheme, "GUÍA RÁPIDA")
        Spacer(Modifier.height(8.dp))
        val columnas =
            if (LocalConfiguration.current.screenWidthDp < 360) 1 else 2
        val compatValue: String
        val compatColor: Int
        if (compatibility == null || compatibility.minSdk <= 0) {
            compatValue = "N/D"
            compatColor = scheme.muted
        } else if (compatibility.compatible) {
            compatValue = "COMPATIBLE"
            compatColor = scheme.green
        } else {
            compatValue = "NO COMPATIBLE"
            compatColor = scheme.red
        }
        val compatSub = StringBuilder()
        if (compatibility != null) {
            compatSub.append("min ").append(compatibility.minSdkName)
                .append(" · target ").append(compatibility.targetSdkName)
                .append("\nDispositivo ").append(compatibility.deviceName)
                .append(" · WhatsApp ")
                .append(if (compatibility.whatsAppReady) "listo" else "no listo")
            if (compatibility.targetAboveDevice) {
                compatSub.append("\nObjetivo superior al dispositivo (no bloquea)")
            }
            if (compatibility.error != null) {
                compatSub.append("\n").append(compatibility.error)
            }
        } else {
            compatSub.append("Sin datos de compatibilidad")
        }
        val metricas = listOf(
            Metrica(
                "◈", "DISPOSITIVO", device.modelDisplay(), deviceSub(device),
                scheme.accent
            ),
            Metrica(
                "A", "ANDROID / API",
                AndroidVersionMapper.shortName(device.sdkInt),
                "API " + device.sdkInt + " · release " + device.androidRelease,
                scheme.cyan
            ),
            Metrica(
                "APP", "VERSIÓN DE LA APP",
                if (app == null) "N/D" else app.label + " v" + app.versionName,
                if (app == null) "PackageInfo no disponible"
                else "Código " + app.versionCode + " · " + app.buildType,
                scheme.green
            ),
            Metrica(
                "✓", "COMPATIBILIDAD", compatValue, compatSub.toString(),
                compatColor
            )
        )
        metricas.chunked(columnas).forEachIndexed { fila, grupo ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
            ) {
                grupo.forEachIndexed { columna, metrica ->
                    val index = fila * columnas + columna
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(4.dp)
                    ) {
                        TarjetaMetrica(
                            scheme, metrica, index, state, animationsEnabled,
                            Modifier.fillMaxSize()
                        )
                    }
                }
                repeat(columnas - grupo.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Pie(scheme, state, animationsEnabled)
        Spacer(Modifier.height(14.dp))
        BotonVolver(scheme)
        // Al final del apartado Información, centrado: botón para comprobar
        // actualizaciones y, debajo, la versión instalada.
        Spacer(Modifier.height(22.dp))
        SeccionActualizacion(scheme)
    }

    @Composable
    private fun BarraSuperior(scheme: DashboardTheme.Scheme) {
        val context = LocalContext.current
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val formaCerrar = RoundedCornerShape(
                (12f * scheme.cornerScale).dp
            )
            Box(
                Modifier
                    .size(38.dp)
                    .clip(formaCerrar)
                    .then(
                        bordeContorno(
                            OutlineIntensity.color(
                                DashboardTheme.withAlpha(scheme.accent, 0x88),
                                0x88
                            ),
                            formaCerrar
                        )
                    )
                    .semantics {
                        contentDescription = "Cerrar dashboard"
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { finish() },
                contentAlignment = Alignment.Center
            ) {
                TextoDashboard(
                    "←", 22f, ComposeColor(scheme.text),
                    align = TextAlign.Center
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
            ) {
                TextoDashboard(
                    "INFORMACIÓN", 10f, ComposeColor(scheme.accent),
                    letterSpacingEm = 0.22f
                )
                TextoDashboard(
                    "DIAGNÓSTICO LOCAL · ANDROID 16", 7.5f,
                    ComposeColor(scheme.muted), letterSpacingEm = 0.08f
                )
            }
            val formaPildora = RoundedCornerShape(scheme.cornerDp(16f).dp)
            Box(
                Modifier
                    .heightIn(
                        min = StyleConfigStore.controlHeightDp(context, 40).dp
                    )
                    .clip(formaPildora)
                    .background(
                        ComposeColor(
                            DashboardTheme.withAlpha(scheme.cyan, 0x26)
                        )
                    )
                    .then(
                        bordeContorno(
                            OutlineIntensity.color(
                                DashboardTheme.withAlpha(scheme.cyan, 0x88),
                                0x88
                            ),
                            formaPildora
                        )
                    )
                    .semantics {
                        contentDescription = "Actualizar datos del dashboard"
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        viewModel?.let {
                            it.refresh(this@DashboardActivity)
                            etiquetaActualizarDatos = "ACTUALIZANDO…"
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                TextoDashboard(
                    etiquetaActualizarDatos, 8f, ComposeColor(scheme.cyan),
                    align = TextAlign.Center
                )
            }
        }
    }

    @Composable
    private fun Cabecera(
        scheme: DashboardTheme.Scheme,
        device: DeviceSnapshot,
        animationsEnabled: Boolean
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val formaIcono = RoundedCornerShape(scheme.cornerDp(18f).dp)
            Box(
                Modifier
                    .size(64.dp)
                    .shadow(8.dp, formaIcono, clip = false)
                    .clip(formaIcono)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                ComposeColor(scheme.accent),
                                ComposeColor(scheme.navy),
                                ComposeColor(scheme.bgTop)
                            )
                        )
                    )
                    .then(
                        bordeContorno(
                            OutlineIntensity.color(
                                DashboardTheme.withAlpha(scheme.accent, 0x77),
                                0x77
                            ),
                            formaIcono
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Misma animación que el icono principal del Laboratorio: se
                // reutiliza EqualizerView en modo neón, sin variantes
                // estáticas. Se recrea si cambia la firma del tema.
                key(scheme.signature) {
                    AndroidView(
                        factory = { contexto ->
                            EqualizerView(contexto, true).apply {
                                contentDescription =
                                    "Icono de ecualizador StickerTech"
                            }
                        },
                        modifier = Modifier.size(46.dp)
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                TextoDashboard(
                    "LABORATORIO", 27f, ComposeColor(scheme.text),
                    letterSpacingEm = 0.04f
                )
                TextoDashboard(
                    "de stickers", 9f, ComposeColor(scheme.accent),
                    letterSpacingEm = 0.12f
                )
                Row(
                    Modifier.padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PuntoPulso(scheme.green, animationsEnabled)
                    TextoDashboard(
                        "SISTEMA EN LÍNEA · " + device.deviceLine(), 7.5f,
                        ComposeColor(scheme.muted),
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun TarjetaWhatsApp(
        scheme: DashboardTheme.Scheme,
        info: WhatsAppInfo,
        index: Int,
        state: DashboardState,
        animationsEnabled: Boolean
    ) {
        val statusColor = scheme.statusColor(info.status)
        TarjetaCristal(
            scheme = scheme,
            modifier = Modifier.fillMaxWidth(),
            rellenoHorizontal = 14.dp,
            rellenoVertical = 13.dp,
            descripcion = "WhatsApp " + info.label + ": " +
                info.statusLabel() + ". " + info.detail,
            entrada = Entrada(
                clave = state.updatedAt, retrasoMs = index * 90L,
                duracionMs = 380, desplazamientoDp = 14f,
                activa = animationsEnabled
            ),
            onClick = {}
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InsigniaWhatsApp(scheme)
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 11.dp)
                ) {
                    TextoDashboard(
                        info.label, 13f, ComposeColor(scheme.text)
                    )
                    TextoDashboard(
                        info.packageName, 7.5f, ComposeColor(scheme.muted),
                        modifier = Modifier.padding(top = 1.dp)
                    )
                    val version = if (info.installed) {
                        "v" + info.versionName + " · código " + info.versionCode +
                            " · min API " + info.minSdk +
                            " · target API " + info.targetSdk
                    } else {
                        "No instalado"
                    }
                    TextoDashboard(
                        version, 8.5f, ComposeColor(scheme.muted),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                val formaPildora = RoundedCornerShape(scheme.cornerDp(16f).dp)
                Box(
                    Modifier
                        .clip(formaPildora)
                        .background(
                            ComposeColor(
                                DashboardTheme.withAlpha(statusColor, 0x26)
                            )
                        )
                        .then(
                            bordeContorno(
                                OutlineIntensity.color(
                                    DashboardTheme.withAlpha(statusColor, 0x88),
                                    0x88
                                ),
                                formaPildora
                            )
                        )
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TextoDashboard(
                        info.statusLabel(), 8f, ComposeColor(statusColor),
                        align = TextAlign.Center
                    )
                }
            }
            Row(
                Modifier.padding(top = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PuntoPulso(statusColor, animationsEnabled)
                TextoDashboard(
                    info.detail, 8f, ComposeColor(scheme.muted),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp)
                )
            }
        }
    }

    @Composable
    private fun TarjetaMetrica(
        scheme: DashboardTheme.Scheme,
        metrica: Metrica,
        index: Int,
        state: DashboardState,
        animationsEnabled: Boolean,
        modifier: Modifier = Modifier
    ) {
        TarjetaCristal(
            scheme = scheme,
            modifier = modifier,
            rellenoHorizontal = 12.dp,
            rellenoVertical = 12.dp,
            descripcion = metrica.title + ": " + metrica.value + ". " +
                metrica.sub,
            entrada = Entrada(
                clave = state.updatedAt, retrasoMs = 100L * index + 120L,
                duracionMs = 420, desplazamientoDp = 18f,
                activa = animationsEnabled
            ),
            onClick = {}
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconoEtiqueta(scheme, metrica.symbol, metrica.accent)
                TextoDashboard(
                    metrica.title, 7.5f, ComposeColor(scheme.muted),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                    letterSpacingEm = 0.08f
                )
            }
            TextoDashboard(
                metrica.value, 12f, ComposeColor(scheme.text),
                modifier = Modifier.padding(top = 8.dp), maxLines = 2
            )
            TextoDashboard(
                metrica.sub, 8f, ComposeColor(scheme.muted),
                modifier = Modifier.padding(top = 4.dp), maxLines = 4
            )
        }
    }

    /**
     * Acceso al panel de diagnóstico real. Cada prueba se ejecuta al abrirlo y
     * se guarda en DataStore; no se muestra ningún estado simulado.
     */
    @Composable
    private fun TarjetaDiagnostico(scheme: DashboardTheme.Scheme) {
        TarjetaCristal(
            scheme = scheme,
            modifier = Modifier.fillMaxWidth(),
            rellenoHorizontal = 14.dp,
            rellenoVertical = 14.dp,
            descripcion = "Abrir el diagnóstico del sistema",
            rolBoton = true,
            onClick = {
                try {
                    startActivity(
                        Intent(this, DiagnosticoActivity::class.java)
                    )
                } catch (ignored: RuntimeException) {
                    // La actividad no está disponible en esta compilación.
                }
            }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconoEtiqueta(scheme, "DG", scheme.cyan)
                TextoDashboard(
                    "COMPONENTES · EVIDENCIA · RECIBOS", 7.5f,
                    ComposeColor(scheme.muted),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp)
                )
            }
            TextoDashboard(
                "DIAGNÓSTICO DEL SISTEMA", 12f, ComposeColor(scheme.text),
                modifier = Modifier.padding(top = 8.dp)
            )
            TextoDashboard(
                "Credenciales y claves Signal · Bad MAC · propiedad del " +
                    "socket · recibos reales · Shizuku · motor Node/FFmpeg. " +
                    "Toca para ejecutar las pruebas.",
                8f, ComposeColor(scheme.muted),
                modifier = Modifier.padding(top = 4.dp)
            )
            TextoDashboard(
                "ABRIR PANEL  →", 8.5f, ComposeColor(scheme.cyan),
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }

    @Composable
    private fun TarjetaInfo(
        scheme: DashboardTheme.Scheme,
        title: String,
        body: String,
        accent: Int
    ) {
        TarjetaCristal(
            scheme = scheme,
            modifier = Modifier.fillMaxWidth(),
            rellenoHorizontal = 14.dp,
            rellenoVertical = 13.dp,
            onClick = null
        ) {
            TextoDashboard(title, 10f, ComposeColor(accent))
            TextoDashboard(
                body, 9f, ComposeColor(scheme.muted),
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }

    @Composable
    private fun Pie(
        scheme: DashboardTheme.Scheme,
        state: DashboardState,
        animationsEnabled: Boolean
    ) {
        Column(Modifier.padding(top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PuntoPulso(scheme.cyan, animationsEnabled)
                val theme =
                    if (state.device != null && state.device.darkTheme) {
                        "OSCURO"
                    } else {
                        "CLARO"
                    }
                TextoDashboard(
                    "TEMA DEL SISTEMA: $theme", 8.5f,
                    ComposeColor(scheme.cyan),
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
            TextoDashboard(
                "DATOS LOCALES · SIN PERMISOS · SIN ENVÍO", 7.5f,
                ComposeColor(scheme.muted),
                modifier = Modifier.padding(top = 5.dp)
            )
            val updated = SimpleDateFormat("HH:mm:ss", Locale.US)
                .format(Date(state.updatedAt))
            TextoDashboard(
                "ÚLTIMA LECTURA: $updated", 7.5f,
                ComposeColor(scheme.muted),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }

    @Composable
    private fun BotonVolver(scheme: DashboardTheme.Scheme) {
        val context = LocalContext.current
        val forma = RoundedCornerShape((14f * scheme.cornerScale).dp)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(
                    min = StyleConfigStore.controlHeightDp(context, 40).dp
                )
                .clip(forma)
                .then(
                    bordeContorno(
                        OutlineIntensity.color(scheme.accent), forma
                    )
                )
                .semantics { role = Role.Button }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { finish() }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            TextoDashboard(
                "VOLVER A STICKERS", 10f, ComposeColor(scheme.accent),
                align = TextAlign.Center
            )
        }
    }

    /**
     * Botón «Actualizar aplicación» al final de Información, centrado, con
     * la versión instalada debajo (leída en tiempo de ejecución). Al
     * pulsarlo comprueba GitHub Releases en ese momento, siempre: también
     * en modo OFFLINE, porque es una acción explícita del usuario, y aunque
     * esa versión se hubiera descartado antes en el banner principal.
     */
    @Composable
    private fun SeccionActualizacion(scheme: DashboardTheme.Scheme) {
        val context = LocalContext.current
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val forma = RoundedCornerShape(scheme.cornerDp(14f).dp)
            Box(
                Modifier
                    .widthIn(min = 220.dp)
                    .heightIn(
                        min = StyleConfigStore.controlHeightDp(context, 46).dp
                    )
                    .shadow(2.dp, forma, clip = false)
                    .clip(forma)
                    .background(ComposeColor(scheme.accent))
                    .then(
                        bordeContorno(
                            OutlineIntensity.color(scheme.accent), forma
                        )
                    )
                    .semantics {
                        contentDescription =
                            "Comprobar si existe una actualización de la " +
                            "aplicación"
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !comprobandoActualizacion
                    ) { comprobarActualizacionManual() }
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                TextoDashboard(
                    if (comprobandoActualizacion) {
                        "Buscando actualizaciones…"
                    } else {
                        "Actualizar aplicación"
                    },
                    12f,
                    if (DashboardTheme.luminance(scheme.accent) > 0.55f) {
                        ComposeColor.Black
                    } else {
                        ComposeColor.White
                    },
                    align = TextAlign.Center
                )
            }
            TextoDashboard(
                "Versión actual: " +
                    Actualizaciones.versionInstalada(context) +
                    " (" + Actualizaciones.versionCodeInstalado(context) + ")",
                9f, ComposeColor(scheme.muted),
                modifier = Modifier.padding(top = 8.dp),
                align = TextAlign.Center
            )
            estadoActualizacion?.let { texto ->
                TextoDashboard(
                    texto, 9f, ComposeColor(scheme.cyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 6.dp, end = 12.dp),
                    align = TextAlign.Center
                )
            }
        }
    }

    @Composable
    private fun EtiquetaSeccion(
        scheme: DashboardTheme.Scheme,
        texto: String
    ) {
        TextoDashboard(
            texto, 8.5f, ComposeColor(scheme.muted),
            letterSpacingEm = 0.2f
        )
    }

    @Composable
    private fun IconoEtiqueta(
        scheme: DashboardTheme.Scheme,
        symbol: String,
        accent: Int
    ) {
        val forma = RoundedCornerShape(scheme.cornerDp(9f).dp)
        Box(
            Modifier
                .clip(forma)
                .background(
                    ComposeColor(DashboardTheme.withAlpha(accent, 0x1F))
                )
                .padding(horizontal = 7.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            TextoDashboard(
                symbol, 8f, ComposeColor(accent), align = TextAlign.Center
            )
        }
    }

    // ------------------------------------------------------- piezas Compose

    /**
     * Tarjeta de cristal: superficie sólida glassStrong, borde de 1 dp en el
     * color de trazo del esquema y radio de 20 dp escalado, como la vista
     * clásica. Al pulsarla se eleva (4 → 12 dp) sin hacer nada más, salvo
     * que lleve acción propia.
     */
    @Composable
    private fun TarjetaCristal(
        scheme: DashboardTheme.Scheme,
        modifier: Modifier = Modifier,
        rellenoHorizontal: androidx.compose.ui.unit.Dp,
        rellenoVertical: androidx.compose.ui.unit.Dp,
        descripcion: String? = null,
        rolBoton: Boolean = false,
        entrada: Entrada? = null,
        onClick: (() -> Unit)?,
        content: @Composable ColumnScope.() -> Unit
    ) {
        val forma = RoundedCornerShape(scheme.cornerDp(20f).dp)
        val interaccion = remember { MutableInteractionSource() }
        val pulsada by interaccion.collectIsPressedAsState()
        val elevacionObjetivo = when {
            onClick == null -> 5.dp
            pulsada -> 12.dp
            else -> 4.dp
        }
        val elevacion by animateDpAsState(
            targetValue = elevacionObjetivo,
            animationSpec = tween(if (pulsada) 120 else 220),
            label = "elevacion-tarjeta"
        )
        var modificador = modifier
        if (entrada != null) {
            val progreso = remember(entrada.clave) {
                Animatable(if (entrada.activa) 0f else 1f)
            }
            LaunchedEffect(entrada.clave, entrada.activa) {
                if (entrada.activa) {
                    progreso.snapTo(0f)
                    delay(entrada.retrasoMs)
                    progreso.animateTo(
                        1f,
                        tween(entrada.duracionMs, easing = Desacelerado)
                    )
                } else {
                    progreso.snapTo(1f)
                }
            }
            val densidad = LocalDensity.current.density
            modificador = modificador.graphicsLayer {
                alpha = progreso.value
                translationY =
                    (1f - progreso.value) * entrada.desplazamientoDp * densidad
            }
        }
        modificador = modificador
            .shadow(elevacion, forma, clip = false)
            .clip(forma)
            .background(ComposeColor(scheme.glassStrong))
            .border(1.dp, ComposeColor(scheme.stroke), forma)
        if (descripcion != null) {
            modificador = modificador.semantics {
                contentDescription = descripcion
                if (rolBoton) role = Role.Button
            }
        }
        if (onClick != null) {
            modificador = modificador.clickable(
                interactionSource = interaccion,
                indication = null,
                onClick = onClick
            )
        }
        Column(
            modificador.padding(
                horizontal = rellenoHorizontal, vertical = rellenoVertical
            ),
            content = content
        )
    }

    /** Punto luminoso con pulso de 2.5 s, misma fórmula que la vista clásica. */
    @Composable
    private fun PuntoPulso(color: Int, animationsEnabled: Boolean) {
        val pulso = if (animationsEnabled) {
            val transicion = rememberInfiniteTransition(label = "pulso")
            val fase by transicion.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * Math.PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    tween(2500, easing = LinearEasing),
                    RepeatMode.Restart
                ),
                label = "fase-pulso"
            )
            0.5f + 0.5f * sin(fase)
        } else {
            0.5f
        }
        Canvas(Modifier.size(14.dp)) {
            val base = minOf(size.width, size.height) * 0.22f
            drawCircle(
                color = ComposeColor(
                    DashboardTheme.withAlpha(
                        color, (0x22 + 0x44 * pulso).toInt()
                    )
                ),
                radius = base * (1.8f + 1.6f * pulso),
                center = center
            )
            drawCircle(
                color = ComposeColor(color),
                radius = max(2f, base),
                center = center
            )
        }
    }

    /** Insignia circular verde con la inicial de WhatsApp. */
    @Composable
    private fun InsigniaWhatsApp(scheme: DashboardTheme.Scheme) {
        val context = LocalContext.current
        val apariencia by AppearanceStore.estado.collectAsState()
        val fuente = remember(apariencia.typography) {
            AppearanceStore.fuenteActual(context)
        }
        Canvas(Modifier.size(44.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val radius = minOf(w, h) / 2f - 2.dp.toPx()
            drawIntoCanvas { lienzo ->
                val nativo = lienzo.nativeCanvas
                val circulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    shader = LinearGradient(
                        0f, 0f, w, h,
                        intArrayOf(
                            DashboardTheme.blend(scheme.green, 0xFFFFFFFF.toInt(), 0.18f),
                            scheme.green,
                            DashboardTheme.blend(scheme.green, 0xFF000000.toInt(), 0.35f)
                        ),
                        null, Shader.TileMode.CLAMP
                    )
                }
                nativo.drawCircle(cx, cy, radius, circulo)
                val anillo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5.dp.toPx()
                    color = DashboardTheme.withAlpha(scheme.green, 0x88)
                }
                nativo.drawCircle(cx, cy, radius, anillo)
                val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFFFF.toInt()
                    typeface = fuente
                    textAlign = Paint.Align.CENTER
                    textSize = w * 0.46f
                }
                val metrics = texto.fontMetrics
                val baseline = cy - (metrics.ascent + metrics.descent) / 2f
                nativo.drawText("W", cx, baseline, texto)
            }
        }
    }

    /**
     * Texto con el tamaño base clásico multiplicado por la escala global
     * (la misma fórmula que aplicaba AppearanceStore.escalar a cada
     * TextView), familia y peso globales heredados, sin relleno de fuente
     * y con el espaciado entre letras en em del original.
     */
    @Composable
    private fun TextoDashboard(
        texto: String,
        baseSp: Float,
        color: ComposeColor,
        modifier: Modifier = Modifier,
        align: TextAlign? = null,
        maxLines: Int = Int.MAX_VALUE,
        letterSpacingEm: Float = 0f
    ) {
        val estiloBase = LocalTextStyle.current
        Text(
            text = texto,
            color = color,
            fontSize = fsp(baseSp),
            lineHeight = fsp(baseSp * 1.3f),
            letterSpacing = if (letterSpacingEm != 0f) {
                fsp(baseSp * letterSpacingEm)
            } else {
                0.sp
            },
            textAlign = align,
            maxLines = maxLines,
            overflow = TextOverflow.Clip,
            style = estiloBase.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            modifier = modifier
        )
    }

    /**
     * Contorno global con la misma fórmula que las vistas clásicas
     * ([OutlineIntensity]): grosor elegido en dp e intensidad como alfa.
     * A 0 en cualquiera de los dos controles no se dibuja nada.
     */
    @Composable
    private fun bordeContorno(colorBase: Int, forma: Shape): Modifier {
        val apariencia by AppearanceStore.estado.collectAsState()
        val ancho = OutlineIntensity.ancho(1f)
        if (apariencia.outlineIntensity <= 0 || ancho <= 0f) {
            return Modifier
        }
        return Modifier.border(ancho.dp, ComposeColor(colorBase), forma)
    }

    private fun deviceSub(device: DeviceSnapshot?): String {
        if (device == null) return "N/D"
        val manufacturer = device.manufacturer
        val brand = device.brand
        if (!TextUtils.equals(manufacturer, brand) &&
            !TextUtils.equals(brand, "N/D")
        ) {
            return "$manufacturer · $brand"
        }
        return manufacturer
    }

    // ------------------------------------------------- diálogo actualización

    private data class DialogoActualizacion(
        val titulo: String,
        val cuerpo: String,
        val info: Actualizaciones.Info?,
        val estado: String? = null,
        val progresoVisible: Boolean = false,
        val progreso: Int = 0,
        val descargarTexto: String = "Descargar e instalar",
        val descargarHabilitado: Boolean = true
    )

    private data class Metrica(
        val symbol: String,
        val title: String,
        val value: String,
        val sub: String,
        val accent: Int
    )

    private data class Entrada(
        val clave: Long,
        val retrasoMs: Long,
        val duracionMs: Int,
        val desplazamientoDp: Float,
        val activa: Boolean
    )

    /** Diálogo con el mismo lenguaje visual del apartado Información. */
    @Composable
    private fun DialogoDeActualizacion(
        scheme: DashboardTheme.Scheme,
        actual: DialogoActualizacion
    ) {
        val context = LocalContext.current
        Dialog(
            onDismissRequest = { dialogo = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val forma = RoundedCornerShape(scheme.cornerDp(16f).dp)
            Column(
                Modifier
                    .fillMaxWidth(0.9f)
                    .shadow(8.dp, forma, clip = false)
                    .clip(forma)
                    .background(ComposeColor(scheme.glassStrong))
                    .then(
                        bordeContorno(
                            OutlineIntensity.color(scheme.accent), forma
                        )
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                TextoDashboard(
                    actual.titulo, 13f, ComposeColor(scheme.accent)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    TextoDashboard(
                        actual.cuerpo, 10f, ComposeColor(scheme.text),
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                actual.estado?.let { textoEstado ->
                    TextoDashboard(
                        textoEstado, 9f, ComposeColor(scheme.muted),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                if (actual.progresoVisible) {
                    AndroidView(
                        factory = { contexto ->
                            ProgressBar(
                                contexto, null,
                                android.R.attr.progressBarStyleHorizontal
                            ).apply {
                                max = 100
                                progress = actual.progreso
                                AppearanceStore.escalar(this)
                            }
                        },
                        update = { barra -> barra.progress = actual.progreso },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .height(3.dp)
                    )
                    TextoDashboard(
                        actual.progreso.toString() + " %", 12f,
                        ComposeColor(scheme.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        align = TextAlign.Center
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement =
                        androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (actual.info != null) {
                        val formaBoton =
                            RoundedCornerShape(scheme.cornerDp(12f).dp)
                        Box(
                            Modifier
                                .heightIn(
                                    min = StyleConfigStore
                                        .controlHeightDp(context, 46).dp
                                )
                                .shadow(2.dp, formaBoton, clip = false)
                                .clip(formaBoton)
                                .background(ComposeColor(scheme.accent))
                                .semantics { role = Role.Button }
                                .clickable(
                                    interactionSource =
                                        remember { MutableInteractionSource() },
                                    indication = null,
                                    enabled = actual.descargarHabilitado
                                ) { iniciarDescarga(actual.info) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TextoDashboard(
                                actual.descargarTexto, 14f,
                                if (DashboardTheme.luminance(scheme.accent) >
                                    0.55f
                                ) {
                                    ComposeColor.Black
                                } else {
                                    ComposeColor.White
                                },
                                align = TextAlign.Center
                            )
                        }
                    }
                    Box(
                        Modifier
                            .heightIn(
                                min = StyleConfigStore
                                    .controlHeightDp(context, 40).dp
                            )
                            .semantics { role = Role.Button }
                            .clickable(
                                interactionSource =
                                    remember { MutableInteractionSource() },
                                indication = null
                            ) { dialogo = null }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TextoDashboard(
                            if (actual.info == null) "Cerrar" else "Ahora no",
                            11f, ComposeColor(scheme.muted),
                            align = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    private fun fijarEstadoActualizacion(texto: String?) {
        estadoActualizacion = texto
    }

    private fun mostrarDialogoActualizacion(
        titulo: String,
        cuerpo: String,
        info: Actualizaciones.Info?
    ) {
        dialogo = DialogoActualizacion(titulo, cuerpo, info)
    }

    private fun comprobarActualizacionManual() {
        if (comprobandoActualizacion) return
        comprobandoActualizacion = true
        fijarEstadoActualizacion("Consultando GitHub Releases…")
        Thread({
            try {
                val info = Actualizaciones.comprobarBloqueante(this)
                runOnUiThread {
                    comprobandoActualizacion = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (info == null) {
                        val mensaje = "Ya estás en la última versión: " +
                            Actualizaciones.versionInstalada(this) +
                            " (" + Actualizaciones
                                .versionCodeInstalado(this) + ")."
                        fijarEstadoActualizacion(mensaje)
                        mostrarDialogoActualizacion(
                            "Sin actualizaciones", mensaje, null
                        )
                    } else {
                        fijarEstadoActualizacion(
                            "Actualización disponible: v" + info.version
                        )
                        mostrarDialogoActualizacion(
                            "Actualización disponible · v" + info.version,
                            "Tamaño: " + Actualizaciones
                                .formatoBytes(info.tamano) +
                                "\nPublicada: " + Actualizaciones
                                    .fechaLegible(info.publicada) +
                                if (info.notas.isEmpty()) {
                                    ""
                                } else {
                                    "\n\n" + info.notas
                                },
                            info
                        )
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    comprobandoActualizacion = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val mensaje = "No se pudo comprobar la actualización: " +
                        e.message +
                        "\nRevisa tu conexión a Internet e inténtalo de nuevo."
                    fijarEstadoActualizacion(mensaje)
                    mostrarDialogoActualizacion(
                        "Error de conexión", mensaje, null
                    )
                }
            }
        }, "comprobar-actualizacion-manual").start()
    }

    private fun iniciarDescarga(info: Actualizaciones.Info) {
        dialogo = dialogo?.copy(
            descargarHabilitado = false,
            descargarTexto = "Descargando…",
            progresoVisible = true,
            progreso = 0,
            estado = "Descargando " + info.apkNombre + " (" +
                Actualizaciones.formatoBytes(info.tamano) + ")…"
        )
        fijarEstadoActualizacion(
            "Descargando actualización v" + info.version + "…"
        )
        Thread({
            try {
                val apk: File = Actualizaciones.descargarBloqueante(
                    this, info
                ) { descargados, total ->
                    val porcentaje = Actualizaciones.porcentajeDescarga(
                        descargados, total
                    )
                    runOnUiThread {
                        dialogo = dialogo?.copy(progreso = porcentaje)
                    }
                }
                runOnUiThread {
                    dialogo = dialogo?.copy(
                        progreso = 100,
                        estado = "Verificado · abriendo el instalador " +
                            "del sistema. Acepta la actualización: " +
                            "tus datos se conservan."
                    )
                    fijarEstadoActualizacion(
                        "Actualización v" + info.version +
                            " descargada y verificada."
                    )
                    try {
                        Actualizaciones.instalarBloqueante(this, apk)
                    } catch (e: Exception) {
                        dialogo = dialogo?.copy(
                            estado = "No se instaló: " + e.message
                        )
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dialogo = dialogo?.copy(
                        estado = "No se instaló: " + e.message,
                        descargarHabilitado = true,
                        descargarTexto = "Reintentar descarga"
                    )
                    fijarEstadoActualizacion(
                        "Error al descargar la actualización: " + e.message
                    )
                }
            }
        }, "descargar-actualizacion").start()
    }

    /**
     * Detección automática al volver a primer plano sobre Información:
     * solo avisa con el diálogo si hay una versión nueva; no descarga ni
     * instala nada sin aceptación. Sin actualización o con error de red
     * no interrumpe (el botón manual sigue informando de todo).
     */
    private fun comprobarActualizacionAutomatica() {
        val ahora = System.currentTimeMillis()
        if (comprobandoAutomatica || comprobandoActualizacion) return
        if (ahora - ultimaComprobacionAutomatica < 15_000L) return
        comprobandoAutomatica = true
        ultimaComprobacionAutomatica = ahora
        Thread({
            try {
                val info = Actualizaciones.comprobarBloqueante(this)
                if (info != null) {
                    val descartada = getSharedPreferences(
                        "sound_sticker", MODE_PRIVATE
                    ).getString("actualizacion_descartada", "")
                    if (info.version != descartada) {
                        runOnUiThread {
                            if (isFinishing || isDestroyed) {
                                return@runOnUiThread
                            }
                            if (info.version ==
                                versionDialogoAutomaticoMostrada
                            ) {
                                return@runOnUiThread
                            }
                            fijarEstadoActualizacion(
                                "Actualización disponible: v" + info.version
                            )
                            mostrarDialogoActualizacion(
                                "Actualización disponible · v" + info.version,
                                "Tamaño: " + Actualizaciones
                                    .formatoBytes(info.tamano) +
                                    "\nPublicada: " + Actualizaciones
                                        .fechaLegible(info.publicada) +
                                    if (info.notas.isEmpty()) {
                                        ""
                                    } else {
                                        "\n\n" + info.notas
                                    },
                                info
                            )
                            versionDialogoAutomaticoMostrada = info.version
                        }
                    }
                }
            } catch (e: Exception) {
                // Reintentar en el próximo regreso a primer plano.
                ultimaComprobacionAutomatica = 0
            } finally {
                comprobandoAutomatica = false
            }
        }, "comprobar-actualizacion-automatica").start()
    }

    // ------------------------------------------------------------ ciclo vida

    override fun onResume() {
        super.onResume()
        // Las barras del sistema siguen el estilo activo unificado.
        StyleConfigStore.aplicarBarrasDeEstilo(this)
        registerPackageReceiver()
        // Al volver de TEMAS se aplica la configuración persistida sin
        // recrear la pantalla ni perder el estado: Compose observa la
        // paleta, la tipografía, el contorno y el estilo en tiempo real.
        AppearanceStore.iniciar(this)
        relectura++
        viewModel?.refresh(this)
        comprobarActualizacionAutomatica()
    }

    override fun onPause() {
        unregisterPackageReceiver()
        // En la siguiente apertura el aviso vuelve a mostrarse si la
        // actualización sigue pendiente.
        versionDialogoAutomaticoMostrada = null
        super.onPause()
    }

    override fun onDestroy() {
        viewModel?.close()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        relectura++
        if (estado != null) etiquetaActualizarDatos = "↻ ACTUALIZAR"
        viewModel?.refresh(this)
    }

    private fun registerPackageReceiver() {
        if (receiverRegistered) return
        packageReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                viewModel?.refresh(this@DashboardActivity)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(
                    packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(packageReceiver, filter)
            }
            receiverRegistered = true
        } catch (ignored: RuntimeException) {
        }
    }

    private fun unregisterPackageReceiver() {
        if (!receiverRegistered || packageReceiver == null) return
        try {
            unregisterReceiver(packageReceiver)
        } catch (ignored: RuntimeException) {
        }
        receiverRegistered = false
        packageReceiver = null
    }

    companion object {
        @Volatile
        private var ultimaComprobacionAutomatica: Long = 0

        @Volatile
        private var comprobandoAutomatica: Boolean = false

        /** DecelerateInterpolator clásico (factor 1): 1 - (1 - t)². */
        private val Desacelerado = Easing { t -> 1f - (1f - t) * (1f - t) }
    }
}
