package com.dujani.soundsticker

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Configuración visual de UN estilo de interfaz.
 *
 * Cada estilo (MATERIAL 3, LIQUID GLASS y MIUIX) conserva su propia copia de
 * las decisiones que le afectan: barras, controles, menús, diálogos y
 * superficies. Al cambiar de estilo se materializan sus valores en los motores
 * que ya usa toda la app (`ThemeManager` y `MiuixStore`), de modo que ninguna
 * pantalla necesita conocer detalles de la implementación.
 */
data class StyleVisuals(
    /** 1 = cuadrado, 50 = redondeo actual, 100 = píldora. */
    val cornerPercent: Int = 50,
    /** Opacidad de tarjetas 30..255. */
    val cardOpacity: Int = 210,
    /** Desenfoque de fondo 0..30. */
    val blur: Int = 18,
    /** 0 cristal, 1 sólida, 2 mínima. */
    val bottomStyle: Int = ThemeManager.BOTTOM_GLASS,
    /** 0 automática, 1 sólida, 2 teñida con el acento. */
    val navBar: Int = NAV_AUTO,
    /** 0 estándar, 1 compacta. */
    val toolbar: Int = TOOLBAR_STANDARD,
    /** 0 línea, 1 segmentos, 2 neón. */
    val progress: Int = PROGRESS_LINE,
    /** 0 suave, 1 píldora, 2 rectos. */
    val controls: Int = CONTROL_SOFT,
    /** 0 panel, 1 hoja inferior, 2 neón. */
    val menus: Int = MENU_PANEL,
    /** 0 panel, 1 hoja, 2 neón. */
    val dialogs: Int = DIALOG_PANEL,
    /** 0 tema, 1 elevadas, 2 planas. */
    val surfaces: Int = SURFACE_THEME,
    /** 0 compacto, 1 normal, 2 amplio: altura de botones y controles. */
    val controlScale: Int = 1
) {
    companion object {
        const val NAV_AUTO = 0
        const val NAV_SOLID = 1
        const val NAV_ACCENT = 2

        const val TOOLBAR_STANDARD = 0
        const val TOOLBAR_COMPACT = 1

        const val PROGRESS_LINE = 0
        const val PROGRESS_SEGMENTS = 1
        const val PROGRESS_NEON = 2

        const val CONTROL_SOFT = 0
        const val CONTROL_PILL = 1
        const val CONTROL_SQUARE = 2

        const val MENU_PANEL = 0
        const val MENU_SHEET = 1
        const val MENU_NEON = 2

        const val DIALOG_PANEL = 0
        const val DIALOG_SHEET = 1
        const val DIALOG_NEON = 2

        const val SURFACE_THEME = 0
        const val SURFACE_ELEVATED = 1
        const val SURFACE_FLAT = 2
    }
}

/**
 * Única fuente de verdad de la configuración por estilo.
 *
 * DataStore: `files/datastore/style_config.preferences_pb`.
 * Claves planas (`s0_nav`, `s1_nav`, `s2_nav`, …) para que la migración y las
 * pruebas sean triviales y no dependan de serialización opaca.
 *
 * La selección del estilo sigue viviendo en `InterfaceStyleStore`; aquí solo
 * se guardan las preferencias de cada estilo.
 */
object StyleConfigStore {
    private const val NOMBRE = "style_config"
    private val Context.styleDataStore by preferencesDataStore(name = NOMBRE)

    private val cache = HashMap<Int, StyleVisuals>()

    /**
     * Evita el bucle motor → StyleConfig → motor cuando la configuración se
     * materializa en `ThemeManager`/`MiuixStore`.
     */
    @Volatile
    private var aplicando = false

    private val _estado = MutableStateFlow(HashMap<Int, StyleVisuals>())

    /** Flujo observable de las tres configuraciones. */
    val estado: StateFlow<Map<Int, StyleVisuals>> = _estado.asStateFlow()

    private fun clave(estilo: Int, campo: String) = intPreferencesKey("s${estilo}_$campo")

    /** Solo para pruebas: fuerza a releer DataStore desde cero. */
    fun reiniciarCache() {
        cache.clear()
        _estado.value = HashMap()
    }

    fun cargarBloqueante(context: Context) {
        if (cache.isNotEmpty()) return
        val leido = runCatching {
            runBlocking(Dispatchers.IO) { context.styleDataStore.data.first() }
        }.getOrNull()
        for (estilo in ThemeManager.STYLE_M3..ThemeManager.STYLE_MIUIX) {
            cache[estilo] = leerEstilo(context, estilo, leido)
        }
        _estado.value = HashMap(cache)
    }

    private fun leerEstilo(
        context: Context,
        estilo: Int,
        prefs: androidx.datastore.preferences.core.Preferences?
    ): StyleVisuals {
        val base = defecto(context, estilo)
        if (prefs == null) return base
        fun valor(campo: String, fallback: Int): Int =
            prefs[clave(estilo, campo)] ?: fallback
        return StyleVisuals(
            cornerPercent = valor("corner", base.cornerPercent).coerceIn(1, 100),
            cardOpacity = valor("opacity", base.cardOpacity).coerceIn(30, 255),
            blur = valor("blur", base.blur).coerceIn(0, 30),
            bottomStyle = valor("bottom", base.bottomStyle).coerceIn(0, 2),
            navBar = valor("nav", base.navBar).coerceIn(0, 2),
            toolbar = valor("toolbar", base.toolbar).coerceIn(0, 1),
            progress = valor("progress", base.progress).coerceIn(0, 2),
            controls = valor("controls", base.controls).coerceIn(0, 2),
            menus = valor("menus", base.menus).coerceIn(0, 2),
            dialogs = valor("dialogs", base.dialogs).coerceIn(0, 2),
            surfaces = valor("surfaces", base.surfaces).coerceIn(0, 2),
            controlScale = valor("control", base.controlScale).coerceIn(0, 2)
        )
    }

    /**
     * Valores iniciales. Para el estilo activo se heredan los ajustes reales
     * actuales; los demás reciben una base coherente con su lenguaje visual.
     * Así la migración no pierde nada de lo ya configurado.
     */
    private fun defecto(context: Context, estilo: Int): StyleVisuals {
        val activo = ThemeManager.getUiStyle(context)
        return when (estilo) {
            ThemeManager.STYLE_M3 -> StyleVisuals(
                cornerPercent = if (activo == estilo) {
                    ThemeManager.getCornerPercent(context)
                } else {
                    38
                },
                cardOpacity = if (activo == estilo) {
                    ThemeManager.getCardOpacity(context)
                } else {
                    245
                },
                blur = if (activo == estilo) ThemeManager.getGlassBlur(context) else 0,
                bottomStyle = if (activo == estilo) {
                    ThemeManager.getBottomStyle(context)
                } else {
                    ThemeManager.BOTTOM_SOLID
                },
                navBar = StyleVisuals.NAV_SOLID,
                toolbar = StyleVisuals.TOOLBAR_STANDARD,
                progress = StyleVisuals.PROGRESS_LINE,
                controls = StyleVisuals.CONTROL_SOFT,
                menus = StyleVisuals.MENU_PANEL,
                dialogs = StyleVisuals.DIALOG_PANEL,
                surfaces = StyleVisuals.SURFACE_THEME
            )

            ThemeManager.STYLE_GLASS -> StyleVisuals(
                cornerPercent = if (activo == estilo) {
                    ThemeManager.getCornerPercent(context)
                } else {
                    62
                },
                cardOpacity = if (activo == estilo) {
                    ThemeManager.getCardOpacity(context)
                } else {
                    188
                },
                blur = if (activo == estilo) ThemeManager.getGlassBlur(context) else 22,
                bottomStyle = if (activo == estilo) {
                    ThemeManager.getBottomStyle(context)
                } else {
                    ThemeManager.BOTTOM_GLASS
                },
                navBar = StyleVisuals.NAV_AUTO,
                toolbar = StyleVisuals.TOOLBAR_STANDARD,
                progress = StyleVisuals.PROGRESS_NEON,
                controls = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_SHEET,
                dialogs = StyleVisuals.DIALOG_SHEET,
                surfaces = StyleVisuals.SURFACE_ELEVATED
            )

            else -> {
                val miuix = MiuixStore.load(context)
                StyleVisuals(
                    cornerPercent = miuix.cornerPercent,
                    cardOpacity = miuix.cardOpacity,
                    blur = miuix.blur,
                    bottomStyle = miuix.bottomStyle,
                    navBar = StyleVisuals.NAV_AUTO,
                    toolbar = StyleVisuals.TOOLBAR_STANDARD,
                    progress = StyleVisuals.PROGRESS_SEGMENTS,
                    controls = StyleVisuals.CONTROL_PILL,
                    menus = StyleVisuals.MENU_NEON,
                    dialogs = StyleVisuals.DIALOG_NEON,
                    surfaces = StyleVisuals.SURFACE_ELEVATED,
                    controlScale = miuix.controlScale
                )
            }
        }
    }

    /** Configuración completa de los tres estilos. */
    fun current(context: Context): Map<Int, StyleVisuals> {
        cargarBloqueante(context)
        return HashMap(cache)
    }

    fun forStyle(context: Context, estilo: Int): StyleVisuals {
        cargarBloqueante(context)
        return cache[estilo.coerceIn(ThemeManager.STYLE_M3, ThemeManager.STYLE_MIUIX)]
            ?: defecto(context, estilo)
    }

    /** Configuración del estilo activo, usada por la interfaz de cada pantalla. */
    fun actual(context: Context): StyleVisuals =
        forStyle(context, ThemeManager.getUiStyle(context))

    /** Guarda un estilo y, si está activo, lo aplica de inmediato. */
    fun save(context: Context, estilo: Int, visuales: StyleVisuals) {
        val limpio = estilo.coerceIn(ThemeManager.STYLE_M3, ThemeManager.STYLE_MIUIX)
        val saneado = visuales.copy(
            cornerPercent = visuales.cornerPercent.coerceIn(1, 100),
            cardOpacity = visuales.cardOpacity.coerceIn(30, 255),
            blur = visuales.blur.coerceIn(0, 30),
            bottomStyle = visuales.bottomStyle.coerceIn(0, 2),
            navBar = visuales.navBar.coerceIn(0, 2),
            toolbar = visuales.toolbar.coerceIn(0, 1),
            progress = visuales.progress.coerceIn(0, 2),
            controls = visuales.controls.coerceIn(0, 2),
            menus = visuales.menus.coerceIn(0, 2),
            dialogs = visuales.dialogs.coerceIn(0, 2),
            surfaces = visuales.surfaces.coerceIn(0, 2),
            controlScale = visuales.controlScale.coerceIn(0, 2)
        )
        cache[limpio] = saneado
        _estado.value = HashMap(cache)
        persistir(context, limpio, saneado)
        if (ThemeManager.getUiStyle(context) == limpio) {
            aplicarEnMotores(context, limpio, saneado)
        }
        ThemeManager.notificarCambio()
    }

    /**
     * Materializa la configuración del estilo en los motores globales.
     * MIUIX conserva `enabled` y sus preferencias propias; M3/GLASS escriben
     * los mismos valores en `ThemeManager` para que las vistas Java cambien.
     */
    private fun persistir(context: Context, estilo: Int, visuales: StyleVisuals) {
        runCatching {
            runBlocking(Dispatchers.IO) {
                context.styleDataStore.edit { prefs ->
                    prefs[clave(estilo, "corner")] = visuales.cornerPercent
                    prefs[clave(estilo, "opacity")] = visuales.cardOpacity
                    prefs[clave(estilo, "blur")] = visuales.blur
                    prefs[clave(estilo, "bottom")] = visuales.bottomStyle
                    prefs[clave(estilo, "nav")] = visuales.navBar
                    prefs[clave(estilo, "toolbar")] = visuales.toolbar
                    prefs[clave(estilo, "progress")] = visuales.progress
                    prefs[clave(estilo, "controls")] = visuales.controls
                    prefs[clave(estilo, "menus")] = visuales.menus
                    prefs[clave(estilo, "dialogs")] = visuales.dialogs
                    prefs[clave(estilo, "surfaces")] = visuales.surfaces
                    prefs[clave(estilo, "control")] = visuales.controlScale
                }
            }
        }
    }

    fun aplicar(context: Context, estilo: Int) {
        val visuales = forStyle(context, estilo)
        aplicarEnMotores(context, estilo, visuales)
        ThemeManager.notificarCambio()
    }

    /**
     * Sincroniza un cambio hecho en los controles históricos (contorno de
     * Tipografía, panel MIUIX o intents) con la copia del estilo activo. Así
     * no hay dos valores contradictorios ni se pierde la preferencia al
     * cambiar de estilo.
     */
    fun mirror(context: Context, campo: String, valor: Int) {
        if (aplicando) return
        val estilo = ThemeManager.getUiStyle(context)
        val actual = forStyle(context, estilo)
        val nuevo = when (campo) {
            "corner" -> actual.copy(cornerPercent = valor.coerceIn(1, 100))
            "opacity" -> actual.copy(cardOpacity = valor.coerceIn(30, 255))
            "blur" -> actual.copy(blur = valor.coerceIn(0, 30))
            "bottom" -> actual.copy(bottomStyle = valor.coerceIn(0, 2))
            "control" -> actual.copy(controlScale = valor.coerceIn(0, 2))
            else -> return
        }
        if (nuevo == actual) return
        cache[estilo] = nuevo
        _estado.value = HashMap(cache)
        runCatching {
            runBlocking(Dispatchers.IO) {
                context.styleDataStore.edit { prefs ->
                    prefs[clave(estilo, campo)] = when (campo) {
                        "corner" -> nuevo.cornerPercent
                        "opacity" -> nuevo.cardOpacity
                        "blur" -> nuevo.blur
                        "control" -> nuevo.controlScale
                        else -> nuevo.bottomStyle
                    }
                }
            }
        }
    }

    private fun aplicarEnMotores(context: Context, estilo: Int, visuales: StyleVisuals) {
        aplicando = true
        try {
        ThemeManager.setCornerPercent(context, visuales.cornerPercent)
        ThemeManager.setCardOpacity(context, visuales.cardOpacity)
        ThemeManager.setGlassBlur(context, visuales.blur)
        ThemeManager.setBottomStyle(context, visuales.bottomStyle)
        if (estilo == ThemeManager.STYLE_MIUIX) {
            val actual = MiuixStore.load(context)
            MiuixStore.save(
                context,
                actual.copy(
                    cornerPercent = visuales.cornerPercent,
                    cardOpacity = visuales.cardOpacity,
                    blur = visuales.blur,
                    bottomStyle = visuales.bottomStyle,
                    controlScale = visuales.controlScale
                )
            )
        }
        } finally {
            aplicando = false
        }
    }

    /**
     * Captura los valores que vienen de una fuente externa (archivo de tema
     * restaurado, reset o migración) y los guarda como configuración del
     * estilo activo, sin sobrescribirlos con una copia antigua.
     */
    fun adoptarMotores(context: Context) {
        val estilo = ThemeManager.getUiStyle(context)
        val actual = forStyle(context, estilo)
        val nuevo = actual.copy(
            cornerPercent = ThemeManager.getCornerPercent(context),
            cardOpacity = ThemeManager.getCardOpacity(context),
            blur = ThemeManager.getGlassBlur(context),
            bottomStyle = ThemeManager.getBottomStyle(context)
        )
        // Solo se guarda la copia: no se vuelve a escribir en ThemeManager,
        // porque el origen (archivo restaurado o reset) ya fijó esos valores
        // y reescribirlos alteraría el resultado del reset.
        cache[estilo] = nuevo
        _estado.value = HashMap(cache)
        persistir(context, estilo, nuevo)
        ThemeManager.notificarCambio()
    }

    /** Sincroniza los ajustes MIUIX recién editados con la copia por estilo. */
    fun saveFromMiuix(context: Context, miuix: MiuixSettings) {
        val anterior = forStyle(context, ThemeManager.STYLE_MIUIX)
        save(
            context,
            ThemeManager.STYLE_MIUIX,
            anterior.copy(
                cornerPercent = miuix.cornerPercent,
                cardOpacity = miuix.cardOpacity,
                blur = miuix.blur,
                bottomStyle = miuix.bottomStyle,
                controlScale = miuix.controlScale
            )
        )
    }

    /**
     * Firma que incluye todos los valores visuales. MainActivity la usa para
     * reconstruir su interfaz Java cuando cambia una barra, un control o un
     * diálogo sin reiniciar la actividad.
     */
    fun signature(context: Context): Int {
        cargarBloqueante(context)
        var firma = 19
        for (estilo in ThemeManager.STYLE_M3..ThemeManager.STYLE_MIUIX) {
            val v = cache[estilo] ?: continue
            for (valor in intArrayOf(
                v.cornerPercent, v.cardOpacity, v.blur, v.bottomStyle,
                v.navBar, v.toolbar, v.progress, v.controls, v.menus,
                v.dialogs, v.surfaces, v.controlScale
            )) {
                firma = firma * 31 + valor
            }
        }
        return firma
    }

    // --------------------------------------------------------------- efectos

    /**
     * Color de la barra de navegación para la actividad. `AUTO` deja el fondo
     * del tema; `SÓLIDA` usa el color de fondo; `ACENTO` lo tiñe.
     */
    fun navBarColor(context: Context, palette: ThemeManager.Palette): Int =
        when (actual(context).navBar) {
            StyleVisuals.NAV_SOLID -> palette.bg
            StyleVisuals.NAV_ACCENT -> labBlendInt(palette.accent, palette.bg, 0.72f)
            else -> palette.bg
        }

    /** Radio real de botones/controles según el estilo activo. */
    fun controlRadius(context: Context, base: Float): Float =
        when (actual(context).controls) {
            StyleVisuals.CONTROL_PILL -> base + 14f
            StyleVisuals.CONTROL_SQUARE -> 8f
            else -> base
        }

    /** Radio real de diálogos/ventanas; los menús suman su propia variante. */
    fun dialogRadius(context: Context, base: Float): Float {
        val v = actual(context)
        return base + when (v.dialogs) {
            StyleVisuals.DIALOG_SHEET -> -6f
            StyleVisuals.DIALOG_NEON -> 8f
            else -> 0f
        } + when (v.menus) {
            StyleVisuals.MENU_SHEET -> -2f
            StyleVisuals.MENU_NEON -> 4f
            else -> 0f
        }
    }

    /** Elevación de tarjetas: 0 planas, +6 elevadas. */
    fun cardElevation(context: Context, base: Int): Int =
        when (actual(context).surfaces) {
            StyleVisuals.SURFACE_ELEVATED -> base + 6
            StyleVisuals.SURFACE_FLAT -> 0
            else -> base
        }

    /**
     * Superficie de tarjeta/diálogo con la opacidad personalizada aplicada.
     * Las planas usan el fondo; las demás, la tarjeta. La opacidad vale para
     * los tres estilos (antes solo se veía con Liquid Glass).
     */
    fun surfaceColor(context: Context, palette: ThemeManager.Palette): Int {
        val base = if (actual(context).surfaces == StyleVisuals.SURFACE_FLAT) {
            palette.bg
        } else {
            palette.card
        }
        return conOpacidadTarjeta(context, base)
    }

    /** Alfa 0..1 de la opacidad de tarjetas del estilo activo. */
    @JvmStatic
    fun cardAlpha(context: Context): Float =
        actual(context).cardOpacity.coerceIn(30, 255) / 255f

    /** Aplica la opacidad de tarjetas a cualquier color de superficie. */
    @JvmStatic
    fun conOpacidadTarjeta(context: Context, color: Int): Int =
        (actual(context).cardOpacity.coerceIn(30, 255) shl 24) or
            (color and 0x00FFFFFF)

    /** Desenfoque de fondo elegido (0..30) del estilo activo. */
    @JvmStatic
    fun blurDp(context: Context): Int = actual(context).blur.coerceIn(0, 30)

    /**
     * Altura de un control según el tamaño elegido (compacto/normal/amplio).
     * Es la única fórmula: la usan Compose, MIUIX y las vistas Java.
     */
    @JvmStatic
    fun controlHeightDp(context: Context, base: Int): Int =
        (base + (actual(context).controlScale.coerceIn(0, 2) - 1) * 6)
            .coerceAtLeast(28)

    /**
     * Desenfoque real detrás de una ventana (diálogos) con el valor elegido,
     * sea cual sea el estilo activo. Android 12+; en versiones anteriores la
     * ventana conserva su atenuación y la superficie translúcida.
     */
    @JvmStatic
    fun aplicarDesenfoqueVentana(activity: Activity) {
        aplicarDesenfoqueVentana(activity.window, activity)
    }

    @JvmStatic
    fun aplicarDesenfoqueVentana(window: android.view.Window?, context: Context) {
        if (window == null) return
        val blur = blurDp(context)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val px = (blur * context.resources.displayMetrics.density).toInt()
                window.setBackgroundBlurRadius(px)
            }
        }
    }

    fun toolbarCompact(context: Context): Boolean =
        actual(context).toolbar == StyleVisuals.TOOLBAR_COMPACT

    fun progressStyle(context: Context): Int = actual(context).progress

    /**
     * Aplica las barras del sistema según el estilo activo. Se llama desde
     * `onResume` de las pantallas Java y Compose para que la preferencia no
     * quede guardada sin efecto.
     */
    @JvmStatic
    fun aplicarBarrasDeEstilo(activity: Activity) {
        val palette = ThemeManager.load(activity)
        val estilo = actual(activity)
        val nav = navBarColor(activity, palette)
        val transparente = estilo.bottomStyle == ThemeManager.BOTTOM_MINIMAL
        val color = if (transparente) Color.TRANSPARENT else nav
        runCatching {
            activity.window.navigationBarColor = color
            activity.window.statusBarColor = palette.bg
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                activity.window.navigationBarDividerColor = when (estilo.bottomStyle) {
                    ThemeManager.BOTTOM_GLASS ->
                        labBlendInt(palette.accent, nav, 0.72f)
                    else -> Color.TRANSPARENT
                }
            }
        }
    }

    private fun labBlendInt(from: Int, to: Int, amount: Float): Int {
        val a = 1f - amount
        val r = (((from ushr 16) and 0xFF) * a + ((to ushr 16) and 0xFF) * amount).toInt()
        val g = (((from ushr 8) and 0xFF) * a + ((to ushr 8) and 0xFF) * amount).toInt()
        val b = ((from and 0xFF) * a + (to and 0xFF) * amount).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
