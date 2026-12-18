/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Activity
import android.content.Context
import android.graphics.Color
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
    /** 0 compacto, 1 normal, 2 amplio: opción rápida de tamaño. */
    val controlScale: Int = 1,
    /**
     * Tamaño fino de controles 0..100 (0 = compacto, 50 = normal,
     * 100 = amplio). Es el valor que manda: las tres opciones rápidas lo
     * fijan en 0/50/100 y el deslizador lo ajusta de forma fina. Se aplica
     * a toda la interfaz sin excepción.
     */
    val controlSizePercent: Int = 50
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

    // 111/112/113: persistencia asíncrona coalescida y ordenada (nunca
    // runBlocking en la UI al arrastrar sliders), distinción entre «no
    // cargado» y «cargado con defectos» y error visible si no se guarda.
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErroresAlcance("estilo"))
    private val pendientes = HashMap<Int, StyleVisuals>()
    private var trabajoPersistencia: Job? = null

    @Volatile
    private var cargado = false

    @Volatile
    private var ultimoIntentoCarga = 0L

    /** Defectos usados si la primera lectura falló (para fusionar). */
    private val baseSinCargar = HashMap<Int, StyleVisuals>()

    private val _errorPersistencia = MutableStateFlow<String?>(null)

    /** Error de guardado en español; null si todo se guardó. */
    val errorPersistencia: StateFlow<String?> = _errorPersistencia.asStateFlow()

    @Volatile
    private var ultimoAvisoError = 0L

    private fun avisarError(context: Context, mensaje: String) {
        _errorPersistencia.value = mensaje
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoAvisoError < 5000L) return
        ultimoAvisoError = ahora
        Handler(Looper.getMainLooper()).post {
            runCatchingSeguro {
                Toast.makeText(
                    context.applicationContext, mensaje, Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun clave(estilo: Int, campo: String) = intPreferencesKey("s${estilo}_$campo")

    /** Solo para pruebas: fuerza a releer DataStore desde cero. */
    fun reiniciarCache() {
        esperarPersistencia()
        synchronized(pendientes) { pendientes.clear() }
        cache.clear()
        baseSinCargar.clear()
        cargado = false
        ultimoIntentoCarga = 0L
        _estado.value = HashMap()
    }

    /**
     * Espera a que termine la escritura pendiente (pruebas y cierre de
     * pantalla). Acotada: el trabajador reintenta unas veces y para.
     */
    fun esperarPersistencia() {
        val trabajo = synchronized(pendientes) { trabajoPersistencia }
        if (trabajo != null) runCatchingSeguro { runBlocking { trabajo.join() } }
    }

    fun cargarBloqueante(context: Context) {
        if (cargado) return
        // 112: si la primera lectura falla, los defectos NO se vuelven
        // «verdad»: se reintenta (con freno para no bloquear cada
        // fotograma) y nada se sobrescribe hasta leer lo guardado.
        val ahora = System.currentTimeMillis()
        if (cache.isNotEmpty() && ahora - ultimoIntentoCarga < 5000L) return
        ultimoIntentoCarga = ahora
        val leido = runCatchingSeguro {
            runBlocking(Dispatchers.IO) { context.styleDataStore.data.first() }
        }.getOrNull()
        if (leido == null) {
            if (cache.isEmpty()) {
                for (estilo in ThemeManager.STYLE_M3..ThemeManager.STYLE_MIUIX) {
                    val defecto = defecto(context, estilo)
                    cache[estilo] = defecto
                    baseSinCargar[estilo] = defecto
                }
                _estado.value = HashMap(cache)
            }
            return
        }
        // Leído de verdad: lo guardado manda, salvo cambios ya hechos en
        // memoria mientras no se había podido cargar (pendientes).
        for (estilo in ThemeManager.STYLE_M3..ThemeManager.STYLE_MIUIX) {
            val guardado = leerEstilo(context, estilo, leido)
            val pendiente = synchronized(pendientes) { pendientes[estilo] }
            cache[estilo] = if (pendiente != null) {
                fusionar(guardado, baseSinCargar[estilo], pendiente)
            } else {
                guardado
            }
        }
        cargado = true
        _estado.value = HashMap(cache)
    }

    /** Aplica sobre lo guardado solo los campos cambiados desde la base. */
    private fun fusionar(
        guardado: StyleVisuals,
        base: StyleVisuals?,
        pendiente: StyleVisuals
    ): StyleVisuals {
        if (base == null) return pendiente
        return StyleVisuals(
            cornerPercent = if (pendiente.cornerPercent != base.cornerPercent)
                pendiente.cornerPercent else guardado.cornerPercent,
            cardOpacity = if (pendiente.cardOpacity != base.cardOpacity)
                pendiente.cardOpacity else guardado.cardOpacity,
            blur = if (pendiente.blur != base.blur)
                pendiente.blur else guardado.blur,
            bottomStyle = if (pendiente.bottomStyle != base.bottomStyle)
                pendiente.bottomStyle else guardado.bottomStyle,
            navBar = if (pendiente.navBar != base.navBar)
                pendiente.navBar else guardado.navBar,
            toolbar = if (pendiente.toolbar != base.toolbar)
                pendiente.toolbar else guardado.toolbar,
            progress = if (pendiente.progress != base.progress)
                pendiente.progress else guardado.progress,
            controls = if (pendiente.controls != base.controls)
                pendiente.controls else guardado.controls,
            menus = if (pendiente.menus != base.menus)
                pendiente.menus else guardado.menus,
            dialogs = if (pendiente.dialogs != base.dialogs)
                pendiente.dialogs else guardado.dialogs,
            surfaces = if (pendiente.surfaces != base.surfaces)
                pendiente.surfaces else guardado.surfaces,
            controlScale = if (pendiente.controlScale != base.controlScale)
                pendiente.controlScale else guardado.controlScale,
            controlSizePercent = if (
                pendiente.controlSizePercent != base.controlSizePercent
            ) pendiente.controlSizePercent else guardado.controlSizePercent
        )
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
            controlScale = valor("control", base.controlScale).coerceIn(0, 2),
            controlSizePercent = valor(
                "control_pct",
                valor("control", base.controlScale).coerceIn(0, 2) * 50
            ).coerceIn(0, 100)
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
                    controlScale = miuix.controlScale,
                    controlSizePercent = miuix.controlSizePercent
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
            controlScale = visuales.controlScale.coerceIn(0, 2),
            controlSizePercent = visuales.controlSizePercent.coerceIn(0, 100)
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
    /**
     * 111: guarda en segundo plano, coalesciendo los ticks de los
     * sliders (solo se escribe el último valor de cada estilo, en
     * orden). El estado en memoria ya es optimista.
     */
    private fun persistir(context: Context, estilo: Int, visuales: StyleVisuals) {
        val app = context.applicationContext
        synchronized(pendientes) {
            pendientes[estilo] = visuales
            if (trabajoPersistencia?.isActive == true) return
            trabajoPersistencia = alcance.launch { drenarPendientes(app) }
        }
    }

    private suspend fun drenarPendientes(context: Context) {
        var intentosSinCargar = 0
        while (true) {
            delay(200L)
            val lote: Map<Int, StyleVisuals>
            synchronized(pendientes) {
                if (pendientes.isEmpty()) return
                lote = HashMap(pendientes)
                pendientes.clear()
            }
            if (!cargado) {
                // 112: antes de escribir hay que leer lo guardado; si no
                // se puede, se reencola y se reintenta sin sobrescribir.
                ultimoIntentoCarga = 0L
                cargarBloqueante(context)
                if (!cargado) {
                    synchronized(pendientes) {
                        for ((estilo, visuales) in lote) {
                            if (estilo !in pendientes) {
                                pendientes[estilo] = visuales
                            }
                        }
                    }
                    if (++intentosSinCargar >= 5) {
                        avisarError(
                            context,
                            "No se pudieron leer los estilos guardados; " +
                                "el cambio se mantiene en pantalla y se " +
                                "reintentará al volver a Temas."
                        )
                        return
                    }
                    delay(1000L * intentosSinCargar)
                    continue
                }
            }
            intentosSinCargar = 0
            for ((estilo, visuales) in lote) {
                // Si llegó un valor más nuevo mientras se escribía, manda
                // el nuevo: este lote ya quedó superado para ese estilo.
                val superado = synchronized(pendientes) {
                    pendientes[estilo]?.let { it != visuales } == true
                }
                if (superado) continue
                val aEscribir = cache[estilo] ?: visuales
                try {
                    context.styleDataStore.edit { prefs ->
                        prefs[clave(estilo, "corner")] = aEscribir.cornerPercent
                        prefs[clave(estilo, "opacity")] = aEscribir.cardOpacity
                        prefs[clave(estilo, "blur")] = aEscribir.blur
                        prefs[clave(estilo, "bottom")] = aEscribir.bottomStyle
                        prefs[clave(estilo, "nav")] = aEscribir.navBar
                        prefs[clave(estilo, "toolbar")] = aEscribir.toolbar
                        prefs[clave(estilo, "progress")] = aEscribir.progress
                        prefs[clave(estilo, "controls")] = aEscribir.controls
                        prefs[clave(estilo, "menus")] = aEscribir.menus
                        prefs[clave(estilo, "dialogs")] = aEscribir.dialogs
                        prefs[clave(estilo, "surfaces")] = aEscribir.surfaces
                        prefs[clave(estilo, "control")] = aEscribir.controlScale
                        prefs[clave(estilo, "control_pct")] =
                            aEscribir.controlSizePercent
                    }
                    _errorPersistencia.value = null
                } catch (e: Exception) {
                    // 113: error visible y reencolado, nunca silencioso.
                    synchronized(pendientes) {
                        if (estilo !in pendientes) pendientes[estilo] = aEscribir
                    }
                    avisarError(
                        context,
                        "No se pudo guardar el estilo; se reintentará. (" +
                            (e.message ?: e.javaClass.simpleName) + ")"
                    )
                    delay(1000L)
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
            "control" -> actual.copy(
                controlScale = valor.coerceIn(0, 2),
                controlSizePercent = valor.coerceIn(0, 2) * 50
            )
            "control_pct" -> actual.copy(
                controlSizePercent = valor.coerceIn(0, 100),
                controlScale = escalaDesdePercent(valor)
            )
            else -> return
        }
        if (nuevo == actual) return
        cache[estilo] = nuevo
        _estado.value = HashMap(cache)
        // 111: mismo guardado asíncrono coalescido que save().
        persistir(context, estilo, nuevo)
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
                    controlScale = visuales.controlScale,
                    controlSizePercent = visuales.controlSizePercent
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
                controlScale = miuix.controlScale,
                controlSizePercent = miuix.controlSizePercent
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
                v.dialogs, v.surfaces, v.controlScale, v.controlSizePercent
            )) {
                firma = firma * 31 + valor
            }
        }
        return firma
    }

    // --------------------------------------------------------------- efectos

    /**
     * Color de la barra de navegación para la actividad. `AUTO` sigue la
     * superficie de las tarjetas; `SÓLIDA` usa el color de fondo;
     * `ACENTO` lo tiñe.
     */
    fun navBarColor(context: Context, palette: ThemeManager.Palette): Int =
        when (actual(context).navBar) {
            StyleVisuals.NAV_SOLID -> palette.bg
            StyleVisuals.NAV_ACCENT -> labBlendInt(palette.accent, palette.bg, 0.72f)
            // AUTOMÁTICA sigue la superficie de las tarjetas; antes
            // devolvía el mismo fondo que SÓLIDA y no se distinguían.
            else -> palette.card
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

    /** Opción rápida (0/1/2) más cercana a un valor fino 0..100. */
    fun escalaDesdePercent(percent: Int): Int = when {
        percent < 25 -> 0
        percent < 75 -> 1
        else -> 2
    }

    /**
     * Factor de tamaño de controles desde el valor fino: 0 % = 0,82
     * (compacto), 50 % = 1,00 (normal), 100 % = 1,22 (amplio). Extremos
     * acotados para que nada se salga de los bordes.
     */
    fun factorDesdePercent(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        return if (p <= 50) 0.82f + (p / 50f) * 0.18f
        else 1f + ((p - 50) / 50f) * 0.22f
    }

    /** Factor vigente del estilo activo; manda el valor fino 0..100. */
    @JvmStatic
    fun factorControles(context: Context): Float =
        factorDesdePercent(actual(context).controlSizePercent)

    /**
     * Altura real de un control en vistas Java según el tamaño fino.
     * En Compose la escala la aplica la densidad global de
     * `AppTypographyScope`, así que allí se usa [controlHeightBaseDp]
     * para no escalar dos veces.
     */
    @JvmStatic
    fun controlHeightDp(context: Context, base: Int): Int =
        Math.round(base * factorControles(context)).coerceAtLeast(26)

    /** Altura base para Compose: la densidad global ya aplica el factor. */
    @JvmStatic
    fun controlHeightBaseDp(context: Context, base: Int): Int = base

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
        runCatchingSeguro {
            val px = (blur * context.resources.displayMetrics.density).toInt()
            window.setBackgroundBlurRadius(px)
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
        // 141: CRISTAL/SÓLIDA/MÍNIMA se distinguen de verdad (antes
        // SÓLIDA solo cambiaba el divisor, invisible): cristal =
        // superficie translúcida con divisor de acento, sólida =
        // fondo opaco, mínima = transparente.
        val color = when (estilo.bottomStyle) {
            ThemeManager.BOTTOM_MINIMAL -> Color.TRANSPARENT
            ThemeManager.BOTTOM_SOLID -> palette.bg
            else -> (0xB3 shl 24) or (palette.card and 0x00FFFFFF)
        }
        runCatchingSeguro {
            activity.window.navigationBarColor = color
            activity.window.statusBarColor = palette.bg
            activity.window.navigationBarDividerColor = when (estilo.bottomStyle) {
                ThemeManager.BOTTOM_GLASS ->
                    labBlendInt(palette.accent, nav, 0.72f)
                else -> Color.TRANSPARENT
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
