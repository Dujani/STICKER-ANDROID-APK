/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random

/**
 * Una combinación visual completa y reproducible.
 *
 * `seed` identifica la combinación: volver a generarla con la misma semilla
 * devuelve exactamente los mismos colores, fondo, contornos y controles.
 */
data class ThemeCombination(
    val seed: Long,
    val name: String,
    val createdAt: Long,
    val bg: Int,
    val card: Int,
    val stroke: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val green: Int,
    val amber: Int,
    val red: Int,
    val sec1: Int,
    val sec2: Int,
    val sec3: Int,
    val sec4: Int,
    val bgStyle: Int,
    val cornerPercent: Int,
    val cardOpacity: Int,
    val blur: Int,
    val optionMode: Int,
    /** Intensidad/marcado del contorno 0-100. */
    val outlineIntensity: Int,
    /** Grosor del contorno 0-10 dp. */
    val outlineThickness: Int = 2,
    val navBar: Int,
    val toolbar: Int,
    val progress: Int,
    val controls: Int,
    val menus: Int,
    val dialogs: Int,
    val surfaces: Int,
    val harmony: Int,
    /** Identificador real del catálogo de fondos (`BackgroundCatalog`). */
    val bgEffect: String = BackgroundCatalog.PREDETERMINADO
) {
    fun palette(): ThemeManager.Palette {
        val p = ThemeManager.Palette()
        p.bg = bg
        p.card = card
        p.stroke = stroke
        p.text = text
        p.muted = muted
        p.accent = accent
        p.green = green
        p.amber = amber
        p.red = red
        p.section[0] = sec1
        p.section[1] = sec2
        p.section[2] = sec3
        p.section[3] = sec4
        return p
    }

    fun visuals(): StyleVisuals = StyleVisuals(
        cornerPercent = cornerPercent,
        cardOpacity = cardOpacity,
        blur = blur,
        navBar = navBar,
        toolbar = toolbar,
        progress = progress,
        controls = controls,
        menus = menus,
        dialogs = dialogs,
        surfaces = surfaces
    )

    fun copyWith(seed: Long = this.seed, name: String = this.name): ThemeCombination =
        copy(seed = seed, name = name, createdAt = System.currentTimeMillis())
}

/** Preferencias del generador procedural. */
data class ThemeLabSettings(
    val intervalSec: Int = 6,
    val speedMs: Int = 700,
    val intensity: Float = 0.7f,
    /** -1 = aleatoria; 0..10 = armonía forzada. */
    val harmony: Int = -1,
    val colorCount: Int = 13,
    val effectIntensity: Float = 0.7f,
    val autoApply: Boolean = false,
    val autoBackgrounds: Boolean = true,
    val multiCount: Int = 5,
    val locks: Set<String> = emptySet()
) {
    companion object {
        const val LOCK_COLORS = "colors"
        const val LOCK_BACKGROUND = "background"
        const val LOCK_OUTLINE = "outline"
        const val LOCK_GRADIENT = "gradient"
        const val LOCK_EFFECTS = "effects"
    }
}

data class ThemeLabState(
    val history: List<ThemeCombination> = emptyList(),
    val favorites: List<ThemeCombination> = emptyList(),
    val settings: ThemeLabSettings = ThemeLabSettings(),
    val last: ThemeCombination? = null
)

/**
 * Motor de «COMBINACIÓN INFINITA».
 *
 * No es una lista de temas: cada llamada combina armónicamente colores,
 * fondos, contornos, gradientes y superficies a partir de una semilla. El
 * estado (historial, favoritos, bloqueos, intervalo, semilla…) vive en
 * DataStore y se restaura al reiniciar.
 */
object InfiniteThemeLab {
    private const val NOMBRE = "theme_lab"
    private val HISTORIAL = stringPreferencesKey("history")
    private val FAVORITOS = stringPreferencesKey("favorites")
    private val AJUSTES = stringPreferencesKey("settings")
    private val ULTIMA = stringPreferencesKey("last")
    private const val MAX_HISTORIAL = 40

    private val Context.labDataStore by preferencesDataStore(name = NOMBRE)

    @Volatile
    private var cache: ThemeLabState? = null

    private val _estado = MutableStateFlow<ThemeLabState?>(null)
    val estado: StateFlow<ThemeLabState?> = _estado.asStateFlow()

    // 111/112/113: guardado asíncrono coalescido, «no cargado» distinto
    // de «vacío» y error visible.
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErroresAlcance("temas-infinitos"))
    private var pendiente: ThemeLabState? = null
    private var trabajoPersistencia: Job? = null

    @Volatile
    private var cargado = false

    @Volatile
    private var ultimoIntentoCarga = 0L

    private val _errorPersistencia = MutableStateFlow<String?>(null)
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

    fun esperarPersistencia() {
        val trabajo = synchronized(this) { trabajoPersistencia }
        if (trabajo != null) runCatchingSeguro { runBlocking { trabajo.join() } }
    }

    /** Solo para pruebas: fuerza a releer DataStore desde cero. */
    fun reiniciarCache() {
        esperarPersistencia()
        synchronized(this) { pendiente = null }
        cache = null
        cargado = false
        ultimoIntentoCarga = 0L
        _estado.value = null
    }

    fun load(context: Context): ThemeLabState {
        if (cargado) cache?.let { return it }
        val ahora = System.currentTimeMillis()
        if (cache != null && ahora - ultimoIntentoCarga < 5000L) {
            return cache!!
        }
        ultimoIntentoCarga = ahora
        val lectura = runCatchingSeguro {
            runBlocking(Dispatchers.IO) { context.labDataStore.data.first() }
        }
        if (lectura.isFailure) {
            // 112: provisional vacío sin marcar cargado; al leer de
            // verdad se fusiona y nada guardado se pierde.
            val provisional = cache ?: ThemeLabState()
            cache = provisional
            _estado.value = provisional
            return provisional
        }
        val leido = lectura.getOrNull()
        val guardado = ThemeLabState(
            history = decodificarLista(leido?.get(HISTORIAL)),
            favorites = decodificarLista(leido?.get(FAVORITOS)),
            settings = decodificarAjustes(leido?.get(AJUSTES)),
            last = decodificar(leido?.get(ULTIMA))
        )
        cargado = true
        val enMemoria = cache
        val estado = if (enMemoria != null && enMemoria != ThemeLabState()) {
            fusionar(guardado, enMemoria)
        } else {
            guardado
        }
        cache = estado
        _estado.value = estado
        return estado
    }

    /** Une historial/favoritos por semilla; lo nuevo en memoria manda. */
    private fun fusionar(
        guardado: ThemeLabState,
        enMemoria: ThemeLabState
    ): ThemeLabState = ThemeLabState(
        history = (enMemoria.history + guardado.history)
            .distinctBy { it.seed }.take(MAX_HISTORIAL),
        favorites = (enMemoria.favorites + guardado.favorites)
            .distinctBy { it.seed },
        settings = if (enMemoria.settings != ThemeLabSettings()) {
            enMemoria.settings
        } else {
            guardado.settings
        },
        last = enMemoria.last ?: guardado.last
    )

    fun save(context: Context, estado: ThemeLabState) {
        val limpio = estado.copy(
            history = estado.history.take(MAX_HISTORIAL),
            settings = estado.settings.copy(
                intervalSec = estado.settings.intervalSec.coerceIn(1, 120),
                speedMs = estado.settings.speedMs.coerceIn(120, 4000),
                intensity = estado.settings.intensity.coerceIn(0.1f, 1f),
                harmony = estado.settings.harmony.coerceIn(-1, 10),
                colorCount = estado.settings.colorCount.coerceIn(3, 13),
                effectIntensity = estado.settings.effectIntensity.coerceIn(0f, 1f),
                multiCount = estado.settings.multiCount.coerceIn(2, 20)
            )
        )
        cache = limpio
        _estado.value = limpio
        // 111: en segundo plano y coalescido (sliders y generación
        // automática ya no bloquean la UI con runBlocking).
        val app = context.applicationContext
        synchronized(this) {
            pendiente = limpio
            if (trabajoPersistencia?.isActive == true) return
            trabajoPersistencia = alcance.launch { drenarPendiente(app) }
        }
    }

    private suspend fun drenarPendiente(context: Context) {
        var intentosSinCargar = 0
        while (true) {
            delay(200L)
            val lote = synchronized(this) {
                val actual = pendiente
                pendiente = null
                actual
            } ?: return
            if (!cargado) {
                ultimoIntentoCarga = 0L
                load(context)
                if (!cargado) {
                    synchronized(this) {
                        if (pendiente == null) pendiente = lote
                    }
                    if (++intentosSinCargar >= 5) {
                        avisarError(
                            context,
                            "No se pudo leer el laboratorio de temas " +
                                "guardado; el cambio se mantiene en " +
                                "pantalla y se reintentará al volver."
                        )
                        return
                    }
                    delay(1000L * intentosSinCargar)
                    continue
                }
            }
            intentosSinCargar = 0
            val limpio = cache ?: lote
            try {
                context.labDataStore.edit { prefs ->
                    prefs[HISTORIAL] = codificarLista(limpio.history)
                    prefs[FAVORITOS] = codificarLista(limpio.favorites)
                    prefs[AJUSTES] = codificarAjustes(limpio.settings)
                    prefs[ULTIMA] = limpio.last?.let { codificar(it) } ?: ""
                }
                _errorPersistencia.value = null
            } catch (e: Exception) {
                synchronized(this) {
                    if (pendiente == null) pendiente = lote
                }
                avisarError(
                    context,
                    "No se pudo guardar el laboratorio de temas; se " +
                        "reintentará. (" +
                        (e.message ?: e.javaClass.simpleName) + ")"
                )
                delay(1000L)
            }
        }
    }

    /** Registra una combinación en el historial reciente sin duplicarla. */
    fun record(context: Context, combinacion: ThemeCombination): ThemeLabState {
        val actual = load(context)
        val historial = (listOf(combinacion) + actual.history)
            .distinctBy { it.seed }
            .take(MAX_HISTORIAL)
        val nuevo = actual.copy(history = historial, last = combinacion)
        save(context, nuevo)
        return nuevo
    }

    fun favorito(context: Context, combinacion: ThemeCombination): ThemeLabState {
        val actual = load(context)
        val favoritos = (listOf(combinacion) + actual.favorites)
            .distinctBy { it.seed }
        val nuevo = actual.copy(favorites = favoritos, last = combinacion)
        save(context, nuevo)
        return nuevo
    }

    fun quitarFavorito(context: Context, seed: Long): ThemeLabState {
        val actual = load(context)
        val nuevo = actual.copy(favorites = actual.favorites.filterNot { it.seed == seed })
        save(context, nuevo)
        return nuevo
    }

    fun actualizarAjustes(
        context: Context,
        transformar: (ThemeLabSettings) -> ThemeLabSettings
    ): ThemeLabState {
        val actual = load(context)
        val nuevo = actual.copy(settings = transformar(actual.settings))
        save(context, nuevo)
        return nuevo
    }

    /**
     * Genera una combinación nueva. `base` es la combinación actual: los
     * elementos bloqueados se copian de ella. `anterior` evita repetir el
     * mismo acento dos veces seguidas.
     */
    fun generate(
        seed: Long,
        settings: ThemeLabSettings,
        base: ThemeCombination?,
        anterior: ThemeCombination? = null
    ): ThemeCombination {
        val random = Random(seed)
        val harmony = if (settings.harmony >= 0) settings.harmony else random.nextInt(11)
        // Familias reales del espacio infinito: claro, negro puro/casi
        // negro con colores llamativos, y oscuro de color. La semilla es
        // de 64 bits: combinaciones prácticamente infinitas, sin lista
        // cerrada de temas.
        val tirada = random.nextInt(100)
        val fondoNegro = harmony == HARMONY_DARK || tirada < 30
        val claro = !fondoNegro && tirada >= 82
        val intensidad = settings.intensity.coerceIn(0.1f, 1f)

        val hue = random.nextFloat() * 360f
        val sat = when {
            fondoNegro && harmony != HARMONY_MONOCHROME &&
                harmony != HARMONY_PASTEL ->
                // Sobre negro, colores llamativos y bonitos de verdad.
                0.78f + random.nextFloat() * 0.22f
            harmony == HARMONY_PASTEL -> 0.28f + random.nextFloat() * 0.18f
            harmony == HARMONY_VIBRANT -> 0.82f + random.nextFloat() * 0.18f
            harmony == HARMONY_MONOCHROME ->
                0.18f + random.nextFloat() * 0.20f
            else -> (0.55f + random.nextFloat() * 0.35f) * intensidad +
                (1f - intensidad) * 0.35f
        }.coerceIn(0.05f, 1f)
        val light = if (claro) {
            0.62f + random.nextFloat() * 0.22f
        } else {
            when (harmony) {
                HARMONY_PASTEL -> 0.72f + random.nextFloat() * 0.12f
                HARMONY_DARK -> 0.34f + random.nextFloat() * 0.10f
                HARMONY_HIGH_CONTRAST -> 0.52f + random.nextFloat() * 0.15f
                else -> 0.50f + random.nextFloat() * 0.16f
            }
        }

        fun color(h: Float, s: Float, l: Float): Int = hsl(h, s, l).toArgb()

        val accentHue = when (harmony) {
            HARMONY_COMPLEMENTARY -> hue + 180f
            HARMONY_TRIADIC -> hue + 120f
            HARMONY_TETRADIC -> hue + 90f
            HARMONY_ANALOGOUS -> hue + 30f
            HARMONY_DUOTONE -> hue + 150f
            else -> hue
        }
        val accent = color(accentHue, sat, light)

        val fondoClaro = claro && harmony != HARMONY_DARK
        val bg = when {
            fondoClaro ->
                color(hue + 8f, sat * 0.12f, 0.92f + random.nextFloat() * 0.05f)
            fondoNegro && random.nextInt(100) < 45 ->
                // Negro puro de verdad en una parte de la familia.
                0xFF000000.toInt()
            fondoNegro ->
                color(hue, sat * 0.25f, random.nextFloat() * 0.02f)
            else -> color(
                hue, sat * 0.38f,
                0.035f + random.nextFloat() * 0.055f * (1.2f - intensidad)
            )
        }
        val card = when {
            fondoClaro ->
                color(hue + 4f, sat * 0.10f, 0.97f + random.nextFloat() * 0.02f)
            fondoNegro ->
                color(hue, sat * 0.30f, 0.03f + random.nextFloat() * 0.05f)
            else -> color(hue, sat * 0.32f, 0.085f + random.nextFloat() * 0.07f)
        }
        val stroke = blend(accent, if (fondoClaro) bg else card, 0.55f)
        val text = if (fondoClaro) {
            color(hue, 0.14f, 0.09f + random.nextFloat() * 0.05f)
        } else {
            color(hue, 0.05f, 0.93f + random.nextFloat() * 0.05f)
        }
        val muted = if (fondoClaro) {
            color(hue, 0.10f, 0.38f + random.nextFloat() * 0.10f)
        } else {
            color(hue, 0.10f, 0.58f + random.nextFloat() * 0.13f)
        }
        val green = color(140f + random.nextFloat() * 24f, sat * 0.8f, light * 0.95f)
        val amber = color(40f + random.nextFloat() * 14f, sat * 0.9f, light)
        val red = color(354f + random.nextFloat() * 14f, sat * 0.85f, light)
        // `colorCount` reparte las secciones por el círculo cromático: con
        // pocos colores quedan más próximas; con muchos, más separadas.
        val pasos = settings.colorCount.coerceIn(3, 13).toFloat()
        val hueSec2 = hue + 360f / pasos
        val hueSec3 = hue + 2f * 360f / pasos
        val hueSec4 = hue + 3f * 360f / pasos
        val sec1 = accent
        val sec2 = color(hueSec2, sat * 0.85f, light * 0.95f)
        val sec3 = color(hueSec3, sat * 0.80f, light)
        val sec4 = color(hueSec4, sat * 0.75f, light * 1.03f)

        // Se elige del catálogo completo (28 fondos), no solo de los seis
        // históricos; `bgStyle` conserva el índice legado para los temas
        // antiguos y `bgEffect` guarda el identificador real.
        val bgEffect = if (settings.autoBackgrounds) {
            BackgroundCatalog.themes[random.nextInt(BackgroundCatalog.themes.size)].id
        } else {
            base?.bgEffect ?: BackgroundCatalog.PREDETERMINADO
        }
        val bgStyle = BackgroundCatalog.indiceLegado(bgEffect)
            ?: base?.bgStyle ?: ThemeManager.BG_GRID

        val optionMode = when (harmony) {
            HARMONY_PASTEL -> ThemeManager.OPTION_SOLID
            HARMONY_VIBRANT -> ThemeManager.OPTION_GRADIENT
            HARMONY_HIGH_CONTRAST -> ThemeManager.OPTION_OUTLINE
            HARMONY_DARK -> ThemeManager.OPTION_TRANSPARENT
            else -> random.nextInt(4)
        }
        val corner = (18 + random.nextInt(83))
        val opacity = (150 + random.nextInt(104)).coerceIn(30, 255)
        val blur = if (fondoClaro) {
            random.nextInt(10)
        } else {
            6 + random.nextInt(25)
        }
        val outline = (45 + random.nextInt(56))
            .let {
                (it * (0.5f + settings.effectIntensity * 0.5f)).toInt()
                    .coerceIn(20, 100)
            }
        val outlineThickness = (1 + random.nextInt(5))
            .let {
                (it * (0.5f + settings.effectIntensity * 0.7f)).toInt()
                    .coerceIn(1, 10)
            }

        var combinacion = ThemeCombination(
            seed = seed,
            name = "COMBINACIÓN ${seed.toString().takeLast(4).padStart(4, '0')}",
            createdAt = System.currentTimeMillis(),
            bg = bg,
            card = card,
            stroke = stroke,
            text = text,
            muted = muted,
            accent = accent,
            green = green,
            amber = amber,
            red = red,
            sec1 = sec1,
            sec2 = sec2,
            sec3 = sec3,
            sec4 = sec4,
            bgStyle = bgStyle,
            cornerPercent = corner,
            cardOpacity = opacity,
            blur = blur,
            optionMode = optionMode,
            outlineIntensity = outline,
            outlineThickness = outlineThickness,
            navBar = random.nextInt(3),
            toolbar = random.nextInt(2),
            progress = random.nextInt(3),
            controls = random.nextInt(3),
            menus = random.nextInt(3),
            dialogs = random.nextInt(3),
            surfaces = random.nextInt(3),
            harmony = harmony,
            bgEffect = bgEffect
        )

        if (anterior != null &&
            anterior.accent == combinacion.accent &&
            anterior.bg == combinacion.bg
        ) {
            combinacion = combinacion.copy(
                accent = hsl(accentHue + 23f, sat, light).toArgb()
            )
        }

        // Los bloqueos copian exactamente la parte protegida de la base.
        if (base != null) {
            val locks = settings.locks
            if (ThemeLabSettings.LOCK_COLORS in locks) {
                combinacion = combinacion.copy(
                    bg = base.bg, card = base.card, stroke = base.stroke,
                    text = base.text, muted = base.muted, accent = base.accent,
                    green = base.green, amber = base.amber, red = base.red,
                    sec1 = base.sec1, sec2 = base.sec2, sec3 = base.sec3,
                    sec4 = base.sec4
                )
            }
            if (ThemeLabSettings.LOCK_BACKGROUND in locks) {
                combinacion = combinacion.copy(
                    bgStyle = base.bgStyle, bgEffect = base.bgEffect
                )
            }
            if (ThemeLabSettings.LOCK_OUTLINE in locks) {
                combinacion = combinacion.copy(
                    cornerPercent = base.cornerPercent,
                    outlineIntensity = base.outlineIntensity,
                    outlineThickness = base.outlineThickness
                )
            }
            if (ThemeLabSettings.LOCK_GRADIENT in locks) {
                combinacion = combinacion.copy(optionMode = base.optionMode)
            }
            if (ThemeLabSettings.LOCK_EFFECTS in locks) {
                combinacion = combinacion.copy(
                    blur = base.blur, cardOpacity = base.cardOpacity,
                    navBar = base.navBar, toolbar = base.toolbar,
                    progress = base.progress, controls = base.controls,
                    menus = base.menus, dialogs = base.dialogs,
                    surfaces = base.surfaces
                )
            }
        }
        return combinacion
    }

    /** Aplica la combinación a los motores globales sin cambiar el estilo. */
    fun apply(context: Context, combinacion: ThemeCombination) {
        // Otra combinación aplicada a mano: el diseño futurista deja de
        // estar activo (su relieve no debe quedar sobre colores ajenos).
        DisenosFuturistas.alAplicarOtraCombinacion(context)
        val p = combinacion.palette()
        ThemeManager.setMode(context, ThemeManager.MODE_CUSTOM)
        ThemeManager.setCustom(context, ThemeManager.KEY_BG, p.bg)
        ThemeManager.setCustom(context, ThemeManager.KEY_CARD, p.card)
        ThemeManager.setCustom(context, ThemeManager.KEY_STROKE, p.stroke)
        ThemeManager.setCustom(context, ThemeManager.KEY_TEXT, p.text)
        ThemeManager.setCustom(context, ThemeManager.KEY_MUTED, p.muted)
        ThemeManager.setCustom(context, ThemeManager.KEY_ACCENT, p.accent)
        ThemeManager.setCustom(context, ThemeManager.KEY_GREEN, p.green)
        ThemeManager.setCustom(context, ThemeManager.KEY_AMBER, p.amber)
        ThemeManager.setCustom(context, ThemeManager.KEY_RED, p.red)
        ThemeManager.setCustom(context, ThemeManager.KEY_SEC1, p.section[0])
        ThemeManager.setCustom(context, ThemeManager.KEY_SEC2, p.section[1])
        ThemeManager.setCustom(context, ThemeManager.KEY_SEC3, p.section[2])
        ThemeManager.setCustom(context, ThemeManager.KEY_SEC4, p.section[3])
        ThemeManager.setBackgroundStyle(context, combinacion.bgStyle)
        ThemeManager.setGlobalOptionMode(context, combinacion.optionMode)
        AppearanceStore.setContorno(context, combinacion.outlineIntensity)
        AppearanceStore.setGrosor(context, combinacion.outlineThickness)
        BackgroundStore.actualizar(context) { actual ->
            actual.copy(
                effect = combinacion.bgEffect.takeIf { BackgroundCatalog.existe(it) }
                    ?: BackgroundCatalog.desdeLegado(combinacion.bgStyle)
            )
        }
        val estilo = ThemeManager.getUiStyle(context)
        val actuales = StyleConfigStore.forStyle(context, estilo)
        StyleConfigStore.save(
            context,
            estilo,
            actuales.copy(
                cornerPercent = combinacion.cornerPercent,
                cardOpacity = combinacion.cardOpacity,
                blur = combinacion.blur,
                navBar = combinacion.navBar,
                toolbar = combinacion.toolbar,
                progress = combinacion.progress,
                controls = combinacion.controls,
                menus = combinacion.menus,
                dialogs = combinacion.dialogs,
                surfaces = combinacion.surfaces
            )
        )
        ThemeManager.notificarCambio()
    }

    /** Conserva exactamente el tema activo como combinación reproducible. */
    fun fromCurrent(context: Context, seed: Long = System.currentTimeMillis()): ThemeCombination {
        val p = ThemeManager.load(context)
        val v = StyleConfigStore.actual(context)
        return ThemeCombination(
            seed = seed,
            name = "TEMA ACTUAL",
            createdAt = System.currentTimeMillis(),
            bg = p.bg,
            card = p.card,
            stroke = p.stroke,
            text = p.text,
            muted = p.muted,
            accent = p.accent,
            green = p.green,
            amber = p.amber,
            red = p.red,
            sec1 = p.section[0],
            sec2 = p.section[1],
            sec3 = p.section[2],
            sec4 = p.section[3],
            bgStyle = ThemeManager.getBackgroundStyle(context),
            cornerPercent = v.cornerPercent,
            cardOpacity = v.cardOpacity,
            blur = v.blur,
            optionMode = 0,
            outlineIntensity = AppearanceStore.intensidadContorno(),
            outlineThickness = AppearanceStore.grosorContorno(),
            navBar = v.navBar,
            toolbar = v.toolbar,
            progress = v.progress,
            controls = v.controls,
            menus = v.menus,
            dialogs = v.dialogs,
            surfaces = v.surfaces,
            harmony = -1,
            bgEffect = BackgroundCatalog.themes
                .getOrNull(ThemeManager.getBackgroundStyle(context))
                ?.id ?: BackgroundCatalog.PREDETERMINADO
        )
    }

    fun nombreArmonia(valor: Int): String = when (valor) {
        HARMONY_ANALOGOUS -> "ANÁLOGA"
        HARMONY_COMPLEMENTARY -> "COMPLEMENTARIA"
        HARMONY_TRIADIC -> "TRÍADA"
        HARMONY_TETRADIC -> "TETRÁDICA"
        HARMONY_MONOCHROME -> "MONOCROMÁTICA"
        HARMONY_PASTEL -> "PASTEL"
        HARMONY_VIBRANT -> "VIBRANTE"
        HARMONY_DARK -> "OSCURA"
        HARMONY_HIGH_CONTRAST -> "ALTO CONTRASTE"
        HARMONY_DUOTONE -> "DUOTONO"
        HARMONY_MULTITONE -> "MULTITONO"
        else -> "ALEATORIA"
    }

    private fun hsl(h: Float, s: Float, l: Float): ColorValue =
        ColorFormat.HSL.let {
            val hh = ((h % 360f) + 360f) % 360f
            ColorFormat.hslToRgb(hh, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
        }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val a = 1f - amount
        val r = (((from ushr 16) and 0xFF) * a + ((to ushr 16) and 0xFF) * amount).toInt()
        val g = (((from ushr 8) and 0xFF) * a + ((to ushr 8) and 0xFF) * amount).toInt()
        val b = ((from and 0xFF) * a + (to and 0xFF) * amount).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ------------------------------------------------------------- JSON

    private fun codificar(c: ThemeCombination): String = JSONObject().apply {
        put("seed", c.seed)
        put("name", c.name)
        put("created", c.createdAt)
        put("bg", c.bg)
        put("card", c.card)
        put("stroke", c.stroke)
        put("text", c.text)
        put("muted", c.muted)
        put("accent", c.accent)
        put("green", c.green)
        put("amber", c.amber)
        put("red", c.red)
        put("sec1", c.sec1)
        put("sec2", c.sec2)
        put("sec3", c.sec3)
        put("sec4", c.sec4)
        put("bgStyle", c.bgStyle)
        put("corner", c.cornerPercent)
        put("opacity", c.cardOpacity)
        put("blur", c.blur)
        put("option", c.optionMode)
        put("outline", c.outlineIntensity)
        put("outlineThickness", c.outlineThickness)
        put("nav", c.navBar)
        put("toolbar", c.toolbar)
        put("progress", c.progress)
        put("controls", c.controls)
        put("menus", c.menus)
        put("dialogs", c.dialogs)
        put("surfaces", c.surfaces)
        put("harmony", c.harmony)
        put("bgEffect", c.bgEffect)
    }.toString()

    private fun decodificar(texto: String?): ThemeCombination? {
        if (texto.isNullOrBlank()) return null
        return runCatchingSeguro {
            val j = JSONObject(texto)
            ThemeCombination(
                seed = j.getLong("seed"),
                name = j.optString("name", "COMBINACIÓN"),
                createdAt = j.optLong("created", 0L),
                bg = j.getInt("bg"),
                card = j.getInt("card"),
                stroke = j.getInt("stroke"),
                text = j.getInt("text"),
                muted = j.getInt("muted"),
                accent = j.getInt("accent"),
                green = j.getInt("green"),
                amber = j.getInt("amber"),
                red = j.getInt("red"),
                sec1 = j.getInt("sec1"),
                sec2 = j.getInt("sec2"),
                sec3 = j.getInt("sec3"),
                sec4 = j.getInt("sec4"),
                bgStyle = j.optInt("bgStyle", 0),
                cornerPercent = j.optInt("corner", 50),
                cardOpacity = j.optInt("opacity", 210),
                blur = j.optInt("blur", 18),
                optionMode = j.optInt("option", 0),
                // Combinaciones antiguas guardaban 0-10: se escala a
                // intensidad 0-100 para que el contorno se vea.
                outlineIntensity = j.optInt("outline", 70).let {
                    if (it in 0..10) it * 10 else it.coerceIn(0, 100)
                },
                outlineThickness = j.optInt("outlineThickness", 2)
                    .coerceIn(0, 10),
                navBar = j.optInt("nav", 0),
                toolbar = j.optInt("toolbar", 0),
                progress = j.optInt("progress", 0),
                controls = j.optInt("controls", 0),
                menus = j.optInt("menus", 0),
                dialogs = j.optInt("dialogs", 0),
                surfaces = j.optInt("surfaces", 0),
                harmony = j.optInt("harmony", -1),
                bgEffect = j.optString(
                    "bgEffect",
                    BackgroundCatalog.desdeLegado(j.optInt("bgStyle", 0))
                )
            )
        }.getOrNull()
    }

    private fun codificarLista(lista: List<ThemeCombination>): String =
        JSONArray().apply { lista.forEach { put(codificar(it)) } }.toString()

    private fun decodificarLista(texto: String?): List<ThemeCombination> {
        if (texto.isNullOrBlank()) return emptyList()
        return runCatchingSeguro {
            val array = JSONArray(texto)
            (0 until array.length()).mapNotNull {
                decodificar(array.optString(it))
            }
        }.getOrDefault(emptyList())
    }

    private fun codificarAjustes(s: ThemeLabSettings): String = JSONObject().apply {
        put("interval", s.intervalSec)
        put("speed", s.speedMs)
        put("intensity", s.intensity.toDouble())
        put("harmony", s.harmony)
        put("count", s.colorCount)
        put("effect", s.effectIntensity.toDouble())
        put("autoApply", s.autoApply)
        put("autoBackgrounds", s.autoBackgrounds)
        put("multi", s.multiCount)
        put("locks", JSONArray(s.locks.toList()))
    }.toString()

    private fun decodificarAjustes(texto: String?): ThemeLabSettings {
        if (texto.isNullOrBlank()) return ThemeLabSettings()
        return runCatchingSeguro {
            val j = JSONObject(texto)
            val locks = mutableSetOf<String>()
            val array = j.optJSONArray("locks")
            if (array != null) {
                for (i in 0 until array.length()) locks.add(array.optString(i))
            }
            ThemeLabSettings(
                intervalSec = j.optInt("interval", 6),
                speedMs = j.optInt("speed", 700),
                intensity = j.optDouble("intensity", 0.7).toFloat(),
                harmony = j.optInt("harmony", -1),
                colorCount = j.optInt("count", 13),
                effectIntensity = j.optDouble("effect", 0.7).toFloat(),
                autoApply = j.optBoolean("autoApply", false),
                autoBackgrounds = j.optBoolean("autoBackgrounds", true),
                multiCount = j.optInt("multi", 5),
                locks = locks
            )
        }.getOrDefault(ThemeLabSettings())
    }

    const val HARMONY_ANALOGOUS = 0
    const val HARMONY_COMPLEMENTARY = 1
    const val HARMONY_TRIADIC = 2
    const val HARMONY_TETRADIC = 3
    const val HARMONY_MONOCHROME = 4
    const val HARMONY_PASTEL = 5
    const val HARMONY_VIBRANT = 6
    const val HARMONY_DARK = 7
    const val HARMONY_HIGH_CONTRAST = 8
    const val HARMONY_DUOTONE = 9
    const val HARMONY_MULTITONE = 10
}
